package com.workkit.workbench;

import android.app.PictureInPictureParams;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Rational;
import android.view.KeyEvent;
import android.webkit.WebView;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    public interface PipStateListener {
        void onPipStateChanged(boolean inPipMode);
    }

    public static volatile MainActivity currentInstance = null;
    public static volatile boolean keepWebViewActiveInBackground = false;
    public static volatile boolean autoEnterPipOnLeave = false;
    public static volatile boolean isActivityInBackground = false;
    public static volatile long lastBackgroundAtMs = 0L;
    private static volatile PipStateListener pipStateListener = null;
    private final Handler lifecycleHandler = new Handler(Looper.getMainLooper());

    public static void setPipStateListener(PipStateListener listener) {
        pipStateListener = listener;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        currentInstance = this;
        registerPlugin(WorkKitNativePlugin.class);
        super.onCreate(savedInstanceState);
    }

    @Override
    public void onStart() {
        isActivityInBackground = false;
        super.onStart();
    }

    @Override
    public void onResume() {
        isActivityInBackground = false;
        super.onResume();
        if (keepWebViewActiveInBackground || WorkKitSmartBrowser.shouldKeepBackgroundPlayback()) {
            keepWebViewTimersAliveIfNeeded();
        }
    }

    @Override
    public void onDestroy() {
        if (currentInstance == this) {
            currentInstance = null;
        }
        WorkKitSmartBrowser.closeEmbedded();
        super.onDestroy();
    }

    public boolean enterSystemPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false;
        }
        try {
            if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                return false;
            }
            if (isFinishing() || isDestroyed()) {
                return false;
            }
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                .setAspectRatio(new Rational(16, 9));
            if (Build.VERSION.SDK_INT >= 31) {
                builder.setAutoEnterEnabled(autoEnterPipOnLeave);
            }
            return enterPictureInPictureMode(builder.build());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void updatePipAutoEnter(final boolean enabled) {
        autoEnterPipOnLeave = enabled;
        if (Build.VERSION.SDK_INT >= 31) {
            runOnUiThread(() -> {
                try {
                    if (!isFinishing() && !isDestroyed()) {
                        PictureInPictureParams params = new PictureInPictureParams.Builder()
                            .setAspectRatio(new Rational(16, 9))
                            .setAutoEnterEnabled(enabled)
                            .build();
                        setPictureInPictureParams(params);
                    }
                } catch (Throwable ignored) {
                }
            });
        }
    }

    @Override
    public void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (autoEnterPipOnLeave && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                if (!isInPictureInPictureMode()) {
                    enterSystemPipMode();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        WorkKitSmartBrowser.setPipFullScreenMode(isInPictureInPictureMode);
        PipStateListener listener = pipStateListener;
        if (listener != null) {
            listener.onPipStateChanged(isInPictureInPictureMode);
        }
        keepWebViewTimersAliveIfNeeded();
    }

    @Override
    public void onPause() {
        isActivityInBackground = true;
        lastBackgroundAtMs = System.currentTimeMillis();
        super.onPause();
        scheduleBackgroundKeepAliveBurst();
    }

    @Override
    public void onStop() {
        isActivityInBackground = true;
        lastBackgroundAtMs = System.currentTimeMillis();
        super.onStop();
        scheduleBackgroundKeepAliveBurst();
    }

    private void scheduleBackgroundKeepAliveBurst() {
        keepWebViewTimersAliveIfNeeded();
        if (!keepWebViewActiveInBackground && !WorkKitSmartBrowser.shouldKeepBackgroundPlayback()) {
            return;
        }
        lifecycleHandler.postDelayed(this::keepWebViewTimersAliveIfNeeded, 80L);
        lifecycleHandler.postDelayed(this::keepWebViewTimersAliveIfNeeded, 260L);
        lifecycleHandler.postDelayed(() -> WorkKitSmartBrowser.enforceBackgroundPlaybackGuard(), 350L);
    }

    private void keepWebViewTimersAliveIfNeeded() {
        boolean inPip = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                inPip = isInPictureInPictureMode();
            } catch (Throwable ignored) {
            }
        }
        if (!keepWebViewActiveInBackground && !WorkKitSmartBrowser.shouldKeepBackgroundPlayback() && !inPip) {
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
            WorkKitSmartBrowser.resumeEmbeddedInBackground();
        } catch (Throwable ignored) {
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (
            event != null &&
            event.getKeyCode() == KeyEvent.KEYCODE_BACK &&
            WorkKitSmartBrowser.isEmbeddedFullscreenActive()
        ) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                WorkKitSmartBrowser.exitEmbeddedFullscreen();
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
