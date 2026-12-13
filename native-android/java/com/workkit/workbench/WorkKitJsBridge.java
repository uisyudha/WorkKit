package com.workkit.workbench;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import androidx.javascriptengine.IsolateStartupParameters;
import androidx.javascriptengine.JavaScriptIsolate;
import androidx.javascriptengine.JavaScriptSandbox;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Evaluates JavaScript challenge payloads (e.g. yt-dlp-ejs YouTube n/sig solvers)
 * natively on Android using headless Chromium V8 (androidx.javascriptengine.JavaScriptSandbox)
 * with an isolated WebView Blob-Worker fallback for older devices.
 */
public final class WorkKitJsBridge {

    private static volatile JavaScriptSandbox sharedSandbox = null;
    private static final Object SANDBOX_LOCK = new Object();

    private WorkKitJsBridge() {}

    public static String evalJs(Context ctx, String script) throws Exception {
        if (ctx == null || script == null) {
            throw new IllegalArgumentException("Context and script are required");
        }
        Context appCtx = ctx.getApplicationContext();

        if (JavaScriptSandbox.isSupported()) {
            try {
                return evalViaSandbox(appCtx, script);
            } catch (Throwable sandboxErr) {
                resetSandbox();
            }
        }
        return evalViaWebViewWorker(appCtx, script);
    }

    private static JavaScriptSandbox getOrConnectSandbox(Context appCtx) throws Exception {
        synchronized (SANDBOX_LOCK) {
            if (sharedSandbox != null) {
                return sharedSandbox;
            }
            sharedSandbox = JavaScriptSandbox.createConnectedInstanceAsync(appCtx)
                .get(15, TimeUnit.SECONDS);
            return sharedSandbox;
        }
    }

    private static void resetSandbox() {
        synchronized (SANDBOX_LOCK) {
            if (sharedSandbox != null) {
                try {
                    sharedSandbox.close();
                } catch (Throwable ignored) {
                }
                sharedSandbox = null;
            }
        }
    }

    private static String wrapForConsoleCapture(String rawScript) {
        return "var __wkOut = [];\n"
            + "var console = {\n"
            + "  log: function() { for (var i = 0; i < arguments.length; i++) __wkOut.push(String(arguments[i])); },\n"
            + "  warn: function() {}, error: function() {}, info: function() {}, debug: function() {}\n"
            + "};\n"
            + "try {\n"
            + rawScript + "\n"
            + "} catch (e) {\n"
            + "  __wkOut = [JSON.stringify({ type: 'error', error: String(e && e.stack ? e.stack : e) })];\n"
            + "}\n"
            + "__wkOut.join('\\n');\n";
    }

    private static String evalViaSandbox(Context appCtx, String script) throws Exception {
        JavaScriptSandbox sandbox = getOrConnectSandbox(appCtx);
        JavaScriptIsolate isolate = null;
        File tempScriptFile = null;
        ParcelFileDescriptor pfd = null;
        try {
            try {
                IsolateStartupParameters params = new IsolateStartupParameters();
                if (sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE)) {
                    params.setMaxHeapSizeBytes(192L * 1024L * 1024L);
                }
                if (sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_EVALUATE_WITHOUT_TRANSACTION_LIMIT)) {
                    params.setMaxEvaluationReturnSizeBytes(16 * 1024 * 1024);
                }
                isolate = sandbox.createIsolate(params);
            } catch (Throwable paramErr) {
                isolate = sandbox.createIsolate();
            }

            String wrapped = wrapForConsoleCapture(script);
            byte[] utf8Bytes = wrapped.getBytes(StandardCharsets.UTF_8);

            if (utf8Bytes.length > 350_000
                && sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_EVALUATE_FROM_FD)) {
                tempScriptFile = File.createTempFile("wk_js_", ".js", appCtx.getCacheDir());
                try (FileOutputStream fos = new FileOutputStream(tempScriptFile)) {
                    fos.write(utf8Bytes);
                    fos.flush();
                }
                pfd = ParcelFileDescriptor.open(tempScriptFile, ParcelFileDescriptor.MODE_READ_ONLY);
                return isolate.evaluateJavaScriptAsync(pfd).get(30, TimeUnit.SECONDS);
            }

            return isolate.evaluateJavaScriptAsync(wrapped).get(30, TimeUnit.SECONDS);
        } finally {
            if (pfd != null) {
                try {
                    pfd.close();
                } catch (Throwable ignored) {
                }
            }
            if (tempScriptFile != null && tempScriptFile.exists()) {
                tempScriptFile.delete();
            }
            if (isolate != null) {
                try {
                    isolate.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String evalViaWebViewWorker(final Context appCtx, final String script) throws Exception {
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> resultRef = new AtomicReference<>();
        final AtomicReference<String> errorRef = new AtomicReference<>();
        final AtomicReference<WebView> webViewRef = new AtomicReference<>();

        final class JsWorkerHost {
            @JavascriptInterface
            public String getScript() {
                return script;
            }

            @JavascriptInterface
            public void postResult(String value) {
                resultRef.set(value != null ? value : "");
                latch.countDown();
            }

            @JavascriptInterface
            public void postError(String err) {
                errorRef.set(err != null ? err : "WebView JS Worker error");
                latch.countDown();
            }
        }

        mainHandler.post(() -> {
            try {
                WebView wv = new WebView(appCtx);
                webViewRef.set(wv);
                WebSettings settings = wv.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setAllowFileAccess(false);
                settings.setAllowContentAccess(false);
                wv.addJavascriptInterface(new JsWorkerHost(), "__wkJsHost");

                String html = "<!doctype html><html><body><script>\n"
                    + "try {\n"
                    + "  var __code = __wkJsHost.getScript();\n"
                    + "  var __wSrc = \"self.onmessage=function(ev){var __wkOut=[];var console={log:function(){for(var i=0;i<arguments.length;i++)__wkOut.push(String(arguments[i]));},warn:function(){},error:function(){},info:function(){},debug:function(){}};try{(new Function('console',ev.data))(console);self.postMessage(__wkOut.join(String.fromCharCode(10)));}catch(e){self.postMessage(JSON.stringify({type:'error',error:String(e&&e.stack?e.stack:e)}));}};\";\n"
                    + "  var __blob = new Blob([__wSrc], { type: 'application/javascript' });\n"
                    + "  var __u = URL.createObjectURL(__blob);\n"
                    + "  var __w = new Worker(__u);\n"
                    + "  __w.onmessage = function(ev){ try{URL.revokeObjectURL(__u);}catch(x){} __wkJsHost.postResult(String(ev.data || '')); };\n"
                    + "  __w.onerror = function(ev){ try{URL.revokeObjectURL(__u);}catch(x){} __wkJsHost.postError(String(ev && ev.message ? ev.message : 'Worker error')); };\n"
                    + "  __w.postMessage(__code);\n"
                    + "} catch (err) {\n"
                    + "  __wkJsHost.postError(String(err && err.stack ? err.stack : err));\n"
                    + "}\n"
                    + "</script></body></html>";
                wv.loadDataWithBaseURL("https://localhost/", html, "text/html", "utf-8", null);
            } catch (Throwable err) {
                errorRef.set(err.getMessage() != null ? err.getMessage() : "WebView init failed");
                latch.countDown();
            }
        });

        try {
            boolean finished = latch.await(30, TimeUnit.SECONDS);
            if (!finished) {
                throw new Exception("Timed out waiting for WebView JS evaluation");
            }
            if (errorRef.get() != null) {
                throw new Exception(errorRef.get());
            }
            return resultRef.get() != null ? resultRef.get() : "";
        } finally {
            mainHandler.post(() -> {
                WebView wv = webViewRef.get();
                if (wv != null) {
                    try {
                        wv.stopLoading();
                        wv.destroy();
                    } catch (Throwable ignored) {
                    }
                }
            });
        }
    }
}
