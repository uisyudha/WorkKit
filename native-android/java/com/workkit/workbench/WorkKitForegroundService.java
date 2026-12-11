package com.workkit.workbench;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;

public class WorkKitForegroundService extends Service {

    public static final String ACTION_START_OR_UPDATE = "com.workkit.workbench.action.START_OR_UPDATE";
    public static final String ACTION_FINISH = "com.workkit.workbench.action.FINISH";

    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_DETAIL = "detail";
    public static final String EXTRA_KIND = "kind"; // "download" | "convert"
    public static final String EXTRA_PROGRESS = "progress"; // -1 = indeterminate, 0..100
    public static final String EXTRA_SUCCESS = "success";

    private static final String CHANNEL_ONGOING_ID = "workkit_background_tasks";
    private static final String CHANNEL_DONE_ID = "workkit_task_results";
    private static final int NOTIFICATION_ONGOING_ID = 4101;
    private static final int NOTIFICATION_DONE_ID = 4102;

    private static volatile WorkKitForegroundService activeInstance = null;
    private PowerManager.WakeLock wakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        activeInstance = this;
        ensureChannels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            cleanupWakeLock();
            MainActivity.keepWebViewActiveInBackground = false;
            stopForegroundCompat();
            stopSelf();
            return START_NOT_STICKY;
        }

        String action = intent.getAction();
        if (ACTION_FINISH.equals(action)) {
            String title = intent.getStringExtra(EXTRA_TITLE);
            String detail = intent.getStringExtra(EXTRA_DETAIL);
            boolean success = intent.getBooleanExtra(EXTRA_SUCCESS, true);

            MainActivity.keepWebViewActiveInBackground = false;
            cleanupWakeLock();
            stopForegroundCompat();

            if (title != null && !title.isEmpty()) {
                postCompletionNotification(title, detail != null ? detail : "", success);
            }
            stopSelf();
            return START_NOT_STICKY;
        }

        String title = intent.getStringExtra(EXTRA_TITLE);
        String detail = intent.getStringExtra(EXTRA_DETAIL);
        String kind = intent.getStringExtra(EXTRA_KIND);
        int progress = intent.getIntExtra(EXTRA_PROGRESS, -1);

        if (title == null || title.isEmpty()) {
            title = "WorkBench berjalan di background";
        }
        if (detail == null) {
            detail = "";
        }

        MainActivity.keepWebViewActiveInBackground = true;
        acquireWakeLock();

        Notification notification = buildOngoingNotification(title, detail, kind, progress);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    NOTIFICATION_ONGOING_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                );
            } else {
                startForeground(NOTIFICATION_ONGOING_ID, notification);
            }
        } catch (Throwable err) {
            MainActivity.keepWebViewActiveInBackground = false;
            cleanupWakeLock();
            stopSelf();
        }

        return START_NOT_STICKY;
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        super.onTimeout(startId, fgsType);
        MainActivity.keepWebViewActiveInBackground = false;
        cleanupWakeLock();
        stopForegroundCompat();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (activeInstance == this) {
            activeInstance = null;
        }
        MainActivity.keepWebViewActiveInBackground = false;
        cleanupWakeLock();
        super.onDestroy();
    }

    public static void finishActive(Context context, String title, String detail, boolean success) {
        MainActivity.keepWebViewActiveInBackground = false;
        WorkKitForegroundService instance = activeInstance;
        if (instance != null) {
            instance.cleanupWakeLock();
            instance.stopForegroundCompat();
            if (title != null && !title.isEmpty()) {
                instance.postCompletionNotification(title, detail != null ? detail : "", success);
            }
            instance.stopSelf();
            return;
        }
        try {
            Intent intent = new Intent(context, WorkKitForegroundService.class);
            intent.setAction(ACTION_FINISH);
            intent.putExtra(EXTRA_TITLE, title);
            intent.putExtra(EXTRA_DETAIL, detail);
            intent.putExtra(EXTRA_SUCCESS, success);
            context.startService(intent);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE);
            } else {
                stopForeground(true);
            }
        } catch (Throwable ignored) {
        }
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WorkBench:BackgroundTask");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(60 * 60 * 1000L);
            }
        } catch (Throwable ignored) {
        }
    }

    private void cleanupWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Throwable ignored) {
        }
    }

    private void ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;

            NotificationChannel ongoing = new NotificationChannel(
                CHANNEL_ONGOING_ID,
                "Proses Download & Konversi",
                NotificationManager.IMPORTANCE_LOW
            );
            ongoing.setDescription("Menampilkan progres download atau konversi video saat aplikasi di-minimize");
            ongoing.setShowBadge(false);
            nm.createNotificationChannel(ongoing);

            NotificationChannel done = new NotificationChannel(
                CHANNEL_DONE_ID,
                "Status Tugas Selesai",
                NotificationManager.IMPORTANCE_DEFAULT
            );
            done.setDescription("Notifikasi ketika proses download atau konversi selesai");
            nm.createNotificationChannel(done);
        }
    }

    private PendingIntent createOpenAppPendingIntent() {
        Intent launchIntent = new Intent(this, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getActivity(this, 0, launchIntent, flags);
    }

    private Notification buildOngoingNotification(String title, String detail, String kind, int progress) {
        int smallIcon = "convert".equals(kind)
            ? android.R.drawable.stat_notify_sync
            : android.R.drawable.stat_sys_download;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ONGOING_ID)
            .setContentTitle(title)
            .setContentText(detail)
            .setSmallIcon(smallIcon)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(createOpenAppPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS);

        if (progress >= 0 && progress <= 100) {
            builder.setProgress(100, progress, false);
        } else {
            builder.setProgress(0, 0, true);
        }

        return builder.build();
    }

    private void postCompletionNotification(String title, String detail, boolean success) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        int smallIcon = success
            ? android.R.drawable.stat_sys_download_done
            : android.R.drawable.stat_notify_error;

        Notification notification = new NotificationCompat.Builder(this, CHANNEL_DONE_ID)
            .setContentTitle(title)
            .setContentText(detail)
            .setSmallIcon(smallIcon)
            .setAutoCancel(true)
            .setContentIntent(createOpenAppPendingIntent())
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build();

        try {
            nm.notify(NOTIFICATION_DONE_ID, notification);
        } catch (Throwable ignored) {
        }
    }
}
