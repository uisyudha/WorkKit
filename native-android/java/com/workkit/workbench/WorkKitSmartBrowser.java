package com.workkit.workbench;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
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
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONObject;

public final class WorkKitSmartBrowser {

    public interface EventSink {
        void onEvent(String type, JSObject payload);
        void onClosed(String finalUrl, String title, JSArray detectedMedia);
        void onError(String message);
    }

    private static final String LOG_TAG = "WorkKitSmartBrowser";

    private static final String DESKTOP_CHROME_UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    private static final String MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";

    private static final String[] AD_DOMAINS = new String[] {
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "googletagmanager.com", "googletagservices.com", "adservice.google.com",
        "pagead2.googlesyndication.com", "adtrafficquality.google",
        "fundingchoicesmessages.google.com", "imasdk.googleapis.com",
        "2mdn.net", "adnxs.com", "adsrvr.org", "advertising.com",
        "adform.net", "adcolony.com", "admob.com", "applovin.com",
        "taboola.com", "outbrain.com", "mgid.com", "revcontent.com",
        "zergnet.com", "popads.net", "popcash.net", "propellerads.com",
        "propellerclick.com", "onclkds.com", "onclickalgo.com",
        "onclickperformance.com", "usrpubtrk.com", "propush.me",
        "monetag.com", "alwingulla.com", "thaudray.com", "gloaphoo.com",
        "dolohen.com", "galaksion.com", "evadav.com", "richads.com",
        "exoclick.com", "exosrv.com", "magsrv.com", "realsrv.com",
        "adtng.com", "adskeeper.com", "juicyads.com", "trafficjunky.net",
        "trafficjunky.com", "trafficstars.com", "tsyndicate.com",
        "ero-advertising.com", "adsterra.com", "highperformanceformat.com",
        "effectivegatecpm.com", "acint.net", "acscdn.com", "adserver.",
        "pubmatic.com", "rubiconproject.com", "openx.net", "criteo.com",
        "criteo.net", "casalemedia.com", "scorecardresearch.com",
        "quantserve.com", "histats.com", "amung.us", "clickadu.com",
        "hilltopads.net", "a-ads.com", "coinzilla.com", "smartadserver.com",
        "yieldmo.com", "sharethrough.com", "3lift.com", "bidgear.com",
        "betteradsystem.com", "ad-maven.com", "admaven.com", "adbull.me",
        "clksite.com", "adcash.com", "adspyglass.com", "twinrdengine.com",
        "dtscout.com", "rtmark.net", "creativecdn.com", "bidswitch.net"
    };

    private static final String[] AD_PATH_KEYWORDS = new String[] {
        "/pagead/", "/adsid/", "/adview", "/vast/", "/vpaid/",
        "/popunder", "/popup.js", "popunder.js", "/adserver/",
        "/bannerad", "/prebid", "/ads.js", "/adframe", "/api/stats/ads",
        "/api/stats/atr", "/ptracking", "/youtubei/v1/player/ad_break",
        "/get_midroll_info", "/ads/banner", "/ads/vast", "/preroll", "/outstream"
    };

    private static final String[] BLOCKED_APP_SCHEMES = new String[] {
        "intent", "market", "itms-apps", "itms-appss",
        "shopee", "shopeeid", "tokopedia", "lazada", "blibli",
        "bukalapak", "zalora", "gojek", "grab", "dana", "ovo",
        "linkaja", "gopay", "whatsapp", "tg", "line", "fb", "instagram",
        "tiktok", "snssdk1128", "snssdk1233"
    };

    private static final Set<String> NOISE_QUERY_PARAMS = new HashSet<>(Arrays.asList(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "fbclid", "gclid", "mc_cid", "mc_eid", "_ga"
    ));

    private static final Set<String> SECOND_LEVEL_SUFFIXES = new HashSet<>(Arrays.asList(
        "co.id", "ac.id", "go.id", "or.id", "sch.id", "web.id", "net.id", "my.id",
        "co.uk", "org.uk", "ac.uk", "com.au", "net.au", "org.au",
        "co.jp", "ne.jp", "or.jp", "com.sg", "com.my", "com.br", "com.tr"
    ));

    public interface TabSwitchCallback {
        void onSwitched(
            boolean canGoBack,
            boolean canGoForward,
            String url,
            String title,
            boolean isPrivate
        );
    }

    private static final class TabSession {
        final String tabId;
        BackgroundAudioWebView webView;
        volatile String lastUrl = "https://www.google.com";
        volatile String lastTitle = "Google";
        volatile int lastProgress = 0;
        volatile boolean isPrivate = false;
        volatile boolean canGoBack = false;
        volatile boolean canGoForward = false;
        volatile boolean isLoading = false;
        volatile boolean hasHadMediaPlay = false;
        volatile boolean wantedPlaying = false;
        volatile boolean videoPlaying = false;
        volatile String lastAllowedPopupNormUrl = "";
        volatile long lastAllowedPopupAtMs = 0L;
        volatile int activeRedirectHops = 0;
        volatile String lastRedirectNormalizedUrl = "";
        volatile long lastRedirectAtMs = 0L;
        volatile long lastUserGestureAtMs = 0L;
        volatile long lastUserTouchAtMs = 0L;
        volatile boolean lastNavFromSearchEngine = false;
        volatile boolean cloudflareChallengeActive = false;
        volatile boolean cloudflareLoopDetected = false;
        volatile String cloudflareLastStatus = "Idle";
        final List<Long> recentPopupTimestamps = new ArrayList<>();
        final List<Long> challengeTimestamps = new ArrayList<>();
        final Map<String, String> detectedMedia = new LinkedHashMap<>();

        TabSession(String tabId) {
            this.tabId = tabId;
        }
    }

    private static final String PREFS_COOKIE_DOMAINS = "wb_browser_cookie_domains";
    private static final String KEY_COOKIE_DOMAINS = "domains_csv";
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final Map<String, TabSession> embeddedTabs = new LinkedHashMap<>();
    private static final Set<String> privateSessionCookieDomains = ConcurrentHashMap.newKeySet();
    private static volatile String embeddedActiveTabId = "tab_home";
    private static WeakReference<Activity> embeddedActivityRef = new WeakReference<>(null);
    private static EventSink embeddedSink = null;
    private static FrameLayout embeddedFullscreenContainer = null;
    private static View embeddedCustomView = null;
    private static WebChromeClient.CustomViewCallback embeddedCustomViewCallback = null;
    private static int savedRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private static int savedSystemUiVisibility = 0;
    private static volatile boolean embeddedAdShield = true;
    private static volatile boolean embeddedDesktopMode = false;
    private static volatile boolean embeddedPrivacyMode = false;
    private static volatile boolean embeddedDesktopManualOverride = false;
    private static volatile boolean embeddedVisible = false;
    private static volatile boolean embeddedInPip = false;
    private static volatile boolean popupProtectionEnabled = true;
    private static volatile String popupHandlingMode = "block-suspicious";
    private static volatile boolean duplicateTabProtectionEnabled = true;
    private static volatile boolean cloudflareCompatibilityEnabled = true;
    private static volatile boolean cloudflareChallengeExceptionEnabled = true;
    private static volatile String privateSessionPolicy = "session-domains";
    private static volatile boolean diagnosticLoggingEnabled = true;
    private static volatile boolean adBlockingEnabled = true;
    private static volatile boolean trackerBlockingEnabled = true;
    private static volatile boolean strictTrackingProtection = false;
    private static volatile boolean cosmeticFilteringEnabled = true;
    private static volatile boolean smartScoringEnabled = true;
    private static volatile boolean adSpyglassProtectionEnabled = true;
    private static volatile boolean notificationPromptGuardEnabled = true;
    private static volatile String redirectProtectionLevel = "balanced";
    private static volatile boolean adBlockDiagnosticMode = false;
    private static volatile String syncedDomShieldScript = "";
    private static final String ADBLOCK_STORAGE_DIR = "adblock";
    private static final String ADBLOCK_RULES_FILE = "adblock_rules.json";
    private static final String ADBLOCK_RULES_TMP_FILE = "adblock_rules.json.tmp";

    private static final class NativeAdBlockSnapshot {
        static final NativeAdBlockSnapshot EMPTY = new NativeAdBlockSnapshot(
            Collections.emptySet(),
            Collections.emptySet(),
            Collections.emptySet(),
            Collections.emptySet(),
            Collections.emptyList(),
            Collections.emptyList()
        );

        final Set<String> blockedAdDomains;
        final Set<String> blockedTrackerDomains;
        final Set<String> exceptionDomains;
        final Set<String> perSiteExceptions;
        final List<String> urlPatterns;
        final List<String> importantPatterns;

        NativeAdBlockSnapshot(
            Set<String> blockedAdDomains,
            Set<String> blockedTrackerDomains,
            Set<String> exceptionDomains,
            Set<String> perSiteExceptions,
            List<String> urlPatterns,
            List<String> importantPatterns
        ) {
            this.blockedAdDomains = Collections.unmodifiableSet(blockedAdDomains);
            this.blockedTrackerDomains = Collections.unmodifiableSet(blockedTrackerDomains);
            this.exceptionDomains = Collections.unmodifiableSet(exceptionDomains);
            this.perSiteExceptions = Collections.unmodifiableSet(perSiteExceptions);
            this.urlPatterns = Collections.unmodifiableList(urlPatterns);
            this.importantPatterns = Collections.unmodifiableList(importantPatterns);
        }

        int totalRuleCount() {
            return blockedAdDomains.size() + blockedTrackerDomains.size() +
                urlPatterns.size() + importantPatterns.size();
        }
    }

    public interface AdBlockSyncCallback {
        void onComplete(int syncedRules, boolean skippedBecauseBusy, String error);
    }

    private static volatile NativeAdBlockSnapshot activeAdBlockSnapshot = NativeAdBlockSnapshot.EMPTY;
    private static final ExecutorService adBlockIoExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "WorkKit-AdBlockIO");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicBoolean adBlockSyncBusy = new AtomicBoolean(false);
    private static volatile boolean adBlockStorageInitialized = false;
    private static final AtomicInteger cfChallengeRequestsAllowed = new AtomicInteger(0);
    private static final AtomicInteger cfChallengeRequestsBlocked = new AtomicInteger(0);
    private static final AtomicInteger popupBlockedCounter = new AtomicInteger(0);
    private static final AtomicInteger duplicateTabBlockedCounter = new AtomicInteger(0);
    private static final AtomicInteger trackerBlockedCounter = new AtomicInteger(0);
    private static final AtomicInteger redirectBlockedCounter = new AtomicInteger(0);
    private static final AtomicInteger hiddenElementCounter = new AtomicInteger(0);
    private static volatile String lastAppliedUserAgent = MOBILE_CHROME_UA;
    private static volatile boolean userAgentConsistent = true;
    private static volatile String lastTapLegitAnchorUrl = "";
    private static volatile long lastTapLegitAnchorAtMs = 0L;
    private static int savedPhysX = 0;
    private static int savedPhysY = 180;
    private static int savedPhysW = 1000;
    private static int savedPhysH = 1400;

    /**
     * Custom WebView subclass that keeps HTML5 video/audio & Chromium compositor active
     * even when the Android Activity enters background (Home pressed / screen off).
     */
    private static final class BackgroundAudioWebView extends WebView {
        final String ownerTabId;

        BackgroundAudioWebView(Context context, String ownerTabId) {
            super(context);
            this.ownerTabId = ownerTabId;
        }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            if (visibility != View.VISIBLE && shouldKeepBackgroundPlaybackForWebView(this)) {
                super.onWindowVisibilityChanged(View.VISIBLE);
                return;
            }
            super.onWindowVisibilityChanged(visibility);
        }

        @Override
        public void dispatchWindowVisibilityChanged(int visibility) {
            if (visibility != View.VISIBLE && shouldKeepBackgroundPlaybackForWebView(this)) {
                super.dispatchWindowVisibilityChanged(View.VISIBLE);
                return;
            }
            super.dispatchWindowVisibilityChanged(visibility);
        }

        @Override
        protected void onVisibilityChanged(View changedView, int visibility) {
            if (visibility != View.VISIBLE && shouldKeepBackgroundPlaybackForWebView(this)) {
                super.onVisibilityChanged(changedView, View.VISIBLE);
                return;
            }
            super.onVisibilityChanged(changedView, visibility);
        }
    }

    private WorkKitSmartBrowser() {
    }

    private static TabSession getActiveSession() {
        TabSession s = embeddedTabs.get(embeddedActiveTabId);
        if (s != null) return s;
        for (TabSession any : embeddedTabs.values()) {
            return any;
        }
        return null;
    }

    private static TabSession getSessionById(String tabId) {
        if (tabId != null && !tabId.trim().isEmpty()) {
            TabSession exact = embeddedTabs.get(tabId.trim());
            if (exact != null) return exact;
        }
        return getActiveSession();
    }

    private static boolean shouldKeepBackgroundPlaybackForSession(TabSession session) {
        if (session == null || session.webView == null) return false;
        return (
            session.videoPlaying ||
            session.wantedPlaying ||
            session.hasHadMediaPlay ||
            isYouTubeHost(session.lastUrl)
        );
    }

    private static boolean shouldKeepBackgroundPlaybackForWebView(BackgroundAudioWebView wv) {
        if (wv == null) return false;
        TabSession session = embeddedTabs.get(wv.ownerTabId);
        return shouldKeepBackgroundPlaybackForSession(session);
    }

    public static boolean shouldKeepBackgroundPlayback() {
        for (TabSession s : embeddedTabs.values()) {
            if (shouldKeepBackgroundPlaybackForSession(s)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isYouTubeHost(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            String host = Uri.parse(rawUrl).getHost();
            if (host == null) return false;
            String h = host.toLowerCase(Locale.US);
            return h.equals("youtube.com") || h.endsWith(".youtube.com") || h.equals("youtu.be");
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String normalizeDesktopYouTubeUrl(String rawUrl, boolean desktopMode) {
        if (!desktopMode || rawUrl == null || rawUrl.isEmpty()) return rawUrl;
        try {
            Uri uri = Uri.parse(rawUrl);
            String host = uri.getHost();
            if (host != null && host.equalsIgnoreCase("m.youtube.com")) {
                return uri.buildUpon().authority("www.youtube.com").build().toString();
            }
        } catch (Throwable ignored) {
        }
        return rawUrl;
    }

    public static String getRegistrableDomain(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return "";
        try {
            String host = Uri.parse(rawUrl).getHost();
            if (host == null || host.isEmpty()) return "";
            String lower = host.toLowerCase(Locale.US);
            if (lower.startsWith("www.")) {
                lower = lower.substring(4);
            }
            String[] parts = lower.split("\\.");
            if (parts.length <= 2) return lower;
            String lastTwo = parts[parts.length - 2] + "." + parts[parts.length - 1];
            if (SECOND_LEVEL_SUFFIXES.contains(lastTwo) && parts.length >= 3) {
                return parts[parts.length - 3] + "." + lastTwo;
            }
            return lastTwo;
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean isSameSiteOrTrusted(String baseUrl, String targetUrl) {
        String baseReg = getRegistrableDomain(baseUrl);
        String targetReg = getRegistrableDomain(targetUrl);
        if (!baseReg.isEmpty() && baseReg.equals(targetReg)) {
            return true;
        }
        try {
            String targetHost = Uri.parse(targetUrl).getHost();
            if (targetHost != null) {
                String h = targetHost.toLowerCase(Locale.US);
                if (
                    h.equals("accounts.google.com") ||
                    h.equals("www.google.com") ||
                    h.equals("youtube.com") ||
                    h.endsWith(".youtube.com") ||
                    h.equals("challenges.cloudflare.com")
                ) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean isCloudflareChallengeResource(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            Uri uri = Uri.parse(rawUrl);
            String host = uri.getHost();
            String path = uri.getPath();
            String h = host != null ? host.toLowerCase(Locale.US) : "";
            String p = path != null ? path.toLowerCase(Locale.US) : "";
            if (h.equals("challenges.cloudflare.com") || h.endsWith(".challenges.cloudflare.com")) {
                return true;
            }
            if (
                p.startsWith("/cdn-cgi/challenge-platform/") ||
                p.contains("/cdn-cgi/challenge-platform/") ||
                p.startsWith("/cdn-cgi/scripts/") ||
                p.startsWith("/cdn-cgi/images/trace/") ||
                p.startsWith("/turnstile/")
            ) {
                return true;
            }
            String q = uri.getQuery();
            if (q != null && (
                q.contains("__cf_chl_rt_tk=") ||
                q.contains("__cf_chl_tk=") ||
                q.contains("__cf_chl_f_tk=") ||
                q.contains("__cf_chl_jschl_tk__=")
            )) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean isCloudflareChallengePage(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            Uri uri = Uri.parse(rawUrl);
            String host = uri.getHost();
            String path = uri.getPath();
            String h = host != null ? host.toLowerCase(Locale.US) : "";
            String p = path != null ? path.toLowerCase(Locale.US) : "";
            if (h.equals("challenges.cloudflare.com") || h.endsWith(".challenges.cloudflare.com")) {
                return true;
            }
            if (p.startsWith("/cdn-cgi/challenge-platform/")) {
                return true;
            }
            String q = uri.getQuery();
            return q != null && (
                q.contains("__cf_chl_rt_tk=") ||
                q.contains("__cf_chl_tk=") ||
                q.contains("__cf_chl_f_tk=") ||
                q.contains("__cf_chl_jschl_tk__=")
            );
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean isOAuthOrAuthUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            Uri uri = Uri.parse(rawUrl);
            String host = uri.getHost();
            String path = uri.getPath();
            String h = host != null ? host.toLowerCase(Locale.US) : "";
            String p = path != null ? path.toLowerCase(Locale.US) : "";
            if (
                h.equals("accounts.google.com") ||
                h.equals("appleid.apple.com") ||
                h.equals("login.microsoftonline.com") ||
                h.equals("login.live.com") ||
                h.equals("auth0.com") ||
                h.endsWith(".auth0.com") ||
                h.equals("challenges.cloudflare.com")
            ) {
                return true;
            }
            return (
                p.contains("/oauth") ||
                p.contains("/authorize") ||
                p.contains("/sso") ||
                p.contains("/signin") ||
                p.contains("/login/oauth") ||
                p.contains("/auth/callback")
            );
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String normalizeUrlForComparison(String rawUrl) {
        if (rawUrl == null) return "";
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) return "";
        try {
            Uri uri = Uri.parse(trimmed);
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.US) : "";
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.US) : "";
            int port = uri.getPort();
            boolean defaultPort =
                (port == -1) ||
                ("http".equals(scheme) && port == 80) ||
                ("https".equals(scheme) && port == 443);
            String path = uri.getPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            } else if (path.length() > 1 && path.endsWith("/")) {
                path = path.replaceAll("/+$", "");
                if (path.isEmpty()) path = "/";
            }

            List<String> retained = new ArrayList<>();
            Set<String> paramNames = uri.getQueryParameterNames();
            if (paramNames != null && !paramNames.isEmpty()) {
                List<String> sortedKeys = new ArrayList<>(paramNames);
                Collections.sort(sortedKeys);
                for (String key : sortedKeys) {
                    if (key == null || NOISE_QUERY_PARAMS.contains(key.toLowerCase(Locale.US))) {
                        continue;
                    }
                    String val = uri.getQueryParameter(key);
                    retained.add(Uri.encode(key) + "=" + Uri.encode(val != null ? val : ""));
                }
            }
            StringBuilder sb = new StringBuilder();
            if (!scheme.isEmpty()) sb.append(scheme).append("://");
            sb.append(host);
            if (!defaultPort) sb.append(':').append(port);
            sb.append(path);
            if (!retained.isEmpty()) {
                sb.append('?');
                for (int i = 0; i < retained.size(); i++) {
                    if (i > 0) sb.append('&');
                    sb.append(retained.get(i));
                }
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return trimmed.replaceFirst("#.*$", "").replaceAll("/+$", "").toLowerCase(Locale.US);
        }
    }

    public static boolean isDuplicateOpenTab(String candidateUrl, String sourceTabId) {
        String normCandidate = normalizeUrlForComparison(candidateUrl);
        if (normCandidate.isEmpty()) return false;
        for (TabSession s : embeddedTabs.values()) {
            String tabUrl = normalizeUrlForComparison(s.lastUrl);
            if (!tabUrl.isEmpty() && tabUrl.equals(normCandidate)) {
                return true;
            }
        }
        return false;
    }

    private static void emitDiagLog(
        String category,
        String message,
        String level,
        TabSession session
    ) {
        if (!diagnosticLoggingEnabled) return;
        String safeMessage = message == null ? "" : message
            .replaceAll("([?&](?:token|auth|session|cookie|cf_clearance|__cf_chl_[^=&]*|code|state|key|secret)=)[^&\\s]+", "$1[REDACTED]")
            .replaceAll("(?i)(Cookie|Authorization|Set-Cookie)\\s*:\\s*[^\\r\\n]+", "$1: [REDACTED]");
        if (session != null && session.isPrivate) {
            safeMessage = safeMessage.replaceAll("https?://[^\\s]+", "[private-url]");
        }
        Log.d(LOG_TAG, "[" + category + "] " + safeMessage);
        JSObject ev = new JSObject();
        ev.put("category", category);
        ev.put("detail", safeMessage);
        ev.put("level", level != null ? level : "info");
        ev.put("isPrivate", session != null && session.isPrivate);
        emitSinkEvent("diag_log", session != null ? session.tabId : embeddedActiveTabId, ev);
    }

    private static boolean matchesHostSet(String host, Set<String> domainSet) {
        if (host == null || host.isEmpty() || domainSet.isEmpty()) return false;
        String clean = host.toLowerCase(Locale.US);
        if (clean.startsWith("www.")) clean = clean.substring(4);
        if (domainSet.contains(clean)) return true;
        int dot = clean.indexOf('.');
        while (dot != -1 && dot + 1 < clean.length()) {
            String suffix = clean.substring(dot + 1);
            if (domainSet.contains(suffix)) return true;
            dot = clean.indexOf('.', dot + 1);
        }
        return false;
    }

    public static boolean isSiteExceptionActive(String pageUrl) {
        NativeAdBlockSnapshot snap = activeAdBlockSnapshot;
        if (pageUrl == null || pageUrl.isEmpty() || snap.perSiteExceptions.isEmpty()) return false;
        try {
            String host = Uri.parse(pageUrl).getHost();
            return matchesHostSet(host, snap.perSiteExceptions);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isProtectedAuthOrPaymentFlow(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        if (isOAuthOrAuthUrl(rawUrl) || isCloudflareChallengeResource(rawUrl)) return true;
        try {
            Uri uri = Uri.parse(rawUrl);
            String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.US) : "";
            String path = uri.getPath() != null ? uri.getPath().toLowerCase(Locale.US) : "";
            if (
                host.contains("stripe.com") ||
                host.contains("paypal.com") ||
                host.contains("midtrans.com") ||
                host.contains("xendit.co") ||
                host.contains("doku.com") ||
                host.contains("gopay") ||
                host.contains("ovo.id") ||
                host.contains("dana.id") ||
                host.contains("bpjs-kesehatan.go.id")
            ) {
                return true;
            }
            return path.contains("/checkout") || path.contains("/payment") || path.contains("/3ds") || path.contains("/callback");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isSearchEngineUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            Uri uri = Uri.parse(rawUrl);
            String host = uri.getHost();
            if (host == null) return false;
            String h = host.toLowerCase(Locale.US);
            if (h.startsWith("www.")) h = h.substring(4);
            if (h.equals("google.com") || h.startsWith("google.") || h.contains(".google.")) {
                // Exclude google ad/tracking subdomains
                return !h.startsWith("adservice.") &&
                    !h.startsWith("pagead") &&
                    !h.startsWith("googlesyndication") &&
                    !h.startsWith("googletagmanager") &&
                    !h.startsWith("googleadservices");
            }
            return h.equals("bing.com") ||
                h.endsWith(".bing.com") ||
                h.equals("duckduckgo.com") ||
                h.endsWith(".duckduckgo.com") ||
                h.equals("search.yahoo.com") ||
                h.endsWith(".search.yahoo.com") ||
                h.equals("yandex.com") ||
                h.equals("yandex.ru") ||
                h.equals("ecosia.org") ||
                h.equals("startpage.com") ||
                h.equals("search.brave.com");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isKnownAdRedirectorUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        if (cloudflareChallengeExceptionEnabled && isCloudflareChallengeResource(rawUrl)) {
            return false;
        }
        String lower = rawUrl.toLowerCase(Locale.US);
        // Never treat a search engine's own redirect URL wrapper as an ad redirector
        if (isSearchEngineUrl(rawUrl)) {
            return false;
        }
        if (
            lower.contains("/afu.php") ||
            lower.contains("/apu.php") ||
            lower.contains("/popunder") ||
            (lower.contains("/click.php") && lower.contains("zone"))
        ) {
            return true;
        }
        try {
            Uri uri = Uri.parse(lower);
            String host = uri.getHost();
            if (host == null || host.isEmpty()) return false;
            NativeAdBlockSnapshot snap = activeAdBlockSnapshot;
            if (matchesHostSet(host, snap.exceptionDomains)) {
                return false;
            }
            if (adBlockingEnabled && matchesHostSet(host, snap.blockedAdDomains)) {
                return true;
            }
            if ((trackerBlockingEnabled || strictTrackingProtection) && matchesHostSet(host, snap.blockedTrackerDomains)) {
                return true;
            }
            if (adBlockingEnabled) {
                for (String adDom : AD_DOMAINS) {
                    if (adDom.endsWith(".")) {
                        if (host.startsWith(adDom) || host.contains("." + adDom)) {
                            return true;
                        }
                    } else if (host.equals(adDom) || host.endsWith("." + adDom)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static String classifyNetworkRequest(String reqUrl, String pageUrl) {
        if (reqUrl == null || reqUrl.isEmpty()) return "ALLOW";
        if (cloudflareChallengeExceptionEnabled && isCloudflareChallengeResource(reqUrl)) {
            return "ALLOW";
        }
        if (pageUrl != null && !pageUrl.isEmpty() && isSiteExceptionActive(pageUrl)) {
            return "ALLOW";
        }
        String lower = reqUrl.toLowerCase(Locale.US);
        try {
            Uri uri = Uri.parse(lower);
            String host = uri.getHost();
            NativeAdBlockSnapshot snap = activeAdBlockSnapshot;
            if (host != null) {
                if (host.endsWith("googlevideo.com")) {
                    String q = uri.getQuery();
                    return (adBlockingEnabled && q != null && (q.contains("oad=") || q.contains("adformat=")))
                        ? "BLOCK_AD"
                        : "ALLOW";
                }
                if (matchesHostSet(host, snap.exceptionDomains)) {
                    return "ALLOW";
                }
                if (adBlockingEnabled) {
                    List<String> imp = snap.importantPatterns;
                    for (String pat : imp) {
                        if (pat != null && !pat.isEmpty() && lower.contains(pat)) {
                            return "BLOCK_AD";
                        }
                    }
                    if (matchesHostSet(host, snap.blockedAdDomains)) {
                        return "BLOCK_AD";
                    }
                }
                if (trackerBlockingEnabled || strictTrackingProtection) {
                    if (matchesHostSet(host, snap.blockedTrackerDomains)) {
                        return "BLOCK_TRACKER";
                    }
                    if (
                        host.contains("google-analytics.com") ||
                        host.contains("googletagmanager.com") ||
                        host.contains("scorecardresearch.com") ||
                        host.contains("quantserve.com") ||
                        host.contains("histats.com") ||
                        host.contains("hotjar.") ||
                        host.contains("clarity.ms") ||
                        host.contains("mixpanel.com") ||
                        host.contains("fingerprintjs.com") ||
                        host.contains("fpjs.io")
                    ) {
                        return "BLOCK_TRACKER";
                    }
                }
            }
            if (adBlockingEnabled) {
                List<String> patterns = snap.urlPatterns;
                for (String pat : patterns) {
                    if (pat != null && !pat.isEmpty() && lower.contains(pat)) {
                        return "BLOCK_AD";
                    }
                }
                if (isAdUrl(reqUrl)) {
                    return "BLOCK_AD";
                }
            }
            if (strictTrackingProtection && (lower.contains("/pixel.gif") || lower.contains("/beacon.js") || lower.contains("/collect?v="))) {
                return "BLOCK_TRACKER";
            }
        } catch (Throwable ignored) {
        }
        return "ALLOW";
    }

    public static boolean isAdUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        if (cloudflareChallengeExceptionEnabled && isCloudflareChallengeResource(rawUrl)) {
            return false;
        }
        String lower = rawUrl.toLowerCase(Locale.US);
        try {
            Uri uri = Uri.parse(lower);
            String host = uri.getHost();
            if (host != null) {
                // Never block googlevideo.com media segments; only explicit ad query params.
                if (host.endsWith("googlevideo.com")) {
                    String query = uri.getQuery();
                    return query != null && (query.contains("oad=") || query.contains("adformat="));
                }
                if (matchesHostSet(host, activeAdBlockSnapshot.blockedAdDomains)) {
                    return true;
                }
                for (String adDom : AD_DOMAINS) {
                    if (adDom.endsWith(".")) {
                        if (host.startsWith(adDom) || host.contains("." + adDom)) {
                            return true;
                        }
                    } else if (host.equals(adDom) || host.endsWith("." + adDom)) {
                        return true;
                    }
                }
            }
            String pathAndQuery = (uri.getPath() != null ? uri.getPath() : "") +
                (uri.getQuery() != null ? "?" + uri.getQuery() : "");
            String pqLower = pathAndQuery.toLowerCase(Locale.US);
            for (String kw : AD_PATH_KEYWORDS) {
                if (pqLower.contains(kw)) {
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

    private static void emitSinkEvent(String type, String tabId, JSObject payload) {
        EventSink sink = embeddedSink;
        if (sink != null) {
            JSObject ev = payload != null ? payload : new JSObject();
            if (tabId != null && !tabId.isEmpty() && !ev.has("tabId")) {
                ev.put("tabId", tabId);
            }
            sink.onEvent(type, ev);
        }
    }

    private static void emitSinkEvent(String type, JSObject payload) {
        emitSinkEvent(type, embeddedActiveTabId, payload);
    }

    private static void applyUserAgentForMode(WebSettings ws, boolean desktopMode) {
        try {
            String targetUa = desktopMode ? DESKTOP_CHROME_UA : MOBILE_CHROME_UA;
            ws.setUserAgentString(targetUa);
            String applied = ws.getUserAgentString();
            lastAppliedUserAgent = applied != null && !applied.isEmpty() ? applied : targetUa;
            userAgentConsistent = targetUa.equals(lastAppliedUserAgent);
            ws.setUseWideViewPort(true);
            ws.setLoadWithOverviewMode(desktopMode);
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

    private static boolean recordAndCheckPopupRateLimit(TabSession session, long nowMs) {
        if (session == null) return false;
        synchronized (session.recentPopupTimestamps) {
            List<Long> kept = new ArrayList<>();
            int burstCount = 0;
            for (Long ts : session.recentPopupTimestamps) {
                if (ts != null && nowMs - ts <= 8000L) {
                    kept.add(ts);
                    if (nowMs - ts <= 2500L) {
                        burstCount++;
                    }
                }
            }
            kept.add(nowMs);
            session.recentPopupTimestamps.clear();
            session.recentPopupTimestamps.addAll(kept);
            return burstCount >= 2 || kept.size() >= 4;
        }
    }

    private static void emitBlockedPopup(
        String sourceTabId,
        TabSession sourceSession,
        String url,
        boolean canAllow,
        String rule,
        boolean suppressToast
    ) {
        popupBlockedCounter.incrementAndGet();
        JSObject ev = new JSObject();
        ev.put("url", url != null ? url : "");
        ev.put("canAllow", canAllow);
        ev.put("rule", rule);
        ev.put("suppressToast", suppressToast);
        emitSinkEvent("blocked_popup", sourceTabId, ev);
        emitDiagLog("Popup", "Popup blocked (" + rule + ")", "info", sourceSession);
    }

    private static void handleNewWindowUrlDecision(
        final Activity activity,
        final TabSession sourceSession,
        final String targetUrl,
        final boolean isUserGesture,
        final List<String> redirectChain
    ) {
        if (targetUrl == null || targetUrl.trim().isEmpty()) {
            return;
        }
        final String clean = targetUrl.trim();
        if ("about:blank".equalsIgnoreCase(clean)) {
            return;
        }
        final String sourceTabId = sourceSession != null ? sourceSession.tabId : embeddedActiveTabId;
        final String sourceBaseUrl = sourceSession != null ? sourceSession.lastUrl : "";
        final String normSource = normalizeUrlForComparison(sourceBaseUrl);
        final String normTarget = normalizeUrlForComparison(clean);

        if (embeddedAdShield) {
            if (redirectChain != null) {
                for (String hop : redirectChain) {
                    String hopScheme = getBlockedIntentScheme(hop);
                    if (hopScheme != null) {
                        JSObject ev = new JSObject();
                        ev.put("detail", hopScheme);
                        ev.put("url", hop);
                        emitSinkEvent("blocked_intent", sourceTabId, ev);
                        return;
                    }
                    if (isAdUrl(hop)) {
                        emitBlockedPopup(sourceTabId, sourceSession, clean, false, "redirect-chain-blocked", false);
                        return;
                    }
                }
            }

            String blockedScheme = getBlockedIntentScheme(clean);
            if (blockedScheme != null) {
                JSObject ev = new JSObject();
                ev.put("detail", blockedScheme);
                ev.put("url", clean);
                emitSinkEvent("blocked_intent", sourceTabId, ev);
                mainHandler.post(() -> Toast.makeText(
                    activity,
                    "1 upaya buka aplikasi eksternal (" + blockedScheme + "://) diblokir",
                    Toast.LENGTH_SHORT
                ).show());
                return;
            }

            if (isAdUrl(clean)) {
                emitBlockedPopup(sourceTabId, sourceSession, clean, false, "ad-domain", false);
                return;
            }
        }

        if (!popupProtectionEnabled) {
            JSObject ev = new JSObject();
            ev.put("url", clean);
            emitSinkEvent("open_new_tab", sourceTabId, ev);
            return;
        }

        long nowMs = System.currentTimeMillis();
        if (recordAndCheckPopupRateLimit(sourceSession, nowMs)) {
            emitBlockedPopup(sourceTabId, sourceSession, clean, false, "rate-limited", true);
            return;
        }

        // Rule C: Same-page popup (e.g. clicking Play on javgg.net triggers window.open(location.href))
        if (!normSource.isEmpty() && normSource.equals(normTarget)) {
            duplicateTabBlockedCounter.incrementAndGet();
            emitBlockedPopup(sourceTabId, sourceSession, clean, false, "same-page-popup", false);
            return;
        }

        // Rule D: Already open in an active tab
        if (duplicateTabProtectionEnabled && isDuplicateOpenTab(clean, sourceTabId)) {
            duplicateTabBlockedCounter.incrementAndGet();
            JSObject ev = new JSObject();
            ev.put("url", clean);
            ev.put("rule", "duplicate-tab");
            ev.put("suppressToast", true);
            emitSinkEvent("blocked_duplicate", sourceTabId, ev);
            emitDiagLog("Popup", "Duplicate tab opening prevented", "info", sourceSession);
            return;
        }

        // Rule A: No user gesture -> block unless official Cloudflare challenge resource
        if (!isUserGesture && !(cloudflareChallengeExceptionEnabled && isCloudflareChallengeResource(clean))) {
            emitBlockedPopup(sourceTabId, sourceSession, clean, false, "no-user-gesture", false);
            return;
        }

        if (isOAuthOrAuthUrl(clean)) {
            if (sourceSession != null) {
                sourceSession.lastAllowedPopupNormUrl = normTarget;
                sourceSession.lastAllowedPopupAtMs = nowMs;
            }
            JSObject ev = new JSObject();
            ev.put("url", clean);
            emitSinkEvent("open_new_tab", sourceTabId, ev);
            return;
        }

        boolean recentLegitAnchor =
            (nowMs - lastTapLegitAnchorAtMs) < 1600L &&
            !lastTapLegitAnchorUrl.isEmpty() &&
            normalizeUrlForComparison(lastTapLegitAnchorUrl).equals(normTarget);

        if (isSameSiteOrTrusted(sourceBaseUrl, clean) && (recentLegitAnchor || isUserGesture)) {
            if (
                sourceSession != null &&
                normTarget.equals(sourceSession.lastAllowedPopupNormUrl) &&
                nowMs - sourceSession.lastAllowedPopupAtMs < 1500L
            ) {
                duplicateTabBlockedCounter.incrementAndGet();
                return;
            }
            if (sourceSession != null) {
                sourceSession.lastAllowedPopupNormUrl = normTarget;
                sourceSession.lastAllowedPopupAtMs = nowMs;
            }
            JSObject ev = new JSObject();
            ev.put("url", clean);
            emitSinkEvent("open_new_tab", sourceTabId, ev);
            return;
        }

        if ("allow-trusted".equals(popupHandlingMode) && recentLegitAnchor) {
            JSObject ev = new JSObject();
            ev.put("url", clean);
            emitSinkEvent("open_new_tab", sourceTabId, ev);
            return;
        }

        emitBlockedPopup(sourceTabId, sourceSession, clean, true, "cross-domain-popup", false);
    }

    @SuppressLint({ "SetJavaScriptEnabled" })
    private static BackgroundAudioWebView createWebViewForSession(
        final Activity activity,
        final TabSession session
    ) {
        final BackgroundAudioWebView wv = new BackgroundAudioWebView(activity, session.tabId);
        wv.setBackgroundColor(Color.WHITE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        }

        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setSupportMultipleWindows(true);
        ws.setJavaScriptCanOpenWindowsAutomatically(false);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        applyUserAgentForMode(ws, embeddedDesktopMode);
        applyPrivacyPolicy(wv, session, session.isPrivate || embeddedPrivacyMode);

        Object bridge = new Object() {
            @JavascriptInterface
            public void onMediaDetected(String mediaUrl, String mimeHint) {
                if (mediaUrl == null || mediaUrl.trim().isEmpty()) return;
                String clean = mediaUrl.trim();
                if (!clean.startsWith("http://") && !clean.startsWith("https://")) return;
                String mime = inferMediaMime(clean, mimeHint);
                if (mime == null) mime = "video/mp4";
                boolean added;
                synchronized (session.detectedMedia) {
                    added = !session.detectedMedia.containsKey(clean);
                    session.detectedMedia.put(clean, mime);
                }
                if (added) {
                    JSObject ev = new JSObject();
                    ev.put("url", clean);
                    ev.put("mimeType", mime);
                    ev.put("title", session.lastTitle);
                    emitSinkEvent("media_detected", session.tabId, ev);
                }
            }

            @JavascriptInterface
            public void onBlockedPopup(String popupUrl, boolean canAllow) {
                emitBlockedPopup(session.tabId, session, popupUrl, canAllow, "js-intercepted", false);
            }

            @JavascriptInterface
            public void onBlockedIntent(String scheme, String intentUrl) {
                JSObject ev = new JSObject();
                ev.put("detail", scheme != null ? scheme : "app");
                ev.put("url", intentUrl != null ? intentUrl : "");
                emitSinkEvent("blocked_intent", session.tabId, ev);
            }

            @JavascriptInterface
            public void onNewWindowAttempt(String targetUrl, boolean hasUserGesture) {
                handleNewWindowUrlDecision(activity, session, targetUrl, hasUserGesture, null);
            }

            @JavascriptInterface
            public void onOpenNewTab(String targetUrl) {
                handleNewWindowUrlDecision(activity, session, targetUrl, true, null);
            }

            @JavascriptInterface
            public void onLegitAnchorTap(String href) {
                long now = System.currentTimeMillis();
                lastTapLegitAnchorUrl = href != null ? href.trim() : "";
                lastTapLegitAnchorAtMs = now;
                session.lastUserGestureAtMs = now;
                session.activeRedirectHops = 0;
                session.lastRedirectAtMs = 0L;
                if (isSearchEngineUrl(session.lastUrl)) {
                    session.lastNavFromSearchEngine = true;
                }
            }

            @JavascriptInterface
            public void onVideoState(
                boolean playing,
                String videoTitle,
                String channel,
                long positionMs,
                long durationMs
            ) {
                boolean wasPlaying = session.videoPlaying;
                session.videoPlaying = playing;

                // If Activity is in background and Chromium auto-paused while wantedPlaying is true,
                // immediately guard & resume instead of shutting down OS Dynamic Island playback!
                if (
                    !playing &&
                    session.wantedPlaying &&
                    MainActivity.isActivityInBackground
                ) {
                    enforceBackgroundPlaybackGuard();
                    return;
                }

                if (playing) {
                    session.hasHadMediaPlay = true;
                    if (!MainActivity.isActivityInBackground) {
                        session.wantedPlaying = true;
                    }
                } else if (!MainActivity.isActivityInBackground) {
                    session.wantedPlaying = false;
                }

                String cleanTitle = (videoTitle != null && !videoTitle.trim().isEmpty())
                    ? videoTitle.trim()
                    : session.lastTitle;
                String cleanArtist = (channel != null && !channel.trim().isEmpty())
                    ? channel.trim()
                    : "WorkBench Smart Browser";

                MainActivity.keepWebViewActiveInBackground = shouldKeepBackgroundPlayback();

                if (playing) {
                    WorkKitForegroundService.startOrUpdateMediaPlayback(
                        activity.getApplicationContext(),
                        cleanTitle,
                        cleanArtist,
                        true,
                        positionMs,
                        durationMs
                    );
                } else if (wasPlaying) {
                    WorkKitForegroundService.startOrUpdateMediaPlayback(
                        activity.getApplicationContext(),
                        cleanTitle,
                        cleanArtist,
                        false,
                        positionMs,
                        durationMs
                    );
                }

                JSObject ev = new JSObject();
                ev.put("playing", playing);
                ev.put("title", cleanTitle);
                ev.put("artist", cleanArtist);
                ev.put("url", session.lastUrl);
                emitSinkEvent("media_state", session.tabId, ev);
            }
        };
        wv.addJavascriptInterface(bridge, "WBAndroidSniffer");

        Object adShieldBridge = new Object() {
            @JavascriptInterface
            public void onBlockedPopup(String popupUrl, boolean canAllow) {
                emitBlockedPopup(session.tabId, session, popupUrl, canAllow, "js-dom-shield", false);
            }

            @JavascriptInterface
            public void onBlockedIntent(String scheme, String intentUrl) {
                JSObject ev = new JSObject();
                ev.put("detail", scheme != null ? scheme : "app");
                ev.put("url", intentUrl != null ? intentUrl : "");
                emitSinkEvent("blocked_intent", session.tabId, ev);
            }

            @JavascriptInterface
            public void onBlockedRedirect(String redirectUrl, String reason) {
                redirectBlockedCounter.incrementAndGet();
                JSObject ev = new JSObject();
                ev.put("url", redirectUrl != null ? redirectUrl : "");
                ev.put("reason", reason != null ? reason : "Blocked suspicious redirect");
                ev.put("rule", "js-redirect-guard");
                ev.put("isPrivate", session.isPrivate);
                emitSinkEvent("blocked_redirect", session.tabId, ev);
            }

            @JavascriptInterface
            public void onCosmeticHidden(int count, String selector, int score) {
                int add = Math.max(1, count);
                hiddenElementCounter.addAndGet(add);
                JSObject ev = new JSObject();
                ev.put("progress", add);
                ev.put("selector", selector != null ? selector : "");
                ev.put("score", score);
                ev.put("isPrivate", session.isPrivate);
                emitSinkEvent("cosmetic_hidden", session.tabId, ev);
            }

            @JavascriptInterface
            public void onAdBlockDiag(String jsonPayload) {
                if (!adBlockDiagnosticMode || jsonPayload == null || jsonPayload.isEmpty()) return;
                JSObject ev = new JSObject();
                ev.put("detail", jsonPayload);
                ev.put("isPrivate", session.isPrivate);
                emitSinkEvent("adblock_diag", session.tabId, ev);
            }
        };
        wv.addJavascriptInterface(adShieldBridge, "WorkKitBrowserBridge");
        wv.setOnTouchListener((v, event) -> {
            if (event != null && event.getActionMasked() == MotionEvent.ACTION_UP) {
                session.lastUserTouchAtMs = System.currentTimeMillis();
            }
            return false;
        });
        wv.setLongClickable(true);
        wv.setHapticFeedbackEnabled(true);
        wv.setOnLongClickListener(v -> {
            WebView.HitTestResult hit = wv.getHitTestResult();
            if (hit == null) return false;
            final int hitType = hit.getType();
            if (
                hitType != WebView.HitTestResult.SRC_ANCHOR_TYPE &&
                hitType != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
            ) {
                return false;
            }
            final String fallbackExtra = hit.getExtra();
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            Handler hrefHandler = new Handler(Looper.getMainLooper(), msg -> {
                Bundle data = msg.getData();
                String linkUrl = data != null ? data.getString("url") : null;
                if ((linkUrl == null || linkUrl.trim().isEmpty()) &&
                    hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE) {
                    linkUrl = fallbackExtra;
                }
                String linkTitle = data != null ? data.getString("title") : "";
                String imgSrc = data != null ? data.getString("src") : "";
                if ((imgSrc == null || imgSrc.trim().isEmpty()) &&
                    hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                    imgSrc = fallbackExtra;
                }
                String cleanLink = linkUrl != null ? linkUrl.trim() : "";
                if (!cleanLink.startsWith("http://") && !cleanLink.startsWith("https://")) {
                    return true;
                }
                JSObject ev = new JSObject();
                ev.put("url", cleanLink);
                ev.put("title", linkTitle != null ? linkTitle.trim() : "");
                if (imgSrc != null && !imgSrc.trim().isEmpty()) {
                    ev.put("imageUrl", imgSrc.trim());
                }
                ev.put("kind", hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ? "image_link" : "link");
                emitSinkEvent("link_context_menu", session.tabId, ev);
                return true;
            });
            wv.requestFocusNodeHref(hrefHandler.obtainMessage());
            return true;
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(
                WebView view,
                boolean isDialog,
                boolean isUserGesture,
                Message resultMsg
            ) {
                if (!isUserGesture && popupProtectionEnabled) {
                    String current = view.getUrl() != null ? view.getUrl() : session.lastUrl;
                    emitBlockedPopup(session.tabId, session, current, false, "no-user-gesture", false);
                    return false;
                }

                WebView.HitTestResult hit = view.getHitTestResult();
                if (
                    hit != null &&
                    (hit.getType() == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                        hit.getType() == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) &&
                    hit.getExtra() != null &&
                    !hit.getExtra().trim().isEmpty()
                ) {
                    handleNewWindowUrlDecision(activity, session, hit.getExtra(), isUserGesture, null);
                    return false;
                }

                if (resultMsg != null && resultMsg.obj instanceof WebView.WebViewTransport) {
                    final WebView probeWv = new WebView(activity);
                    try {
                        WebSettings pws = probeWv.getSettings();
                        pws.setJavaScriptEnabled(true);
                        applyUserAgentForMode(pws, embeddedDesktopMode);
                    } catch (Throwable ignored) {
                    }
                    final List<String> probeChain = new ArrayList<>();
                    final boolean[] settled = new boolean[] { false };
                    final Runnable timeoutDestroy = () -> {
                        if (!settled[0]) {
                            settled[0] = true;
                            try {
                                probeWv.stopLoading();
                                probeWv.destroy();
                            } catch (Throwable ignored) {
                            }
                        }
                    };
                    mainHandler.postDelayed(timeoutDestroy, 1800L);

                    probeWv.setWebViewClient(new WebViewClient() {
                        private void inspectAndCleanup(String candidateUrl) {
                            if (settled[0]) return;
                            settled[0] = true;
                            mainHandler.removeCallbacks(timeoutDestroy);
                            handleNewWindowUrlDecision(
                                activity,
                                session,
                                candidateUrl,
                                isUserGesture,
                                probeChain
                            );
                            mainHandler.post(() -> {
                                try {
                                    probeWv.stopLoading();
                                    probeWv.destroy();
                                } catch (Throwable ignored) {
                                }
                            });
                        }

                        @Override
                        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                            String u = req != null && req.getUrl() != null ? req.getUrl().toString() : "";
                            if (!u.isEmpty() && !"about:blank".equalsIgnoreCase(u)) {
                                probeChain.add(u);
                            }
                            if (
                                probeChain.size() >= 4 ||
                                isAdUrl(u) ||
                                getBlockedIntentScheme(u) != null ||
                                isSameSiteOrTrusted(session.lastUrl, u) ||
                                !popupProtectionEnabled
                            ) {
                                inspectAndCleanup(u);
                                return true;
                            }
                            inspectAndCleanup(u);
                            return true;
                        }

                        @Override
                        public void onPageStarted(WebView v, String u, Bitmap favicon) {
                            if (u != null && !u.isEmpty() && !"about:blank".equalsIgnoreCase(u)) {
                                probeChain.add(u);
                                inspectAndCleanup(u);
                            }
                        }
                    });
                    WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                    transport.setWebView(probeWv);
                    resultMsg.sendToTarget();
                    return true;
                }

                return false;
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                int clamped = Math.max(0, Math.min(100, newProgress));
                session.canGoBack = view.canGoBack();
                session.canGoForward = view.canGoForward();
                if (clamped != session.lastProgress || clamped == 100) {
                    session.lastProgress = clamped;
                    session.isLoading = clamped < 100;
                    JSObject ev = new JSObject();
                    ev.put("progress", clamped);
                    ev.put("url", view.getUrl() != null ? view.getUrl() : session.lastUrl);
                    ev.put("canGoBack", session.canGoBack);
                    ev.put("canGoForward", session.canGoForward);
                    ev.put("isPrivate", session.isPrivate);
                    emitSinkEvent("page_progress", session.tabId, ev);
                }
            }

            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (title != null && !title.trim().isEmpty()) {
                    session.lastTitle = title.trim();
                    session.canGoBack = view.canGoBack();
                    session.canGoForward = view.canGoForward();
                    JSObject ev = new JSObject();
                    ev.put("url", view.getUrl() != null ? view.getUrl() : session.lastUrl);
                    ev.put("title", session.lastTitle);
                    ev.put("canGoBack", session.canGoBack);
                    ev.put("canGoForward", session.canGoForward);
                    ev.put("isPrivate", session.isPrivate);
                    emitSinkEvent("page_loaded", session.tabId, ev);
                }
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (view == null) {
                    if (callback != null) {
                        callback.onCustomViewHidden();
                    }
                    return;
                }
                enterEmbeddedFullscreen(activity, view, callback);
            }

            @Override
            public void onHideCustomView() {
                exitEmbeddedFullscreenInternal(true);
            }

            @Override
            public View getVideoLoadingProgressView() {
                FrameLayout loadingView = new FrameLayout(activity);
                loadingView.setBackgroundColor(Color.BLACK);
                return loadingView;
            }
        });

        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String target = request != null && request.getUrl() != null
                    ? request.getUrl().toString()
                    : "";
                boolean isMainFrame = request == null || request.isForMainFrame();
                boolean isRedirect = request != null && request.isRedirect();
                boolean hasGesture = request != null && request.hasGesture();
                long nowMs = System.currentTimeMillis();

                // Subframe (iframe) redirects should not mutate the main tab's redirect hop counter
                if (!isMainFrame) {
                    if (embeddedAdShield && !isSiteExceptionActive(session.lastUrl)) {
                        if (getBlockedIntentScheme(target) != null) {
                            return true;
                        }
                        if (!"off".equals(redirectProtectionLevel) && isKnownAdRedirectorUrl(target)) {
                            redirectBlockedCounter.incrementAndGet();
                            JSObject ev = new JSObject();
                            ev.put("url", target);
                            ev.put("reason", "Redirect iframe ke domain iklan/redirector diblokir");
                            ev.put("rule", "subframe-redirect-guard");
                            ev.put("isPrivate", session.isPrivate);
                            ev.put("suppressToast", true);
                            emitSinkEvent("blocked_redirect", session.tabId, ev);
                            return true;
                        }
                    }
                    return false;
                }

                boolean fromSearchEngine = isSearchEngineUrl(session.lastUrl)
                    || (session.lastNavFromSearchEngine && (nowMs - session.lastUserGestureAtMs < 8000L || nowMs - session.lastRedirectAtMs < 5000L));
                boolean hasRecentTapOrGesture = hasGesture
                    || (nowMs - session.lastUserGestureAtMs < 4000L)
                    || (nowMs - session.lastUserTouchAtMs < 2500L)
                    || (nowMs - lastTapLegitAnchorAtMs < 2500L);

                if (hasGesture && !isRedirect) {
                    // Explicit user tap starts a fresh navigation chain
                    session.activeRedirectHops = 0;
                    session.lastRedirectAtMs = 0L;
                    session.lastUserGestureAtMs = nowMs;
                    session.lastNavFromSearchEngine = isSearchEngineUrl(session.lastUrl) || isSearchEngineUrl(target);
                } else if (isRedirect) {
                    if (session.lastRedirectAtMs == 0L || (nowMs - session.lastRedirectAtMs) >= 4000L) {
                        session.activeRedirectHops = 0;
                    }
                    session.activeRedirectHops = Math.min(20, session.activeRedirectHops + 1);
                    session.lastRedirectAtMs = nowMs;
                    if (isSearchEngineUrl(session.lastUrl)) {
                        session.lastNavFromSearchEngine = true;
                    }
                    emitDiagLog("Cloudflare", "Redirect detected during navigation (hop #" + session.activeRedirectHops + ")", "info", session);
                }

                if (isCloudflareChallengePage(target)) {
                    emitDiagLog("Cloudflare", "Challenge page navigation requested", "info", session);
                }

                if (embeddedAdShield && !isSiteExceptionActive(session.lastUrl)) {
                    String blockedScheme = getBlockedIntentScheme(target);
                    if (blockedScheme != null) {
                        JSObject ev = new JSObject();
                        ev.put("detail", blockedScheme);
                        ev.put("url", target);
                        emitSinkEvent("blocked_intent", session.tabId, ev);
                        mainHandler.post(() -> Toast.makeText(
                            activity,
                            "1 upaya buka aplikasi eksternal (" + blockedScheme + "://) diblokir",
                            Toast.LENGTH_SHORT
                        ).show());
                        return true;
                    }
                    if (isProtectedAuthOrPaymentFlow(target) || isProtectedAuthOrPaymentFlow(session.lastUrl)) {
                        if (cloudflareChallengeExceptionEnabled && isCloudflareChallengeResource(target)) {
                            cfChallengeRequestsAllowed.incrementAndGet();
                            emitDiagLog("Cloudflare", "Challenge resource allowed in navigation", "info", session);
                        }
                        return false;
                    }
                    if (!"off".equals(redirectProtectionLevel)) {
                        // Always block explicit known ad/tracker domains & redirector endpoints on main-frame navigation
                        if (isKnownAdRedirectorUrl(target)) {
                            redirectBlockedCounter.incrementAndGet();
                            JSObject ev = new JSObject();
                            ev.put("url", target);
                            ev.put("reason", "Redirect ke domain iklan/redirector diblokir");
                            ev.put("rule", "native-redirect-guard");
                            ev.put("isPrivate", session.isPrivate);
                            emitSinkEvent("blocked_redirect", session.tabId, ev);
                            return true;
                        }
                        boolean isCrossDomain = !getRegistrableDomain(session.lastUrl).isEmpty()
                            && !getRegistrableDomain(target).isEmpty()
                            && !getRegistrableDomain(session.lastUrl).equals(getRegistrableDomain(target));

                        // Allow legitimate outbound redirects from search engines (e.g. google.com/url -> destination)
                        // and user-initiated navigation chains (http->https, www->root, domain mirrors).
                        if (isRedirect && !hasGesture && isCrossDomain) {
                            int maxAllowedHops = fromSearchEngine
                                ? 5
                                : (hasRecentTapOrGesture ? 4 : ("strict".equals(redirectProtectionLevel) ? 1 : 2));
                            if (session.activeRedirectHops > maxAllowedHops) {
                                redirectBlockedCounter.incrementAndGet();
                                JSObject ev = new JSObject();
                                ev.put("url", target);
                                ev.put("reason", "Auto-redirect lintas domain beruntun diblokir");
                                ev.put("rule", "auto-redirect-chain");
                                ev.put("isPrivate", session.isPrivate);
                                emitSinkEvent("blocked_redirect", session.tabId, ev);
                                return true;
                            }
                        }
                    }
                }
                return false;
            }

            /**
             * Layer A Network Interception (Android WebView).
             * Engine limitation note: Android WebView's shouldInterceptRequest intercepts subresources, scripts,
             * styles, images, XHR/fetch, and iframes, but CANNOT intercept WebSocket frames, ServiceWorker background
             * fetches outside WebView context, opaque 3xx Location redirect headers prior to routing, or stream-rewrite
             * raw response bodies. Layer B/C/D/E (Cosmetic + DOM MutationObserver + Popup/Redirect Guard) cover those gaps.
             */
            @Override
            public WebResourceResponse shouldInterceptRequest(
                WebView view,
                WebResourceRequest request
            ) {
                String reqUrl = request != null && request.getUrl() != null
                    ? request.getUrl().toString()
                    : "";
                boolean isMainFrame = request != null && request.isForMainFrame();

                if (isCloudflareChallengeResource(reqUrl)) {
                    emitDiagLog("Cloudflare", "Challenge resource requested", "info", session);
                    if (cloudflareChallengeExceptionEnabled || !embeddedAdShield) {
                        cfChallengeRequestsAllowed.incrementAndGet();
                        emitDiagLog("Cloudflare", "Challenge resource allowed", "info", session);
                        return super.shouldInterceptRequest(view, request);
                    } else {
                        cfChallengeRequestsBlocked.incrementAndGet();
                        emitDiagLog("Cloudflare", "Challenge resource blocked by AdShield exception toggle", "warning", session);
                    }
                }

                // Never replace main-frame HTML documents with 204 No Content in shouldInterceptRequest;
                // main-frame ad/redirector blocking is handled cleanly in shouldOverrideUrlLoading.
                String decision = (embeddedAdShield && !isMainFrame)
                    ? classifyNetworkRequest(reqUrl, session.lastUrl)
                    : "ALLOW";
                if (!"ALLOW".equals(decision)) {
                    if ("BLOCK_TRACKER".equals(decision)) {
                        trackerBlockedCounter.incrementAndGet();
                        JSObject ev = new JSObject();
                        ev.put("url", reqUrl);
                        ev.put("category", "tracker");
                        ev.put("rule", "tracker-filter-list");
                        ev.put("isPrivate", session.isPrivate);
                        emitSinkEvent("blocked_tracker", session.tabId, ev);
                    } else {
                        JSObject ev = new JSObject();
                        ev.put("url", reqUrl);
                        ev.put("category", "ad");
                        ev.put("rule", "ad-filter-list");
                        ev.put("isPrivate", session.isPrivate);
                        emitSinkEvent("blocked_ad", session.tabId, ev);
                    }

                    String lowerReq = reqUrl.toLowerCase(Locale.US);
                    java.util.Map<String, String> corsHeaders = new java.util.HashMap<>();
                    String reqOrigin = request != null && request.getRequestHeaders() != null
                        ? request.getRequestHeaders().get("Origin")
                        : null;
                    if (reqOrigin != null && !reqOrigin.isEmpty()) {
                        corsHeaders.put("Access-Control-Allow-Origin", reqOrigin);
                        corsHeaders.put("Access-Control-Allow-Credentials", "true");
                    } else {
                        corsHeaders.put("Access-Control-Allow-Origin", "*");
                    }
                    if (
                        lowerReq.contains("/youtubei/v1/player/ad_break") ||
                        lowerReq.contains("/get_midroll_info") ||
                        lowerReq.contains("/api/stats/") ||
                        lowerReq.contains(".json")
                    ) {
                        return new WebResourceResponse(
                            "application/json",
                            "utf-8",
                            200,
                            "OK",
                            corsHeaders,
                            new ByteArrayInputStream("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        );
                    }
                    if (lowerReq.split("[?#]")[0].endsWith(".js")) {
                        return new WebResourceResponse(
                            "application/javascript",
                            "utf-8",
                            200,
                            "OK",
                            corsHeaders,
                            new ByteArrayInputStream("/* blocked */".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        );
                    }
                    return new WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        204,
                        "No Content",
                        corsHeaders,
                        new ByteArrayInputStream(new byte[0])
                    );
                }
                String mime = inferMediaMime(reqUrl, null);
                if (mime != null && !isAdUrl(reqUrl)) {
                    boolean added;
                    synchronized (session.detectedMedia) {
                        added = !session.detectedMedia.containsKey(reqUrl);
                        session.detectedMedia.put(reqUrl, mime);
                    }
                    if (added) {
                        JSObject ev = new JSObject();
                        ev.put("url", reqUrl);
                        ev.put("mimeType", mime);
                        ev.put("title", session.lastTitle);
                        emitSinkEvent("media_detected", session.tabId, ev);
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public void onPageStarted(WebView view, String startedUrl, Bitmap favicon) {
                super.onPageStarted(view, startedUrl, favicon);
                session.lastProgress = 12;
                session.isLoading = true;
                session.canGoBack = view.canGoBack();
                session.canGoForward = view.canGoForward();

                if (startedUrl != null && !startedUrl.isEmpty()) {
                    long nowMs = System.currentTimeMillis();
                    String normStarted = normalizeUrlForComparison(startedUrl);
                    // Only reset stale redirect hop counts here; real HTTP redirects are counted in shouldOverrideUrlLoading.
                    if (isSearchEngineUrl(startedUrl)) {
                        session.activeRedirectHops = 0;
                        session.lastRedirectAtMs = 0L;
                    } else if (session.lastRedirectAtMs > 0L && (nowMs - session.lastRedirectAtMs) >= 4000L) {
                        session.activeRedirectHops = 0;
                    }
                    session.lastRedirectNormalizedUrl = normStarted;

                    if (isCloudflareChallengePage(startedUrl)) {
                        session.cloudflareChallengeActive = true;
                        session.cloudflareLastStatus = "Challenge page active";
                        emitDiagLog("Cloudflare", "Challenge page detected", "info", session);
                        synchronized (session.challengeTimestamps) {
                            List<Long> recent = new ArrayList<>();
                            for (Long ts : session.challengeTimestamps) {
                                if (ts != null && nowMs - ts <= 15000L) {
                                    recent.add(ts);
                                }
                            }
                            recent.add(nowMs);
                            session.challengeTimestamps.clear();
                            session.challengeTimestamps.addAll(recent);
                            if (recent.size() >= 4) {
                                session.cloudflareLoopDetected = true;
                                session.cloudflareLastStatus = "Navigation loop detected (" + recent.size() + " challenge transitions)";
                                emitDiagLog("Cloudflare", "Navigation loop detected during challenge verification", "error", session);
                            }
                        }
                    } else {
                        emitDiagLog("Navigation", "Navigation started", "info", session);
                    }

                    session.lastUrl = startedUrl;
                    JSObject ev = new JSObject();
                    ev.put("url", startedUrl);
                    ev.put("title", session.lastTitle);
                    ev.put("progress", 12);
                    ev.put("canGoBack", session.canGoBack);
                    ev.put("canGoForward", session.canGoForward);
                    ev.put("isPrivate", session.isPrivate);
                    emitSinkEvent("page_started", session.tabId, ev);
                }
                injectAdShieldAndSniffer(view, embeddedAdShield, true, startedUrl);
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String updatedUrl, boolean isReload) {
                super.doUpdateVisitedHistory(view, updatedUrl, isReload);
                // BUG 1 FIX: NEVER call view.clearHistory() here during Private Mode!
                // Navigation stack (canGoBack/canGoForward) must remain intact per active tab.
                session.canGoBack = view.canGoBack();
                session.canGoForward = view.canGoForward();
                if (updatedUrl != null && !updatedUrl.isEmpty()) {
                    session.lastUrl = updatedUrl;
                    boolean isYtWatch = updatedUrl.contains("youtube.com/watch") || updatedUrl.contains("youtu.be/");
                    if (isYtWatch) {
                        synchronized (session.detectedMedia) {
                            session.detectedMedia.put(updatedUrl, "video/mp4");
                        }
                        JSObject mEv = new JSObject();
                        mEv.put("url", updatedUrl);
                        mEv.put("mimeType", "video/mp4");
                        mEv.put("title", session.lastTitle);
                        emitSinkEvent("media_detected", session.tabId, mEv);
                    }
                    JSObject ev = new JSObject();
                    ev.put("url", updatedUrl);
                    ev.put("title", view.getTitle() != null ? view.getTitle() : session.lastTitle);
                    ev.put("canGoBack", session.canGoBack);
                    ev.put("canGoForward", session.canGoForward);
                    ev.put("isPrivate", session.isPrivate);
                    emitSinkEvent("page_loaded", session.tabId, ev);
                    injectAdShieldAndSniffer(view, embeddedAdShield, false, updatedUrl);
                }
            }

            @Override
            public void onPageFinished(WebView view, String finishedUrl) {
                super.onPageFinished(view, finishedUrl);
                session.lastProgress = 100;
                session.isLoading = false;
                session.canGoBack = view.canGoBack();
                session.canGoForward = view.canGoForward();

                // BUG 1 & BUG 3 FIX: Keep navigation history intact and flush session cookies cleanly.
                if (finishedUrl != null && !finishedUrl.isEmpty()) {
                    session.lastNavFromSearchEngine = isSearchEngineUrl(finishedUrl);
                    if (session.isPrivate || embeddedPrivacyMode) {
                        recordPrivateCookieDomainIfPresent(activity.getApplicationContext(), finishedUrl);
                    } else {
                        recordCookieDomainIfPresent(activity.getApplicationContext(), finishedUrl);
                    }

                    if (cloudflareCompatibilityEnabled) {
                        try {
                            CookieManager cm = CookieManager.getInstance();
                            boolean acceptCookies = cm.acceptCookie();
                            boolean accept3p = cm.acceptThirdPartyCookies(view);
                            if (acceptCookies) {
                                cm.flush();
                            }
                            if (isCloudflareChallengePage(finishedUrl)) {
                                emitDiagLog(
                                    "Cloudflare",
                                    "Cookie configuration checked (1stParty=" + acceptCookies + ", 3rdParty=" + accept3p + ")",
                                    acceptCookies ? "info" : "warning",
                                    session
                                );
                            }
                        } catch (Throwable ignored) {
                        }
                    }

                    if (session.cloudflareChallengeActive && !isCloudflareChallengePage(finishedUrl)) {
                        session.cloudflareChallengeActive = false;
                        session.cloudflareLoopDetected = false;
                        session.cloudflareLastStatus = "Challenge completion suspected";
                        emitDiagLog("Cloudflare", "Challenge completion suspected", "info", session);
                    }

                    session.lastUrl = finishedUrl;
                    String pageTitle = view.getTitle() != null ? view.getTitle() : finishedUrl;
                    session.lastTitle = pageTitle;
                    JSObject ev = new JSObject();
                    ev.put("url", finishedUrl);
                    ev.put("title", pageTitle);
                    ev.put("progress", 100);
                    ev.put("canGoBack", session.canGoBack);
                    ev.put("canGoForward", session.canGoForward);
                    ev.put("isPrivate", session.isPrivate);
                    emitSinkEvent("page_loaded", session.tabId, ev);
                }
                injectAdShieldAndSniffer(view, embeddedAdShield, false, finishedUrl);
            }
        });

        session.webView = wv;
        return wv;
    }

    private static void ensureAttachedToContentRoot(ViewGroup contentRoot, BackgroundAudioWebView wv) {
        if (contentRoot == null || wv == null) return;
        if (wv.getParent() != contentRoot) {
            if (wv.getParent() instanceof ViewGroup) {
                ((ViewGroup) wv.getParent()).removeView(wv);
            }
            contentRoot.addView(wv);
        }
    }

    public static void attachOrUpdateEmbedded(
        final Activity activity,
        final String tabId,
        final String url,
        final boolean adShieldEnabled,
        final boolean desktopMode,
        final boolean privacyMode,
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
        final String resolvedTabId = (tabId != null && !tabId.trim().isEmpty()) ? tabId.trim() : "tab_home";
        embeddedSink = sink;
        embeddedAdShield = adShieldEnabled;
        embeddedDesktopMode = desktopMode;
        embeddedPrivacyMode = privacyMode;
        embeddedActiveTabId = resolvedTabId;
        embeddedActivityRef = new WeakReference<>(activity);
        Context appCtx = activity.getApplicationContext();
        WorkKitDohResolver.ensureLoaded(appCtx);
        WorkKitLocalDohProxy.syncWithDohConfig(appCtx);
        initAdBlockStorageAsync(appCtx);

        mainHandler.post(() -> {
            try {
                ViewGroup contentRoot = activity.findViewById(android.R.id.content);
                if (contentRoot == null) return;

                int[] bounds = computePhysicalBounds(activity, cssX, cssY, cssW, cssH);
                savedPhysX = bounds[0];
                savedPhysY = bounds[1];
                savedPhysW = bounds[2];
                savedPhysH = bounds[3];

                TabSession session = embeddedTabs.get(resolvedTabId);
                boolean freshlyCreated = false;
                if (session == null) {
                    session = new TabSession(resolvedTabId);
                    session.isPrivate = embeddedPrivacyMode;
                    embeddedTabs.put(resolvedTabId, session);
                } else {
                    session.isPrivate = session.isPrivate || embeddedPrivacyMode;
                }
                if (session.webView == null) {
                    freshlyCreated = true;
                    createWebViewForSession(activity, session);
                }
                ensureAttachedToContentRoot(contentRoot, session.webView);
                applyPrivacyPolicy(session.webView, session, session.isPrivate);
                applyEmbeddedLayout(visible);

                String targetUrl = url != null ? url.trim() : "";
                if (!targetUrl.isEmpty()) {
                    targetUrl = normalizeDesktopYouTubeUrl(targetUrl, embeddedDesktopMode);
                    if (freshlyCreated) {
                        synchronized (session.detectedMedia) {
                            session.detectedMedia.clear();
                        }
                        session.lastUrl = targetUrl;
                        session.webView.loadUrl(targetUrl);
                    }
                }
            } catch (Throwable err) {
                if (sink != null) {
                    sink.onError(err.getMessage() != null ? err.getMessage() : "Embedded WebView error");
                }
            }
        });
    }

    public static void switchEmbeddedTab(
        final Activity activity,
        final String tabId,
        final String url,
        final boolean adShieldEnabled,
        final boolean desktopMode,
        final boolean privacyMode,
        final EventSink sink,
        final TabSwitchCallback callback
    ) {
        if (activity == null || activity.isFinishing()) {
            if (callback != null) callback.onSwitched(false, false, url != null ? url : "", "", privacyMode);
            return;
        }
        final String resolvedTabId = (tabId != null && !tabId.trim().isEmpty()) ? tabId.trim() : "tab_home";
        embeddedSink = sink;
        embeddedAdShield = adShieldEnabled;
        embeddedDesktopMode = desktopMode;
        embeddedPrivacyMode = privacyMode;
        embeddedActiveTabId = resolvedTabId;
        embeddedActivityRef = new WeakReference<>(activity);

        mainHandler.post(() -> {
            try {
                ViewGroup contentRoot = activity.findViewById(android.R.id.content);
                if (contentRoot == null) {
                    if (callback != null) callback.onSwitched(false, false, url != null ? url : "", "", privacyMode);
                    return;
                }

                TabSession session = embeddedTabs.get(resolvedTabId);
                boolean freshlyCreated = false;
                if (session == null) {
                    session = new TabSession(resolvedTabId);
                    session.isPrivate = privacyMode;
                    embeddedTabs.put(resolvedTabId, session);
                } else if (privacyMode) {
                    session.isPrivate = true;
                }
                if (session.webView == null) {
                    freshlyCreated = true;
                    createWebViewForSession(activity, session);
                }
                ensureAttachedToContentRoot(contentRoot, session.webView);
                applyUserAgentForMode(session.webView.getSettings(), embeddedDesktopMode);
                applyPrivacyPolicy(session.webView, session, session.isPrivate || privacyMode);
                applyEmbeddedLayout(embeddedVisible);

                String targetUrl = url != null ? url.trim() : "";
                if (freshlyCreated && !targetUrl.isEmpty()) {
                    targetUrl = normalizeDesktopYouTubeUrl(targetUrl, embeddedDesktopMode);
                    synchronized (session.detectedMedia) {
                        session.detectedMedia.clear();
                    }
                    session.hasHadMediaPlay = isYouTubeHost(targetUrl);
                    session.wantedPlaying = false;
                    session.lastUrl = targetUrl;
                    session.webView.loadUrl(targetUrl);
                }

                boolean canBack = session.webView.canGoBack();
                boolean canForward = session.webView.canGoForward();
                session.canGoBack = canBack;
                session.canGoForward = canForward;
                String currentUrl = session.webView.getUrl() != null ? session.webView.getUrl() : session.lastUrl;
                String currentTitle = session.webView.getTitle() != null ? session.webView.getTitle() : session.lastTitle;
                if (callback != null) {
                    callback.onSwitched(canBack, canForward, currentUrl, currentTitle, session.isPrivate);
                }
            } catch (Throwable err) {
                if (callback != null) {
                    callback.onSwitched(false, false, url != null ? url : "", "", privacyMode);
                }
            }
        });
    }

    private static void wipeWebViewSessionStorage(BackgroundAudioWebView wv, boolean clearPrivateStorage) {
        if (wv == null) return;
        try {
            wv.stopLoading();
            if (clearPrivateStorage) {
                wv.evaluateJavascript(
                    "(function(){try{if(window.caches&&caches.keys){caches.keys().then(function(ks){ks.forEach(function(k){caches.delete(k);});});}" +
                    "if(window.indexedDB&&indexedDB.databases){indexedDB.databases().then(function(dbs){dbs.forEach(function(d){if(d.name)indexedDB.deleteDatabase(d.name);});});}" +
                    "if(navigator.serviceWorker&&navigator.serviceWorker.getRegistrations){navigator.serviceWorker.getRegistrations().then(function(rs){rs.forEach(function(r){r.unregister();});});}}catch(e){}})();",
                    null
                );
                wv.clearHistory();
                wv.clearFormData();
                wv.clearCache(true);
            }
            wv.loadUrl("about:blank");
            if (wv.getParent() instanceof ViewGroup) {
                ((ViewGroup) wv.getParent()).removeView(wv);
            }
            wv.destroy();
        } catch (Throwable ignored) {
        }
    }

    private static int countRemainingPrivateTabs() {
        int count = 0;
        for (TabSession s : embeddedTabs.values()) {
            if (s.isPrivate) count++;
        }
        return count;
    }

    public static int cleanupPrivateSessionCookiesAndStorage(Context ctx, boolean strictAllSiteData) {
        int clearedCount = 0;
        try {
            CookieManager cm = CookieManager.getInstance();
            if (strictAllSiteData || "strict-all-site-data".equals(privateSessionPolicy)) {
                cm.removeAllCookies(null);
                cm.flush();
                try {
                    WebStorage.getInstance().deleteAllData();
                } catch (Throwable ignored) {
                }
                if (ctx != null) {
                    saveTrackedCookieDomains(ctx, new HashSet<>());
                }
                clearedCount = Math.max(1, privateSessionCookieDomains.size());
                privateSessionCookieDomains.clear();
                return clearedCount;
            }

            Set<String> normalDomains = ctx != null ? loadTrackedCookieDomains(ctx) : Collections.emptySet();
            for (String host : new ArrayList<>(privateSessionCookieDomains)) {
                if (host == null || host.isEmpty()) continue;
                // Preserve domains already used in normal sessions unless strict policy was chosen.
                if (normalDomains.contains(host)) {
                    continue;
                }
                clearBrowserCookies(ctx, host);
                try {
                    WebStorage.getInstance().deleteOrigin("https://" + host);
                    WebStorage.getInstance().deleteOrigin("http://" + host);
                } catch (Throwable ignored) {
                }
                clearedCount++;
            }
            cm.flush();
            privateSessionCookieDomains.clear();
        } catch (Throwable ignored) {
        }
        return clearedCount;
    }

    public static void closeEmbeddedTab(final String tabId) {
        if (tabId == null || tabId.trim().isEmpty()) return;
        final String resolvedId = tabId.trim();
        mainHandler.post(() -> {
            TabSession removed = embeddedTabs.remove(resolvedId);
            if (removed == null) return;
            boolean wasPrivate = removed.isPrivate || embeddedPrivacyMode;
            removed.videoPlaying = false;
            removed.wantedPlaying = false;
            removed.hasHadMediaPlay = false;
            MainActivity.keepWebViewActiveInBackground = shouldKeepBackgroundPlayback();
            BackgroundAudioWebView wv = removed.webView;
            removed.webView = null;
            wipeWebViewSessionStorage(wv, wasPrivate);

            if (wasPrivate && countRemainingPrivateTabs() == 0 && !embeddedPrivacyMode) {
                Activity act = embeddedActivityRef.get();
                cleanupPrivateSessionCookiesAndStorage(act != null ? act.getApplicationContext() : null, false);
                emitDiagLog("Privacy", "Private session closed and ephemeral session storage cleaned up", "info", null);
            }
        });
    }

    public static int closePrivateSession(Context ctx, List<String> privateTabIds, boolean strictAllSiteData) {
        mainHandler.post(() -> {
            if (privateTabIds != null) {
                for (String id : privateTabIds) {
                    if (id == null || id.trim().isEmpty()) continue;
                    TabSession removed = embeddedTabs.remove(id.trim());
                    if (removed != null) {
                        removed.videoPlaying = false;
                        removed.wantedPlaying = false;
                        removed.hasHadMediaPlay = false;
                        BackgroundAudioWebView wv = removed.webView;
                        removed.webView = null;
                        wipeWebViewSessionStorage(wv, true);
                    }
                }
            }
            for (TabSession s : embeddedTabs.values()) {
                if (s.isPrivate) {
                    s.isPrivate = false;
                    if (s.webView != null) {
                        try {
                            s.webView.clearHistory();
                            s.webView.clearFormData();
                            s.webView.clearCache(true);
                        } catch (Throwable ignored) {
                        }
                        applyPrivacyPolicy(s.webView, s, false);
                    }
                }
            }
            MainActivity.keepWebViewActiveInBackground = shouldKeepBackgroundPlayback();
        });
        int cleared = cleanupPrivateSessionCookiesAndStorage(ctx, strictAllSiteData);
        emitDiagLog("Privacy", "Private session cleanup completed (" + cleared + " private domain(s))", "info", null);
        return cleared;
    }

    private static void applyEmbeddedLayout(boolean visible) {
        embeddedVisible = visible;
        TabSession activeSession = getActiveSession();

        for (TabSession s : embeddedTabs.values()) {
            BackgroundAudioWebView wv = s.webView;
            if (wv == null) continue;
            boolean isActive = (s == activeSession);

            if (isActive) {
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
                } else if (visible) {
                    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(savedPhysW, savedPhysH);
                    lp.leftMargin = savedPhysX;
                    lp.topMargin = savedPhysY;
                    wv.setLayoutParams(lp);
                    wv.setAlpha(1f);
                    wv.setVisibility(View.VISIBLE);
                    wv.bringToFront();
                } else if (shouldKeepBackgroundPlaybackForSession(s)) {
                    FrameLayout.LayoutParams tiny = new FrameLayout.LayoutParams(1, 1);
                    tiny.leftMargin = -10;
                    tiny.topMargin = -10;
                    wv.setLayoutParams(tiny);
                    wv.setAlpha(0.01f);
                    wv.setVisibility(View.VISIBLE);
                } else {
                    wv.setVisibility(View.GONE);
                }
            } else {
                if (MainActivity.isActivityInBackground && shouldKeepBackgroundPlaybackForSession(s)) {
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
        }

        if (embeddedFullscreenContainer != null && embeddedFullscreenContainer.getParent() != null) {
            embeddedFullscreenContainer.bringToFront();
        }
    }

    public static void navigateEmbedded(final String rawUrl, final String tabId) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        mainHandler.post(() -> {
            String resolvedTabId = (tabId != null && !tabId.trim().isEmpty()) ? tabId.trim() : embeddedActiveTabId;
            TabSession session = embeddedTabs.get(resolvedTabId);
            if (session == null) {
                Activity act = embeddedActivityRef.get();
                ViewGroup contentRoot = act != null ? act.findViewById(android.R.id.content) : null;
                if (act != null && contentRoot != null) {
                    session = new TabSession(resolvedTabId);
                    embeddedTabs.put(resolvedTabId, session);
                    createWebViewForSession(act, session);
                    ensureAttachedToContentRoot(contentRoot, session.webView);
                    embeddedActiveTabId = resolvedTabId;
                    applyEmbeddedLayout(embeddedVisible);
                } else {
                    session = getActiveSession();
                }
            }
            if (session == null || session.webView == null) return;

            String target = rawUrl.trim();
            if (embeddedAdShield) {
                String blockedScheme = getBlockedIntentScheme(target);
                if (blockedScheme != null) {
                    JSObject ev = new JSObject();
                    ev.put("detail", blockedScheme);
                    ev.put("url", target);
                    emitSinkEvent("blocked_intent", session.tabId, ev);
                    return;
                }
            }
            target = normalizeDesktopYouTubeUrl(target, embeddedDesktopMode);
            synchronized (session.detectedMedia) {
                session.detectedMedia.clear();
            }
            session.hasHadMediaPlay = isYouTubeHost(target);
            session.wantedPlaying = false;
            session.activeRedirectHops = 0;
            session.lastRedirectAtMs = 0L;
            session.lastUserGestureAtMs = System.currentTimeMillis();
            session.lastNavFromSearchEngine = isSearchEngineUrl(target);
            session.lastUrl = target;
            session.webView.loadUrl(target);
        });
    }

    public static void setEmbeddedDesktopMode(final boolean desktopMode, final boolean isManual) {
        if (isManual) {
            embeddedDesktopManualOverride = true;
        }
        embeddedDesktopMode = desktopMode;
        mainHandler.post(() -> {
            for (TabSession s : embeddedTabs.values()) {
                if (s.webView != null) {
                    applyUserAgentForMode(s.webView.getSettings(), desktopMode);
                }
            }
            TabSession active = getActiveSession();
            if (active == null || active.webView == null) return;
            WebView wv = active.webView;
            String current = wv.getUrl() != null ? wv.getUrl() : active.lastUrl;
            if (isYouTubeHost(current)) {
                String nextUrl = desktopMode
                    ? normalizeDesktopYouTubeUrl(current, true)
                    : current.replace("://www.youtube.com", "://m.youtube.com");
                active.lastUrl = nextUrl;
                wv.loadUrl(nextUrl);
            } else {
                wv.reload();
            }
        });
    }

    public static boolean isEmbeddedFullscreenActive() {
        return embeddedCustomView != null && embeddedFullscreenContainer != null;
    }

    @SuppressWarnings("deprecation")
    private static void enterEmbeddedFullscreen(
        Activity activity,
        View view,
        WebChromeClient.CustomViewCallback callback
    ) {
        if (activity == null || activity.isFinishing()) {
            if (callback != null) callback.onCustomViewHidden();
            return;
        }
        if (embeddedCustomView != null) {
            exitEmbeddedFullscreenInternal(true);
        }
        ViewGroup contentRoot = activity.findViewById(android.R.id.content);
        if (contentRoot == null) {
            if (callback != null) callback.onCustomViewHidden();
            return;
        }

        savedRequestedOrientation = activity.getRequestedOrientation();
        View decor = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
        if (decor != null) {
            savedSystemUiVisibility = decor.getSystemUiVisibility();
        }

        FrameLayout container = new FrameLayout(activity);
        container.setBackgroundColor(Color.BLACK);
        container.setClickable(true);
        container.setFocusable(true);
        container.setKeepScreenOn(true);
        container.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));

        embeddedFullscreenContainer = container;
        embeddedCustomView = view;
        embeddedCustomViewCallback = callback;

        contentRoot.addView(container, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
        container.bringToFront();

        try {
            if (Build.VERSION.SDK_INT >= 30 && activity.getWindow() != null) {
                WindowInsetsController controller = activity.getWindow().getInsetsController();
                if (controller != null) {
                    controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    );
                }
            } else if (decor != null) {
                decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN |
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                );
            }
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);
        } catch (Throwable ignored) {
        }

        JSObject ev = new JSObject();
        ev.put("inFullscreen", true);
        emitSinkEvent("fullscreen_changed", ev);
    }

    @SuppressWarnings("deprecation")
    private static boolean exitEmbeddedFullscreenInternal(boolean notifyCallback) {
        FrameLayout container = embeddedFullscreenContainer;
        View customView = embeddedCustomView;
        WebChromeClient.CustomViewCallback cb = embeddedCustomViewCallback;

        if (container == null && customView == null && cb == null) {
            return false;
        }

        embeddedFullscreenContainer = null;
        embeddedCustomView = null;
        embeddedCustomViewCallback = null;

        if (container != null) {
            try {
                container.removeAllViews();
                if (container.getParent() instanceof ViewGroup) {
                    ((ViewGroup) container.getParent()).removeView(container);
                }
            } catch (Throwable ignored) {
            }
        }

        if (notifyCallback && cb != null) {
            try {
                cb.onCustomViewHidden();
            } catch (Throwable ignored) {
            }
        }

        Activity act = embeddedActivityRef.get();
        if (act != null && !act.isFinishing()) {
            try {
                if (Build.VERSION.SDK_INT >= 30 && act.getWindow() != null) {
                    WindowInsetsController controller = act.getWindow().getInsetsController();
                    if (controller != null) {
                        controller.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    }
                } else if (act.getWindow() != null) {
                    act.getWindow().getDecorView().setSystemUiVisibility(savedSystemUiVisibility);
                }
                act.setRequestedOrientation(savedRequestedOrientation);
            } catch (Throwable ignored) {
            }
        }

        applyEmbeddedLayout(embeddedVisible);
        JSObject ev = new JSObject();
        ev.put("inFullscreen", false);
        emitSinkEvent("fullscreen_changed", ev);
        return true;
    }

    public static boolean exitEmbeddedFullscreen() {
        if (!isEmbeddedFullscreenActive()) {
            return false;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return exitEmbeddedFullscreenInternal(true);
        }
        mainHandler.post(() -> exitEmbeddedFullscreenInternal(true));
        return true;
    }

    public static boolean goBackEmbeddedNow(String tabId) {
        TabSession session = getSessionById(tabId);
        if (session != null && session.webView != null && session.webView.canGoBack()) {
            session.webView.goBack();
            session.canGoBack = session.webView.canGoBack();
            session.canGoForward = session.webView.canGoForward();
            return true;
        }
        return false;
    }

    public static boolean canGoBackEmbeddedNow(String tabId) {
        TabSession session = getSessionById(tabId);
        return session != null && session.webView != null && session.webView.canGoBack();
    }

    public static boolean canGoForwardEmbeddedNow(String tabId) {
        TabSession session = getSessionById(tabId);
        return session != null && session.webView != null && session.webView.canGoForward();
    }

    public static void goBackEmbedded(String tabId) {
        mainHandler.post(() -> goBackEmbeddedNow(tabId));
    }

    public static boolean goForwardEmbeddedNow(String tabId) {
        TabSession session = getSessionById(tabId);
        if (session != null && session.webView != null && session.webView.canGoForward()) {
            session.webView.goForward();
            session.canGoBack = session.webView.canGoBack();
            session.canGoForward = session.webView.canGoForward();
            return true;
        }
        return false;
    }

    public static void goForwardEmbedded(String tabId) {
        mainHandler.post(() -> goForwardEmbeddedNow(tabId));
    }

    public static void reloadEmbedded(String tabId) {
        mainHandler.post(() -> {
            TabSession session = getSessionById(tabId);
            if (session != null && session.webView != null) {
                session.cloudflareLoopDetected = false;
                session.challengeTimestamps.clear();
                session.webView.reload();
            }
        });
    }

    public static void stopEmbedded(String tabId) {
        mainHandler.post(() -> {
            TabSession session = getSessionById(tabId);
            if (session != null && session.webView != null) {
                session.webView.stopLoading();
                session.isLoading = false;
                session.lastProgress = 100;
                JSObject ev = new JSObject();
                ev.put("progress", 100);
                ev.put("url", session.webView.getUrl() != null ? session.webView.getUrl() : session.lastUrl);
                ev.put("canGoBack", session.webView.canGoBack());
                ev.put("canGoForward", session.webView.canGoForward());
                ev.put("isPrivate", session.isPrivate);
                emitSinkEvent("page_progress", session.tabId, ev);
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
            for (TabSession s : embeddedTabs.values()) {
                if (s.webView != null) {
                    injectAdShieldAndSniffer(s.webView, enabled, false, s.lastUrl);
                }
            }
        });
    }

    public static void setEmbeddedBrowserConfig(
        final boolean popupProtection,
        final String popupMode,
        final boolean duplicateTabProtection,
        final boolean cloudflareCompat,
        final boolean cloudflareException,
        final String privPolicy,
        final boolean diagLogging
    ) {
        popupProtectionEnabled = popupProtection;
        popupHandlingMode = popupMode != null && !popupMode.isEmpty() ? popupMode : "block-suspicious";
        duplicateTabProtectionEnabled = duplicateTabProtection;
        cloudflareCompatibilityEnabled = cloudflareCompat;
        cloudflareChallengeExceptionEnabled = cloudflareException;
        privateSessionPolicy = privPolicy != null && !privPolicy.isEmpty() ? privPolicy : "session-domains";
        diagnosticLoggingEnabled = diagLogging;
        mainHandler.post(() -> {
            for (TabSession s : embeddedTabs.values()) {
                if (s.webView != null) {
                    applyPrivacyPolicy(s.webView, s, s.isPrivate || embeddedPrivacyMode);
                }
            }
        });
    }

    public static void setAdBlockAdvancedConfig(
        final boolean adBlocking,
        final boolean trackerBlocking,
        final boolean strictTracking,
        final boolean cosmeticFiltering,
        final boolean smartScoring,
        final boolean adSpyglassProtection,
        final boolean notificationPromptGuard,
        final String redirectLevel,
        final boolean diagnosticMode
    ) {
        adBlockingEnabled = adBlocking;
        trackerBlockingEnabled = trackerBlocking;
        strictTrackingProtection = strictTracking;
        cosmeticFilteringEnabled = cosmeticFiltering;
        smartScoringEnabled = smartScoring;
        adSpyglassProtectionEnabled = adSpyglassProtection;
        notificationPromptGuardEnabled = notificationPromptGuard;
        redirectProtectionLevel = (redirectLevel != null && !redirectLevel.isEmpty()) ? redirectLevel : "balanced";
        adBlockDiagnosticMode = diagnosticMode;
    }

    private static File getAdBlockStorageDir(Context ctx) {
        File dir = new File(ctx.getFilesDir(), ADBLOCK_STORAGE_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    private static Set<String> normalizeDomainSet(List<String> raw, boolean stripWww) {
        Set<String> out = new HashSet<>();
        if (raw == null) return out;
        for (String d : raw) {
            if (d == null) continue;
            String clean = d.trim().toLowerCase(Locale.US);
            if (clean.isEmpty()) continue;
            if (stripWww && clean.startsWith("www.")) {
                clean = clean.substring(4);
            }
            out.add(clean);
        }
        return out;
    }

    private static List<String> normalizePatternList(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String p : raw) {
            if (p == null) continue;
            String clean = p.trim();
            if (!clean.isEmpty()) {
                out.add(clean);
            }
        }
        return out;
    }

    private static JSONArray toJsonArray(Collection<String> values) {
        JSONArray arr = new JSONArray();
        for (String v : values) {
            arr.put(v);
        }
        return arr;
    }

    private static List<String> fromJsonArray(JSONArray arr) {
        List<String> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            String val = arr.optString(i, "").trim();
            if (!val.isEmpty()) {
                out.add(val);
            }
        }
        return out;
    }

    private static String readFileUtf8(File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            int total = 0;
            final int MAX_BYTES = 12 * 1024 * 1024;
            while ((n = fis.read(buf)) != -1) {
                total += n;
                if (total > MAX_BYTES) {
                    throw new Exception("Stored AdBlock rule file exceeds safety limit");
                }
                baos.write(buf, 0, n);
            }
            return baos.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void persistAdBlockSnapshotAtomic(
        Context ctx,
        NativeAdBlockSnapshot snap,
        String domScript
    ) throws Exception {
        if (ctx == null) return;
        File dir = getAdBlockStorageDir(ctx);
        File tmpFile = new File(dir, ADBLOCK_RULES_TMP_FILE);
        File activeFile = new File(dir, ADBLOCK_RULES_FILE);

        JSONObject root = new JSONObject();
        root.put("version", 1);
        root.put("updatedAtMs", System.currentTimeMillis());
        root.put("blockedAdDomains", toJsonArray(snap.blockedAdDomains));
        root.put("blockedTrackerDomains", toJsonArray(snap.blockedTrackerDomains));
        root.put("exceptionDomains", toJsonArray(snap.exceptionDomains));
        root.put("perSiteExceptions", toJsonArray(snap.perSiteExceptions));
        root.put("urlPatterns", toJsonArray(snap.urlPatterns));
        root.put("importantPatterns", toJsonArray(snap.importantPatterns));
        if (domScript != null) {
            root.put("domShieldScript", domScript);
        }

        byte[] payload = root.toString().getBytes(StandardCharsets.UTF_8);
        if (payload.length == 0) {
            throw new Exception("Serialized AdBlock snapshot is empty");
        }

        try (FileOutputStream fos = new FileOutputStream(tmpFile, false)) {
            fos.write(payload);
            fos.flush();
            try {
                fos.getFD().sync();
            } catch (Throwable ignored) {
            }
        }

        if (!tmpFile.exists() || tmpFile.length() == 0) {
            tmpFile.delete();
            throw new Exception("Temporary AdBlock snapshot validation failed");
        }

        if (!tmpFile.renameTo(activeFile)) {
            if (activeFile.exists() && !activeFile.delete()) {
                tmpFile.delete();
                throw new Exception("Unable to replace active AdBlock rule file");
            }
            if (!tmpFile.renameTo(activeFile)) {
                tmpFile.delete();
                throw new Exception("Atomic rename of AdBlock rule file failed");
            }
        }
    }

    public static void initAdBlockStorageAsync(final Context ctx) {
        if (ctx == null || adBlockStorageInitialized) return;
        adBlockStorageInitialized = true;
        final Context appCtx = ctx.getApplicationContext();
        adBlockIoExecutor.execute(() -> {
            try {
                File dir = getAdBlockStorageDir(appCtx);
                File tmpFile = new File(dir, ADBLOCK_RULES_TMP_FILE);
                if (tmpFile.exists()) {
                    Log.w(LOG_TAG, "Discarding incomplete temporary AdBlock rule file from previous session.");
                    tmpFile.delete();
                }
                File activeFile = new File(dir, ADBLOCK_RULES_FILE);
                if (!activeFile.exists() || activeFile.length() == 0) {
                    return;
                }
                try {
                    String raw = readFileUtf8(activeFile);
                    JSONObject obj = new JSONObject(raw);
                    if (obj.optInt("version", 0) < 1) {
                        throw new Exception("Invalid AdBlock snapshot version");
                    }
                    NativeAdBlockSnapshot loaded = new NativeAdBlockSnapshot(
                        normalizeDomainSet(fromJsonArray(obj.optJSONArray("blockedAdDomains")), false),
                        normalizeDomainSet(fromJsonArray(obj.optJSONArray("blockedTrackerDomains")), false),
                        normalizeDomainSet(fromJsonArray(obj.optJSONArray("exceptionDomains")), false),
                        normalizeDomainSet(fromJsonArray(obj.optJSONArray("perSiteExceptions")), true),
                        normalizePatternList(fromJsonArray(obj.optJSONArray("urlPatterns"))),
                        normalizePatternList(fromJsonArray(obj.optJSONArray("importantPatterns")))
                    );
                    String domScript = obj.optString("domShieldScript", "");
                    activeAdBlockSnapshot = loaded;
                    if (!domScript.trim().isEmpty()) {
                        syncedDomShieldScript = domScript;
                    }
                } catch (Throwable corruptErr) {
                    Log.w(LOG_TAG, "Corrupted AdBlock cache detected; clearing and falling back to built-in rules.", corruptErr);
                    activeFile.delete();
                    activeAdBlockSnapshot = NativeAdBlockSnapshot.EMPTY;
                    JSObject ev = new JSObject();
                    ev.put("detail", "Cache filter AdBlock rusak terdeteksi & dibersihkan. Memakai aturan bawaan yang aman.");
                    emitSinkEvent("adblock_recovered", ev);
                }
            } catch (Throwable ignored) {
            }
        });
    }

    public static void syncAdBlockRulesAsync(
        final Context ctx,
        final List<String> blockedDomains,
        final List<String> trackerDomains,
        final List<String> exceptionDomains,
        final List<String> urlPatterns,
        final List<String> importantPatterns,
        final List<String> perSiteExceptions,
        final String domShieldScript,
        final AdBlockSyncCallback callback
    ) {
        if (!adBlockSyncBusy.compareAndSet(false, true)) {
            if (callback != null) {
                callback.onComplete(activeAdBlockSnapshot.totalRuleCount(), true, null);
            }
            return;
        }
        final Context appCtx = ctx != null ? ctx.getApplicationContext() : null;
        adBlockIoExecutor.execute(() -> {
            try {
                NativeAdBlockSnapshot nextSnap = new NativeAdBlockSnapshot(
                    normalizeDomainSet(blockedDomains, false),
                    normalizeDomainSet(trackerDomains, false),
                    normalizeDomainSet(exceptionDomains, false),
                    normalizeDomainSet(perSiteExceptions, true),
                    normalizePatternList(urlPatterns),
                    normalizePatternList(importantPatterns)
                );
                String nextDomScript = (domShieldScript != null && !domShieldScript.trim().isEmpty())
                    ? domShieldScript
                    : syncedDomShieldScript;

                if (appCtx != null) {
                    try {
                        persistAdBlockSnapshotAtomic(appCtx, nextSnap, nextDomScript);
                    } catch (Throwable persistErr) {
                        Log.w(LOG_TAG, "Atomic persistence of AdBlock rules failed; keeping previous on-disk copy.", persistErr);
                    }
                }

                activeAdBlockSnapshot = nextSnap;
                if (domShieldScript != null && !domShieldScript.trim().isEmpty()) {
                    syncedDomShieldScript = domShieldScript;
                }

                final int total = nextSnap.totalRuleCount();
                mainHandler.post(() -> {
                    TabSession active = getActiveSession();
                    if (active != null && active.webView != null) {
                        injectAdShieldAndSniffer(active.webView, embeddedAdShield, false, active.lastUrl);
                    }
                });
                if (callback != null) {
                    callback.onComplete(total, false, null);
                }
            } catch (Throwable err) {
                Log.e(LOG_TAG, "AdBlock rule sync failed; keeping previous active snapshot.", err);
                if (callback != null) {
                    callback.onComplete(
                        activeAdBlockSnapshot.totalRuleCount(),
                        false,
                        err.getMessage() != null ? err.getMessage() : "AdBlock sync failed"
                    );
                }
            } finally {
                adBlockSyncBusy.set(false);
            }
        });
    }

    public static int syncAdBlockRules(
        final List<String> blockedDomains,
        final List<String> trackerDomains,
        final List<String> exceptionDomains,
        final List<String> urlPatterns,
        final List<String> importantPatterns,
        final List<String> perSiteExceptions,
        final String domShieldScript
    ) {
        NativeAdBlockSnapshot nextSnap = new NativeAdBlockSnapshot(
            normalizeDomainSet(blockedDomains, false),
            normalizeDomainSet(trackerDomains, false),
            normalizeDomainSet(exceptionDomains, false),
            normalizeDomainSet(perSiteExceptions, true),
            normalizePatternList(urlPatterns),
            normalizePatternList(importantPatterns)
        );
        activeAdBlockSnapshot = nextSnap;
        if (domShieldScript != null && !domShieldScript.trim().isEmpty()) {
            syncedDomShieldScript = domShieldScript;
        }
        mainHandler.post(() -> {
            TabSession active = getActiveSession();
            if (active != null && active.webView != null) {
                injectAdShieldAndSniffer(active.webView, embeddedAdShield, false, active.lastUrl);
            }
        });
        return nextSnap.totalRuleCount();
    }

    public static void clearAdBlockRuntimeState(final String tabId) {
        mainHandler.post(() -> {
            if (tabId != null && !tabId.trim().isEmpty()) {
                TabSession s = embeddedTabs.get(tabId.trim());
                if (s != null) {
                    s.activeRedirectHops = 0;
                    s.recentPopupTimestamps.clear();
                }
            } else {
                for (TabSession s : embeddedTabs.values()) {
                    s.activeRedirectHops = 0;
                    s.recentPopupTimestamps.clear();
                }
            }
        });
    }

    public static void setPipFullScreenMode(final boolean inPip) {
        embeddedInPip = inPip;
        mainHandler.post(() -> {
            applyEmbeddedLayout(embeddedVisible);
            TabSession active = getActiveSession();
            if (active != null && active.webView != null) {
                String js = inPip
                    ? "(function(){try{var s=document.getElementById('wb-pip-fs-css')||document.createElement('style');s.id='wb-pip-fs-css';s.textContent='html,body{overflow:hidden!important;background:#000!important;}video,.html5-video-player,#movie_player{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;z-index:2147483647!important;object-fit:contain!important;}';(document.head||document.documentElement).appendChild(s);}catch(e){}})();"
                    : "(function(){try{var s=document.getElementById('wb-pip-fs-css');if(s)s.remove();}catch(e){}})();";
                active.webView.evaluateJavascript(js, null);
            }
        });
    }

    public static void resumeEmbeddedInBackground() {
        mainHandler.post(() -> {
            for (TabSession s : embeddedTabs.values()) {
                BackgroundAudioWebView wv = s.webView;
                if (wv == null) continue;
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
                    }
                    wv.onResume();
                    wv.resumeTimers();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public static void enforceBackgroundPlaybackGuard() {
        mainHandler.post(() -> {
            for (TabSession s : embeddedTabs.values()) {
                BackgroundAudioWebView wv = s.webView;
                if (wv == null || !s.wantedPlaying) continue;
                try {
                    wv.onResume();
                    wv.resumeTimers();
                    wv.evaluateJavascript(
                        "(function(){try{document.querySelectorAll('video,audio').forEach(function(v){if((v.currentSrc||v.src)&&v.paused&&!v.ended){v.play().catch(function(){});}});}catch(e){}})();",
                        null
                    );
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public static void controlEmbeddedMedia(final String action) {
        mainHandler.post(() -> {
            TabSession target = null;
            for (TabSession s : embeddedTabs.values()) {
                if (s.videoPlaying || s.wantedPlaying) {
                    target = s;
                    break;
                }
            }
            if (target == null) {
                target = getActiveSession();
            }
            if (target == null || target.webView == null || action == null) return;
            String js;
            if ("play".equals(action)) {
                target.wantedPlaying = true;
                js = "(function(){var list=document.querySelectorAll('video,audio');for(var i=0;i<list.length;i++){var v=list[i];if(v.currentSrc||v.src){v.play().catch(function(){});return;}}var f=list[0];if(f)f.play().catch(function(){});})();";
            } else if ("pause".equals(action)) {
                target.wantedPlaying = false;
                js = "(function(){document.querySelectorAll('video,audio').forEach(function(v){v.pause();});})();";
            } else if ("next".equals(action)) {
                js = "(function(){var n=document.querySelector('.ytp-next-button,a[aria-label*=\"Next\"],button[aria-label*=\"Next\"]');if(n)n.click();})();";
            } else {
                target.wantedPlaying = false;
                js = "(function(){document.querySelectorAll('video,audio').forEach(function(v){v.pause();});})();";
            }
            target.webView.evaluateJavascript(js, null);
        });
    }

    public static void closeEmbedded() {
        mainHandler.post(() -> {
            exitEmbeddedFullscreenInternal(true);
            embeddedInPip = false;
            embeddedVisible = false;
            embeddedDesktopManualOverride = false;
            MainActivity.keepWebViewActiveInBackground = false;
            Activity act = embeddedActivityRef.get();
            if (act instanceof MainActivity) {
                ((MainActivity) act).updatePipAutoEnter(false);
            }
            if (act != null) {
                WorkKitForegroundService.stopMediaPlayback(act.getApplicationContext());
            }
            boolean hadPrivateTabs = embeddedPrivacyMode || countRemainingPrivateTabs() > 0;
            List<TabSession> all = new ArrayList<>(embeddedTabs.values());
            embeddedTabs.clear();
            for (TabSession s : all) {
                s.videoPlaying = false;
                s.hasHadMediaPlay = false;
                s.wantedPlaying = false;
                if (s.isPrivate) hadPrivateTabs = true;
                BackgroundAudioWebView wv = s.webView;
                s.webView = null;
                wipeWebViewSessionStorage(wv, s.isPrivate || embeddedPrivacyMode);
            }
            if (hadPrivateTabs && act != null) {
                cleanupPrivateSessionCookiesAndStorage(act.getApplicationContext(), false);
            }
        });
    }

    private static void applyPrivacyPolicy(WebView wv, TabSession session, boolean privacyMode) {
        try {
            if (session != null) {
                session.isPrivate = privacyMode;
            }
            CookieManager cm = CookieManager.getInstance();
            // BUG 1 & BUG 3 FIX: Keep cookies active during active browsing sessions so auth & Cloudflare
            // verification (cf_clearance + Turnstile) function properly in both Normal & Private tabs.
            // Private session cookies are cleaned up on private session end.
            cm.setAcceptCookie(true);
            if (wv != null) {
                cm.setAcceptThirdPartyCookies(wv, cloudflareCompatibilityEnabled);
                WebSettings ws = wv.getSettings();
                ws.setSaveFormData(!privacyMode);
                ws.setCacheMode(WebSettings.LOAD_DEFAULT);
                ws.setJavaScriptEnabled(true);
                ws.setDomStorageEnabled(true);
                ws.setDatabaseEnabled(true);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void setEmbeddedPrivacyMode(final boolean privacyMode) {
        boolean wasPrivate = embeddedPrivacyMode;
        embeddedPrivacyMode = privacyMode;
        mainHandler.post(() -> {
            if (embeddedTabs.isEmpty()) {
                try {
                    CookieManager.getInstance().setAcceptCookie(true);
                } catch (Throwable ignored) {
                }
                if (!privacyMode && wasPrivate) {
                    Activity act = embeddedActivityRef.get();
                    cleanupPrivateSessionCookiesAndStorage(
                        act != null ? act.getApplicationContext() : null,
                        false
                    );
                }
                return;
            }
            for (TabSession s : embeddedTabs.values()) {
                WebView wv = s.webView;
                s.isPrivate = privacyMode;
                if (wv != null) {
                    applyPrivacyPolicy(wv, s, privacyMode);
                    if (!privacyMode && wasPrivate) {
                        try {
                            wv.clearHistory();
                            wv.clearFormData();
                            wv.clearCache(true);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
            if (!privacyMode && wasPrivate) {
                Activity act = embeddedActivityRef.get();
                cleanupPrivateSessionCookiesAndStorage(
                    act != null ? act.getApplicationContext() : null,
                    false
                );
            }
        });
    }

    private static String extractDomainHost(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        String candidate = raw.trim();
        if (!candidate.contains("://")) {
            candidate = "https://" + candidate;
        }
        try {
            String host = Uri.parse(candidate).getHost();
            return host != null ? host.toLowerCase(Locale.US).trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static Set<String> loadTrackedCookieDomains(Context ctx) {
        Set<String> out = new HashSet<>();
        if (ctx == null) return out;
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREFS_COOKIE_DOMAINS, Context.MODE_PRIVATE);
            String csv = sp.getString(KEY_COOKIE_DOMAINS, "");
            if (csv != null && !csv.isEmpty()) {
                for (String part : csv.split(",")) {
                    String clean = part.trim().toLowerCase(Locale.US);
                    if (!clean.isEmpty()) out.add(clean);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void saveTrackedCookieDomains(Context ctx, Set<String> domains) {
        if (ctx == null) return;
        try {
            StringBuilder sb = new StringBuilder();
            for (String d : domains) {
                if (d == null || d.trim().isEmpty()) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(d.trim().toLowerCase(Locale.US));
            }
            ctx.getApplicationContext()
                .getSharedPreferences(PREFS_COOKIE_DOMAINS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_COOKIE_DOMAINS, sb.toString())
                .apply();
        } catch (Throwable ignored) {
        }
    }

    private static void recordPrivateCookieDomainIfPresent(Context ctx, String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return;
        String host = extractDomainHost(rawUrl);
        if (host.isEmpty()) return;
        try {
            String cookieStr = CookieManager.getInstance().getCookie("https://" + host);
            if (cookieStr == null || cookieStr.trim().isEmpty()) {
                cookieStr = CookieManager.getInstance().getCookie(rawUrl);
            }
            if (cookieStr != null && !cookieStr.trim().isEmpty()) {
                Set<String> normalTracked = ctx != null ? loadTrackedCookieDomains(ctx) : Collections.emptySet();
                if (!normalTracked.contains(host)) {
                    privateSessionCookieDomains.add(host);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void recordCookieDomainIfPresent(Context ctx, String rawUrl) {
        if (ctx == null || rawUrl == null || rawUrl.isEmpty() || embeddedPrivacyMode) return;
        String host = extractDomainHost(rawUrl);
        if (host.isEmpty()) return;
        try {
            String cookieStr = CookieManager.getInstance().getCookie("https://" + host);
            if (cookieStr == null || cookieStr.trim().isEmpty()) {
                cookieStr = CookieManager.getInstance().getCookie(rawUrl);
            }
            if (cookieStr != null && !cookieStr.trim().isEmpty()) {
                Set<String> current = loadTrackedCookieDomains(ctx);
                if (current.add(host)) {
                    saveTrackedCookieDomains(ctx, current);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static JSObject getBrowserDiagnostics(Context ctx, String tabId) {
        JSObject ret = new JSObject();
        TabSession session = getSessionById(tabId);
        WebView wv = session != null ? session.webView : null;

        String webViewVersion = "Android WebView";
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PackageInfo pkg = WebView.getCurrentWebViewPackage();
                if (pkg != null) {
                    webViewVersion = (pkg.packageName != null ? pkg.packageName : "WebView") + " " +
                        (pkg.versionName != null ? pkg.versionName : "");
                }
            } else if (ctx != null) {
                PackageInfo pkg = ctx.getPackageManager().getPackageInfo("com.google.android.webview", 0);
                if (pkg != null && pkg.versionName != null) {
                    webViewVersion = "com.google.android.webview " + pkg.versionName;
                }
            }
        } catch (Throwable ignored) {
        }

        String expectedUa = embeddedDesktopMode ? DESKTOP_CHROME_UA : MOBILE_CHROME_UA;
        String ua = expectedUa;
        boolean jsEnabled = true;
        boolean domStorage = true;
        boolean cookiesEnabled = true;
        boolean thirdPartyCookies = cloudflareCompatibilityEnabled;
        boolean canGoBack = session != null && session.canGoBack;
        boolean canGoForward = session != null && session.canGoForward;
        boolean liveUaConsistent = true;

        try {
            CookieManager cm = CookieManager.getInstance();
            cookiesEnabled = cm.acceptCookie();
            if (wv != null) {
                WebSettings ws = wv.getSettings();
                ua = ws.getUserAgentString();
                jsEnabled = ws.getJavaScriptEnabled();
                domStorage = ws.getDomStorageEnabled();
                thirdPartyCookies = cm.acceptThirdPartyCookies(wv);
                canGoBack = wv.canGoBack();
                canGoForward = wv.canGoForward();
                if (ua == null || !ua.equals(expectedUa)) {
                    liveUaConsistent = false;
                }
            }
            for (TabSession ts : embeddedTabs.values()) {
                if (ts != null && ts.webView != null) {
                    String tabUa = ts.webView.getSettings().getUserAgentString();
                    if (tabUa == null || !tabUa.equals(expectedUa)) {
                        liveUaConsistent = false;
                        break;
                    }
                }
            }
            userAgentConsistent = liveUaConsistent;
        } catch (Throwable ignored) {
        }

        String activeUrl = session != null ? session.lastUrl : "";
        boolean isPriv = session != null && (session.isPrivate || embeddedPrivacyMode);
        String sanitizedUrl = isPriv ? "[private-tab]" :
            (activeUrl != null ? activeUrl.replaceAll("([?&](?:token|auth|session|cookie|cf_clearance|__cf_chl_[^=&]*|code|state)=)[^&\\s]+", "$1[REDACTED]") : "");

        ret.put("platform", "android-webview");
        ret.put("webViewVersion", webViewVersion.trim());
        ret.put("userAgent", ua != null ? ua : "");
        ret.put("userAgentConsistent", userAgentConsistent);
        ret.put("javascriptEnabled", jsEnabled);
        ret.put("domStorageEnabled", domStorage);
        ret.put("cookiesEnabled", cookiesEnabled);
        ret.put("thirdPartyCookiesEnabled", thirdPartyCookies);
        ret.put("adShieldEnabled", embeddedAdShield);
        ret.put("popupProtectionEnabled", popupProtectionEnabled);
        ret.put("duplicateTabProtectionEnabled", duplicateTabProtectionEnabled);
        ret.put("cloudflareCompatibilityEnabled", cloudflareCompatibilityEnabled);
        ret.put("cloudflareChallengeExceptionEnabled", cloudflareChallengeExceptionEnabled);
        ret.put("cloudflareChallengeRequestsAllowed", cfChallengeRequestsAllowed.get());
        ret.put("cloudflareChallengeRequestsBlocked", cfChallengeRequestsBlocked.get());
        ret.put("cloudflareChallengePageDetected", isCloudflareChallengePage(activeUrl));
        ret.put("cloudflareLoopDetected", session != null && session.cloudflareLoopDetected);
        ret.put("cloudflareLastStatus", session != null ? session.cloudflareLastStatus : "Idle");
        ret.put("popupBlockedCount", popupBlockedCounter.get());
        ret.put("duplicateTabBlockedCount", duplicateTabBlockedCounter.get());
        ret.put("trackerBlockedCount", trackerBlockedCounter.get());
        ret.put("redirectBlockedCount", redirectBlockedCounter.get());
        ret.put("hiddenElementCount", hiddenElementCounter.get());
        ret.put("activeTabId", session != null ? session.tabId : "");
        ret.put("activeTabUrl", sanitizedUrl);
        ret.put("activeTabPrivate", isPriv);
        ret.put("canGoBack", canGoBack);
        ret.put("canGoForward", canGoForward);
        ret.put("activeRedirectHops", session != null ? session.activeRedirectHops : 0);
        WorkKitDohResolver.ensureLoaded(ctx);
        ret.put("dohEnabled", WorkKitDohResolver.isEnabled());
        ret.put("dohProvider", WorkKitDohResolver.getProvider());
        ret.put("dohEndpoint", WorkKitDohResolver.getActiveEndpoint());
        ret.put("dohMode", WorkKitLocalDohProxy.getStatusMode());
        ret.put("dohProxyActive", WorkKitLocalDohProxy.isProxyActive());
        ret.put("dohProxyPort", WorkKitLocalDohProxy.getListenPort());
        ret.put("dohResolvedCount", WorkKitLocalDohProxy.getResolvedViaDohCount());
        ret.put("dohLastError", WorkKitLocalDohProxy.getLastError());
        ret.put("dohLastResolved", WorkKitLocalDohProxy.getLastResolvedInfo());
        ret.put("privateTabsCount", countRemainingPrivateTabs());
        ret.put("privateSessionActive", embeddedPrivacyMode || countRemainingPrivateTabs() > 0);
        return ret;
    }

    public static JSObject getBrowserCookiesSummary(Context ctx, List<String> extraUrls) {
        JSObject ret = new JSObject();
        JSArray arr = new JSArray();
        boolean hasCookies = false;
        try {
            CookieManager cm = CookieManager.getInstance();
            hasCookies = cm.hasCookies();

            LinkedHashMap<String, Boolean> candidates = new LinkedHashMap<>();
            for (TabSession s : embeddedTabs.values()) {
                if (s.lastUrl != null && !s.lastUrl.isEmpty()) {
                    String h = extractDomainHost(s.lastUrl);
                    if (!h.isEmpty()) candidates.put(h, Boolean.TRUE);
                }
            }
            for (String d : loadTrackedCookieDomains(ctx)) {
                if (!d.isEmpty()) candidates.put(d, Boolean.TRUE);
            }
            if (extraUrls != null) {
                for (String u : extraUrls) {
                    String h = extractDomainHost(u);
                    if (!h.isEmpty()) candidates.put(h, Boolean.TRUE);
                }
            }
            candidates.put("www.google.com", Boolean.TRUE);
            candidates.put("google.com", Boolean.TRUE);
            candidates.put("m.youtube.com", Boolean.TRUE);
            candidates.put("www.youtube.com", Boolean.TRUE);
            candidates.put("youtube.com", Boolean.TRUE);

            for (String domain : candidates.keySet()) {
                String rawCookie = cm.getCookie("https://" + domain);
                if (rawCookie == null || rawCookie.trim().isEmpty()) continue;
                String[] pairs = rawCookie.split(";");
                List<String> names = new ArrayList<>();
                for (String p : pairs) {
                    String trimmed = p.trim();
                    if (trimmed.isEmpty()) continue;
                    int eq = trimmed.indexOf('=');
                    String key = eq > 0 ? trimmed.substring(0, eq).trim() : trimmed;
                    if (!key.isEmpty()) names.add(key);
                }
                if (names.isEmpty()) continue;
                StringBuilder preview = new StringBuilder();
                int limit = Math.min(4, names.size());
                for (int i = 0; i < limit; i++) {
                    if (i > 0) preview.append(", ");
                    preview.append(names.get(i));
                }
                if (names.size() > limit) {
                    preview.append(" (+").append(names.size() - limit).append(')');
                }
                JSObject item = new JSObject();
                item.put("domain", domain);
                item.put("cookieCount", names.size());
                item.put("preview", preview.toString());
                arr.put(item);
            }
        } catch (Throwable ignored) {
        }
        ret.put("hasCookies", hasCookies);
        ret.put("domains", arr);
        return ret;
    }

    public static void clearBrowserCookies(Context ctx, String domainOrEmpty) {
        try {
            CookieManager cm = CookieManager.getInstance();
            String cleanDomain = domainOrEmpty != null ? extractDomainHost(domainOrEmpty) : "";
            if (cleanDomain.isEmpty()) {
                cm.removeAllCookies(null);
                cm.flush();
                saveTrackedCookieDomains(ctx, new HashSet<>());
            } else {
                String[] origins = new String[] {
                    "https://" + cleanDomain,
                    "http://" + cleanDomain,
                    "https://." + cleanDomain,
                    "http://." + cleanDomain
                };
                for (String origin : origins) {
                    String raw = cm.getCookie(origin);
                    if (raw == null || raw.trim().isEmpty()) continue;
                    for (String part : raw.split(";")) {
                        String trimmed = part.trim();
                        int eq = trimmed.indexOf('=');
                        String key = eq > 0 ? trimmed.substring(0, eq).trim() : trimmed;
                        if (!key.isEmpty()) {
                            cm.setCookie(origin, key + "=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/");
                            cm.setCookie(origin, key + "=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Domain=" + cleanDomain + "; Path=/");
                        }
                    }
                }
                cm.flush();
                Set<String> tracked = loadTrackedCookieDomains(ctx);
                tracked.remove(cleanDomain);
                saveTrackedCookieDomains(ctx, tracked);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void clearBrowserSiteData(Context ctx) {
        clearBrowserCookies(ctx, "");
        mainHandler.post(() -> {
            try {
                WebStorage.getInstance().deleteAllData();
            } catch (Throwable ignored) {
            }
            for (TabSession s : embeddedTabs.values()) {
                if (s.webView != null) {
                    try {
                        s.webView.clearCache(true);
                        s.webView.clearFormData();
                        s.webView.clearHistory();
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    // Legacy dialog fallback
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
                applyUserAgentForMode(ws, false);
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

    private static void injectAdShieldAndSniffer(
        WebView view,
        boolean adShieldEnabled,
        boolean earlyPhase,
        String pageUrlHint
    ) {
        StringBuilder js = new StringBuilder();
        js.append("(function(){try{");
        js.append("var SHIELD=").append(adShieldEnabled ? "true" : "false").append(";");
        js.append("var POPUP_GUARD=").append(popupProtectionEnabled ? "true" : "false").append(";");
        js.append("var CF_EXCEPT=").append(cloudflareChallengeExceptionEnabled ? "true" : "false").append(";");
        js.append("var IS_CF_PAGE=/(^|\\.)challenges\\.cloudflare\\.com$/i.test(location.hostname)||location.pathname.indexOf('/cdn-cgi/challenge-platform/')===0||/[?&]__cf_chl_(rt_tk|tk|f_tk|jschl_tk__)=/.test(location.search);");

        // 1. Background playback protection (ONLY outside Cloudflare challenge pages so Turnstile/JS verification stays completely standard)
        js.append("if(!IS_CF_PAGE&&!window.__wbVisPatched){window.__wbVisPatched=true;");
        js.append("try{Object.defineProperty(document,'hidden',{get:function(){return false;},configurable:true});");
        js.append("Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';},configurable:true});");
        js.append("Object.defineProperty(document,'webkitHidden',{get:function(){return false;},configurable:true});");
        js.append("Object.defineProperty(document,'onvisibilitychange',{get:function(){return null;},set:function(){},configurable:true});");
        js.append("Object.defineProperty(window,'onpagehide',{get:function(){return null;},set:function(){},configurable:true});");
        js.append("document.hasFocus=function(){return true;};}catch(e){}");
        js.append("var origAdd=EventTarget.prototype.addEventListener;");
        js.append("EventTarget.prototype.addEventListener=function(t,l,o){");
        js.append("if(t==='visibilitychange'||t==='webkitvisibilitychange'||t==='pagehide'||t==='freeze'){return;}");
        js.append("return origAdd.call(this,t,l,o);};}");

        // 2. Normalized URL + popup/intent classifier (BUG 2 FIX: block same-page click-play popups!)
        js.append("var NORM_URL=function(u){try{var parsed=new URL(u,location.href);var p=parsed.pathname||'/';if(p.length>1)p=p.replace(/\\/+$/,'')||'/';var entries=[];parsed.searchParams.forEach(function(v,k){if(!/^(utm_source|utm_medium|utm_campaign|utm_term|utm_content|fbclid|gclid|mc_cid|mc_eid|_ga)$/i.test(k))entries.push([k,v]);});entries.sort(function(a,b){return a[0]<b[0]?-1:a[0]>b[0]?1:(a[1]<b[1]?-1:a[1]>b[1]?1:0);});var q=entries.length?'?'+entries.map(function(e){return encodeURIComponent(e[0])+'='+encodeURIComponent(e[1]);}).join('&'):'';return parsed.protocol.toLowerCase()+'//'+parsed.hostname.toLowerCase()+((parsed.port&&!((parsed.protocol==='http:'&&parsed.port==='80')||(parsed.protocol==='https:'&&parsed.port==='443')))?':'+parsed.port:'')+p+q;}catch(e){return String(u||'').split('#')[0].replace(/\\/+$/,'').toLowerCase();}};");
        js.append("var REG_DOMAIN=function(u){try{var h=new URL(u,location.href).hostname.toLowerCase().replace(/^www\\./,'');var p=h.split('.');if(p.length<=2)return h;var l2=p[p.length-2]+'.'+p[p.length-1];if(/^(co\\.id|ac\\.id|go\\.id|or\\.id|sch\\.id|web\\.id|co\\.uk|com\\.au|co\\.jp)$/.test(l2)&&p.length>=3)return p[p.length-3]+'.'+l2;return l2;}catch(e){return '';}};");
        js.append("var IS_SAME=function(u){var a=REG_DOMAIN(location.href),b=REG_DOMAIN(u);return !!a&&a===b;};");
        js.append("var IS_CF_RES=function(u){try{var x=new URL(u,location.href);return /(^|\\.)challenges\\.cloudflare\\.com$/i.test(x.hostname)||x.pathname.indexOf('/cdn-cgi/challenge-platform/')!==-1||x.pathname.indexOf('/cdn-cgi/scripts/')===0;}catch(e){return false;}};");
        js.append("var IS_AD=function(u){if(CF_EXCEPT&&IS_CF_RES(u))return false;return /(doubleclick\\.net|googlesyndication\\.com|googleadservices\\.com|popads\\.net|popcash\\.net|propeller|adsterra|exoclick|magsrv|realsrv|tsyndicate|adtng|adskeeper|juicyads|trafficjunky|trafficstars|mgid\\.com|taboola\\.com|outbrain\\.com|monetag|alwingulla|thaudray|galaksion|evadav|clickadu|hilltopads|histats\\.com|\\/popunder|\\/adserver|\\/pagead\\/|vast\\.xml)/i.test(String(u||''));};");
        js.append("var GET_INTENT=function(u){var s=String(u||'').trim().toLowerCase();if(!s||s.indexOf('http://')===0||s.indexOf('https://')===0||s.indexOf('/')===0||s.indexOf('#')===0)return '';var m=s.match(/^([a-z][a-z0-9+.-]{1,24}):/);return m&&m[1]!=='javascript'&&m[1]!=='data'&&m[1]!=='blob'?m[1]:'';};");
        js.append("var lastTapTs=0;if(!window.__wbTapTracked){window.__wbTapTracked=true;document.addEventListener('pointerdown',function(){window.__wbLastPointerAt=Date.now();},true);}");

        js.append("if((SHIELD||POPUP_GUARD)&&!IS_CF_PAGE&&!window.__wbOpenPatched){window.__wbOpenPatched=true;");
        js.append("window.open=function(u){try{");
        js.append("var s=String(u||'').trim();if(!s||s==='about:blank')return null;");
        js.append("var intent=GET_INTENT(s);");
        js.append("if(SHIELD&&intent){window.WBAndroidSniffer&&window.WBAndroidSniffer.onBlockedIntent(intent,s);return null;}");
        js.append("var abs=new URL(s,location.href).toString();");
        js.append("var hasGesture=(Date.now()-(window.__wbLastPointerAt||0))<1600;");
        js.append("if(NORM_URL(abs)===NORM_URL(location.href)){window.WBAndroidSniffer&&window.WBAndroidSniffer.onBlockedPopup(abs,false);return null;}");
        js.append("if(SHIELD&&IS_AD(abs)){window.WBAndroidSniffer&&window.WBAndroidSniffer.onBlockedPopup(abs,false);return null;}");
        js.append("window.WBAndroidSniffer&&window.WBAndroidSniffer.onNewWindowAttempt(abs,hasGesture);");
        js.append("}catch(e){}return null;};}");

        // 3. Smart anchor click detector (recognizes transparent click-hijack overlays & same-page target=_blank traps)
        js.append("if(!IS_CF_PAGE&&!window.__wbClickGuarded){window.__wbClickGuarded=true;");
        js.append("document.addEventListener('click',function(ev){try{");
        js.append("var el=ev.target&&ev.target.closest?ev.target.closest('a,[data-href]'):null;if(!el)return;");
        js.append("var href=el.getAttribute('href')||el.getAttribute('data-href')||'';if(!href||href.charAt(0)==='#')return;");
        js.append("var intent=GET_INTENT(href);");
        js.append("if(SHIELD&&intent){ev.preventDefault();ev.stopImmediatePropagation();window.WBAndroidSniffer&&window.WBAndroidSniffer.onBlockedIntent(intent,href);return;}");
        js.append("var abs=new URL(href,location.href).toString();");
        js.append("if(SHIELD&&IS_AD(abs)){ev.preventDefault();ev.stopImmediatePropagation();window.WBAndroidSniffer&&window.WBAndroidSniffer.onBlockedPopup(abs,false);return;}");
        js.append("if(SHIELD){var cs=getComputedStyle(el);var r=el.getBoundingClientRect();");
        js.append("var isTrap=(parseFloat(cs.opacity||'1')<0.08)||(r.width*r.height>window.innerWidth*window.innerHeight*0.45&&!(el.textContent||'').trim());");
        js.append("if(isTrap){ev.preventDefault();ev.stopImmediatePropagation();el.remove();window.WBAndroidSniffer&&window.WBAndroidSniffer.onBlockedPopup(abs,false);return;}}");
        js.append("if(el.tagName==='A'&&el.getAttribute('target')==='_blank'){");
        js.append("if(POPUP_GUARD&&NORM_URL(abs)===NORM_URL(location.href)){ev.preventDefault();ev.stopImmediatePropagation();window.WBAndroidSniffer&&window.WBAndroidSniffer.onBlockedPopup(abs,false);return;}");
        js.append("if(window.WBAndroidSniffer){window.WBAndroidSniffer.onLegitAnchorTap(abs);}");
        js.append("if(!SHIELD||IS_SAME(abs)){ev.preventDefault();ev.stopImmediatePropagation();window.WBAndroidSniffer&&window.WBAndroidSniffer.onNewWindowAttempt(abs,true);return;}");
        js.append("}");
        js.append("}catch(e){}},true);}");

        // 4. YouTube JSON ad-stripping (deeply strips adPlacements/playerAds/adSlots before player initializes)
        js.append("var isYt=/(^|\\.)youtube\\.com$/i.test(location.hostname);");
        js.append("var cleanYtObj=function(o,d){if(!o||typeof o!=='object'||(d||0)>4)return o;try{");
        js.append("if(Array.isArray(o)){for(var i=0;i<o.length&&i<20;i++){cleanYtObj(o[i],(d||0)+1);}return o;}");
        js.append("if(Array.isArray(o.adPlacements))o.adPlacements=[];if(Array.isArray(o.playerAds))o.playerAds=[];if(Array.isArray(o.adSlots))o.adSlots=[];");
        js.append("if(o.adBreakHeartbeatParams)delete o.adBreakHeartbeatParams;if(o.adBreakParams)delete o.adBreakParams;");
        js.append("if(o.playerResponse&&typeof o.playerResponse==='object')cleanYtObj(o.playerResponse,(d||0)+1);");
        js.append("}catch(e){}return o;};");
        js.append("if(isYt&&SHIELD){try{cleanYtObj(window.ytInitialPlayerResponse,0);cleanYtObj(window.ytInitialData,0);}catch(e){}");
        js.append("if(!window.__wbJsonPatched){window.__wbJsonPatched=true;");
        js.append("var oParse=JSON.parse;JSON.parse=function(){var res=oParse.apply(this,arguments);return cleanYtObj(res,0);};");
        js.append("if(Response&&Response.prototype&&Response.prototype.json){var oRJson=Response.prototype.json;Response.prototype.json=function(){return oRJson.call(this).then(function(d){return cleanYtObj(d,0);});};}}}");

        // 5. CSS ad & overlay removal (skipped on Cloudflare challenge pages and site exceptions)
        boolean siteAllowlisted = isSiteExceptionActive(pageUrlHint);
        js.append("if(SHIELD&&!IS_CF_PAGE&&").append(cosmeticFilteringEnabled && !siteAllowlisted ? "true" : "false").append("){var st=document.getElementById('wb-adshield-css');if(!st){st=document.createElement('style');st.id='wb-adshield-css';");
        js.append("st.textContent='.ytp-ad-module,.ytp-ad-overlay-container,.ytp-ad-progress-list,.video-ads,.ytp-ad-player-overlay,.ytp-ad-player-overlay-instream-info,ytd-ad-slot-renderer,ytd-in-feed-ad-layout-renderer,ytd-promoted-sparkles-web-renderer,ytm-ad-slot-renderer,ytm-promoted-sparkles-web-renderer,ytm-companion-slot-renderer,ytd-companion-slot-renderer,ytd-banner-promo-renderer,ytd-statement-banner-renderer,#masthead-ad,#player-ads,ins.adsbygoogle,[data-adspyglass],[class*=\"adspyglass\"],[data-zone-id],[id*=\"popunder\"],[class*=\"ad-banner\"],[class*=\"ad-overlay\"],[id*=\"popup-ad\"],[data-ad-slot]{display:none!important;visibility:hidden!important;pointer-events:none!important;}';");
        js.append("(document.head||document.documentElement).appendChild(st);}}");

        // 6. Fast loop for YouTube ad auto-skip/fast-forward, DOM cleanup, video sniffer & media state reporting
        if (!earlyPhase) {
            js.append("if(!IS_CF_PAGE&&!window.__wbMediaPoller){window.__wbMediaPoller=setInterval(function(){try{");
            js.append("if(SHIELD&&/(^|\\.)youtube\\.com$/i.test(location.hostname)){");
            js.append("var player=document.querySelector('.html5-video-player');");
            js.append("if(player&&(player.classList.contains('ad-showing')||player.classList.contains('ad-interrupting'))){");
            js.append("var av=player.querySelector('video');if(av){if(!window.__wbSavedMute){window.__wbSavedMute={v:av.muted};}av.muted=true;if(isFinite(av.duration)&&av.duration>0.2){av.currentTime=Math.max(0,av.duration-0.08);}av.playbackRate=16;}");
            js.append("var sb=document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button__text,.ytp-ad-overlay-close-button,button[id^=\"skip-button\"]');if(sb)sb.click();");
            js.append("}else if(window.__wbSavedMute){var mv=document.querySelector('video');if(mv){mv.muted=window.__wbSavedMute.v;mv.playbackRate=1;}window.__wbSavedMute=null;}");
            js.append("document.querySelectorAll('ytd-ad-slot-renderer,ytm-ad-slot-renderer,ytd-in-feed-ad-layout-renderer,ytd-promoted-sparkles-web-renderer,ytm-promoted-sparkles-web-renderer,#masthead-ad').forEach(function(n){n.remove();});}");
            js.append("var activePlaying=false;var posMs=0;var durMs=0;var vids=document.querySelectorAll('video,audio');");
            js.append("vids.forEach(function(v){var s=v.currentSrc||v.src;if(s&&window.WBAndroidSniffer)window.WBAndroidSniffer.onMediaDetected(s,'video/mp4');if(!v.paused&&!v.ended){activePlaying=true;posMs=Math.round((v.currentTime||0)*1000);durMs=isFinite(v.duration)?Math.round(v.duration*1000):0;}});");
            js.append("var curT=(document.querySelector('h1.ytd-watch-metadata,h1.title,ytm-slim-video-metadata-renderer h2,.slim-video-information-title')||{}).textContent||document.title||'';");
            js.append("if(window.WBAndroidSniffer&&(window.__wbLastPlay!==activePlaying||window.__wbLastTitle!==curT)){window.__wbLastPlay=activePlaying;window.__wbLastTitle=curT;");
            js.append("var c=(document.querySelector('ytd-channel-name a,.slim-owner-channel-name,.ytm-slim-owner-icon-and-title')||{}).textContent||location.hostname;");
            js.append("window.WBAndroidSniffer.onVideoState(activePlaying,String(curT).trim(),String(c).trim(),posMs,durMs);}");
            js.append("}catch(e){}},350);}");
            js.append("if(!IS_CF_PAGE){var origFetch=window.fetch;if(origFetch&&!origFetch.__wbWrapped){window.fetch=function(i){try{var u=typeof i==='string'?i:(i&&i.url)||'';if(/\\.(mp4|m3u8|webm)(\\?|$)/i.test(u)&&window.WBAndroidSniffer){window.WBAndroidSniffer.onMediaDetected(u,'');}}catch(e){}return origFetch.apply(this,arguments);};window.fetch.__wbWrapped=true;}");
            js.append("document.querySelectorAll('video,source,audio').forEach(function(el){var s=el.currentSrc||el.src;if(s&&window.WBAndroidSniffer)window.WBAndroidSniffer.onMediaDetected(s,el.type||'');});}");
        }

        js.append("}catch(e){}})();");
        view.evaluateJavascript(js.toString(), null);

        // Evaluate synced unified DOM Shield (MutationObserver, Shadow DOM, Scoring Engine, Notification Guard)
        String unifiedScript = syncedDomShieldScript;
        if (unifiedScript != null && !unifiedScript.isEmpty() && (!earlyPhase || adShieldEnabled)) {
            view.evaluateJavascript(unifiedScript, null);
        }
    }

    private static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            ctx.getResources().getDisplayMetrics()
        ));
    }
}
