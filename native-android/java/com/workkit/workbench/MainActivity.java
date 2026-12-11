package com.workkit.workbench;

import android.os.Build;
import android.os.Bundle;
import android.webkit.WebView;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    public static volatile boolean keepWebViewActiveInBackground = false;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(WorkKitNativePlugin.class);
        super.onCreate(savedInstanceState);
    }

    @Override
    public void onPause() {
        super.onPause();
        keepWebViewTimersAliveIfNeeded();
    }

    @Override
    public void onStop() {
        super.onStop();
        keepWebViewTimersAliveIfNeeded();
    }

    private void keepWebViewTimersAliveIfNeeded() {
        if (!keepWebViewActiveInBackground) {
            return;
        }
        try {
            if (getBridge() != null) {
                WebView webView = getBridge().getWebView();
                if (webView != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
                    }
                    webView.onResume();
                    webView.resumeTimers();
                }
            }
        } catch (Throwable ignored) {
        }
    }
}
