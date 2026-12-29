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
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-process loopback HTTP/CONNECT proxy wired into Android WebView via androidx.webkit.ProxyController.
 *
 * Allows Android WebView traffic (HTTPS, HTTP/2, WebSockets, POST, cookies, Turnstile, YouTube)
 * to resolve hostnames via WorkKitDohResolver (RFC 8484 DoH with bootstrap IPs) WITHOUT enabling
 * a system VPN or modifying Android Private DNS settings.
 *
 * End-to-end TLS stays untouched inside Chromium (SNI, certificate validation, and HTTP/2 remain native).
 */
public final class WorkKitLocalDohProxy {

    private static final String LOG_TAG = "WorkKitLocalDohProxy";
    private static final int UPSTREAM_CONNECT_TIMEOUT_MS = 7000;
    private static final int CLIENT_HEADER_TIMEOUT_MS = 10000;
    private static final int MAX_HEADER_LINE_BYTES = 16 * 1024;
    private static final int MAX_HEADER_LINES = 100;
    private static final int MAX_CONCURRENT_TUNNELS = 64;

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
    private static final AtomicInteger resolvedViaDohCount = new AtomicInteger(0);
    private static final AtomicInteger tunnelErrorCount = new AtomicInteger(0);

    private static volatile ServerSocket serverSocket = null;
    private static volatile int listenPort = 0;
    private static volatile String lastError = "";
    private static volatile String lastResolvedInfo = "";

    private WorkKitLocalDohProxy() {}

    public static synchronized void syncWithDohConfig(Context ctx) {
        if (ctx != null) {
            WorkKitDohResolver.ensureLoaded(ctx);
        }
        if (WorkKitDohResolver.isEnabled()) {
            startAndApplyOverride();
        } else {
            clearOverrideAndStop();
        }
    }

    public static boolean isProxyActive() {
        return running.get() && proxyOverrideApplied.get() && listenPort > 0;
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
        return lastError != null ? lastError : "";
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
        if (!lastError.isEmpty()) {
            return "Mode fallback resolver: " + lastError;
        }
        return "Menyiapkan proxy DoH lokal...";
    }

    private static synchronized void startAndApplyOverride() {
        if (!isProxyOverrideSupported()) {
            lastError = "WebView perangkat belum mendukung ProxyController override";
            Log.w(LOG_TAG, lastError);
            return;
        }

        if (!running.get() || serverSocket == null || serverSocket.isClosed()) {
            try {
                ServerSocket ss = new ServerSocket(0, 64, InetAddress.getLoopbackAddress());
                serverSocket = ss;
                listenPort = ss.getLocalPort();
                running.set(true);
                lastError = "";
                proxyExecutor.execute(() -> acceptLoop(ss));
                Log.i(LOG_TAG, "Started local DoH proxy on 127.0.0.1:" + listenPort);
            } catch (Throwable err) {
                lastError = err.getMessage() != null ? err.getMessage() : "Gagal membuka proxy DoH lokal";
                Log.e(LOG_TAG, lastError, err);
                running.set(false);
                listenPort = 0;
                return;
            }
        }

        final int port = listenPort;
        mainHandler.post(() -> {
            try {
                ProxyConfig config = new ProxyConfig.Builder()
                    .addProxyRule("http://127.0.0.1:" + port)
                    .addBypassRule("localhost")
                    .addBypassRule("127.0.0.1")
                    .addBypassRule("[::1]")
                    .addBypassRule("<local>")
                    .addBypassRule("*.local")
                    .addBypassRule("appassets.androidplatform.net")
                    .build();

                ProxyController.getInstance().setProxyOverride(config, mainExecutor, () -> {
                    proxyOverrideApplied.set(true);
                    Log.i(LOG_TAG, "WebView ProxyController override active -> 127.0.0.1:" + port);
                });
            } catch (Throwable err) {
                proxyOverrideApplied.set(false);
                lastError = err.getMessage() != null ? err.getMessage() : "Gagal menerapkan proxy WebView";
                Log.e(LOG_TAG, lastError, err);
            }
        });
    }

    private static synchronized void clearOverrideAndStop() {
        running.set(false);
        final ServerSocket ss = serverSocket;
        serverSocket = null;
        listenPort = 0;
        if (ss != null) {
            try {
                ss.close();
            } catch (Throwable ignored) {
            }
        }

        if (isProxyOverrideSupported() && proxyOverrideApplied.get()) {
            mainHandler.post(() -> {
                try {
                    ProxyController.getInstance().clearProxyOverride(mainExecutor, () -> {
                        proxyOverrideApplied.set(false);
                        Log.i(LOG_TAG, "WebView ProxyController override cleared");
                    });
                } catch (Throwable ignored) {
                    proxyOverrideApplied.set(false);
                }
            });
        } else {
            proxyOverrideApplied.set(false);
        }
    }

    private static boolean isProxyOverrideSupported() {
        try {
            return WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void acceptLoop(ServerSocket ss) {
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

        Socket upstream = connectViaDoh(host, port);
        if (upstream == null) {
            sendSimpleError(client, 504, "Gateway Timeout");
            return;
        }

        try {
            client.setSoTimeout(0);
            upstream.setSoTimeout(0);
            upstream.setTcpNoDelay(true);

            clientOut.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            clientOut.flush();

            OutputStream upstreamOut = upstream.getOutputStream();
            InputStream upstreamIn = upstream.getInputStream();

            final Socket finalUpstream = upstream;
            proxyExecutor.execute(() -> {
                pipeBytes(clientIn, upstreamOut);
                try {
                    finalUpstream.shutdownOutput();
                } catch (Throwable ignored) {
                }
            });
            pipeBytes(upstreamIn, clientOut);
        } catch (Throwable ignored) {
            tunnelErrorCount.incrementAndGet();
        } finally {
            safeClose(upstream);
        }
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

        Socket upstream = connectViaDoh(host, port);
        if (upstream == null) {
            sendSimpleError(client, 504, "Gateway Timeout");
            return;
        }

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

            pipeBytes(upstream.getInputStream(), clientOut);
        } catch (Throwable ignored) {
            tunnelErrorCount.incrementAndGet();
        } finally {
            safeClose(upstream);
        }
    }

    private static Socket connectViaDoh(String host, int port) {
        WorkKitDohResolver.ResolveResult result = WorkKitDohResolver.resolveHostDetailed(host, true);
        if (result.ips.isEmpty()) {
            tunnelErrorCount.incrementAndGet();
            lastError = "DoH gagal resolve " + host + (result.error != null ? " (" + result.error + ")" : "");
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
                lastError = "";
                return sock;
            } catch (Exception err) {
                lastConnectErr = err;
                safeClose(sock);
            }
        }

        tunnelErrorCount.incrementAndGet();
        String errDetail = lastConnectErr != null && lastConnectErr.getMessage() != null
            ? lastConnectErr.getMessage()
            : "TCP timeout";
        lastError = result.fromDoh
            ? "DoH OK (" + host + " -> " + result.ips.get(0) + "), tapi TCP gagal (" + errDetail + " — kemungkinan blokir IP/SNI ISP, bukan DNS)"
            : "Koneksi gagal ke " + host + " (" + errDetail + ")";
        return null;
    }

    private static void pipeBytes(InputStream in, OutputStream out) {
        byte[] buf = new byte[32 * 1024];
        try {
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                out.flush();
            }
        } catch (Throwable ignored) {
        }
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

    private static void safeClose(Socket sock) {
        if (sock != null) {
            try {
                sock.close();
            } catch (Throwable ignored) {
            }
        }
    }
}
