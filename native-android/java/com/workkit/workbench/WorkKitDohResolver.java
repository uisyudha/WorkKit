package com.workkit.workbench;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/**
 * Native RFC 8484 DNS-over-HTTPS (DoH) resolver for WorkBench Smart Browser.
 *
 * Uses standard HttpsURLConnection + DNS wire-format (application/dns-message)
 * with strict TLS verification, TTL caching, and safe URL validation (no extra Gradle deps).
 *
 * Platform limitation note:
 * Android WebView executes Chromium's own internal C++ network stack and does not expose
 * a public per-app DoH override API on older or standard Android WebView releases.
 * This resolver powers native HTTP requests initiated by the app (API tests, filter updates,
 * live DoH diagnostics). For full WebView-wide DNS tunneling, users should enable Android OS
 * Private DNS (Android 9+) or pair the app with a VpnService-based local DNS proxy.
 */
public final class WorkKitDohResolver {

    public static final String PREFS_NAME = "workkit_doh_prefs";
    public static final String KEY_ENABLED = "doh_enabled";
    public static final String KEY_PROVIDER = "doh_provider";
    public static final String KEY_CUSTOM_URL = "doh_custom_url";

    public static final String PROVIDER_CLOUDFLARE = "cloudflare";
    public static final String PROVIDER_GOOGLE = "google";
    public static final String PROVIDER_ADGUARD = "adguard";
    public static final String PROVIDER_CUSTOM = "custom";

    public static final String ENDPOINT_CLOUDFLARE = "https://cloudflare-dns.com/dns-query";
    public static final String ENDPOINT_GOOGLE = "https://dns.google/dns-query";
    public static final String ENDPOINT_ADGUARD = "https://dns.adguard-dns.com/dns-query";

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 6000;
    private static final int MAX_WIRE_RESPONSE_BYTES = 16 * 1024;
    private static final long MIN_CACHE_TTL_MS = 30_000L;
    private static final long MAX_CACHE_TTL_MS = 300_000L;
    private static final Pattern IPV4_PATTERN = Pattern.compile(
        "^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$"
    );

    private static volatile boolean enabled = true;
    private static volatile String provider = PROVIDER_CLOUDFLARE;
    private static volatile String customUrl = "";
    private static volatile boolean loadedFromPrefs = false;

    private static final Map<String, CacheEntry> dnsCache = new ConcurrentHashMap<>();

    private static final class CacheEntry {
        final List<String> ips;
        final long expiresAtMs;

        CacheEntry(List<String> ips, long expiresAtMs) {
            this.ips = ips;
            this.expiresAtMs = expiresAtMs;
        }
    }

    public static final class DohTestOutcome {
        public final boolean ok;
        public final String provider;
        public final String endpoint;
        public final List<String> resolvedIps;
        public final long latencyMs;
        public final String error;

        public DohTestOutcome(
            boolean ok,
            String provider,
            String endpoint,
            List<String> resolvedIps,
            long latencyMs,
            String error
        ) {
            this.ok = ok;
            this.provider = provider;
            this.endpoint = endpoint;
            this.resolvedIps = resolvedIps != null ? resolvedIps : Collections.emptyList();
            this.latencyMs = latencyMs;
            this.error = error;
        }
    }

    private WorkKitDohResolver() {}

    public static synchronized void ensureLoaded(Context ctx) {
        if (loadedFromPrefs || ctx == null) return;
        try {
            SharedPreferences prefs = ctx.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            enabled = prefs.getBoolean(KEY_ENABLED, true);
            String savedProvider = prefs.getString(KEY_PROVIDER, PROVIDER_CLOUDFLARE);
            provider = normalizeProvider(savedProvider);
            customUrl = prefs.getString(KEY_CUSTOM_URL, "");
            loadedFromPrefs = true;
        } catch (Throwable ignored) {
            enabled = true;
            provider = PROVIDER_CLOUDFLARE;
            customUrl = "";
        }
    }

    public static synchronized void configure(
        Context ctx,
        boolean nextEnabled,
        String nextProvider,
        String nextCustomUrl
    ) {
        enabled = nextEnabled;
        provider = normalizeProvider(nextProvider);
        customUrl = nextCustomUrl != null ? nextCustomUrl.trim() : "";
        dnsCache.clear();
        loadedFromPrefs = true;
        if (ctx != null) {
            try {
                SharedPreferences prefs = ctx.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                prefs.edit()
                    .putBoolean(KEY_ENABLED, enabled)
                    .putString(KEY_PROVIDER, provider)
                    .putString(KEY_CUSTOM_URL, customUrl)
                    .apply();
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static String getProvider() {
        return provider;
    }

    public static String getCustomUrl() {
        return customUrl;
    }

    public static String getActiveEndpoint() {
        if (PROVIDER_CUSTOM.equals(provider) && isValidPublicDohHttpsUrl(customUrl)) {
            return customUrl;
        }
        return presetEndpointFor(provider);
    }

    public static String normalizeProvider(String raw) {
        if (raw == null) return PROVIDER_CLOUDFLARE;
        String lower = raw.trim().toLowerCase(Locale.US);
        if (PROVIDER_GOOGLE.equals(lower) || PROVIDER_ADGUARD.equals(lower) || PROVIDER_CUSTOM.equals(lower)) {
            return lower;
        }
        return PROVIDER_CLOUDFLARE;
    }

    public static String presetEndpointFor(String rawProvider) {
        String p = normalizeProvider(rawProvider);
        if (PROVIDER_GOOGLE.equals(p)) return ENDPOINT_GOOGLE;
        if (PROVIDER_ADGUARD.equals(p)) return ENDPOINT_ADGUARD;
        return ENDPOINT_CLOUDFLARE;
    }

    public static boolean isValidPublicDohHttpsUrl(String rawUrl) {
        if (rawUrl == null) return false;
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty() || trimmed.contains(" ") || trimmed.contains("\n")) return false;
        try {
            URL u = new URL(trimmed);
            if (!"https".equalsIgnoreCase(u.getProtocol())) return false;
            if (u.getUserInfo() != null && !u.getUserInfo().isEmpty()) return false;
            String host = u.getHost();
            if (host == null || host.isEmpty() || !host.contains(".")) return false;
            String lower = host.toLowerCase(Locale.US).replace("[", "").replace("]", "");
            if ("localhost".equals(lower) || lower.endsWith(".localhost") || lower.endsWith(".local")) {
                return false;
            }
            if ("::1".equals(lower) || "0.0.0.0".equals(lower) || "::".equals(lower)) {
                return false;
            }
            Matcher m = IPV4_PATTERN.matcher(lower);
            if (m.matches()) {
                int a = Integer.parseInt(m.group(1));
                int b = Integer.parseInt(m.group(2));
                if (a == 127 || a == 10 || a == 0) return false;
                if (a == 169 && b == 254) return false;
                if (a == 172 && b >= 16 && b <= 31) return false;
                if (a == 192 && b == 168) return false;
                if (a == 100 && b >= 64 && b <= 127) return false;
            }
            return !(lower.startsWith("fc") || lower.startsWith("fd") || lower.startsWith("fe80:"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static DohTestOutcome testConnection(
        String rawDomain,
        String rawProvider,
        String rawEndpoint
    ) {
        String p = normalizeProvider(rawProvider);
        String domain = sanitizeDomain(rawDomain);
        String endpoint = PROVIDER_CUSTOM.equals(p)
            ? (rawEndpoint != null ? rawEndpoint.trim() : customUrl)
            : presetEndpointFor(p);

        if (!isValidPublicDohHttpsUrl(endpoint)) {
            return new DohTestOutcome(
                false,
                p,
                endpoint != null ? endpoint : "",
                Collections.emptyList(),
                0L,
                "Endpoint DoH harus berupa URL HTTPS publik yang valid."
            );
        }

        long started = System.currentTimeMillis();
        try {
            List<String> ips = executeWireQuery(endpoint, domain, 1);
            long latency = Math.max(0L, System.currentTimeMillis() - started);
            if (ips.isEmpty()) {
                return new DohTestOutcome(
                    false,
                    p,
                    endpoint,
                    ips,
                    latency,
                    "Server DoH tidak mengembalikan record A untuk " + domain
                );
            }
            return new DohTestOutcome(true, p, endpoint, ips, latency, null);
        } catch (Throwable err) {
            long latency = Math.max(0L, System.currentTimeMillis() - started);
            String msg = err.getMessage() != null ? err.getMessage() : "Koneksi DoH gagal";
            return new DohTestOutcome(false, p, endpoint, Collections.emptyList(), latency, msg);
        }
    }

    /**
     * Resolves A records via the active DoH endpoint when enabled.
     * Falls back safely to system DNS if DoH is disabled or unreachable.
     */
    public static List<String> resolveHost(String rawDomain) {
        String domain = sanitizeDomain(rawDomain);
        if (domain.isEmpty()) return Collections.emptyList();

        if (!enabled) {
            return resolveSystemDns(domain);
        }

        CacheEntry cached = dnsCache.get(domain);
        long now = System.currentTimeMillis();
        if (cached != null && cached.expiresAtMs > now) {
            return cached.ips;
        }

        String endpoint = getActiveEndpoint();
        if (isValidPublicDohHttpsUrl(endpoint)) {
            try {
                List<String> ips = executeWireQuery(endpoint, domain, 1);
                if (!ips.isEmpty()) {
                    dnsCache.put(domain, new CacheEntry(ips, now + MAX_CACHE_TTL_MS));
                    return ips;
                }
            } catch (Throwable ignored) {
                // Fall back to system DNS so requests stay reliable when DoH endpoint is offline
            }
        }

        List<String> fallback = resolveSystemDns(domain);
        if (!fallback.isEmpty()) {
            dnsCache.put(domain, new CacheEntry(fallback, now + MIN_CACHE_TTL_MS));
        }
        return fallback;
    }

    private static List<String> resolveSystemDns(String domain) {
        try {
            InetAddress[] addrs = InetAddress.getAllByName(domain);
            List<String> out = new ArrayList<>();
            for (InetAddress addr : addrs) {
                if (addr != null && addr.getHostAddress() != null) {
                    out.add(addr.getHostAddress());
                }
            }
            return Collections.unmodifiableList(out);
        } catch (Throwable ignored) {
            return Collections.emptyList();
        }
    }

    private static String sanitizeDomain(String rawDomain) {
        if (rawDomain == null) return "example.com";
        String clean = rawDomain.trim().toLowerCase(Locale.US);
        if (clean.isEmpty() || !clean.matches("[a-z0-9.-]+\\.[a-z]{2,}")) {
            return "example.com";
        }
        return clean;
    }

    private static List<String> executeWireQuery(String endpointUrl, String domain, int qtype) throws Exception {
        byte[] query = buildDnsWireQuery(domain, qtype);
        HttpsURLConnection conn = null;
        try {
            URL url = new URL(endpointUrl);
            conn = (HttpsURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Content-Type", "application/dns-message");
            conn.setRequestProperty("Accept", "application/dns-message");
            conn.setRequestProperty("User-Agent", "WorkBench-DoH/1.0");
            conn.setFixedLengthStreamingMode(query.length);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(query);
                os.flush();
            }

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("HTTP " + code);
            }

            byte[] responseBytes;
            try (InputStream is = conn.getInputStream(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[1024];
                int total = 0;
                int n;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_WIRE_RESPONSE_BYTES) {
                        throw new Exception("DoH response too large");
                    }
                    baos.write(buf, 0, n);
                }
                responseBytes = baos.toByteArray();
            }
            return parseDnsWireAddresses(responseBytes);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static byte[] buildDnsWireQuery(String domain, int qtype) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64);
        // RFC 8484 header: ID=0x0000, Flags=0x0100 (RD=1), QDCOUNT=1
        out.write(new byte[] {0x00, 0x00, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00}, 0, 12);
        String[] labels = domain.split("\\.");
        for (String label : labels) {
            if (label.isEmpty()) continue;
            byte[] b = label.getBytes(StandardCharsets.US_ASCII);
            out.write(b.length & 0xff);
            out.write(b, 0, b.length);
        }
        out.write(0x00);
        out.write((qtype >> 8) & 0xff);
        out.write(qtype & 0xff);
        out.write(0x00);
        out.write(0x01); // IN class
        return out.toByteArray();
    }

    private static int skipDnsName(byte[] buf, int offset) {
        int pos = offset;
        int guard = 0;
        while (pos < buf.length && guard++ < 128) {
            int len = buf[pos] & 0xff;
            if (len == 0) return pos + 1;
            if ((len & 0xc0) == 0xc0) return pos + 2;
            pos += 1 + len;
        }
        return buf.length;
    }

    private static List<String> parseDnsWireAddresses(byte[] buf) {
        if (buf == null || buf.length < 12) return Collections.emptyList();
        int qdCount = ((buf[4] & 0xff) << 8) | (buf[5] & 0xff);
        int anCount = ((buf[6] & 0xff) << 8) | (buf[7] & 0xff);
        int pos = 12;
        for (int i = 0; i < qdCount; i++) {
            pos = skipDnsName(buf, pos) + 4;
            if (pos > buf.length) return Collections.emptyList();
        }
        List<String> ips = new ArrayList<>();
        for (int i = 0; i < anCount && pos + 12 <= buf.length; i++) {
            pos = skipDnsName(buf, pos);
            if (pos + 10 > buf.length) break;
            int type = ((buf[pos] & 0xff) << 8) | (buf[pos + 1] & 0xff);
            int rdLen = ((buf[pos + 8] & 0xff) << 8) | (buf[pos + 9] & 0xff);
            pos += 10;
            if (pos + rdLen > buf.length) break;
            if (type == 1 && rdLen == 4) {
                ips.add(
                    (buf[pos] & 0xff) + "." +
                    (buf[pos + 1] & 0xff) + "." +
                    (buf[pos + 2] & 0xff) + "." +
                    (buf[pos + 3] & 0xff)
                );
            } else if (type == 28 && rdLen == 16) {
                StringBuilder sb = new StringBuilder();
                for (int s = 0; s < 16; s += 2) {
                    if (s > 0) sb.append(':');
                    sb.append(Integer.toHexString(((buf[pos + s] & 0xff) << 8) | (buf[pos + s + 1] & 0xff)));
                }
                ips.add(sb.toString());
            }
            pos += rdLen;
        }
        return Collections.unmodifiableList(ips);
    }

    public static String getDiagnosticSummary() {
        return enabled
            ? "DoH aktif (" + provider + " -> " + getActiveEndpoint() + ")"
            : "DoH nonaktif (DNS sistem)";
    }
}
