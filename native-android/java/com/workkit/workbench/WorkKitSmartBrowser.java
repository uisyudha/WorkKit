package com.workkit.workbench;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import java.io.ByteArrayInputStream;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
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

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static WebView embeddedWebView = null;
    private static WeakReference<Activity> embeddedActivityRef = new WeakReference<>(null);
    private static EventSink embeddedSink = null;
    private static volatile boolean embeddedAdShield = true;
    private static volatile boolean embeddedVisible = false;
    private static volatile boolean embeddedInPip = false;
    private static volatile boolean embeddedVideoPlaying = false;
    private static volatile String embeddedLastUrl = "https://www.google.com";
    private static volatile String embeddedLastTitle = "Google";
    private static int savedPhysX = 0;
    private static int savedPhysY = 180;
    private static int savedPhysW = 1000;
    private static int savedPhysH = 1400;
    private static final Map<String, String> embeddedDetectedMedia = new LinkedHashMap<>();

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
        if (
            lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("about:") ||
            lower.startsWith("blob:")
        ) {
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

    private static void emitSinkEvent(String type, JSObject payload) {
        EventSink sink = embeddedSink;
        if (sink != null) {
            sink.onEvent(type, payload);
        }
    }

    private static void configureDesktopLikeMobileUA(WebSettings ws) {
        try {
            String ua = ws.getUserAgentString();
            if (ua != null) {
                ua = ua.replace("; wv)", ")").replace("; wv;", ";");
                ws.setUserAgentString(ua);
            }
        } catch (Throwable ignored) {
        }
    }

    private static int[] computePhysicalBounds(
        Activity activity,
        float cssX,
        float cssY,
        float cssW,
        float cssH
    ) {
        ViewGroup contentRoot = activity.findViewById(android.R.id.content);
        int[] rootLoc = new int[2];
        if (contentRoot != null) {
            contentRoot.getLocationInWindow(rootLoc);
        }

        int[] webLoc = new int[] { rootLoc[0], rootLoc[1] };
        if (activity instanceof MainActivity) {
            MainActivity ma = (MainActivity) activity;
            if (ma.getBridge() != null && ma.getBridge().getWebView() != null) {
                ma.getBridge().getWebView().getLocationInWindow(webLoc);
            }
        }

        float density = activity.getResources().getDisplayMetrics().density;
        int offsetX = webLoc[0] - rootLoc[0];
        int offsetY = webLoc[1] - rootLoc[1];
        int px = offsetX + Math.round(cssX * density);
        int py = offsetY + Math.round(cssY * density);
        int pw = Math.max(120, Math.round(cssW * density));
        int ph = Math.max(120, Math.round(cssH * density));
        return new int[] { px, py, pw, ph };
    }

    @SuppressLint({ "SetJavaScriptEnabled" })
    public static void attachOrUpdateEmbedded(
        final Activity activity,
        final String url,
        final boolean adShieldEnabled,
        final float cssX,
        final float cssY,
        final float cssW,
        final float cssH,
        final boolean visible,
        final EventSink sink
    ) {
        if (activity == null || activity.isFinishing()) {
            if (sink != null) sink.onError("Activity is unavailable");
            return;
        }
        embeddedSink = sink;
        embeddedAdShield = adShieldEnabled;
        embeddedActivityRef = new WeakReference<>(activity);

        mainHandler.post(() -> {
            try {
                ViewGroup contentRoot = activity.findViewById(android.R.id.content);
                if (contentRoot == null) return;

                int[] bounds = computePhysicalBounds(activity, cssX, cssY, cssW, cssH);
                savedPhysX = bounds[0];
                savedPhysY = bounds[1];
                savedPhysW = bounds[2];
                savedPhysH = bounds[3];

                boolean freshlyCreated = false;
                if (embeddedWebView == null) {
                    freshlyCreated = true;
                    final WebView wv = new WebView(activity);
                    embeddedWebView = wv;
                    wv.setBackgroundColor(Color.WHITE);

                    WebSettings ws = wv.getSettings();
                    ws.setJavaScriptEnabled(true);
                    ws.setDomStorageEnabled(true);
                    ws.setDatabaseEnabled(true);
                    ws.setMediaPlaybackRequiresUserGesture(false);
                    ws.setSupportMultipleWindows(true);
                    ws.setJavaScriptCanOpenWindowsAutomatically(false);
                    ws.setBuiltInZoomControls(true);
                    ws.setDisplayZoomControls(false);
                    ws.setUseWideViewPort(true);
                    ws.setLoadWithOverviewMode(true);
                    ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
                    configureDesktopLikeMobileUA(ws);

                    CookieManager.getInstance().setAcceptCookie(true);
                    CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true);

                    Object bridge = new Object() {
                        @JavascriptInterface
                        public void onMediaDetected(String mediaUrl, String mimeHint) {
                            if (mediaUrl == null || mediaUrl.trim().isEmpty()) return;
                            String clean = mediaUrl.trim();
                            if (!clean.startsWith("http://") && !clean.startsWith("https://")) return;
                            String mime = inferMediaMime(clean, mimeHint);
                            if (mime == null) mime = "video/mp4";
                            boolean added;
                            synchronized (embeddedDetectedMedia) {
                                added = !embeddedDetectedMedia.containsKey(clean);
                                embeddedDetectedMedia.put(clean, mime);
                            }
                            if (added) {
                                JSObject ev = new JSObject();
                                ev.put("url", clean);
                                ev.put("mimeType", mime);
                                ev.put("title", embeddedLastTitle);
                                emitSinkEvent("media_detected", ev);
                            }
                        }

                        @JavascriptInterface
                        public void onBlockedPopup(String popupUrl) {
                            JSObject ev = new JSObject();
                            ev.put("url", popupUrl != null ? popupUrl : "");
                            emitSinkEvent("blocked_popup", ev);
                        }

                        @JavascriptInterface
                        public void onVideoState(boolean playing, String videoTitle, String channel) {
                            embeddedVideoPlaying = playing;
                            String cleanTitle = (videoTitle != null && !videoTitle.trim().isEmpty())
                                ? videoTitle.trim()
                                : embeddedLastTitle;
                            String cleanArtist = (channel != null && !channel.trim().isEmpty())
                                ? channel.trim()
                                : "WorkBench Smart Browser";

                            Activity act = embeddedActivityRef.get();
                            if (act instanceof MainActivity) {
                                ((MainActivity) act).updatePipAutoEnter(playing);
                            }
                            MainActivity.keepWebViewActiveInBackground = playing;

                            if (playing) {
                                WorkKitForegroundService.startOrUpdateMediaPlayback(
                                    activity.getApplicationContext(),
                                    cleanTitle,
                                    cleanArtist,
                                    true
                                );
                            } else if (embeddedVideoPlaying) {
                                WorkKitForegroundService.startOrUpdateMediaPlayback(
                                    activity.getApplicationContext(),
                                    cleanTitle,
                                    cleanArtist,
                                    false
                                );
                            }

                            JSObject ev = new JSObject();
                            ev.put("playing", playing);
                            ev.put("title", cleanTitle);
                            ev.put("artist", cleanArtist);
                            ev.put("url", embeddedLastUrl);
                            emitSinkEvent("media_state", ev);
                        }
                    };
                    wv.addJavascriptInterface(bridge, "WBAndroidSniffer");

                    wv.setWebChromeClient(new WebChromeClient() {
                        @Override
                        public boolean onCreateWindow(
                            WebView view,
                            boolean isDialog,
                            boolean isUserGesture,
                            android.os.Message resultMsg
                        ) {
                            if (embeddedAdShield) {
                                JSObject ev = new JSObject();
                                ev.put("url", view.getUrl() != null ? view.getUrl() : "");
                                emitSinkEvent("blocked_popup", ev);
                                mainHandler.post(() -> Toast.makeText(
                                    activity,
                                    "1 pop-up / tab liar diblokir oleh AdShield",
                                    Toast.LENGTH_SHORT
                                ).show());
                                return false;
                            }
                            return super.onCreateWindow(view, isDialog, isUserGesture, resultMsg);
                        }

                        @Override
                        public void onReceivedTitle(WebView view, String title) {
                            if (title != null && !title.trim().isEmpty()) {
                                embeddedLastTitle = title.trim();
                                JSObject ev = new JSObject();
                                ev.put("url", view.getUrl() != null ? view.getUrl() : embeddedLastUrl);
                                ev.put("title", embeddedLastTitle);
                                ev.put("canGoBack", view.canGoBack());
                                ev.put("canGoForward", view.canGoForward());
                                emitSinkEvent("page_loaded", ev);
                            }
                        }
                    });

                    wv.setWebViewClient(new WebViewClient() {
                        @Override
                        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                            String target = request != null && request.getUrl() != null
                                ? request.getUrl().toString()
                                : "";
                            if (embeddedAdShield) {
                                String blockedScheme = getBlockedIntentScheme(target);
                                if (blockedScheme != null) {
                                    JSObject ev = new JSObject();
                                    ev.put("detail", blockedScheme);
                                    ev.put("url", target);
                                    emitSinkEvent("blocked_intent", ev);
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
                                    emitSinkEvent("blocked_ad", ev);
                                    return true;
                                }
                            }
                            return false;
                        }

                        @Override
                        public WebResourceResponse shouldInterceptRequest(
                            WebView view,
                            WebResourceRequest request
                        ) {
                            String reqUrl = request != null && request.getUrl() != null
                                ? request.getUrl().toString()
                                : "";
                            if (embeddedAdShield && isAdUrl(reqUrl)) {
                                JSObject ev = new JSObject();
                                ev.put("url", reqUrl);
                                emitSinkEvent("blocked_ad", ev);
                                return new WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    new ByteArrayInputStream(new byte[0])
                                );
                            }
                            String mime = inferMediaMime(reqUrl, null);
                            if (mime != null && !isAdUrl(reqUrl)) {
                                boolean added;
                                synchronized (embeddedDetectedMedia) {
                                    added = !embeddedDetectedMedia.containsKey(reqUrl);
                                    embeddedDetectedMedia.put(reqUrl, mime);
                                }
                                if (added) {
                                    JSObject ev = new JSObject();
                                    ev.put("url", reqUrl);
                                    ev.put("mimeType", mime);
                                    ev.put("title", embeddedLastTitle);
                                    emitSinkEvent("media_detected", ev);
                                }
                            }
                            return super.shouldInterceptRequest(view, request);
                        }

                        @Override
                        public void onPageStarted(WebView view, String startedUrl, Bitmap favicon) {
                            super.onPageStarted(view, startedUrl, favicon);
                            if (startedUrl != null && !startedUrl.isEmpty()) {
                                embeddedLastUrl = startedUrl;
                                JSObject ev = new JSObject();
                                ev.put("url", startedUrl);
                                ev.put("title", embeddedLastTitle);
                                ev.put("canGoBack", view.canGoBack());
                                ev.put("canGoForward", view.canGoForward());
                                emitSinkEvent("page_started", ev);
                            }
                        }

                        @Override
                        public void doUpdateVisitedHistory(WebView view, String updatedUrl, boolean isReload) {
                            super.doUpdateVisitedHistory(view, updatedUrl, isReload);
                            if (updatedUrl != null && !updatedUrl.isEmpty()) {
                                embeddedLastUrl = updatedUrl;
                                boolean isYtWatch = updatedUrl.contains("youtube.com/watch") || updatedUrl.contains("youtu.be/");
                                if (isYtWatch) {
                                    synchronized (embeddedDetectedMedia) {
                                        embeddedDetectedMedia.put(updatedUrl, "video/mp4");
                                    }
                                    JSObject mEv = new JSObject();
                                    mEv.put("url", updatedUrl);
                                    mEv.put("mimeType", "video/mp4");
                                    mEv.put("title", embeddedLastTitle);
                                    emitSinkEvent("media_detected", mEv);
                                }
                                JSObject ev = new JSObject();
                                ev.put("url", updatedUrl);
                                ev.put("title", view.getTitle() != null ? view.getTitle() : embeddedLastTitle);
                                ev.put("canGoBack", view.canGoBack());
                                ev.put("canGoForward", view.canGoForward());
                                emitSinkEvent("page_loaded", ev);
                            }
                        }

                        @Override
                        public void onPageFinished(WebView view, String finishedUrl) {
                            super.onPageFinished(view, finishedUrl);
                            if (finishedUrl != null && !finishedUrl.isEmpty()) {
                                embeddedLastUrl = finishedUrl;
                                String pageTitle = view.getTitle() != null ? view.getTitle() : finishedUrl;
                                embeddedLastTitle = pageTitle;
                                JSObject ev = new JSObject();
                                ev.put("url", finishedUrl);
                                ev.put("title", pageTitle);
                                ev.put("canGoBack", view.canGoBack());
                                ev.put("canGoForward", view.canGoForward());
                                emitSinkEvent("page_loaded", ev);
                            }
                            injectAdShieldAndSniffer(view, embeddedAdShield);
                        }
                    });

                    contentRoot.addView(wv);
                } else if (embeddedWebView.getParent() != contentRoot) {
                    if (embeddedWebView.getParent() instanceof ViewGroup) {
                        ((ViewGroup) embeddedWebView.getParent()).removeView(embeddedWebView);
                    }
                    contentRoot.addView(embeddedWebView);
                }

                applyEmbeddedLayout(visible);

                String targetUrl = url != null ? url.trim() : "";
                if (!targetUrl.isEmpty() && (freshlyCreated || !targetUrl.equals(embeddedLastUrl))) {
                    synchronized (embeddedDetectedMedia) {
                        embeddedDetectedMedia.clear();
                    }
                    embeddedLastUrl = targetUrl;
                    embeddedWebView.loadUrl(targetUrl);
                }
            } catch (Throwable err) {
                if (sink != null) {
                    sink.onError(err.getMessage() != null ? err.getMessage() : "Embedded WebView error");
                }
            }
        });
    }

    private static void applyEmbeddedLayout(boolean visible) {
        embeddedVisible = visible;
        WebView wv = embeddedWebView;
        if (wv == null) return;

        if (embeddedInPip) {
            FrameLayout.LayoutParams pipLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            );
            pipLp.leftMargin = 0;
            pipLp.topMargin = 0;
            wv.setLayoutParams(pipLp);
            wv.setAlpha(1f);
            wv.setVisibility(View.VISIBLE);
            wv.bringToFront();
            return;
        }

        if (visible) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(savedPhysW, savedPhysH);
            lp.leftMargin = savedPhysX;
            lp.topMargin = savedPhysY;
            wv.setLayoutParams(lp);
            wv.setAlpha(1f);
            wv.setVisibility(View.VISIBLE);
            wv.bringToFront();
        } else if (embeddedVideoPlaying) {
            // Keep video/audio alive offscreen (1x1 transparent) when switching tabs or opening modals
            FrameLayout.LayoutParams tiny = new FrameLayout.LayoutParams(1, 1);
            tiny.leftMargin = -10;
            tiny.topMargin = -10;
            wv.setLayoutParams(tiny);
            wv.setAlpha(0.01f);
            wv.setVisibility(View.VISIBLE);
        } else {
            wv.setVisibility(View.GONE);
        }
    }

    public static void navigateEmbedded(final String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        final String target = rawUrl.trim();
        mainHandler.post(() -> {
            if (embeddedWebView == null) return;
            if (embeddedAdShield) {
                String blockedScheme = getBlockedIntentScheme(target);
                if (blockedScheme != null) {
                    JSObject ev = new JSObject();
                    ev.put("detail", blockedScheme);
                    ev.put("url", target);
                    emitSinkEvent("blocked_intent", ev);
                    return;
                }
            }
            synchronized (embeddedDetectedMedia) {
                embeddedDetectedMedia.clear();
            }
            embeddedLastUrl = target;
            embeddedWebView.loadUrl(target);
        });
    }

    public static void goBackEmbedded() {
        mainHandler.post(() -> {
            if (embeddedWebView != null && embeddedWebView.canGoBack()) {
                embeddedWebView.goBack();
            }
        });
    }

    public static void goForwardEmbedded() {
        mainHandler.post(() -> {
            if (embeddedWebView != null && embeddedWebView.canGoForward()) {
                embeddedWebView.goForward();
            }
        });
    }

    public static void reloadEmbedded() {
        mainHandler.post(() -> {
            if (embeddedWebView != null) {
                embeddedWebView.reload();
            }
        });
    }

    public static void setEmbeddedVisible(
        final boolean visible,
        final float cssX,
        final float cssY,
        final float cssW,
        final float cssH
    ) {
        mainHandler.post(() -> {
            Activity act = embeddedActivityRef.get();
            if (act != null && cssW > 0 && cssH > 0) {
                int[] bounds = computePhysicalBounds(act, cssX, cssY, cssW, cssH);
                savedPhysX = bounds[0];
                savedPhysY = bounds[1];
                savedPhysW = bounds[2];
                savedPhysH = bounds[3];
            }
            applyEmbeddedLayout(visible);
        });
    }

    public static void setEmbeddedAdShield(final boolean enabled) {
        embeddedAdShield = enabled;
        mainHandler.post(() -> {
            if (embeddedWebView != null) {
                injectAdShieldAndSniffer(embeddedWebView, enabled);
            }
        });
    }

    public static void setPipFullScreenMode(final boolean inPip) {
        embeddedInPip = inPip;
        mainHandler.post(() -> {
            applyEmbeddedLayout(embeddedVisible);
            if (embeddedWebView != null) {
                String js = inPip
                    ? "(function(){try{var s=document.getElementById('wb-pip-fs-css')||document.createElement('style');s.id='wb-pip-fs-css';s.textContent='html,body{overflow:hidden!important;background:#000!important;}video,.html5-video-player,#movie_player{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;z-index:2147483647!important;object-fit:contain!important;}';(document.head||document.documentElement).appendChild(s);}catch(e){}})();"
                    : "(function(){try{var s=document.getElementById('wb-pip-fs-css');if(s)s.remove();}catch(e){}})();";
                embeddedWebView.evaluateJavascript(js, null);
            }
        });
    }

    public static void resumeEmbeddedInBackground() {
        mainHandler.post(() -> {
            WebView wv = embeddedWebView;
            if (wv == null) return;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
                }
                wv.onResume();
                wv.resumeTimers();
            } catch (Throwable ignored) {
            }
        });
    }

    public static void controlEmbeddedMedia(final String action) {
        mainHandler.post(() -> {
            WebView wv = embeddedWebView;
            if (wv == null || action == null) return;
            String js;
            if ("play".equals(action)) {
                js = "(function(){var v=document.querySelector('video,audio');if(v)v.play();})();";
            } else if ("pause".equals(action)) {
                js = "(function(){var v=document.querySelector('video,audio');if(v)v.pause();})();";
            } else if ("next".equals(action)) {
                js = "(function(){var n=document.querySelector('.ytp-next-button,a[aria-label*=\"Next\"]');if(n)n.click();})();";
            } else {
                js = "(function(){var v=document.querySelector('video,audio');if(v)v.pause();})();";
            }
            wv.evaluateJavascript(js, null);
        });
    }

    public static void closeEmbedded() {
        mainHandler.post(() -> {
            embeddedVideoPlaying = false;
            embeddedInPip = false;
            embeddedVisible = false;
            Activity act = embeddedActivityRef.get();
            if (act instanceof MainActivity) {
                ((MainActivity) act).updatePipAutoEnter(false);
            }
            if (act != null) {
                WorkKitForegroundService.stopMediaPlayback(act.getApplicationContext());
            }
            WebView wv = embeddedWebView;
            embeddedWebView = null;
            if (wv != null) {
                try {
                    wv.stopLoading();
                    wv.loadUrl("about:blank");
                    if (wv.getParent() instanceof ViewGroup) {
                        ((ViewGroup) wv.getParent()).removeView(wv);
                    }
                    wv.destroy();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    // Legacy standalone dialog fallback (retained for backwards compatibility)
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

        mainHandler.post(() -> {
            try {
                final Dialog dialog = new Dialog(
                    activity,
                    android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen
                );
                dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

                LinearLayout root = new LinearLayout(activity);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setBackgroundColor(Color.parseColor("#0F172A"));

                LinearLayout toolbar = new LinearLayout(activity);
                toolbar.setOrientation(LinearLayout.HORIZONTAL);
                toolbar.setGravity(Gravity.CENTER_VERTICAL);
                toolbar.setBackgroundColor(Color.parseColor("#111827"));
                toolbar.setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8));

                final TextView titleView = new TextView(activity);
                titleView.setText(startUrl);
                titleView.setTextColor(Color.WHITE);
                titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                titleView.setSingleLine(true);
                titleView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                Button closeBtn = new Button(activity);
                closeBtn.setText("Tutup");
                closeBtn.setAllCaps(false);
                closeBtn.setTextColor(Color.WHITE);
                closeBtn.setBackgroundColor(Color.parseColor("#1D4ED8"));

                toolbar.addView(titleView);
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

                WebSettings ws = webView.getSettings();
                ws.setJavaScriptEnabled(true);
                ws.setDomStorageEnabled(true);
                ws.setMediaPlaybackRequiresUserGesture(false);
                configureDesktopLikeMobileUA(ws);
                webView.setWebViewClient(new WebViewClient() {
                    @Override
                    public void onPageFinished(WebView view, String url) {
                        injectAdShieldAndSniffer(view, adShieldEnabled);
                    }
                });
                closeBtn.setOnClickListener(v -> {
                    dialog.dismiss();
                    sink.onClosed(webView.getUrl(), webView.getTitle(), new JSArray());
                });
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
            js.append("st.textContent='.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-progress-list,ytd-ad-slot-renderer,ytd-promoted-sparkles-web-renderer,ytm-promoted-sparkles-web-renderer,ytm-companion-slot-renderer,#player-ads,[class*=\"ad-banner\"],[id*=\"popup-ad\"]{display:none!important;}';");
            js.append("(document.head||document.documentElement).appendChild(st);}");
        }
        // Keep background & screen-off playback active by preventing Page Visibility API pauses
        js.append("try{Object.defineProperty(document,'hidden',{get:function(){return false;},configurable:true});");
        js.append("Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';},configurable:true});}catch(e){}");
        js.append("if(!window.__wbMediaPoller){window.__wbMediaPoller=setInterval(function(){try{");
        if (adShieldEnabled) {
            js.append("var b=document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern');if(b)b.click();");
        }
        js.append("var activePlaying=false;var vids=document.querySelectorAll('video,audio');");
        js.append("vids.forEach(function(v){var s=v.currentSrc||v.src;if(s&&window.WBAndroidSniffer)window.WBAndroidSniffer.onMediaDetected(s,'video/mp4');if(!v.paused&&!v.ended&&v.readyState>=2)activePlaying=true;});");
        js.append("if(window.WBAndroidSniffer&&window.__wbLastPlay!==activePlaying){window.__wbLastPlay=activePlaying;");
        js.append("var t=(document.querySelector('h1.title,ytm-slim-video-metadata-renderer h2')||{}).textContent||document.title||'';");
        js.append("var c=(document.querySelector('ytd-channel-name a,.slim-owner-channel-name')||{}).textContent||location.hostname;");
        js.append("window.WBAndroidSniffer.onVideoState(activePlaying,String(t).trim(),String(c).trim());}");
        js.append("}catch(e){}},1200);}");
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
