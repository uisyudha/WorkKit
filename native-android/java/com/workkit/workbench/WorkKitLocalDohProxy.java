package com.workkit.workbench;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebViewFeature;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-process IPv4 loopback HTTP/CONNECT proxy wired into Android WebView via
 * androidx.webkit.ProxyController.
 *
 * Allows Android WebView traffic (HTTPS, HTTP/2, WebSockets, POST, cookies, Turnstile, YouTube)
 * to resolve hostnames via WorkKitDohResolver (RFC 8484 DoH with bootstrap IPs) WITHOUT enabling
 * a system VPN or modifying Android Private DNS settings.
 *
 * End-to-end TLS stays untouched inside Chromium (SNI, certificate validation, and HTTP/2 remain native).
 *
 * Key hardening against ERR_PROXY_CONNECTION_FAILED:
 * - Explicitly binds to IPv4 127.0.0.1 (never InetAddress.getLoopbackAddress(), which can return ::1).
 * - Confirms the accept loop is running and reachable via a loopback self-probe before applying ProxyController.
 * - Clears ProxyController override before closing the listening socket on disable, guarded by a generation token.
 * - Adds ProxyConfig.Builder.addDirect() as a safety fallback if the local socket ever hiccups.
 */
public final class WorkKitLocalDohProxy {

    private static final String LOG_TAG = "WorkKitLocalDohProxy";
    private static final byte[] IPV4_LOOPBACK = new byte[] { 127, 0, 0, 1 };
    private static final int UPSTREAM_CONNECT_TIMEOUT_MS = 7000;
    private static final int UPSTREAM_IDLE_TIMEOUT_MS = 120000;
    private static final int CLIENT_HEADER_TIMEOUT_MS = 10000;
    private static final int SELF_PROBE_TIMEOUT_MS = 1200;
    private static final long ERROR_RETENTION_MS = 5L * 60L * 1000L;
    private static final int MAX_HEADER_LINE_BYTES = 16 * 1024;
    private static final int MAX_HEADER_LINES = 100;
    private static final int MAX_CONCURRENT_TUNNELS = 128;

    private static final Set<Integer> ALLOWED_WEB_PORTS = new HashSet<>(
        Arrays.asList(80, 443, 2052, 2053, 2082, 2083, 2086, 2087, 2095, 2096, 8080, 8443, 8880)
    );

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final Executor mainExecutor = mainHandler::post;
    private static final ExecutorService proxyExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "WorkKit-LocalDohProxy");
        t.setDaemon(true);
        return t;
    });
    private static final Semaphore tunnelPermits = new Semaphore(MAX_CONCURRENT_TUNNELS);

    private static final AtomicBoolean running = new AtomicBoolean(false);
    private static final AtomicBoolean proxyOverrideApplied = new AtomicBoolean(false);
    private static final AtomicBoolean starting = new AtomicBoolean(false);
    private static final AtomicLong lifecycleGen = new AtomicLong(0L);
    private static final AtomicInteger resolvedViaDohCount = new AtomicInteger(0);
    private static final AtomicInteger tunnelErrorCount = new AtomicInteger(0);

    private static volatile ServerSocket serverSocket = null;
    private static volatile int listenPort = 0;
    private static volatile String lastError = "";
    private static volatile String lastErrorHost = "";
    private static volatile long lastErrorAtMs = 0L;
    private static volatile String lastResolvedInfo = "";

    private static final class UpstreamConnection {
        final Socket socket;
        final String connectedIp;
        final boolean fromDoh;

        UpstreamConnection(Socket socket, String connectedIp, boolean fromDoh) {
            this.socket = socket;
            this.connectedIp = connectedIp;
            this.fromDoh = fromDoh;
        }
    }

    private WorkKitLocalDohProxy() {}

    public static synchronized void syncWithDohConfig(Context ctx) {
        if (ctx != null) {
            WorkKitDohResolver.ensureLoaded(ctx);
        }
        if (WorkKitDohResolver.isEnabled()) {
            startAndApplyOverrideAsync();
        } else {
            clearOverrideAndStop();
        }
    }

    public static boolean isProxyActive() {
        ServerSocket ss = serverSocket;
        return running.get() && proxyOverrideApplied.get() && ss != null && !ss.isClosed() && listenPort > 0;
    }

    public static int getListenPort() {
        return listenPort;
    }

    public static int getResolvedViaDohCount() {
        return resolvedViaDohCount.get();
    }

    public static int getTunnelErrorCount() {
        return tunnelErrorCount.get();
    }

    public static String getLastError() {
        String err = lastError;
        if (err == null || err.isEmpty()) return "";
        long at = lastErrorAtMs;
        if (at > 0L && (System.currentTimeMillis() - at) > ERROR_RETENTION_MS) {
            return "";
        }
        return err;
    }

    private static void setLastError(String host, String message) {
        lastErrorHost = host != null ? host.toLowerCase(Locale.US) : "";
        lastError = message != null ? message : "";
        lastErrorAtMs = lastError.isEmpty() ? 0L : System.currentTimeMillis();
    }

    private static void clearLastError() {
        lastErrorHost = "";
        lastError = "";
        lastErrorAtMs = 0L;
    }

    private static void clearLastErrorIfHostMatches(String host) {
        if (host == null || host.isEmpty()) return;
        if (host.equalsIgnoreCase(lastErrorHost)) {
            clearLastError();
        }
    }

    public static String getLastResolvedInfo() {
        return lastResolvedInfo != null ? lastResolvedInfo : "";
    }

    public static String getStatusMode() {
        if (!WorkKitDohResolver.isEnabled()) return "disabled";
        return isProxyActive() ? "web-proxy" : "resolver-bridge";
    }

    public static String getStatusSummary() {
        if (!WorkKitDohResolver.isEnabled()) {
            return "DoH nonaktif (DNS sistem)";
        }
        if (isProxyActive()) {
            return "Proxy DoH lokal aktif (127.0.0.1:" + listenPort + ") · tanpa VPN / Private DNS";
        }
        String err = getLastError();
        if (!err.isEmpty()) {
            return "Mode fallback DNS langsung: " + err;
        }
        return "Menyiapkan proxy DoH lokal...";
    }

    private static synchronized void startAndApplyOverrideAsync() {
        if (!isProxyOverrideSupported()) {
            setLastError("", "WebView perangkat belum mendukung ProxyController override");
            Log.w(LOG_TAG, lastError);
            return;
        }

        // Fast path: socket already alive on IPv4 127.0.0.1 and override active
        ServerSocket existing = serverSocket;
        if (running.get() && proxyOverrideApplied.get() && existing != null && !existing.isClosed() && listenPort > 0) {
            return;
        }

        if (!starting.compareAndSet(false, true)) {
            return;
        }

        final long gen = lifecycleGen.incrementAndGet();
        proxyExecutor.execute(() -> {
            try {
                ServerSocket ss = serverSocket;
                int port = listenPort;

                if (!running.get() || ss == null || ss.isClosed() || port <= 0) {
                    closeSocketQuietly(ss);
                    InetAddress ipv4Loopback = InetAddress.getByAddress(IPV4_LOOPBACK);
                    ServerSocket newSocket = new ServerSocket();
                    newSocket.setReuseAddress(true);
                    newSocket.bind(new InetSocketAddress(ipv4Loopback, 0), 128);
                    port = newSocket.getLocalPort();

                    if (lifecycleGen.get() != gen) {
                        closeSocketQuietly(newSocket);
                        return;
                    }

                    serverSocket = newSocket;
                    listenPort = port;
                    running.set(true);
                    clearLastError();

                    final CountDownLatch loopStarted = new CountDownLatch(1);
                    final ServerSocket acceptedSocket = newSocket;
                    proxyExecutor.execute(() -> acceptLoop(acceptedSocket, loopStarted));
                    loopStarted.await(500, TimeUnit.MILLISECONDS);
                    ss = newSocket;
                }

                // Verify IPv4 127.0.0.1:<port> is actually reachable before pointing WebView at it
                if (!verifyLoopbackReachable(port)) {
                    throw new IOException("Loopback proxy 127.0.0.1:" + port + " tidak merespons self-check");
                }

                if (lifecycleGen.get() != gen) {
                    return;
                }

                final int verifiedPort = port;
                mainHandler.post(() -> {
                    if (lifecycleGen.get() != gen || !running.get()) {
                        return;
                    }
                    try {
                        ProxyConfig config = new ProxyConfig.Builder()
                            .addProxyRule("http://127.0.0.1:" + verifiedPort)
                            .addDirect()
                            .addBypassRule("localhost")
                            .addBypassRule("127.0.0.1")
                            .addBypassRule("[::1]")
                            .addBypassRule("<local>")
                            .addBypassRule("*.local")
                            .addBypassRule("appassets.androidplatform.net")
                            .build();

                        ProxyController.getInstance().setProxyOverride(config, mainExecutor, () -> {
                            if (lifecycleGen.get() == gen && running.get()) {
                                proxyOverrideApplied.set(true);
                                clearLastError();
                                Log.i(LOG_TAG, "WebView ProxyController active -> http://127.0.0.1:" + verifiedPort);
                            }
                        });
                    } catch (Throwable err) {
                        proxyOverrideApplied.set(false);
                        setLastError("", err.getMessage() != null ? err.getMessage() : "Gagal menerapkan proxy WebView");
                        Log.e(LOG_TAG, lastError, err);
                    }
                });
            } catch (Throwable err) {
                running.set(false);
                proxyOverrideApplied.set(false);
                closeSocketQuietly(serverSocket);
                serverSocket = null;
                listenPort = 0;
                setLastError("", err.getMessage() != null ? err.getMessage() : "Gagal membuka proxy DoH lokal");
                Log.e(LOG_TAG, lastError, err);
            } finally {
                starting.set(false);
            }
        });
    }

    private static boolean verifyLoopbackReachable(int port) {
        Socket probe = new Socket();
        try {
            InetAddress ipv4Loopback = InetAddress.getByAddress(IPV4_LOOPBACK);
            probe.connect(new InetSocketAddress(ipv4Loopback, port), SELF_PROBE_TIMEOUT_MS);
            return true;
        } catch (Throwable err) {
            Log.w(LOG_TAG, "Loopback self-probe failed on 127.0.0.1:" + port, err);
            return false;
        } finally {
            safeClose(probe);
        }
    }

    private static synchronized void clearOverrideAndStop() {
        final long gen = lifecycleGen.incrementAndGet();
        final ServerSocket oldSocket = serverSocket;
        final boolean hadOverride = proxyOverrideApplied.get();

        running.set(false);
        starting.set(false);
        serverSocket = null;
        listenPort = 0;

        if (isProxyOverrideSupported() && hadOverride) {
            mainHandler.post(() -> {
                try {
                    ProxyController.getInstance().clearProxyOverride(mainExecutor, () -> {
                        if (lifecycleGen.get() == gen) {
                            proxyOverrideApplied.set(false);
                        }
                        closeSocketQuietly(oldSocket);
                        Log.i(LOG_TAG, "WebView ProxyController override cleared");
                    });
                } catch (Throwable ignored) {
                    if (lifecycleGen.get() == gen) {
                        proxyOverrideApplied.set(false);
                    }
                    closeSocketQuietly(oldSocket);
                }
            });
        } else {
            proxyOverrideApplied.set(false);
            closeSocketQuietly(oldSocket);
        }
    }

    private static boolean isProxyOverrideSupported() {
        try {
            return WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void acceptLoop(ServerSocket ss, CountDownLatch startedLatch) {
        startedLatch.countDown();
        while (running.get() && !ss.isClosed()) {
            try {
                Socket client = ss.accept();
                if (!tunnelPermits.tryAcquire()) {
                    sendSimpleError(client, 503, "Service Unavailable");
                    safeClose(client);
                    continue;
                }
                proxyExecutor.execute(() -> {
                    try {
                        handleClient(client);
                    } finally {
                        tunnelPermits.release();
                        safeClose(client);
                    }
                });
            } catch (IOException err) {
                if (!running.get() || ss.isClosed()) {
                    break;
                }
                setLastError("", "Proxy accept error: " + (err.getMessage() != null ? err.getMessage() : "IO error"));
                Log.w(LOG_TAG, lastError, err);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void handleClient(Socket client) {
        try {
            client.setTcpNoDelay(true);
            client.setSoTimeout(CLIENT_HEADER_TIMEOUT_MS);

            BufferedInputStream clientIn = new BufferedInputStream(client.getInputStream(), 8192);
            OutputStream clientOut = client.getOutputStream();

            String requestLine = readAsciiLine(clientIn);
            if (requestLine == null || requestLine.isEmpty()) return;

            String[] reqParts = requestLine.split(" ");
            if (reqParts.length < 3) {
                sendSimpleError(client, 400, "Bad Request");
                return;
            }
            String method = reqParts[0].trim().toUpperCase(Locale.US);
            String target = reqParts[1].trim();
            String version = reqParts[2].trim();

            List<String> headers = new ArrayList<>();
            for (int i = 0; i < MAX_HEADER_LINES; i++) {
                String h = readAsciiLine(clientIn);
                if (h == null || h.isEmpty()) break;
                headers.add(h);
            }

            if ("CONNECT".equals(method)) {
                handleConnectTunnel(client, clientIn, clientOut, target);
            } else {
                handlePlainHttpForward(client, clientIn, clientOut, method, target, version, headers);
            }
        } catch (Throwable err) {
            tunnelErrorCount.incrementAndGet();
        }
    }

    private static void handleConnectTunnel(
        Socket client,
        InputStream clientIn,
        OutputStream clientOut,
        String authority
    ) {
        String host = "";
        int port = 443;
        if (authority.startsWith("[")) {
            int closeBracket = authority.indexOf(']');
            if (closeBracket > 1) {
                host = authority.substring(1, closeBracket);
                if (closeBracket + 2 < authority.length() && authority.charAt(closeBracket + 1) == ':') {
                    port = parsePort(authority.substring(closeBracket + 2), 443);
                }
            }
        } else {
            int colon = authority.lastIndexOf(':');
            if (colon > 0) {
                host = authority.substring(0, colon).trim();
                port = parsePort(authority.substring(colon + 1), 443);
            } else {
                host = authority.trim();
            }
        }

        if (host.isEmpty() || WorkKitDohResolver.isPrivateOrLocalIpOrHost(host) || !ALLOWED_WEB_PORTS.contains(port)) {
            sendSimpleError(client, 403, "Forbidden");
            return;
        }

        UpstreamConnection conn = connectViaDoh(host, port);
        if (conn == null) {
            sendSimpleError(client, 504, "Gateway Timeout");
            return;
        }
        Socket upstream = conn.socket;
        final String targetHost = host;
        final String connectedIp = conn.connectedIp;
        final boolean resolvedViaDoh = conn.fromDoh;

        final AtomicLong clientToUpstreamBytes = new AtomicLong(0L);
        final AtomicLong upstreamToClientBytes = new AtomicLong(0L);
        final AtomicBoolean noTlsDiagnosticRecorded = new AtomicBoolean(false);

        try {
            client.setSoTimeout(UPSTREAM_IDLE_TIMEOUT_MS);
            upstream.setSoTimeout(UPSTREAM_IDLE_TIMEOUT_MS);
            upstream.setTcpNoDelay(true);

            clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            clientOut.flush();

            OutputStream upstreamOut = upstream.getOutputStream();
            InputStream upstreamIn = upstream.getInputStream();

            final Socket finalUpstream = upstream;
            proxyExecutor.execute(() -> {
                pipeBytes(clientIn, upstreamOut, clientToUpstreamBytes);
                if (clientToUpstreamBytes.get() > 0L && upstreamToClientBytes.get() == 0L) {
                    recordNoTlsResponse(targetHost, connectedIp, resolvedViaDoh, noTlsDiagnosticRecorded);
                }
                try {
                    finalUpstream.shutdownOutput();
                } catch (Throwable ignored) {
                }
            });
            pipeBytes(upstreamIn, clientOut, upstreamToClientBytes);
            if (clientToUpstreamBytes.get() > 0L && upstreamToClientBytes.get() == 0L) {
                recordNoTlsResponse(targetHost, connectedIp, resolvedViaDoh, noTlsDiagnosticRecorded);
            } else if (upstreamToClientBytes.get() > 0L) {
                clearLastErrorIfHostMatches(targetHost);
            }
        } catch (Throwable ignored) {
            tunnelErrorCount.incrementAndGet();
        } finally {
            safeClose(upstream);
        }
    }

    private static void recordNoTlsResponse(
        String host,
        String connectedIp,
        boolean fromDoh,
        AtomicBoolean recordedOnce
    ) {
        if (!recordedOnce.compareAndSet(false, true)) return;
        tunnelErrorCount.incrementAndGet();
        String msg = fromDoh
            ? "DoH OK (" + host + " -> " + connectedIp + "), TCP terhubung, tapi tidak ada balasan TLS (kemungkinan blokir SNI/DPI ISP, bukan DNS)"
            : "TCP terhubung ke " + host + " (" + connectedIp + "), tapi tidak ada balasan TLS (kemungkinan blokir SNI/DPI ISP)";
        setLastError(host, msg);
        Log.w(LOG_TAG, msg);
    }

    private static void handlePlainHttpForward(
        Socket client,
        InputStream clientIn,
        OutputStream clientOut,
        String method,
        String target,
        String version,
        List<String> headers
    ) {
        String host = "";
        int port = 80;
        String originPath = target;

        try {
            if (target.startsWith("http://") || target.startsWith("https://")) {
                URL u = new URL(target);
                host = u.getHost();
                port = u.getPort() > 0 ? u.getPort() : ("https".equalsIgnoreCase(u.getProtocol()) ? 443 : 80);
                String path = u.getPath() != null && !u.getPath().isEmpty() ? u.getPath() : "/";
                originPath = (u.getQuery() != null && !u.getQuery().isEmpty()) ? path + "?" + u.getQuery() : path;
            } else {
                for (String h : headers) {
                    if (h.toLowerCase(Locale.US).startsWith("host:")) {
                        String hostVal = h.substring(5).trim();
                        int colon = hostVal.lastIndexOf(':');
                        if (colon > 0 && !hostVal.startsWith("[")) {
                            host = hostVal.substring(0, colon).trim();
                            port = parsePort(hostVal.substring(colon + 1), 80);
                        } else {
                            host = hostVal;
                        }
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
            sendSimpleError(client, 400, "Bad Request");
            return;
        }

        if (host.isEmpty() || WorkKitDohResolver.isPrivateOrLocalIpOrHost(host) || !ALLOWED_WEB_PORTS.contains(port)) {
            sendSimpleError(client, 403, "Forbidden");
            return;
        }

        UpstreamConnection conn = connectViaDoh(host, port);
        if (conn == null) {
            sendSimpleError(client, 504, "Gateway Timeout");
            return;
        }
        Socket upstream = conn.socket;

        try {
            client.setSoTimeout(15000);
            upstream.setSoTimeout(30000);
            upstream.setTcpNoDelay(true);

            StringBuilder req = new StringBuilder();
            req.append(method).append(' ').append(originPath).append(' ').append(version).append("\r\n");
            long contentLength = 0L;
            boolean hasConnectionHeader = false;
            for (String h : headers) {
                String lower = h.toLowerCase(Locale.US);
                if (lower.startsWith("proxy-connection:") || lower.startsWith("proxy-authorization:")) {
                    continue;
                }
                if (lower.startsWith("connection:")) {
                    hasConnectionHeader = true;
                    req.append("Connection: close\r\n");
                    continue;
                }
                if (lower.startsWith("content-length:")) {
                    try {
                        contentLength = Long.parseLong(h.substring("content-length:".length()).trim());
                    } catch (Throwable ignored) {
                    }
                }
                req.append(h).append("\r\n");
            }
            if (!hasConnectionHeader) {
                req.append("Connection: close\r\n");
            }
            req.append("\r\n");

            OutputStream upstreamOut = upstream.getOutputStream();
            upstreamOut.write(req.toString().getBytes(StandardCharsets.US_ASCII));
            if (contentLength > 0) {
                pipeLimitedBytes(clientIn, upstreamOut, contentLength);
            }
            upstreamOut.flush();

            long bytesForwarded = pipeBytes(upstream.getInputStream(), clientOut, null);
            if (bytesForwarded > 0L) {
                clearLastErrorIfHostMatches(host);
            }
        } catch (Throwable ignored) {
            tunnelErrorCount.incrementAndGet();
        } finally {
            safeClose(upstream);
        }
    }

    private static UpstreamConnection connectViaDoh(String host, int port) {
        WorkKitDohResolver.ResolveResult result = WorkKitDohResolver.resolveHostDetailed(host, true);
        if (result.ips.isEmpty()) {
            tunnelErrorCount.incrementAndGet();
            setLastError(
                host,
                "DoH gagal resolve " + host + (result.error != null ? " (" + result.error + ")" : "")
            );
            return null;
        }

        if (result.fromDoh) {
            resolvedViaDohCount.incrementAndGet();
            lastResolvedInfo = host + " -> " + result.ips.get(0) + " (DoH)";
        }

        Exception lastConnectErr = null;
        for (String ip : result.ips) {
            if (WorkKitDohResolver.isPrivateOrLocalIpOrHost(ip)) {
                continue;
            }
            Socket sock = new Socket();
            try {
                sock.connect(new InetSocketAddress(ip, port), UPSTREAM_CONNECT_TIMEOUT_MS);
                return new UpstreamConnection(sock, ip, result.fromDoh);
            } catch (Exception err) {
                lastConnectErr = err;
                safeClose(sock);
            }
        }

        tunnelErrorCount.incrementAndGet();
        String errDetail = lastConnectErr != null && lastConnectErr.getMessage() != null
            ? lastConnectErr.getMessage()
            : "TCP timeout";
        String msg = result.fromDoh
            ? "DoH OK (" + host + " -> " + result.ips.get(0) + "), tapi TCP gagal (" + errDetail + " — kemungkinan blokir IP/SNI ISP, bukan DNS)"
            : "Koneksi gagal ke " + host + " (" + errDetail + ")";
        setLastError(host, msg);
        Log.w(LOG_TAG, msg);
        return null;
    }

    private static long pipeBytes(InputStream in, OutputStream out, AtomicLong byteCounter) {
        byte[] buf = new byte[32 * 1024];
        long total = 0L;
        try {
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (byteCounter != null) {
                    byteCounter.addAndGet(n);
                }
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (Throwable ignored) {
        }
        return total;
    }

    private static void pipeLimitedBytes(InputStream in, OutputStream out, long remaining) throws IOException {
        byte[] buf = new byte[16 * 1024];
        long left = remaining;
        while (left > 0) {
            int toRead = (int) Math.min(buf.length, left);
            int n = in.read(buf, 0, toRead);
            if (n == -1) break;
            out.write(buf, 0, n);
            left -= n;
        }
    }

    private static String readAsciiLine(InputStream in) throws IOException {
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
            if (++count > MAX_HEADER_LINE_BYTES) {
                throw new IOException("Header line too long");
            }
            buf.write(b);
        }
        if (buf.size() == 0) return null;
        return buf.toString(StandardCharsets.US_ASCII.name());
    }

    private static int parsePort(String raw, int fallback) {
        try {
            int p = Integer.parseInt(raw.trim());
            return (p > 0 && p <= 65535) ? p : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static void sendSimpleError(Socket client, int code, String reason) {
        try {
            String resp =
                "HTTP/1.1 " + code + " " + reason + "\r\n" +
                "Content-Type: text/plain\r\n" +
                "Content-Length: " + reason.length() + "\r\n" +
                "Connection: close\r\n\r\n" + reason;
            OutputStream out = client.getOutputStream();
            out.write(resp.getBytes(StandardCharsets.US_ASCII));
            out.flush();
        } catch (Throwable ignored) {
        }
    }

    private static void closeSocketQuietly(ServerSocket ss) {
        if (ss != null) {
            try {
                ss.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void safeClose(Socket sock) {
        if (sock != null) {
            try {
                sock.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
