package com.workkit.workbench;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class WorkKitSmartBrowser {

    public interface EventSink {
        void onEvent(String type, JSObject payload);
        void onClosed(String finalUrl, String title, JSArray detectedMedia);
        void onError(String message);
    }

    private static final String[] AD_DOMAINS = new String[] {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "googletagmanager.com", "googletagservices.com", "adservice.google.com",
        "pagead2.googlesyndication.com", "adnxs.com", "adsrvr.org",
        "advertising.com", "adform.net", "adcolony.com", "admob.com",
        "applovin.com", "taboola.com", "outbrain.com", "mgid.com",
        "revcontent.com", "zergnet.com", "popads.net", "popcash.net",
        "propellerads.com", "propellerclick.com", "onclkds.com", "onclickalgo.com",
        "exoclick.com", "exosrv.com", "juicyads.com", "trafficjunky.net",
        "trafficjunky.com", "tsyndicate.com", "ero-advertising.com", "adsterra.com",
        "acint.net", "adserver.", "pubmatic.com", "rubiconproject.com",
        "openx.net", "criteo.com", "criteo.net", "casalemedia.com",
        "scorecardresearch.com", "quantserve.com", "histats.com", "amung.us",
        "clickadu.com", "hilltopads.net", "a-ads.com", "coinzilla.com",
        "smartadserver.com", "yieldmo.com", "sharethrough.com", "3lift.com"
    };

    private static final String[] AD_PATH_KEYWORDS = new String[] {
        "/pagead/", "/adsid/", "/adview", "/vast/", "/vpaid/",
        "/popunder", "/popup.js", "popunder.js", "/adserver/",
        "/bannerad", "/prebid", "ads.js", "adframe"
    };

    private static final String[] BLOCKED_APP_SCHEMES = new String[] {
        "intent", "market", "itms-apps", "itms-appss",
        "shopee", "shopeeid", "tokopedia", "lazada", "blibli",
        "bukalapak", "zalora", "gojek", "grab", "dana", "ovo",
        "linkaja", "gopay", "whatsapp", "tg", "line", "fb", "instagram"
    };

    private WorkKitSmartBrowser() {
    }

    public static boolean isAdUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        String lower = rawUrl.toLowerCase(Locale.US);
        try {
            Uri uri = Uri.parse(lower);
            String host = uri.getHost();
            if (host != null) {
                for (String adDom : AD_DOMAINS) {
                    if (host.equals(adDom) || host.endsWith("." + adDom) || host.contains(adDom)) {
                        return true;
                    }
                }
            }
            for (String kw : AD_PATH_KEYWORDS) {
                if (lower.contains(kw)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static String getBlockedIntentScheme(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return null;
        String lower = rawUrl.trim().toLowerCase(Locale.US);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("about:") || lower.startsWith("blob:")) {
            return null;
        }
        int colonIdx = lower.indexOf(':');
        if (colonIdx <= 0) return null;
        String scheme = lower.substring(0, colonIdx);
        for (String blocked : BLOCKED_APP_SCHEMES) {
            if (scheme.equals(blocked)) {
                return scheme;
            }
        }
        if ("javascript".equals(scheme) || "data".equals(scheme)) {
            return null;
        }
        return scheme;
    }

    public static String inferMediaMime(String rawUrl, String contentTypeHint) {
        String hint = contentTypeHint != null ? contentTypeHint.toLowerCase(Locale.US) : "";
        String clean = rawUrl != null ? rawUrl.toLowerCase(Locale.US).split("[?#]")[0] : "";
        if (clean.endsWith(".m3u8") || hint.contains("mpegurl")) {
            return "application/vnd.apple.mpegurl";
        }
        if (clean.endsWith(".mp4") || clean.endsWith(".m4v") || hint.contains("video/mp4")) {
            return "video/mp4";
        }
        if (clean.endsWith(".webm") || hint.contains("video/webm")) {
            return "video/webm";
        }
        if (clean.endsWith(".mp3") || hint.contains("audio/mpeg")) {
            return "audio/mpeg";
        }
        if (clean.endsWith(".m4a") || hint.contains("audio/mp4")) {
            return "audio/mp4";
        }
        return null;
    }

    @SuppressLint({ "SetJavaScriptEnabled", "ClickableViewAccessibility" })
    public static void open(
        final Activity activity,
        final String startUrl,
        final boolean adShieldEnabled,
        final EventSink sink
    ) {
        if (activity == null || activity.isFinishing()) {
            sink.onError("Activity is unavailable for Native Smart Browser");
            return;
        }

        final Handler mainHandler = new Handler(Looper.getMainLooper());
        mainHandler.post(() -> {
            try {
                final Dialog dialog = new Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen);
                dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

                LinearLayout root = new LinearLayout(activity);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setBackgroundColor(Color.parseColor("#0F172A"));

                // Top Toolbar
                LinearLayout toolbar = new LinearLayout(activity);
                toolbar.setOrientation(LinearLayout.HORIZONTAL);
                toolbar.setGravity(Gravity.CENTER_VERTICAL);
                toolbar.setBackgroundColor(Color.parseColor("#111827"));
                int padH = dp(activity, 10);
                int padV = dp(activity, 8);
                toolbar.setPadding(padH, padV, padH, padV);

                TextView shieldBadge = new TextView(activity);
                shieldBadge.setText(adShieldEnabled ? "SHIELD ON" : "SHIELD OFF");
                shieldBadge.setTextColor(Color.parseColor(adShieldEnabled ? "#4ADE80" : "#94A3B8"));
                shieldBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                shieldBadge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                shieldBadge.setPadding(0, 0, dp(activity, 8), 0);

                final TextView titleView = new TextView(activity);
                titleView.setText(startUrl);
                titleView.setTextColor(Color.WHITE);
                titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                titleView.setSingleLine(true);
                LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                );
                titleView.setLayoutParams(titleParams);

                final TextView mediaCounter = new TextView(activity);
                mediaCounter.setText("0 Media");
                mediaCounter.setTextColor(Color.parseColor("#38BDF8"));
                mediaCounter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                mediaCounter.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                mediaCounter.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);

                Button closeBtn = new Button(activity);
                closeBtn.setText("Selesai");
                closeBtn.setAllCaps(false);
                closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                closeBtn.setTextColor(Color.WHITE);
                closeBtn.setBackgroundColor(Color.parseColor("#1D4ED8"));
                closeBtn.setPadding(dp(activity, 12), dp(activity, 4), dp(activity, 12), dp(activity, 4));

                toolbar.addView(shieldBadge);
                toolbar.addView(titleView);
                toolbar.addView(mediaCounter);
                toolbar.addView(closeBtn);
                root.addView(toolbar, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ));

                final WebView webView = new WebView(activity);
                root.addView(webView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                ));

                final Map<String, String> detectedMediaMap = new LinkedHashMap<>();
                final String[] lastLoadedUrl = new String[] { startUrl };
                final String[] lastTitle = new String[] { "" };
                final boolean[] completed = new boolean[] { false };

                WebSettings ws = webView.getSettings();
                ws.setJavaScriptEnabled(true);
                ws.setDomStorageEnabled(true);
                ws.setMediaPlaybackRequiresUserGesture(false);
                ws.setSupportMultipleWindows(true);
                ws.setJavaScriptCanOpenWindowsAutomatically(false);
                ws.setBuiltInZoomControls(true);
                ws.setDisplayZoomControls(false);
                ws.setUseWideViewPort(true);
                ws.setLoadWithOverviewMode(true);

                CookieManager.getInstance().setAcceptCookie(true);
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

                Runnable updateMediaCountUi = () -> mainHandler.post(() -> {
                    int n = detectedMediaMap.size();
                    mediaCounter.setText(n + " Media");
                });

                Object jsBridge = new Object() {
                    @JavascriptInterface
                    public void onMediaDetected(String mediaUrl, String mimeHint) {
                        if (mediaUrl == null || mediaUrl.trim().isEmpty()) return;
                        String clean = mediaUrl.trim();
                        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return;
                        String mime = inferMediaMime(clean, mimeHint);
                        if (mime == null) mime = "video/mp4";
                        boolean added;
                        synchronized (detectedMediaMap) {
                            added = !detectedMediaMap.containsKey(clean);
                            detectedMediaMap.put(clean, mime);
                        }
                        if (added) {
                            updateMediaCountUi.run();
                            JSObject ev = new JSObject();
                            ev.put("url", clean);
                            ev.put("mimeType", mime);
                            ev.put("title", lastTitle[0]);
                            sink.onEvent("media_detected", ev);
                        }
                    }

                    @JavascriptInterface
                    public void onBlockedPopup(String popupUrl) {
                        JSObject ev = new JSObject();
                        ev.put("url", popupUrl != null ? popupUrl : "");
                        sink.onEvent("blocked_popup", ev);
                    }
                };
                webView.addJavascriptInterface(jsBridge, "WBAndroidSniffer");

                webView.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                        if (adShieldEnabled) {
                            JSObject ev = new JSObject();
                            ev.put("url", view.getUrl() != null ? view.getUrl() : "");
                            sink.onEvent("blocked_popup", ev);
                            mainHandler.post(() -> Toast.makeText(activity, "1 pop-up liar diblokir oleh AdShield", Toast.LENGTH_SHORT).show());
                            return false;
                        }
                        return super.onCreateWindow(view, isDialog, isUserGesture, resultMsg);
                    }

                    @Override
                    public void onReceivedTitle(WebView view, String title) {
                        if (title != null && !title.trim().isEmpty()) {
                            lastTitle[0] = title.trim();
                            mainHandler.post(() -> titleView.setText(title.trim()));
                        }
                    }
                });

                webView.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                        String target = request != null && request.getUrl() != null ? request.getUrl().toString() : "";
                        if (adShieldEnabled) {
                            String blockedScheme = getBlockedIntentScheme(target);
                            if (blockedScheme != null) {
                                JSObject ev = new JSObject();
                                ev.put("detail", blockedScheme);
                                ev.put("url", target);
                                sink.onEvent("blocked_intent", ev);
                                mainHandler.post(() -> Toast.makeText(
                                    activity,
                                    "1 upaya buka aplikasi eksternal (" + blockedScheme + "://) diblokir",
                                    Toast.LENGTH_SHORT
                                ).show());
                                return true;
                            }
                            if (isAdUrl(target)) {
                                JSObject ev = new JSObject();
                                ev.put("url", target);
                                sink.onEvent("blocked_ad", ev);
                                return true;
                            }
                        }
                        return false;
                    }

                    @Override
                    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                        String reqUrl = request != null && request.getUrl() != null ? request.getUrl().toString() : "";
                        if (adShieldEnabled && isAdUrl(reqUrl)) {
                            JSObject ev = new JSObject();
                            ev.put("url", reqUrl);
                            sink.onEvent("blocked_ad", ev);
                            return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                        }
                        String mime = inferMediaMime(reqUrl, null);
                        if (mime != null && !isAdUrl(reqUrl)) {
                            boolean added;
                            synchronized (detectedMediaMap) {
                                added = !detectedMediaMap.containsKey(reqUrl);
                                detectedMediaMap.put(reqUrl, mime);
                            }
                            if (added) {
                                updateMediaCountUi.run();
                                JSObject ev = new JSObject();
                                ev.put("url", reqUrl);
                                ev.put("mimeType", mime);
                                ev.put("title", lastTitle[0]);
                                sink.onEvent("media_detected", ev);
                            }
                        }
                        return super.shouldInterceptRequest(view, request);
                    }

                    @Override
                    public void onPageFinished(WebView view, String url) {
                        super.onPageFinished(view, url);
                        if (url != null && !url.isEmpty()) {
                            lastLoadedUrl[0] = url;
                            mainHandler.post(() -> {
                                if (lastTitle[0].isEmpty()) {
                                    titleView.setText(url);
                                }
                            });
                            JSObject loaded = new JSObject();
                            loaded.put("url", url);
                            loaded.put("title", lastTitle[0]);
                            sink.onEvent("page_loaded", loaded);
                        }
                        injectAdShieldAndSniffer(view, adShieldEnabled);
                    }
                });

                Runnable finishDialog = () -> {
                    if (completed[0]) return;
                    completed[0] = true;
                    JSArray mediaArr = new JSArray();
                    synchronized (detectedMediaMap) {
                        for (Map.Entry<String, String> entry : detectedMediaMap.entrySet()) {
                            JSObject obj = new JSObject();
                            obj.put("url", entry.getKey());
                            obj.put("mimeType", entry.getValue());
                            mediaArr.put(obj);
                        }
                    }
                    try {
                        webView.stopLoading();
                        webView.loadUrl("about:blank");
                        webView.destroy();
                    } catch (Throwable ignored) {
                    }
                    try {
                        if (dialog.isShowing()) {
                            dialog.dismiss();
                        }
                    } catch (Throwable ignored) {
                    }
                    sink.onClosed(lastLoadedUrl[0], lastTitle[0], mediaArr);
                };

                closeBtn.setOnClickListener(v -> finishDialog.run());
                dialog.setOnCancelListener(d -> finishDialog.run());

                dialog.setContentView(root);
                dialog.show();
                webView.loadUrl(startUrl);
            } catch (Throwable err) {
                sink.onError(err.getMessage() != null ? err.getMessage() : "Failed opening native browser");
            }
        });
    }

    private static void injectAdShieldAndSniffer(WebView view, boolean adShieldEnabled) {
        StringBuilder js = new StringBuilder();
        js.append("(function(){try{");
        if (adShieldEnabled) {
            js.append("window.open=function(u){try{window.WBAndroidSniffer&&window.WBAndroidSniffer.onBlockedPopup(String(u||''));}catch(e){}return null;};");
            js.append("var st=document.getElementById('wb-yt-adshield-css');if(!st){st=document.createElement('style');st.id='wb-yt-adshield-css';");
            js.append("st.textContent='.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-progress-list,ytd-ad-slot-renderer,ytd-promoted-sparkles-web-renderer,#player-ads,[class*=\"ad-banner\"],[id*=\"popup-ad\"]{display:none!important;}';");
            js.append("(document.head||document.documentElement).appendChild(st);}");
            js.append("if(!window.__wbYtSkipTimer){window.__wbYtSkipTimer=setInterval(function(){try{");
            js.append("var b=document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern');if(b)b.click();");
            js.append("document.querySelectorAll('video').forEach(function(v){var s=v.currentSrc||v.src;if(s&&window.WBAndroidSniffer)window.WBAndroidSniffer.onMediaDetected(s,'video/mp4');});");
            js.append("}catch(e){}},1200);}");
        }
        js.append("try{Object.defineProperty(document,'hidden',{get:function(){return false;},configurable:true});");
        js.append("Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';},configurable:true});}catch(e){}");
        js.append("var origFetch=window.fetch;if(origFetch&&!origFetch.__wbWrapped){window.fetch=function(i){try{var u=typeof i==='string'?i:(i&&i.url)||'';if(/\\.(mp4|m3u8|webm)(\\?|$)/i.test(u)&&window.WBAndroidSniffer){window.WBAndroidSniffer.onMediaDetected(u,'');}}catch(e){}return origFetch.apply(this,arguments);};window.fetch.__wbWrapped=true;}");
        js.append("document.querySelectorAll('video,source,audio').forEach(function(el){var s=el.currentSrc||el.src;if(s&&window.WBAndroidSniffer)window.WBAndroidSniffer.onMediaDetected(s,el.type||'');});");
        js.append("}catch(e){}})();");
        view.evaluateJavascript(js.toString(), null);
    }

    private static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            ctx.getResources().getDisplayMetrics()
        ));
    }
}
