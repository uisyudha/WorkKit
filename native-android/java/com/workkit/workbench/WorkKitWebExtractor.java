package com.workkit.workbench;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Extracts rendered page HTML, WebView cookies (e.g. Cloudflare cf_clearance),
 * User-Agent, and intercepted .m3u8 media URLs using Android Chromium WebView.
 * Runs headlessly first and promotes to an interactive verification dialog only
 * when Cloudflare requires manual Turnstile confirmation.
 */
public final class WorkKitWebExtractor {

    private static final long CACHE_TTL_MS = 15L * 60L * 1000L;
    private static final ConcurrentHashMap<String, CacheEntry> PAGE_CACHE = new ConcurrentHashMap<>();

    private static final class CacheEntry {
        final String json;
        final long timestampMs;

        CacheEntry(String json, long timestampMs) {
            this.json = json;
            this.timestampMs = timestampMs;
        }
    }

    private WorkKitWebExtractor() {}

    public static String getCachedContextJson(String url) {
        if (url == null) return "";
        String key = url.trim();
        CacheEntry entry = PAGE_CACHE.get(key);
        if (entry == null) return "";
        if (System.currentTimeMillis() - entry.timestampMs > CACHE_TTL_MS) {
            PAGE_CACHE.remove(key);
            return "";
        }
        return entry.json;
    }

    public static String getCookiesForUrl(String url) {
        try {
            CookieManager cm = CookieManager.getInstance();
            if (cm == null || url == null || url.isEmpty()) return "";
            String cookies = cm.getCookie(url);
            return cookies != null ? cookies : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String extractContextJson(
        final Activity activity,
        final Context context,
        final String targetUrl,
        final boolean allowInteractiveChallenge,
        final boolean forceRefresh
    ) {
        if (context == null || targetUrl == null || targetUrl.trim().isEmpty()) {
            return "";
        }
        final String cleanUrl = targetUrl.trim();
        if (!forceRefresh) {
            String cached = getCachedContextJson(cleanUrl);
            if (!cached.isEmpty()) {
                return cached;
            }
        }

        final Context appCtx = context.getApplicationContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicReference<String> resultJsonRef = new AtomicReference<>("");
        final CopyOnWriteArrayList<String> interceptedM3u8s = new CopyOnWriteArrayList<>();
        final ConcurrentHashMap<String, String> capturedHeaders = new ConcurrentHashMap<>();
        final AtomicReference<WebView> webViewRef = new AtomicReference<>();
        final AtomicReference<FrameLayout> hiddenHostRef = new AtomicReference<>();
        final AtomicReference<Dialog> challengeDialogRef = new AtomicReference<>();
        final AtomicBoolean dialogShown = new AtomicBoolean(false);
        final AtomicLong firstMediaSeenAtMs = new AtomicLong(0L);
        final long startedAtMs = System.currentTimeMillis();
        final int totalTimeoutMs = allowInteractiveChallenge ? 45_000 : 18_000;

        final String targetHost;
        String parsedHost = "";
        try {
            Uri u = Uri.parse(cleanUrl);
            if (u.getHost() != null) {
                parsedHost = u.getHost().toLowerCase(Locale.US);
            }
        } catch (Throwable ignored) {
        }
        targetHost = parsedHost;

        final Runnable cleanupAndFinish = new Runnable() {
            @Override
            public void run() {
                Dialog dlg = challengeDialogRef.getAndSet(null);
                if (dlg != null) {
                    try {
                        if (dlg.isShowing()) {
                            dlg.dismiss();
                        }
                    } catch (Throwable ignored) {
                    }
                }
                WebView wv = webViewRef.getAndSet(null);
                if (wv != null) {
                    try {
                        wv.stopLoading();
                        ViewGroup parent = (ViewGroup) wv.getParent();
                        if (parent != null) {
                            parent.removeView(wv);
                        }
                        wv.destroy();
                    } catch (Throwable ignored) {
                    }
                }
                FrameLayout hidden = hiddenHostRef.getAndSet(null);
                if (hidden != null) {
                    try {
                        ViewGroup parent = (ViewGroup) hidden.getParent();
                        if (parent != null) {
                            parent.removeView(hidden);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        };

        final ValueCallback<String> completeWithPayload = new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String rawPayload) {
                if (!finished.compareAndSet(false, true)) {
                    return;
                }
                try {
                    CookieManager cm = CookieManager.getInstance();
                    cm.flush();
                } catch (Throwable ignored) {
                }

                try {
                    WebView wv = webViewRef.get();
                    String ua = wv != null ? wv.getSettings().getUserAgentString() : "";
                    String finalUrl = wv != null && wv.getUrl() != null ? wv.getUrl() : cleanUrl;
                    String cookies = getCookiesForUrl(finalUrl);
                    if (cookies.isEmpty() && !finalUrl.equals(cleanUrl)) {
                        cookies = getCookiesForUrl(cleanUrl);
                    }

                    JSONObject parsedProbe = parseEvalJson(rawPayload);
                    String html = parsedProbe != null ? parsedProbe.optString("html", "") : "";
                    String title = parsedProbe != null ? parsedProbe.optString("title", "") : "";

                    JSONArray m3u8Arr = new JSONArray();
                    for (String mUrl : interceptedM3u8s) {
                        m3u8Arr.put(mUrl);
                    }
                    if (parsedProbe != null) {
                        JSONArray domUrls = parsedProbe.optJSONArray("m3u8s");
                        if (domUrls != null) {
                            for (int i = 0; i < domUrls.length(); i++) {
                                String u = domUrls.optString(i, "");
                                if (!u.isEmpty() && !interceptedM3u8s.contains(u)) {
                                    m3u8Arr.put(u);
                                }
                            }
                        }
                    }

                    JSONObject out = new JSONObject();
                    out.put("ok", !html.isEmpty() || m3u8Arr.length() > 0);
                    out.put("finalUrl", finalUrl);
                    out.put("title", title);
                    out.put("html", html);
                    out.put("userAgent", ua != null ? ua : "");
                    out.put("cookies", cookies);
                    out.put("interceptedUrls", m3u8Arr);
                    out.put("headers", new JSONObject(capturedHeaders));

                    String jsonStr = out.toString();
                    resultJsonRef.set(jsonStr);
                    if (out.optBoolean("ok", false) && !isChallengeHtml(title, html)) {
                        PAGE_CACHE.put(cleanUrl, new CacheEntry(jsonStr, System.currentTimeMillis()));
                    }
                } catch (Throwable ignored) {
                } finally {
                    mainHandler.post(cleanupAndFinish);
                    latch.countDown();
                }
            }
        };

        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    CookieManager cm = CookieManager.getInstance();
                    cm.setAcceptCookie(true);

                    Context viewCtx = (activity != null && !activity.isFinishing() && !activity.isDestroyed())
                        ? activity
                        : appCtx;
                    final WebView wv = new WebView(viewCtx);
                    webViewRef.set(wv);
                    cm.setAcceptThirdPartyCookies(wv, true);

                    WebSettings ws = wv.getSettings();
                    ws.setJavaScriptEnabled(true);
                    ws.setDomStorageEnabled(true);
                    ws.setDatabaseEnabled(true);
                    ws.setMediaPlaybackRequiresUserGesture(false);
                    ws.setSupportMultipleWindows(false);
                    ws.setJavaScriptCanOpenWindowsAutomatically(false);
                    ws.setLoadsImagesAutomatically(true);
                    ws.setUseWideViewPort(true);
                    ws.setLoadWithOverviewMode(true);

                    String defaultUa = ws.getUserAgentString();
                    if (defaultUa != null && !defaultUa.isEmpty()) {
                        String cleanUa = defaultUa
                            .replace("; wv)", ")")
                            .replace("Version/4.0 ", "");
                        ws.setUserAgentString(cleanUa);
                    }

                    if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                        View root = activity.findViewById(android.R.id.content);
                        if (root instanceof ViewGroup) {
                            FrameLayout hiddenHost = new FrameLayout(activity);
                            hiddenHost.setAlpha(0f);
                            hiddenHost.setClickable(false);
                            hiddenHost.setFocusable(false);
                            hiddenHost.addView(wv, new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            ));
                            FrameLayout.LayoutParams hostLp = new FrameLayout.LayoutParams(2, 2);
                            ((ViewGroup) root).addView(hiddenHost, hostLp);
                            hiddenHostRef.set(hiddenHost);
                        }
                    }

                    wv.setWebChromeClient(new WebChromeClient());
                    wv.setWebViewClient(new WebViewClient() {
                        @Override
                        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                            Uri reqUri = request != null ? request.getUrl() : null;
                            String host = reqUri != null && reqUri.getHost() != null
                                ? reqUri.getHost().toLowerCase(Locale.US)
                                : "";
                            if (host.isEmpty()) return true;
                            if (host.contains("cloudflare.com")
                                || (!targetHost.isEmpty() && (host.equals(targetHost) || host.endsWith("." + targetHost) || targetHost.endsWith("." + host)))) {
                                return false;
                            }
                            return true;
                        }

                        @Override
                        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                            if (request != null && request.getUrl() != null) {
                                String reqUrl = request.getUrl().toString();
                                String low = reqUrl.toLowerCase(Locale.US);
                                if (low.contains(".m3u8")) {
                                    if (!interceptedM3u8s.contains(reqUrl)) {
                                        if (low.contains("playlist.m3u8")) {
                                            interceptedM3u8s.add(0, reqUrl);
                                        } else {
                                            interceptedM3u8s.add(reqUrl);
                                        }
                                    }
                                    Map<String, String> reqHeaders = request.getRequestHeaders();
                                    if (reqHeaders != null) {
                                        for (Map.Entry<String, String> e : reqHeaders.entrySet()) {
                                            if (e.getKey() != null && e.getValue() != null) {
                                                capturedHeaders.put(e.getKey(), e.getValue());
                                            }
                                        }
                                    }
                                }
                            }
                            return super.shouldInterceptRequest(view, request);
                        }
                    });

                    wv.loadUrl(cleanUrl);

                    final String probeScript =
                        "(function(){"
                            + "var html=document.documentElement?document.documentElement.outerHTML:'';"
                            + "var t=document.title||'';"
                            + "var lowT=t.toLowerCase();"
                            + "var lowH=html.toLowerCase();"
                            + "var isCh=lowT.indexOf('just a moment')>=0||lowT.indexOf('attention required')>=0||lowH.indexOf('cf-turnstile')>=0||lowH.indexOf('challenges.cloudflare.com')>=0||lowH.indexOf('challenge-running')>=0;"
                            + "var m3u8s=[];"
                            + "var vs=document.querySelectorAll('video,source');"
                            + "for(var i=0;i<vs.length;i++){var s=vs[i].src||vs[i].getAttribute('src')||'';if(s.indexOf('.m3u8')>=0)m3u8s.push(s);}"
                            + "return JSON.stringify({title:t,isChallenge:isCh,htmlLen:html.length,m3u8s:m3u8s,html:(!isCh&&html.length>1500)?html:''});"
                            + "})();";

                    final Runnable[] poller = new Runnable[1];
                    poller[0] = new Runnable() {
                        @Override
                        public void run() {
                            if (finished.get()) return;
                            WebView currentWv = webViewRef.get();
                            if (currentWv == null) return;

                            final long elapsed = System.currentTimeMillis() - startedAtMs;
                            if (elapsed >= totalTimeoutMs) {
                                currentWv.evaluateJavascript(probeScript, completeWithPayload);
                                return;
                            }

                            currentWv.evaluateJavascript(probeScript, new ValueCallback<String>() {
                                @Override
                                public void onReceiveValue(String value) {
                                    if (finished.get()) return;
                                    JSONObject probe = parseEvalJson(value);
                                    boolean isChallenge = probe != null && probe.optBoolean("isChallenge", false);
                                    int htmlLen = probe != null ? probe.optInt("htmlLen", 0) : 0;
                                    String html = probe != null ? probe.optString("html", "") : "";
                                    JSONArray domM3u8 = probe != null ? probe.optJSONArray("m3u8s") : null;
                                    boolean hasDomM3u8 = domM3u8 != null && domM3u8.length() > 0;
                                    boolean hasIntercepted = !interceptedM3u8s.isEmpty();
                                    boolean hasHtmlSignal = !isChallenge && htmlLen > 2000 && (
                                        html.contains("surrit.com")
                                            || html.contains("nineyu.com")
                                            || html.contains(".m3u8")
                                            || html.contains("eval(function(p,a,c,k,e,d)")
                                    );

                                    if (hasIntercepted && !isChallenge && htmlLen > 1200) {
                                        completeWithPayload.onReceiveValue(value);
                                        return;
                                    }

                                    if (!isChallenge && (hasDomM3u8 || hasHtmlSignal)) {
                                        long firstSeen = firstMediaSeenAtMs.get();
                                        if (firstSeen == 0L) {
                                            firstMediaSeenAtMs.set(System.currentTimeMillis());
                                        } else if (System.currentTimeMillis() - firstSeen >= 900L) {
                                            completeWithPayload.onReceiveValue(value);
                                            return;
                                        }
                                    }

                                    if (isChallenge
                                        && elapsed >= 4200L
                                        && allowInteractiveChallenge
                                        && !dialogShown.get()
                                        && activity != null
                                        && !activity.isFinishing()
                                        && !activity.isDestroyed()) {
                                        showInteractiveChallengeDialog(
                                            activity,
                                            currentWv,
                                            challengeDialogRef,
                                            dialogShown,
                                            finished,
                                            cleanupAndFinish,
                                            latch
                                        );
                                    }

                                    mainHandler.postDelayed(poller[0], 600L);
                                }
                            });
                        }
                    };
                    mainHandler.postDelayed(poller[0], 900L);
                } catch (Throwable err) {
                    if (finished.compareAndSet(false, true)) {
                        mainHandler.post(cleanupAndFinish);
                        latch.countDown();
                    }
                }
            }
        });

        try {
            latch.await(totalTimeoutMs + 3000L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (finished.compareAndSet(false, true)) {
            mainHandler.post(cleanupAndFinish);
        }
        return resultJsonRef.get();
    }

    private static void showInteractiveChallengeDialog(
        final Activity activity,
        final WebView wv,
        final AtomicReference<Dialog> dialogRef,
        final AtomicBoolean dialogShown,
        final AtomicBoolean finished,
        final Runnable cleanupAndFinish,
        final CountDownLatch latch
    ) {
        if (!dialogShown.compareAndSet(false, true)) {
            return;
        }
        try {
            ViewGroup oldParent = (ViewGroup) wv.getParent();
            if (oldParent != null) {
                oldParent.removeView(wv);
            }

            final Dialog dialog = new Dialog(activity);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setCancelable(true);

            LinearLayout container = new LinearLayout(activity);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setBackgroundColor(Color.WHITE);

            LinearLayout header = new LinearLayout(activity);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            int pad = dp(activity, 12);
            header.setPadding(pad, pad, pad, pad);
            header.setBackgroundColor(0xFFF3F6FA);

            ProgressBar spinner = new ProgressBar(activity);
            LinearLayout.LayoutParams spinLp = new LinearLayout.LayoutParams(dp(activity, 20), dp(activity, 20));
            spinLp.rightMargin = dp(activity, 10);
            header.addView(spinner, spinLp);

            TextView titleTv = new TextView(activity);
            titleTv.setText("Verifikasi Keamanan Situs\nCentang jika diminta, otomatis lanjut...");
            titleTv.setTextColor(0xFF0F172A);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            header.addView(titleTv, titleLp);

            Button cancelBtn = new Button(activity);
            cancelBtn.setText("Batal");
            cancelBtn.setAllCaps(false);
            cancelBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.cancel();
                }
            });
            header.addView(cancelBtn);

            container.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ));

            LinearLayout.LayoutParams wvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activity, 420)
            );
            container.addView(wv, wvLp);

            dialog.setContentView(container);
            dialog.setOnCancelListener(new DialogInterface.OnCancelListener() {
                @Override
                public void onCancel(DialogInterface d) {
                    if (finished.compareAndSet(false, true)) {
                        cleanupAndFinish.run();
                        latch.countDown();
                    }
                }
            });
            dialogRef.set(dialog);
            dialog.show();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setLayout(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                );
            }
        } catch (Throwable ignored) {
        }
    }

    private static int dp(Context ctx, int value) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            ctx.getResources().getDisplayMetrics()
        ));
    }

    private static boolean isChallengeHtml(String title, String html) {
        String t = title != null ? title.toLowerCase(Locale.US) : "";
        String h = html != null ? html.toLowerCase(Locale.US) : "";
        return t.contains("just a moment")
            || t.contains("attention required")
            || h.contains("cf-turnstile")
            || h.contains("challenges.cloudflare.com");
    }

    private static JSONObject parseEvalJson(String rawEvalValue) {
        if (rawEvalValue == null || rawEvalValue.isEmpty() || "null".equals(rawEvalValue)) {
            return null;
        }
        try {
            String trimmed = rawEvalValue.trim();
            if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                String unquoted = new JSONArray("[" + trimmed + "]").getString(0);
                return new JSONObject(unquoted);
            }
            if (trimmed.startsWith("{")) {
                return new JSONObject(trimmed);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
