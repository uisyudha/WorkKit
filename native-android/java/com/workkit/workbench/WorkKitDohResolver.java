package com.workkit.workbench;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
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
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Native RFC 8484 DNS-over-HTTPS (DoH) resolver for WorkBench Smart Browser.
 *
 * Uses bootstrap IPs for built-in presets (Cloudflare 1.1.1.1/1.0.0.1,
 * Google 8.8.8.8/8.8.4.4, AdGuard 94.140.14.14/94.140.15.15) with strict TLS SNI
 * and certificate hostname verification so DoH works even when the ISP DNS poisons
 * or blocks DoH hostnames (no VPN, no Android Private DNS change required).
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

    private static final String[] BOOTSTRAP_CLOUDFLARE = new String[] { "1.1.1.1", "1.0.0.1" };
    private static final String[] BOOTSTRAP_GOOGLE = new String[] { "8.8.8.8", "8.8.4.4" };
    private static final String[] BOOTSTRAP_ADGUARD = new String[] { "94.140.14.14", "94.140.15.15" };

    private static final int CONNECT_TIMEOUT_MS = 4500;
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
        final boolean fromDoh;
        final long expiresAtMs;

        CacheEntry(List<String> ips, boolean fromDoh, long expiresAtMs) {
            this.ips = ips;
            this.fromDoh = fromDoh;
            this.expiresAtMs = expiresAtMs;
        }
    }

    public static final class ResolveResult {
        public final List<String> ips;
        public final boolean fromDoh;
        public final String error;

        public ResolveResult(List<String> ips, boolean fromDoh, String error) {
            this.ips = ips != null ? ips : Collections.emptyList();
            this.fromDoh = fromDoh;
            this.error = error;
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

    private static String[] bootstrapIpsFor(String rawProvider) {
        String p = normalizeProvider(rawProvider);
        if (PROVIDER_GOOGLE.equals(p)) return BOOTSTRAP_GOOGLE;
        if (PROVIDER_ADGUARD.equals(p)) return BOOTSTRAP_ADGUARD;
        if (PROVIDER_CLOUDFLARE.equals(p)) return BOOTSTRAP_CLOUDFLARE;
        return new String[0];
    }

    public static boolean isPrivateOrLocalIpOrHost(String rawHost) {
        if (rawHost == null) return true;
        String lower = rawHost.trim().toLowerCase(Locale.US).replace("[", "").replace("]", "");
        if (lower.isEmpty()) return true;
        if ("localhost".equals(lower) || lower.endsWith(".localhost") || lower.endsWith(".local")) {
            return true;
        }
        if ("::1".equals(lower) || "0.0.0.0".equals(lower) || "::".equals(lower)) {
            return true;
        }
        Matcher m = IPV4_PATTERN.matcher(lower);
        if (m.matches()) {
            int a = Integer.parseInt(m.group(1));
            int b = Integer.parseInt(m.group(2));
            if (a == 127 || a == 10 || a == 0) return true;
            if (a == 169 && b == 254) return true;
            if (a == 172 && b >= 16 && b <= 31) return true;
            if (a == 192 && b == 168) return true;
            if (a == 100 && b >= 64 && b <= 127) return true;
            if (a >= 224) return true;
        }
        return lower.startsWith("fc") || lower.startsWith("fd") || lower.startsWith("fe80:");
    }

    public static boolean isIpLiteral(String rawHost) {
        if (rawHost == null) return false;
        String clean = rawHost.trim().replace("[", "").replace("]", "");
        if (IPV4_PATTERN.matcher(clean).matches()) return true;
        return clean.contains(":");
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
            return !isPrivateOrLocalIpOrHost(host);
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
            List<String> ips = executeWireQueryWithBootstrap(p, endpoint, domain, 1);
            if (ips.isEmpty()) {
                ips = executeWireQueryWithBootstrap(p, endpoint, domain, 28);
            }
            long latency = Math.max(0L, System.currentTimeMillis() - started);
            if (ips.isEmpty()) {
                return new DohTestOutcome(
                    false,
                    p,
                    endpoint,
                    ips,
                    latency,
                    "Server DoH tidak mengembalikan record A/AAAA untuk " + domain
                );
            }
            return new DohTestOutcome(true, p, endpoint, ips, latency, null);
        } catch (Throwable err) {
            long latency = Math.max(0L, System.currentTimeMillis() - started);
            String msg = err.getMessage() != null ? err.getMessage() : "Koneksi DoH gagal";
            return new DohTestOutcome(false, p, endpoint, Collections.emptyList(), latency, msg);
        }
    }

    public static ResolveResult resolveHostDetailed(String rawDomain, boolean allowSystemFallback) {
        String domain = sanitizeDomainForProxy(rawDomain);
        if (domain.isEmpty()) {
            return new ResolveResult(Collections.emptyList(), false, "Invalid hostname");
        }
        if (isIpLiteral(domain)) {
            return new ResolveResult(Collections.singletonList(domain), false, null);
        }

        if (!enabled) {
            List<String> sys = resolveSystemDns(domain);
            return new ResolveResult(sys, false, sys.isEmpty() ? "System DNS failed" : null);
        }

        CacheEntry cached = dnsCache.get(domain);
        long now = System.currentTimeMillis();
        if (cached != null && cached.expiresAtMs > now) {
            return new ResolveResult(cached.ips, cached.fromDoh, null);
        }

        String p = provider;
        String endpoint = getActiveEndpoint();
        String lastDohError = null;
        if (isValidPublicDohHttpsUrl(endpoint)) {
            try {
                List<String> ips = filterPublicIps(executeWireQueryWithBootstrap(p, endpoint, domain, 1));
                if (ips.isEmpty()) {
                    ips = filterPublicIps(executeWireQueryWithBootstrap(p, endpoint, domain, 28));
                }
                if (!ips.isEmpty()) {
                    dnsCache.put(domain, new CacheEntry(ips, true, now + MAX_CACHE_TTL_MS));
                    return new ResolveResult(ips, true, null);
                }
                lastDohError = "DoH tidak mengembalikan IP publik untuk " + domain;
            } catch (Throwable err) {
                lastDohError = err.getMessage() != null ? err.getMessage() : "DoH query error";
            }

            // If user's chosen preset is temporarily unreachable, try Cloudflare/Google bootstrap as backup
            if (!PROVIDER_CUSTOM.equals(p)) {
                String[] backups = PROVIDER_CLOUDFLARE.equals(p)
                    ? new String[] { PROVIDER_GOOGLE, PROVIDER_ADGUARD }
                    : new String[] { PROVIDER_CLOUDFLARE };
                for (String backupProvider : backups) {
                    try {
                        String backupEndpoint = presetEndpointFor(backupProvider);
                        List<String> ips = filterPublicIps(
                            executeWireQueryWithBootstrap(backupProvider, backupEndpoint, domain, 1)
                        );
                        if (!ips.isEmpty()) {
                            dnsCache.put(domain, new CacheEntry(ips, true, now + MIN_CACHE_TTL_MS * 2));
                            return new ResolveResult(ips, true, null);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        if (!allowSystemFallback) {
            return new ResolveResult(Collections.emptyList(), false, lastDohError != null ? lastDohError : "DoH failed");
        }

        List<String> fallback = filterPublicIps(resolveSystemDns(domain));
        if (!fallback.isEmpty()) {
            dnsCache.put(domain, new CacheEntry(fallback, false, now + MIN_CACHE_TTL_MS));
            return new ResolveResult(fallback, false, lastDohError);
        }
        return new ResolveResult(Collections.emptyList(), false, lastDohError != null ? lastDohError : "DNS resolution failed");
    }

    public static List<String> resolveHost(String rawDomain) {
        return resolveHostDetailed(rawDomain, true).ips;
    }

    private static List<String> filterPublicIps(List<String> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (String ip : raw) {
            if (ip != null && !ip.trim().isEmpty() && !isPrivateOrLocalIpOrHost(ip)) {
                out.add(ip.trim());
            }
        }
        return Collections.unmodifiableList(out);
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

    private static String sanitizeDomainForProxy(String rawDomain) {
        if (rawDomain == null) return "";
        String clean = rawDomain.trim().toLowerCase(Locale.US).replace("[", "").replace("]", "");
        if (clean.isEmpty()) return "";
        if (isIpLiteral(clean)) return clean;
        if (clean.matches("[a-z0-9._-]+\\.[a-z0-9-]{2,}")) {
            return clean;
        }
        return "";
    }

    private static List<String> executeWireQueryWithBootstrap(
        String targetProvider,
        String endpointUrl,
        String domain,
        int qtype
    ) throws Exception {
        byte[] query = buildDnsWireQuery(domain, qtype);
        URL parsed = new URL(endpointUrl);
        String sniHost = parsed.getHost();
        int port = parsed.getPort() > 0 ? parsed.getPort() : 443;
        String path = (parsed.getPath() != null && !parsed.getPath().isEmpty()) ? parsed.getPath() : "/dns-query";
        if (parsed.getQuery() != null && !parsed.getQuery().isEmpty()) {
            path = path + "?" + parsed.getQuery();
        }

        Exception lastErr = null;
        String[] bootstrapIps = bootstrapIpsFor(targetProvider);
        for (String ip : bootstrapIps) {
            try {
                return executeWireQueryOverBootstrapSocket(ip, port, sniHost, path, query);
            } catch (Exception err) {
                lastErr = err;
            }
        }

        // Custom DoH endpoint or fallback if bootstrap IPs are unreachable
        try {
            return executeWireQueryDirectHttps(endpointUrl, query);
        } catch (Exception err) {
            if (lastErr != null) {
                throw lastErr;
            }
            throw err;
        }
    }

    private static List<String> executeWireQueryOverBootstrapSocket(
        String bootstrapIp,
        int port,
        String sniHost,
        String path,
        byte[] query
    ) throws Exception {
        Socket raw = new Socket();
        SSLSocket ssl = null;
        try {
            raw.setTcpNoDelay(true);
            raw.connect(new InetSocketAddress(bootstrapIp, port), CONNECT_TIMEOUT_MS);
            raw.setSoTimeout(READ_TIMEOUT_MS);

            SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            ssl = (SSLSocket) factory.createSocket(raw, sniHost, port, true);
            try {
                SSLParameters params = ssl.getSSLParameters();
                params.setServerNames(Collections.singletonList(new SNIHostName(sniHost)));
                params.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(params);
            } catch (Throwable ignored) {
            }

            ssl.startHandshake();
            HostnameVerifier verifier = HttpsURLConnection.getDefaultHostnameVerifier();
            if (!verifier.verify(sniHost, ssl.getSession())) {
                throw new SSLPeerUnverifiedException("DoH TLS hostname verification failed for " + sniHost);
            }

            String reqHeader =
                "POST " + path + " HTTP/1.1\r\n" +
                "Host: " + sniHost + "\r\n" +
                "Content-Type: application/dns-message\r\n" +
                "Accept: application/dns-message\r\n" +
                "User-Agent: WorkBench-DoH/1.1\r\n" +
                "Content-Length: " + query.length + "\r\n" +
                "Connection: close\r\n\r\n";

            OutputStream os = ssl.getOutputStream();
            os.write(reqHeader.getBytes(StandardCharsets.US_ASCII));
            os.write(query);
            os.flush();

            BufferedInputStream in = new BufferedInputStream(ssl.getInputStream(), 4096);
            String statusLine = readAsciiLine(in, 4096);
            if (statusLine == null || !statusLine.startsWith("HTTP/")) {
                throw new IOException("Invalid DoH HTTP response");
            }
            String[] parts = statusLine.split(" ");
            int code = parts.length >= 2 ? Integer.parseInt(parts[1].trim()) : 0;
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }

            int contentLength = -1;
            boolean isChunked = false;
            for (int i = 0; i < 64; i++) {
                String line = readAsciiLine(in, 4096);
                if (line == null || line.isEmpty()) break;
                String lower = line.toLowerCase(Locale.US);
                if (lower.startsWith("content-length:")) {
                    try {
                        contentLength = Integer.parseInt(line.substring("content-length:".length()).trim());
                    } catch (Throwable ignored) {
                    }
                } else if (lower.startsWith("transfer-encoding:") && lower.contains("chunked")) {
                    isChunked = true;
                }
            }

            byte[] wireBytes = isChunked ? readChunkedBody(in) : readFixedOrEofBody(in, contentLength);
            return parseDnsWireAddresses(wireBytes);
        } finally {
            try {
                if (ssl != null) ssl.close();
                else raw.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static List<String> executeWireQueryDirectHttps(String endpointUrl, byte[] query) throws Exception {
        HttpsURLConnection conn = null;
        try {
            URL url = new URL(endpointUrl);
            conn = (HttpsURLConnection) url.openConnection(Proxy.NO_PROXY);
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Content-Type", "application/dns-message");
            conn.setRequestProperty("Accept", "application/dns-message");
            conn.setRequestProperty("User-Agent", "WorkBench-DoH/1.1");
            conn.setFixedLengthStreamingMode(query.length);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(query);
                os.flush();
            }

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code);
            }

            byte[] responseBytes = readFixedOrEofBody(conn.getInputStream(), conn.getContentLength());
            return parseDnsWireAddresses(responseBytes);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAsciiLine(InputStream in, int maxLen) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
        int b;
        int count = 0;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                byte[] bytes = buf.toByteArray();
                int len = bytes.length;
                if (len > 0 && bytes[len - 1] == '\r') len--;
                return new String(bytes, 0, len, StandardCharsets.US_ASCII);
            }
            if (++count > maxLen) {
                throw new IOException("HTTP header line too long");
            }
            buf.write(b);
        }
        if (buf.size() == 0) return null;
        return buf.toString(StandardCharsets.US_ASCII.name());
    }

    private static byte[] readFixedOrEofBody(InputStream in, int contentLength) throws IOException {
        if (contentLength > MAX_WIRE_RESPONSE_BYTES) {
            throw new IOException("DoH response too large");
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream(contentLength > 0 ? contentLength : 512);
        byte[] buf = new byte[1024];
        int total = 0;
        int remaining = contentLength > 0 ? contentLength : Integer.MAX_VALUE;
        while (remaining > 0) {
            int toRead = Math.min(buf.length, remaining);
            int n = in.read(buf, 0, toRead);
            if (n == -1) break;
            total += n;
            if (total > MAX_WIRE_RESPONSE_BYTES) {
                throw new IOException("DoH response too large");
            }
            baos.write(buf, 0, n);
            if (contentLength > 0) remaining -= n;
        }
        return baos.toByteArray();
    }

    private static byte[] readChunkedBody(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(512);
        int total = 0;
        while (true) {
            String sizeLine = readAsciiLine(in, 256);
            if (sizeLine == null) break;
            int semi = sizeLine.indexOf(';');
            if (semi >= 0) sizeLine = sizeLine.substring(0, semi);
            int chunkSize = Integer.parseInt(sizeLine.trim(), 16);
            if (chunkSize == 0) break;
            if (chunkSize < 0 || total + chunkSize > MAX_WIRE_RESPONSE_BYTES) {
                throw new IOException("DoH chunked response too large");
            }
            byte[] chunk = new byte[chunkSize];
            int off = 0;
            while (off < chunkSize) {
                int n = in.read(chunk, off, chunkSize - off);
                if (n == -1) throw new IOException("Unexpected EOF in chunked DoH response");
                off += n;
            }
            out.write(chunk);
            total += chunkSize;
            readAsciiLine(in, 64); // trailing CRLF
        }
        return out.toByteArray();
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
