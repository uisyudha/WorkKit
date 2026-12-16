package com.workkit.workbench;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadata;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.webkit.CookieManager;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.Contrast;
import androidx.media3.effect.FrameDropEffect;
import androidx.media3.effect.Presentation;
import androidx.media3.transformer.AudioEncoderSettings;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.EncoderSelector;
import androidx.media3.transformer.EncoderUtil;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;
import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.FFmpegSessionCompleteCallback;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.Log;
import com.arthenica.ffmpegkit.LogCallback;
import com.arthenica.ffmpegkit.MediaInformation;
import com.arthenica.ffmpegkit.MediaInformationSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.arthenica.ffmpegkit.Statistics;
import com.arthenica.ffmpegkit.StatisticsCallback;
import com.arthenica.ffmpegkit.StreamInformation;
import com.google.common.collect.ImmutableList;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

public class WorkKitForegroundService extends Service {

    public static final String ACTION_START_OR_UPDATE = "com.workkit.workbench.action.START_OR_UPDATE";
    public static final String ACTION_RUN_DOWNLOAD = "com.workkit.workbench.action.RUN_DOWNLOAD";
    public static final String ACTION_RUN_TRANSFORM = "com.workkit.workbench.action.RUN_TRANSFORM";
    public static final String ACTION_CANCEL_TASK = "com.workkit.workbench.action.CANCEL_TASK";
    public static final String ACTION_FINISH = "com.workkit.workbench.action.FINISH";
    public static final String ACTION_MEDIA_START_OR_UPDATE = "com.workkit.workbench.action.MEDIA_START_OR_UPDATE";
    public static final String ACTION_MEDIA_CONTROL = "com.workkit.workbench.action.MEDIA_CONTROL";
    public static final String ACTION_MEDIA_STOP = "com.workkit.workbench.action.MEDIA_STOP";

    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_DETAIL = "detail";
    public static final String EXTRA_KIND = "kind";
    public static final String EXTRA_PROGRESS = "progress";
    public static final String EXTRA_SUCCESS = "success";

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_QUALITY = "quality";
    public static final String EXTRA_TASK_ID = "taskId";
    public static final String EXTRA_TARGET_DIR = "targetDir";
    public static final String EXTRA_FORMAT_ID = "formatId";
    public static final String EXTRA_CONVERT_TO_MP3 = "convertToMp3";

    public static final String EXTRA_CLIPS_JSON = "clipsJson";
    public static final String EXTRA_TARGET_WIDTH = "targetWidth";
    public static final String EXTRA_TARGET_HEIGHT = "targetHeight";
    public static final String EXTRA_BITRATE = "bitrate";
    public static final String EXTRA_AUDIO_BITRATE = "audioBitrate";
    public static final String EXTRA_VIDEO_CODEC = "videoCodec";
    public static final String EXTRA_SPEED_MODE = "speedMode";
    public static final String EXTRA_FORCE_TRANSCODE = "forceTranscode";
    public static final String EXTRA_OUT_FILENAME = "outFilename";

    public static final String EXTRA_MEDIA_TITLE = "mediaTitle";
    public static final String EXTRA_MEDIA_ARTIST = "mediaArtist";
    public static final String EXTRA_MEDIA_PLAYING = "mediaPlaying";
    public static final String EXTRA_MEDIA_POSITION_MS = "mediaPositionMs";
    public static final String EXTRA_MEDIA_DURATION_MS = "mediaDurationMs";
    public static final String EXTRA_MEDIA_COMMAND = "mediaCommand";

    private static final String CHANNEL_ONGOING_ID = "workkit_background_tasks";
    private static final String CHANNEL_DONE_ID = "workkit_task_results";
    private static final String CHANNEL_MEDIA_ID = "workkit_media_playback";
    private static final int NOTIFICATION_ONGOING_ID = 4101;
    private static final int NOTIFICATION_DONE_ID = 4102;
    private static final int NOTIFICATION_MEDIA_ID = 4103;

    public static class DownloadTaskSnapshot {
        public volatile String taskId;
        public volatile String status = "downloading";
        public volatile int progress = 0;
        public volatile long downloadedBytes = 0L;
        public volatile long totalBytes = 0L;
        public volatile String filePath = "";
        public volatile String publicPath = "";
        public volatile String filename = "";
        public volatile String title = "";
        public volatile String mimeType = "";
        public volatile String encoderInfo = "";
        public volatile String error = "";
    }

    public interface DownloadCallback {
        void onProgress(String taskId, int progress, long downloadedBytes, long totalBytes);
        void onComplete(DownloadTaskSnapshot snapshot);
        void onError(DownloadTaskSnapshot snapshot);
    }

    public interface MediaSessionActionListener {
        void onAction(String action);
    }

    private static volatile WorkKitForegroundService activeInstance = null;
    private static final Map<String, DownloadTaskSnapshot> taskSnapshots = new ConcurrentHashMap<>();
    private static final Map<String, DownloadCallback> taskCallbacks = new ConcurrentHashMap<>();
    private static final Set<String> cancelledTaskIds = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> activeFfmpegSessionIds = new ConcurrentHashMap<>();
    private static final Map<String, Transformer> activeMedia3Transformers = new ConcurrentHashMap<>();
    private static final Map<String, Set<HttpURLConnection>> activeHttpConnections = new ConcurrentHashMap<>();
    private static final AtomicInteger activeJobs = new AtomicInteger(0);
    private static volatile long lastNotifyMs = 0L;
    private static volatile MediaSessionActionListener mediaActionListener = null;
    private static volatile boolean mediaPlaybackActive = false;
    private static volatile String currentMediaTitle = "YouTube Ad-Free";
    private static volatile String currentMediaArtist = "WorkBench Smart Browser";
    private static volatile boolean currentMediaPlaying = false;
    private static volatile long currentMediaPositionMs = 0L;
    private static volatile long currentMediaDurationMs = 0L;

    private final ExecutorService downloadExecutor = Executors.newCachedThreadPool();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private MediaSession mediaSession;
    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private final AudioManager.OnAudioFocusChangeListener audioFocusListener = focusChange -> {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
            dispatchMediaAction("pause");
            handleMediaStartOrUpdate(currentMediaTitle, currentMediaArtist, false, currentMediaPositionMs, currentMediaDurationMs);
        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN && mediaPlaybackActive && !currentMediaPlaying) {
            dispatchMediaAction("play");
            handleMediaStartOrUpdate(currentMediaTitle, currentMediaArtist, true, currentMediaPositionMs, currentMediaDurationMs);
        }
    };

    public static void setMediaSessionActionListener(MediaSessionActionListener listener) {
        mediaActionListener = listener;
    }

    public static void startOrUpdateMediaPlayback(
        Context ctx,
        String title,
        String artist,
        boolean isPlaying
    ) {
        startOrUpdateMediaPlayback(ctx, title, artist, isPlaying, 0L, 0L);
    }

    public static void startOrUpdateMediaPlayback(
        Context ctx,
        String title,
        String artist,
        boolean isPlaying,
        long positionMs,
        long durationMs
    ) {
        if (ctx == null) return;
        try {
            Context appCtx = ctx.getApplicationContext();
            Intent intent = new Intent(appCtx, WorkKitForegroundService.class);
            intent.setAction(ACTION_MEDIA_START_OR_UPDATE);
            intent.putExtra(EXTRA_MEDIA_TITLE, title != null && !title.isEmpty() ? title : "YouTube Ad-Free");
            intent.putExtra(EXTRA_MEDIA_ARTIST, artist != null && !artist.isEmpty() ? artist : "WorkBench");
            intent.putExtra(EXTRA_MEDIA_PLAYING, isPlaying);
            intent.putExtra(EXTRA_MEDIA_POSITION_MS, Math.max(0L, positionMs));
            intent.putExtra(EXTRA_MEDIA_DURATION_MS, Math.max(0L, durationMs));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appCtx.startForegroundService(intent);
            } else {
                appCtx.startService(intent);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void stopMediaPlayback(Context ctx) {
        if (ctx == null) return;
        mediaPlaybackActive = false;
        currentMediaPlaying = false;
        try {
            Context appCtx = ctx.getApplicationContext();
            Intent intent = new Intent(appCtx, WorkKitForegroundService.class);
            intent.setAction(ACTION_MEDIA_STOP);
            appCtx.startService(intent);
        } catch (Throwable ignored) {
        }
    }

    public static void setDownloadCallback(String taskId, DownloadCallback callback) {
        if (taskId == null) return;
        if (callback == null) {
            taskCallbacks.remove(taskId);
        } else {
            taskCallbacks.put(taskId, callback);
        }
    }

    public static DownloadTaskSnapshot getTaskSnapshot(String taskId) {
        return taskId != null ? taskSnapshots.get(taskId) : null;
    }

    public static boolean isTaskCancelled(String taskId) {
        return taskId != null && !taskId.isEmpty() && cancelledTaskIds.contains(taskId);
    }

    private static void registerHttpConnection(String taskId, HttpURLConnection conn) {
        if (taskId == null || taskId.isEmpty() || conn == null) return;
        activeHttpConnections
            .computeIfAbsent(taskId, k -> ConcurrentHashMap.newKeySet())
            .add(conn);
    }

    private static void unregisterHttpConnection(String taskId, HttpURLConnection conn) {
        if (taskId == null || taskId.isEmpty() || conn == null) return;
        Set<HttpURLConnection> set = activeHttpConnections.get(taskId);
        if (set != null) {
            set.remove(conn);
        }
    }

    public static void cancelTask(Context ctx, String taskId) {
        if (taskId == null || taskId.isEmpty()) return;
        cancelledTaskIds.add(taskId);

        Long ffSessionId = activeFfmpegSessionIds.remove(taskId);
        if (ffSessionId != null) {
            try {
                FFmpegKit.cancel(ffSessionId);
            } catch (Throwable ignored) {
            }
        }

        final Transformer activeTr = activeMedia3Transformers.remove(taskId);
        if (activeTr != null) {
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    activeTr.cancel();
                } catch (Throwable ignored) {
                }
            });
        }

        final Set<HttpURLConnection> activeConns = activeHttpConnections.remove(taskId);
        if (activeConns != null && !activeConns.isEmpty()) {
            final List<HttpURLConnection> copy = new ArrayList<>(activeConns);
            new Thread(() -> {
                for (HttpURLConnection conn : copy) {
                    try {
                        conn.disconnect();
                    } catch (Throwable ignored) {
                    }
                }
            }).start();
        }

        DownloadTaskSnapshot snap = taskSnapshots.get(taskId);
        if (snap != null && "downloading".equals(snap.status)) {
            snap.status = "failed";
            snap.progress = 0;
            snap.error = "Dibatalkan oleh pengguna";
        }
        DownloadCallback cb = taskCallbacks.remove(taskId);
        if (cb != null && snap != null) {
            cb.onError(snap);
        }
        if (ctx != null && snap != null) {
            updateNotificationDirectly(ctx, snap.title, "Membatalkan proses...", "download", 0);
        }
    }

    public static File getWorkSubdir(Context ctx, String folderName) {
        File base = null;
        try {
            base = ctx.getFilesDir();
        } catch (Throwable ignored) {
        }
        if (base == null) {
            try {
                base = ctx.getNoBackupFilesDir();
            } catch (Throwable ignored) {
            }
        }
        if (base == null) {
            base = ctx.getCacheDir();
        }
        File dir = new File(base, folderName);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static void pruneWorkTempFiles(Context ctx, Set<String> protectedPaths) {
        if (ctx == null) return;
        final long maxAgeMs = 2L * 60L * 60L * 1000L; // 2 hours
        final long now = System.currentTimeMillis();
        final String[] folders = new String[] { "picked_media", "export_staging", "transform_staging" };
        List<File> roots = new ArrayList<>();
        try {
            File nb = ctx.getNoBackupFilesDir();
            if (nb != null) roots.add(nb);
        } catch (Throwable ignored) {
        }
        try {
            File files = ctx.getFilesDir();
            if (files != null) roots.add(files);
        } catch (Throwable ignored) {
        }
        try {
            File cache = ctx.getCacheDir();
            if (cache != null) roots.add(cache);
        } catch (Throwable ignored) {
        }

        for (File root : roots) {
            for (String folder : folders) {
                File dir = new File(root, folder);
                if (!dir.exists() || !dir.isDirectory()) continue;
                File[] entries = dir.listFiles();
                if (entries == null) continue;
                for (File f : entries) {
                    if (!f.isFile()) continue;
                    String abs = f.getAbsolutePath();
                    if (protectedPaths != null && protectedPaths.contains(abs)) {
                        continue;
                    }
                    if (now - f.lastModified() > maxAgeMs) {
                        try {
                            f.delete();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }
    }

    public static synchronized Python ensurePython(Context ctx) {
        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(ctx.getApplicationContext()));
        }
        return Python.getInstance();
    }

    public static void updateNotificationDirectly(
        Context ctx,
        String title,
        String detail,
        String kind,
        int progress
    ) {
        long now = System.currentTimeMillis();
        if (progress < 98 && (now - lastNotifyMs) < 350) {
            return;
        }
        lastNotifyMs = now;
        try {
            ensureChannelsStatic(ctx);
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Notification n = buildOngoingNotificationStatic(
                ctx,
                title != null && !title.isEmpty() ? title : "WorkBench berjalan di background",
                detail != null ? detail : "",
                kind,
                progress
            );
            nm.notify(NOTIFICATION_ONGOING_ID, n);
        } catch (Throwable ignored) {
        }
    }

    public static void finishActive(Context context, String title, String detail, boolean success) {
        int remaining = activeJobs.get();
        if (remaining > 0 || mediaPlaybackActive) {
            if (title != null && !title.isEmpty()) {
                postCompletionNotificationStatic(context, title, detail != null ? detail : "", success);
            }
            return;
        }
        MainActivity.keepWebViewActiveInBackground = false;
        WorkKitForegroundService instance = activeInstance;
        if (instance != null) {
            instance.releaseLocks();
            instance.stopForegroundCompat();
            if (title != null && !title.isEmpty()) {
                postCompletionNotificationStatic(instance, title, detail != null ? detail : "", success);
            }
            instance.stopSelf();
            return;
        }
        if (title != null && !title.isEmpty()) {
            postCompletionNotificationStatic(context, title, detail != null ? detail : "", success);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        activeInstance = this;
        ensureChannelsStatic(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            if (activeJobs.get() <= 0 && !mediaPlaybackActive) {
                releaseLocks();
                MainActivity.keepWebViewActiveInBackground = false;
                stopForegroundCompat();
                stopSelf();
            }
            return START_NOT_STICKY;
        }

        String action = intent.getAction();
        if (ACTION_FINISH.equals(action)) {
            String title = intent.getStringExtra(EXTRA_TITLE);
            String detail = intent.getStringExtra(EXTRA_DETAIL);
            boolean success = intent.getBooleanExtra(EXTRA_SUCCESS, true);
            finishActive(this, title, detail, success);
            return START_NOT_STICKY;
        }

        if (ACTION_MEDIA_START_OR_UPDATE.equals(action)) {
            String mTitle = intent.getStringExtra(EXTRA_MEDIA_TITLE);
            String mArtist = intent.getStringExtra(EXTRA_MEDIA_ARTIST);
            boolean playing = intent.getBooleanExtra(EXTRA_MEDIA_PLAYING, true);
            long posMs = intent.getLongExtra(EXTRA_MEDIA_POSITION_MS, 0L);
            long durMs = intent.getLongExtra(EXTRA_MEDIA_DURATION_MS, 0L);
            handleMediaStartOrUpdate(mTitle, mArtist, playing, posMs, durMs);
            return START_STICKY;
        }

        if (ACTION_MEDIA_CONTROL.equals(action)) {
            String cmd = intent.getStringExtra(EXTRA_MEDIA_COMMAND);
            handleMediaControlCommand(cmd);
            return START_STICKY;
        }

        if (ACTION_MEDIA_STOP.equals(action)) {
            handleMediaStop();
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
            detail = "Memproses di latar belakang...";
        }

        MainActivity.keepWebViewActiveInBackground = true;
        acquireLocks();

        Notification notification = buildOngoingNotificationStatic(this, title, detail, kind, progress);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                int fgsType = mediaPlaybackActive
                    ? (ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC | ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                    : ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC;
                startForeground(NOTIFICATION_ONGOING_ID, notification, fgsType);
            } else {
                startForeground(NOTIFICATION_ONGOING_ID, notification);
            }
        } catch (Throwable err) {
            if (activeJobs.get() <= 0 && !mediaPlaybackActive) {
                MainActivity.keepWebViewActiveInBackground = false;
                releaseLocks();
                stopSelf();
            }
            return START_NOT_STICKY;
        }

        if (ACTION_RUN_DOWNLOAD.equals(action)) {
            final String url = intent.getStringExtra(EXTRA_URL);
            final String mode = intent.getStringExtra(EXTRA_MODE);
            final String quality = intent.getStringExtra(EXTRA_QUALITY);
            final String taskId = intent.getStringExtra(EXTRA_TASK_ID);
            final String targetDir = intent.getStringExtra(EXTRA_TARGET_DIR);
            final String formatId = intent.getStringExtra(EXTRA_FORMAT_ID);
            final boolean convertToMp3 = intent.getBooleanExtra(EXTRA_CONVERT_TO_MP3, false);
            final int targetMp3Kbps = intent.getIntExtra(EXTRA_AUDIO_BITRATE, 192);
            final String mediaTitle = title;

            if (taskId != null) {
                cancelledTaskIds.remove(taskId);
            }

            DownloadTaskSnapshot snapshot = new DownloadTaskSnapshot();
            snapshot.taskId = taskId;
            snapshot.title = mediaTitle;
            snapshot.status = "downloading";
            snapshot.progress = 1;
            if (taskId != null) {
                taskSnapshots.put(taskId, snapshot);
            }

            activeJobs.incrementAndGet();
            downloadExecutor.execute(() -> runDownloadJob(
                url != null ? url : "",
                mode != null ? mode : "mp4",
                quality != null ? quality : "1080p",
                taskId != null ? taskId : "",
                targetDir != null ? targetDir : ("mp3".equals(mode) ? "Music/WorkKit" : "Movies/WorkKit"),
                formatId != null ? formatId : "",
                convertToMp3,
                targetMp3Kbps,
                mediaTitle,
                snapshot
            ));
        } else if (ACTION_RUN_TRANSFORM.equals(action)) {
            final String clipsJson = intent.getStringExtra(EXTRA_CLIPS_JSON);
            final int targetWidth = intent.getIntExtra(EXTRA_TARGET_WIDTH, 0);
            final int targetHeight = intent.getIntExtra(EXTRA_TARGET_HEIGHT, 0);
            final int bitrate = intent.getIntExtra(EXTRA_BITRATE, 1_600_000);
            final int audioBitrate = intent.getIntExtra(EXTRA_AUDIO_BITRATE, 0);
            final String videoCodecRaw = intent.getStringExtra(EXTRA_VIDEO_CODEC);
            final String videoCodec = (videoCodecRaw != null && !videoCodecRaw.isEmpty()) ? videoCodecRaw : "h264";
            final String speedModeRaw = intent.getStringExtra(EXTRA_SPEED_MODE);
            final String speedMode = (speedModeRaw != null && !speedModeRaw.isEmpty()) ? speedModeRaw : "fast";
            final boolean forceTranscode = intent.getBooleanExtra(EXTRA_FORCE_TRANSCODE, false);
            final String outFilename = intent.getStringExtra(EXTRA_OUT_FILENAME);
            final String taskId = intent.getStringExtra(EXTRA_TASK_ID);
            final String targetDir = intent.getStringExtra(EXTRA_TARGET_DIR);
            final String mediaTitle = title;

            if (taskId != null) {
                cancelledTaskIds.remove(taskId);
            }

            DownloadTaskSnapshot snapshot = new DownloadTaskSnapshot();
            snapshot.taskId = taskId;
            snapshot.title = mediaTitle;
            snapshot.status = "downloading";
            snapshot.progress = 1;
            if (taskId != null) {
                taskSnapshots.put(taskId, snapshot);
            }

            activeJobs.incrementAndGet();
            runTransformJob(
                clipsJson != null ? clipsJson : "[]",
                targetWidth,
                targetHeight,
                bitrate,
                audioBitrate,
                videoCodec,
                speedMode,
                forceTranscode,
                outFilename != null ? outFilename : ("workkit_" + System.currentTimeMillis() + ".mp4"),
                taskId != null ? taskId : "",
                targetDir != null ? targetDir : "Movies/WorkKit",
                mediaTitle,
                snapshot
            );
        }

        return START_NOT_STICKY;
    }

    private void runDownloadJob(
        String url,
        String mode,
        String quality,
        String taskId,
        String targetDir,
        String preferredFormatId,
        boolean convertToMp3,
        int targetMp3Kbps,
        String mediaTitle,
        DownloadTaskSnapshot snapshot
    ) {
        final Context appCtx = getApplicationContext();
        final ProgressBridge bridge = new ProgressBridge(appCtx, mediaTitle, snapshot);

        try {
            if (isTaskCancelled(taskId)) {
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }

            Python py = ensurePython(appCtx);
            PyObject mod = py.getModule("videograb_extractor");
            pruneWorkTempFiles(appCtx, Collections.emptySet());
            File stagingDir = getWorkSubdir(appCtx, "videograb_dl");
            if (!stagingDir.exists()) {
                stagingDir.mkdirs();
            }

            String cachedWebCtx = WorkKitWebExtractor.getCachedContextJson(url.trim());
            String rawJson = mod.callAttr(
                "download_media_with_context",
                url.trim(),
                stagingDir.getAbsolutePath(),
                mode,
                quality,
                bridge,
                taskId,
                preferredFormatId,
                true,
                cachedWebCtx
            ).toString();

            if (isTaskCancelled(taskId)) {
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }

            JSONObject json = new JSONObject(rawJson);
            if (!json.optBoolean("ok", false) && json.optBoolean("needsWebView", false)) {
                String freshWebCtx = WorkKitWebExtractor.extractContextJson(null, appCtx, url.trim(), false, true);
                if (freshWebCtx != null && !freshWebCtx.isEmpty()) {
                    rawJson = mod.callAttr(
                        "download_media_with_context",
                        url.trim(),
                        stagingDir.getAbsolutePath(),
                        mode,
                        quality,
                        bridge,
                        taskId,
                        preferredFormatId,
                        true,
                        freshWebCtx
                    ).toString();
                    if (isTaskCancelled(taskId)) {
                        throw new InterruptedException("Dibatalkan oleh pengguna");
                    }
                    json = new JSONObject(rawJson);
                }
            }
            if (json.optBoolean("cancelled", false)) {
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }

            if (json.optBoolean("ok", false) && json.optBoolean("needsNativeDownload", false)) {
                List<JSONObject> fastList = new ArrayList<>();
                JSONObject primaryCand = json.optJSONObject("candidate");
                if (primaryCand != null) {
                    fastList.add(primaryCand);
                }
                JSONArray altArr = json.optJSONArray("alternateCandidates");
                if (altArr != null) {
                    for (int i = 0; i < altArr.length(); i++) {
                        JSONObject alt = altArr.optJSONObject(i);
                        if (alt != null) {
                            fastList.add(alt);
                        }
                    }
                }

                String lastFastErr = null;
                boolean hasHlsFastCand = false;
                for (JSONObject cand : fastList) {
                    if (isTaskCancelled(taskId)) {
                        throw new InterruptedException("Dibatalkan oleh pengguna");
                    }
                    String candType = cand.optString("type", "progressive");
                    if ("hls_native".equals(candType) || "hls_ffmpeg".equals(candType)) {
                        hasHlsFastCand = true;
                    }
                    String filename = cand.optString("filename", "workkit_media.mp4")
                        .replaceAll("[^a-zA-Z0-9._-]", "_");
                    String mimeType = cand.optString("mimeType", "video/mp4");
                    String resolvedTitle = cand.optString("title", filename);
                    long hintSize = cand.optLong("contentLength", 0L);

                    File outFile = new File(stagingDir, filename);
                    File tmpVid = new File(stagingDir, "nd_v_" + System.currentTimeMillis() + ".mp4");
                    File tmpAud = new File(stagingDir, "nd_a_" + System.currentTimeMillis() + ".m4a");

                    try {
                        if ("dash_pair".equals(candType)) {
                            String vUrl = cand.getString("videoUrl");
                            String aUrl = cand.getString("audioUrl");
                            JSONObject vHeaders = cand.optJSONObject("videoHeaders");
                            JSONObject aHeaders = cand.optJSONObject("audioHeaders");

                            downloadWithHttpUrlConnection(vUrl, vHeaders, tmpVid, bridge, taskId, 0, 75, 0L);
                            downloadWithHttpUrlConnection(aUrl, aHeaders, tmpAud, bridge, taskId, 75, 23, 0L);
                            updateNotificationDirectly(appCtx, mediaTitle, "Menggabungkan video & audio...", "download", 98);
                            muxVideoAndAudio(tmpVid, tmpAud, outFile);
                            tmpVid.delete();
                            tmpAud.delete();
                        } else if ("hls_native".equals(candType) || "hls_ffmpeg".equals(candType)) {
                            String streamUrl = cand.getString("streamUrl");
                            JSONObject headersObj = cand.optJSONObject("headers");
                            double durationSec = cand.optDouble("durationSec", 0.0);
                            int maxSpan = "mp3".equals(mode) ? 94 : 96;
                            downloadHlsWithNativeOrFfmpeg(
                                appCtx,
                                stagingDir,
                                streamUrl,
                                headersObj,
                                outFile,
                                durationSec,
                                quality,
                                bridge,
                                taskId,
                                mediaTitle,
                                snapshot,
                                maxSpan
                            );
                        } else {
                            String streamUrl = cand.getString("streamUrl");
                            JSONObject headersObj = cand.optJSONObject("headers");
                            int maxSpan = ("mp3".equals(mode) && convertToMp3) ? 94 : 98;
                            downloadWithHttpUrlConnection(streamUrl, headersObj, outFile, bridge, taskId, 0, maxSpan, hintSize);
                        }

                        if (isTaskCancelled(taskId)) {
                            if (outFile.exists()) outFile.delete();
                            throw new InterruptedException("Dibatalkan oleh pengguna");
                        }

                        if (!"mp3".equals(mode)) {
                            outFile = ensurePlayableMp4Container(
                                appCtx,
                                stagingDir,
                                outFile,
                                filename,
                                taskId,
                                mediaTitle,
                                snapshot
                            );
                        }

                        if ("mp3".equals(mode) && convertToMp3 && !filename.toLowerCase().endsWith(".mp3")) {
                            File converted = convertAudioToMp3(
                                appCtx,
                                stagingDir,
                                outFile,
                                filename,
                                targetMp3Kbps,
                                taskId,
                                mediaTitle,
                                snapshot
                            );
                            if (isTaskCancelled(taskId)) {
                                if (outFile.exists()) outFile.delete();
                                if (converted.exists()) converted.delete();
                                throw new InterruptedException("Dibatalkan oleh pengguna");
                            }
                            if (converted != outFile && converted.exists() && converted.length() > 0) {
                                outFile.delete();
                                outFile = converted;
                                filename = filename.replaceAll("\\.[^.]+$", "") + ".mp3";
                                mimeType = "audio/mpeg";
                            }
                        } else if ("mp3".equals(mode) && !convertToMp3 && filename.toLowerCase(Locale.US).endsWith(".mp4")) {
                            File extractedM4a = extractAudioToM4a(
                                appCtx,
                                stagingDir,
                                outFile,
                                filename,
                                taskId,
                                mediaTitle,
                                snapshot
                            );
                            if (extractedM4a != outFile && extractedM4a.exists() && extractedM4a.length() > 0) {
                                outFile.delete();
                                outFile = extractedM4a;
                                filename = filename.replaceAll("\\.[^.]+$", "") + ".m4a";
                                mimeType = "audio/mp4";
                            }
                        }

                        String publicPath = saveToPublicMediaStore(appCtx, outFile, filename, mimeType, targetDir);
                        long sizeBytes = outFile.length();

                        snapshot.status = "success";
                        snapshot.progress = 100;
                        snapshot.downloadedBytes = sizeBytes;
                        snapshot.totalBytes = sizeBytes;
                        snapshot.filePath = outFile.getAbsolutePath();
                        snapshot.publicPath = publicPath;
                        snapshot.filename = filename;
                        snapshot.title = resolvedTitle;
                        snapshot.mimeType = mimeType;

                        DownloadCallback cb = taskCallbacks.remove(taskId);
                        if (cb != null) {
                            cb.onComplete(snapshot);
                        }
                        completeJob("Download Selesai", publicPath, true);
                        return;
                    } catch (Throwable candErr) {
                        if (candErr.getMessage() != null && !candErr.getMessage().isEmpty()) {
                            lastFastErr = candErr.getMessage();
                        }
                        if (tmpVid.exists()) tmpVid.delete();
                        if (tmpAud.exists()) tmpAud.delete();
                        if (outFile.exists()) outFile.delete();
                        if (isTaskCancelled(taskId)) {
                            throw new InterruptedException("Dibatalkan oleh pengguna");
                        }
                    }
                }

                if (hasHlsFastCand) {
                    throw new IllegalStateException(
                        lastFastErr != null && !lastFastErr.isEmpty()
                            ? lastFastErr
                            : "Gagal mengunduh stream HLS"
                    );
                }

                // Fallback to yt-dlp native downloader if direct parallel range download could not complete
                rawJson = mod.callAttr(
                    "download_media_ytdlp",
                    url.trim(),
                    stagingDir.getAbsolutePath(),
                    mode,
                    quality,
                    bridge,
                    taskId,
                    preferredFormatId
                ).toString();
                if (isTaskCancelled(taskId)) {
                    throw new InterruptedException("Dibatalkan oleh pengguna");
                }
                json = new JSONObject(rawJson);
                if (json.optBoolean("cancelled", false)) {
                    throw new InterruptedException("Dibatalkan oleh pengguna");
                }
            }

            if (json.optBoolean("ok", false)) {
                String filename = json.getString("filename").replaceAll("[^a-zA-Z0-9._-]", "_");
                String mimeType = json.optString("mimeType", "video/mp4");
                String resolvedTitle = json.optString("title", filename);
                File finalFile;

                if (json.optBoolean("needsMux", false)) {
                    File videoPart = new File(json.getString("videoPath"));
                    File audioPart = new File(json.getString("audioPath"));
                    finalFile = new File(stagingDir, filename);
                    updateNotificationDirectly(appCtx, mediaTitle, "Menggabungkan video & audio...", "download", 98);
                    muxVideoAndAudio(videoPart, audioPart, finalFile);
                    videoPart.delete();
                    audioPart.delete();
                } else {
                    finalFile = new File(json.getString("filePath"));
                }

                if (isTaskCancelled(taskId)) {
                    if (finalFile.exists()) finalFile.delete();
                    throw new InterruptedException("Dibatalkan oleh pengguna");
                }

                if (!"mp3".equals(mode)) {
                    finalFile = ensurePlayableMp4Container(
                        appCtx,
                        stagingDir,
                        finalFile,
                        filename,
                        taskId,
                        mediaTitle,
                        snapshot
                    );
                    if (isTaskCancelled(taskId)) {
                        if (finalFile.exists()) finalFile.delete();
                        throw new InterruptedException("Dibatalkan oleh pengguna");
                    }
                }

                if ("mp3".equals(mode) && convertToMp3 && !filename.toLowerCase().endsWith(".mp3")) {
                    File converted = convertAudioToMp3(
                        appCtx,
                        stagingDir,
                        finalFile,
                        filename,
                        targetMp3Kbps,
                        taskId,
                        mediaTitle,
                        snapshot
                    );
                    if (isTaskCancelled(taskId)) {
                        if (finalFile.exists()) finalFile.delete();
                        if (converted.exists()) converted.delete();
                        throw new InterruptedException("Dibatalkan oleh pengguna");
                    }
                    if (converted != finalFile && converted.exists() && converted.length() > 0) {
                        finalFile.delete();
                        finalFile = converted;
                        filename = filename.replaceAll("\\.[^.]+$", "") + ".mp3";
                        mimeType = "audio/mpeg";
                    }
                }

                String publicPath = saveToPublicMediaStore(appCtx, finalFile, filename, mimeType, targetDir);
                long sizeBytes = finalFile.length();

                snapshot.status = "success";
                snapshot.progress = 100;
                snapshot.downloadedBytes = sizeBytes;
                snapshot.totalBytes = sizeBytes;
                snapshot.filePath = finalFile.getAbsolutePath();
                snapshot.publicPath = publicPath;
                snapshot.filename = filename;
                snapshot.title = resolvedTitle;
                snapshot.mimeType = mimeType;

                DownloadCallback cb = taskCallbacks.remove(taskId);
                if (cb != null) {
                    cb.onComplete(snapshot);
                }
                completeJob("Download Selesai", publicPath, true);
                return;
            }

            JSONArray candidates = json.optJSONArray("fallbackCandidates");
            String lastFallbackErr = null;
            if (candidates != null) {
                for (int i = 0; i < candidates.length(); i++) {
                    if (isTaskCancelled(taskId)) {
                        throw new InterruptedException("Dibatalkan oleh pengguna");
                    }
                    JSONObject cand = candidates.optJSONObject(i);
                    if (cand == null) continue;
                    String candType = cand.optString("type", "progressive");
                    String filename = cand.optString("filename", "workkit_media.mp4")
                        .replaceAll("[^a-zA-Z0-9._-]", "_");
                    String mimeType = cand.optString("mimeType", "video/mp4");
                    String resolvedTitle = cand.optString("title", filename);

                    File outFile = new File(stagingDir, filename);
                    File tmpVid = new File(stagingDir, "fb_v_" + System.currentTimeMillis() + ".mp4");
                    File tmpAud = new File(stagingDir, "fb_a_" + System.currentTimeMillis() + ".m4a");

                    try {
                        if ("dash_pair".equals(candType)) {
                            String vUrl = cand.getString("videoUrl");
                            String aUrl = cand.getString("audioUrl");
                            JSONObject vHeaders = cand.optJSONObject("videoHeaders");
                            JSONObject aHeaders = cand.optJSONObject("audioHeaders");

                            downloadWithHttpUrlConnection(vUrl, vHeaders, tmpVid, bridge, taskId, 0, 75);
                            downloadWithHttpUrlConnection(aUrl, aHeaders, tmpAud, bridge, taskId, 75, 23);
                            updateNotificationDirectly(appCtx, mediaTitle, "Menggabungkan video & audio...", "download", 98);
                            muxVideoAndAudio(tmpVid, tmpAud, outFile);
                            tmpVid.delete();
                            tmpAud.delete();
                        } else if ("hls_native".equals(candType) || "hls_ffmpeg".equals(candType)) {
                            String streamUrl = cand.getString("streamUrl");
                            JSONObject headersObj = cand.optJSONObject("headers");
                            double durationSec = cand.optDouble("durationSec", 0.0);
                            int maxSpan = "mp3".equals(mode) ? 94 : 96;
                            downloadHlsWithNativeOrFfmpeg(
                                appCtx,
                                stagingDir,
                                streamUrl,
                                headersObj,
                                outFile,
                                durationSec,
                                quality,
                                bridge,
                                taskId,
                                mediaTitle,
                                snapshot,
                                maxSpan
                            );
                        } else {
                            String streamUrl = cand.getString("streamUrl");
                            JSONObject headersObj = cand.optJSONObject("headers");
                            downloadWithHttpUrlConnection(streamUrl, headersObj, outFile, bridge, taskId, 0, 95);
                        }

                        if (isTaskCancelled(taskId)) {
                            if (outFile.exists()) outFile.delete();
                            throw new InterruptedException("Dibatalkan oleh pengguna");
                        }

                        if (!"mp3".equals(mode)) {
                            outFile = ensurePlayableMp4Container(
                                appCtx,
                                stagingDir,
                                outFile,
                                filename,
                                taskId,
                                mediaTitle,
                                snapshot
                            );
                        }

                        if ("mp3".equals(mode) && convertToMp3 && !filename.toLowerCase().endsWith(".mp3")) {
                            File converted = convertAudioToMp3(
                                appCtx,
                                stagingDir,
                                outFile,
                                filename,
                                targetMp3Kbps,
                                taskId,
                                mediaTitle,
                                snapshot
                            );
                            if (converted != outFile && converted.exists() && converted.length() > 0) {
                                outFile.delete();
                                outFile = converted;
                                filename = filename.replaceAll("\\.[^.]+$", "") + ".mp3";
                                mimeType = "audio/mpeg";
                            }
                        } else if ("mp3".equals(mode) && !convertToMp3 && filename.toLowerCase(Locale.US).endsWith(".mp4")) {
                            File extractedM4a = extractAudioToM4a(
                                appCtx,
                                stagingDir,
                                outFile,
                                filename,
                                taskId,
                                mediaTitle,
                                snapshot
                            );
                            if (extractedM4a != outFile && extractedM4a.exists() && extractedM4a.length() > 0) {
                                outFile.delete();
                                outFile = extractedM4a;
                                filename = filename.replaceAll("\\.[^.]+$", "") + ".m4a";
                                mimeType = "audio/mp4";
                            }
                        }

                        String publicPath = saveToPublicMediaStore(appCtx, outFile, filename, mimeType, targetDir);
                        long sizeBytes = outFile.length();

                        snapshot.status = "success";
                        snapshot.progress = 100;
                        snapshot.downloadedBytes = sizeBytes;
                        snapshot.totalBytes = sizeBytes;
                        snapshot.filePath = outFile.getAbsolutePath();
                        snapshot.publicPath = publicPath;
                        snapshot.filename = filename;
                        snapshot.title = resolvedTitle;
                        snapshot.mimeType = mimeType;

                        DownloadCallback cb = taskCallbacks.remove(taskId);
                        if (cb != null) {
                            cb.onComplete(snapshot);
                        }
                        completeJob("Download Selesai", publicPath, true);
                        return;
                    } catch (Throwable candErr) {
                        lastFallbackErr = candErr.getMessage();
                        if (tmpVid.exists()) tmpVid.delete();
                        if (tmpAud.exists()) tmpAud.delete();
                        if (outFile.exists()) outFile.delete();
                        if (isTaskCancelled(taskId)) {
                            throw new InterruptedException("Dibatalkan oleh pengguna");
                        }
                    }
                }
            }

            String origErr = json.optString("error", "Download failed");
            String finalErr = lastFallbackErr != null
                ? (origErr + " (Native HTTP fallback: " + lastFallbackErr + ")")
                : origErr;
            snapshot.status = "failed";
            snapshot.progress = 0;
            snapshot.error = finalErr;

            DownloadCallback cb = taskCallbacks.remove(taskId);
            if (cb != null) {
                cb.onError(snapshot);
            }
            completeJob("Download Gagal", finalErr, false);
        } catch (Throwable err) {
            boolean cancelled = isTaskCancelled(taskId) || "Dibatalkan oleh pengguna".equals(err.getMessage());
            String msg = cancelled
                ? "Dibatalkan oleh pengguna"
                : (err.getMessage() != null ? err.getMessage() : "Native download error");
            snapshot.status = "failed";
            snapshot.progress = 0;
            snapshot.error = msg;

            DownloadCallback cb = taskCallbacks.remove(taskId);
            if (cb != null) {
                cb.onError(snapshot);
            }
            completeJob(cancelled ? "Download Dibatalkan" : "Download Gagal", cancelled ? mediaTitle : msg, false);
        } finally {
            cancelledTaskIds.remove(taskId);
            activeHttpConnections.remove(taskId);
            activeFfmpegSessionIds.remove(taskId);
        }
    }

    private File convertAudioToMp3(
        final Context appCtx,
        final File stagingDir,
        final File sourceFile,
        final String sourceFilename,
        final int targetMp3Kbps,
        final String taskId,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot
    ) {
        String mp3Filename = sourceFilename.replaceAll("\\.[^.]+$", "") + ".mp3";
        File mp3Out = new File(stagingDir, System.currentTimeMillis() + "_" + mp3Filename);
        if (mp3Out.exists()) {
            mp3Out.delete();
        }

        int safeKbps = Math.max(96, Math.min(320, targetMp3Kbps > 0 ? targetMp3Kbps : 192));
        long totalDurMs = probeDurationMs(sourceFile.getAbsolutePath());

        emitSnapshotProgress(taskId, snapshot, 95);
        updateNotificationDirectly(appCtx, mediaTitle, "Mengonversi audio ke MP3 (" + safeKbps + " kbps)...", "convert", 95);

        try {
            String[] args = new String[] {
                "-y",
                "-i", sourceFile.getAbsolutePath(),
                "-vn",
                "-c:a", "libmp3lame",
                "-b:a", safeKbps + "k",
                "-ar", "44100",
                "-id3v2_version", "3",
                mp3Out.getAbsolutePath()
            };

            final CountDownLatch latch = new CountDownLatch(1);
            final FFmpegSession[] holder = new FFmpegSession[1];

            FFmpegSession launched = FFmpegKit.executeWithArgumentsAsync(
                args,
                new FFmpegSessionCompleteCallback() {
                    @Override
                    public void apply(FFmpegSession session) {
                        holder[0] = session;
                        latch.countDown();
                    }
                },
                new LogCallback() {
                    @Override
                    public void apply(Log log) {
                    }
                },
                new StatisticsCallback() {
                    @Override
                    public void apply(Statistics statistics) {
                        if (statistics == null || totalDurMs <= 0L) return;
                        double ms = statistics.getTime();
                        if (ms <= 0.0) return;
                        int pct = 95 + (int) Math.min(4, Math.round((ms * 4.0) / totalDurMs));
                        emitSnapshotProgress(taskId, snapshot, pct);
                        updateNotificationDirectly(appCtx, mediaTitle, pct + "% • Konversi ke MP3...", "convert", pct);
                    }
                }
            );
            if (launched != null && taskId != null) {
                activeFfmpegSessionIds.put(taskId, launched.getSessionId());
            }
            latch.await();
            if (taskId != null) {
                activeFfmpegSessionIds.remove(taskId);
            }

            FFmpegSession completed = holder[0];
            ReturnCode rc = completed != null ? completed.getReturnCode() : null;
            if (!isTaskCancelled(taskId) && ReturnCode.isSuccess(rc) && mp3Out.exists() && mp3Out.length() > 0) {
                return mp3Out;
            }
        } catch (Throwable ignored) {
            if (taskId != null) {
                activeFfmpegSessionIds.remove(taskId);
            }
        }

        if (mp3Out.exists()) {
            mp3Out.delete();
        }
        return sourceFile;
    }

    private File extractAudioToM4a(
        final Context appCtx,
        final File stagingDir,
        final File sourceFile,
        final String sourceFilename,
        final String taskId,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot
    ) {
        String m4aFilename = sourceFilename.replaceAll("\\.[^.]+$", "") + ".m4a";
        File m4aOut = new File(stagingDir, System.currentTimeMillis() + "_" + m4aFilename);
        emitSnapshotProgress(taskId, snapshot, 96);
        updateNotificationDirectly(appCtx, mediaTitle, "Mengekstrak audio M4A...", "convert", 96);

        String[][] codecModes = new String[][] {
            new String[] { "-c:a", "copy" },
            new String[] { "-c:a", "aac", "-b:a", "192k" }
        };
        for (String[] cArgs : codecModes) {
            if (isTaskCancelled(taskId)) {
                return sourceFile;
            }
            if (m4aOut.exists()) m4aOut.delete();
            try {
                List<String> args = new ArrayList<>();
                args.add("-y");
                args.add("-i");
                args.add(sourceFile.getAbsolutePath());
                args.add("-vn");
                for (String ca : cArgs) {
                    args.add(ca);
                }
                args.add("-movflags");
                args.add("+faststart");
                args.add(m4aOut.getAbsolutePath());

                final CountDownLatch latch = new CountDownLatch(1);
                final FFmpegSession[] holder = new FFmpegSession[1];
                FFmpegSession launched = FFmpegKit.executeWithArgumentsAsync(
                    args.toArray(new String[0]),
                    new FFmpegSessionCompleteCallback() {
                        @Override
                        public void apply(FFmpegSession session) {
                            holder[0] = session;
                            latch.countDown();
                        }
                    }
                );
                if (launched != null && taskId != null) {
                    activeFfmpegSessionIds.put(taskId, launched.getSessionId());
                }
                latch.await();
                if (taskId != null) {
                    activeFfmpegSessionIds.remove(taskId);
                }
                FFmpegSession completed = holder[0];
                ReturnCode rc = completed != null ? completed.getReturnCode() : null;
                if (!isTaskCancelled(taskId) && ReturnCode.isSuccess(rc) && m4aOut.exists() && m4aOut.length() > 0L) {
                    return m4aOut;
                }
            } catch (Throwable ignored) {
                if (taskId != null) {
                    activeFfmpegSessionIds.remove(taskId);
                }
            }
        }
        if (m4aOut.exists()) m4aOut.delete();
        return sourceFile;
    }

    private File ensurePlayableMp4Container(
        final Context appCtx,
        final File stagingDir,
        final File rawFile,
        final String filename,
        final String taskId,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot
    ) {
        if (rawFile == null || !rawFile.exists() || rawFile.length() <= 256L || filename == null) {
            return rawFile;
        }
        if (!filename.toLowerCase(Locale.US).endsWith(".mp4")) {
            return rawFile;
        }
        byte[] header = new byte[512];
        int headerLen = 0;
        try (FileInputStream fis = new FileInputStream(rawFile)) {
            headerLen = fis.read(header);
        } catch (Throwable ignored) {
            return rawFile;
        }
        if (headerLen >= 8 && header[4] == 'f' && header[5] == 't' && header[6] == 'y' && header[7] == 'p') {
            return rawFile;
        }

        emitSnapshotProgress(taskId, snapshot, 96);
        updateNotificationDirectly(appCtx, mediaTitle, "Memperbaiki kontainer MP4...", "download", 96);

        String[][] bsfModes = new String[][] {
            new String[] { "-bsf:a", "aac_adtstoasc" },
            new String[0]
        };
        for (String[] bsfArgs : bsfModes) {
            if (isTaskCancelled(taskId)) {
                return rawFile;
            }
            File fixedOut = new File(stagingDir, "remux_" + System.currentTimeMillis() + "_" + filename);
            if (fixedOut.exists()) {
                fixedOut.delete();
            }
            try {
                List<String> args = new ArrayList<>();
                args.add("-y");
                args.add("-i");
                args.add(rawFile.getAbsolutePath());
                args.add("-c");
                args.add("copy");
                for (String bsf : bsfArgs) {
                    args.add(bsf);
                }
                args.add("-movflags");
                args.add("+faststart");
                args.add(fixedOut.getAbsolutePath());

                final CountDownLatch latch = new CountDownLatch(1);
                final FFmpegSession[] holder = new FFmpegSession[1];
                FFmpegSession launched = FFmpegKit.executeWithArgumentsAsync(
                    args.toArray(new String[0]),
                    new FFmpegSessionCompleteCallback() {
                        @Override
                        public void apply(FFmpegSession session) {
                            holder[0] = session;
                            latch.countDown();
                        }
                    }
                );
                if (launched != null && taskId != null) {
                    activeFfmpegSessionIds.put(taskId, launched.getSessionId());
                }
                latch.await();
                if (taskId != null) {
                    activeFfmpegSessionIds.remove(taskId);
                }
                FFmpegSession completed = holder[0];
                ReturnCode rc = completed != null ? completed.getReturnCode() : null;
                if (!isTaskCancelled(taskId) && ReturnCode.isSuccess(rc) && fixedOut.exists() && fixedOut.length() > 0L) {
                    rawFile.delete();
                    return fixedOut;
                }
            } catch (Throwable ignored) {
                if (taskId != null) {
                    activeFfmpegSessionIds.remove(taskId);
                }
            }
            if (fixedOut.exists()) {
                fixedOut.delete();
            }
        }
        return rawFile;
    }

    private void downloadHlsWithFfmpeg(
        final Context appCtx,
        final String streamUrl,
        final JSONObject headersObj,
        final File outFile,
        final double durationSec,
        final String taskId,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot
    ) throws Exception {
        if (streamUrl == null || streamUrl.isEmpty()) {
            throw new IllegalArgumentException("Empty HLS stream URL");
        }
        StringBuilder headersBuilder = new StringBuilder();
        if (headersObj != null) {
            Iterator<String> keys = headersObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                String v = headersObj.optString(k, "");
                if (!v.isEmpty()) {
                    headersBuilder.append(k).append(": ").append(v).append("\r\n");
                }
            }
        }
        String headersStr = headersBuilder.toString();

        emitSnapshotProgress(taskId, snapshot, 2);
        updateNotificationDirectly(appCtx, mediaTitle, "Mengunduh stream HLS...", "download", 2);

        String lastErr = "FFmpeg HLS download failed";
        String[][] bsfModes = new String[][] {
            new String[] { "-bsf:a", "aac_adtstoasc" },
            new String[0]
        };
        for (String[] bsfArgs : bsfModes) {
            if (isTaskCancelled(taskId)) {
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }
            if (outFile.exists()) {
                outFile.delete();
            }
            List<String> args = new ArrayList<>();
            args.add("-y");
            args.add("-allowed_extensions");
            args.add("ALL");
            args.add("-protocol_whitelist");
            args.add("file,http,https,tcp,tls,crypto");
            if (!headersStr.isEmpty()) {
                args.add("-headers");
                args.add(headersStr);
            }
            args.add("-i");
            args.add(streamUrl);
            args.add("-c");
            args.add("copy");
            for (String bsf : bsfArgs) {
                args.add(bsf);
            }
            args.add("-movflags");
            args.add("+faststart");
            args.add(outFile.getAbsolutePath());

            final CountDownLatch latch = new CountDownLatch(1);
            final FFmpegSession[] holder = new FFmpegSession[1];
            final StringBuilder logTail = new StringBuilder();
            final AtomicLong lastNotifMs = new AtomicLong(0L);
            final long totalDurMs = durationSec > 0.0 ? Math.round(durationSec * 1000.0) : 0L;

            FFmpegSession launched = FFmpegKit.executeWithArgumentsAsync(
                args.toArray(new String[0]),
                new FFmpegSessionCompleteCallback() {
                    @Override
                    public void apply(FFmpegSession session) {
                        holder[0] = session;
                        latch.countDown();
                    }
                },
                new LogCallback() {
                    @Override
                    public void apply(Log log) {
                        if (log != null && log.getMessage() != null) {
                            synchronized (logTail) {
                                logTail.append(log.getMessage());
                                if (logTail.length() > 600) {
                                    logTail.delete(0, logTail.length() - 600);
                                }
                            }
                        }
                    }
                },
                new StatisticsCallback() {
                    @Override
                    public void apply(Statistics statistics) {
                        if (statistics == null || totalDurMs <= 0L) return;
                        double ms = statistics.getTime();
                        if (ms <= 0.0) return;
                        int pct = 2 + (int) Math.min(96, Math.round((ms * 96.0) / totalDurMs));
                        emitSnapshotProgress(taskId, snapshot, pct);
                        long now = System.currentTimeMillis();
                        if (now - lastNotifMs.get() >= 450L) {
                            lastNotifMs.set(now);
                            updateNotificationDirectly(appCtx, mediaTitle, pct + "% • Mengunduh HLS...", "download", pct);
                        }
                    }
                }
            );
            if (launched != null && taskId != null) {
                activeFfmpegSessionIds.put(taskId, launched.getSessionId());
            }
            latch.await();
            if (taskId != null) {
                activeFfmpegSessionIds.remove(taskId);
            }

            if (isTaskCancelled(taskId)) {
                if (outFile.exists()) outFile.delete();
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }

            FFmpegSession completed = holder[0];
            ReturnCode rc = completed != null ? completed.getReturnCode() : null;
            if (ReturnCode.isSuccess(rc) && outFile.exists() && outFile.length() > 0L) {
                return;
            }
            String tail = logTail.toString().replaceAll("\\s+", " ").trim();
            if (!tail.isEmpty()) {
                lastErr = tail;
            }
        }
        if (outFile.exists()) {
            outFile.delete();
        }
        throw new IllegalStateException("HLS fallback error: " + lastErr);
    }

    private static final class HlsSegmentSpec {
        final int index;
        final String url;
        final long rangeStart;
        final long rangeEnd;
        final byte[] aesKey;
        final byte[] aesIv;

        HlsSegmentSpec(int index, String url, long rangeStart, long rangeEnd, byte[] aesKey, byte[] aesIv) {
            this.index = index;
            this.url = url;
            this.rangeStart = rangeStart;
            this.rangeEnd = rangeEnd;
            this.aesKey = aesKey;
            this.aesIv = aesIv;
        }
    }

    private void downloadHlsWithNativeOrFfmpeg(
        final Context appCtx,
        final File stagingDir,
        final String streamUrl,
        final JSONObject headersObj,
        final File outFile,
        final double durationSec,
        final String preferredQuality,
        final ProgressBridge bridge,
        final String taskId,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot,
        final int maxPctSpan
    ) throws Exception {
        String nativeErrMsg = null;
        try {
            downloadHlsNative(
                appCtx,
                stagingDir,
                streamUrl,
                headersObj,
                outFile,
                preferredQuality,
                bridge,
                taskId,
                mediaTitle,
                snapshot,
                maxPctSpan
            );
            return;
        } catch (Throwable nativeErr) {
            if (isTaskCancelled(taskId) || "Dibatalkan oleh pengguna".equals(nativeErr.getMessage())) {
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }
            nativeErrMsg = nativeErr.getMessage();
            if (outFile.exists()) {
                outFile.delete();
            }
        }
        try {
            downloadHlsWithFfmpeg(appCtx, streamUrl, headersObj, outFile, durationSec, taskId, mediaTitle, snapshot);
        } catch (Throwable ffErr) {
            if (isTaskCancelled(taskId) || "Dibatalkan oleh pengguna".equals(ffErr.getMessage())) {
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }
            String ffMsg = ffErr.getMessage() != null ? ffErr.getMessage() : "FFmpeg failed";
            if (nativeErrMsg != null && !nativeErrMsg.isEmpty()) {
                throw new IllegalStateException("HLS native (" + nativeErrMsg + ") | " + ffMsg);
            }
            throw ffErr;
        }
    }

    private void downloadHlsNative(
        final Context appCtx,
        final File stagingDir,
        final String masterOrMediaUrl,
        final JSONObject headersObj,
        final File outFile,
        final String preferredQuality,
        final ProgressBridge bridge,
        final String taskId,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot,
        final int maxPctSpan
    ) throws Exception {
        if (masterOrMediaUrl == null || masterOrMediaUrl.isEmpty()) {
            throw new IllegalArgumentException("Empty HLS URL");
        }
        bridge.emitProgress(taskId, 2, 0L, 0L);

        HttpTextResult playlistRes = fetchTextInternal(masterOrMediaUrl, headersObj, taskId);
        if (playlistRes.body == null || !playlistRes.body.contains("#EXTM3U")) {
            throw new IllegalStateException("Invalid M3U8 playlist");
        }

        String mediaPlaylistUrl = playlistRes.finalUrl;
        String mediaPlaylistBody = playlistRes.body;

        if (mediaPlaylistBody.contains("#EXT-X-STREAM-INF:")) {
            String pickedVariant = pickHlsVariantFromMaster(mediaPlaylistUrl, mediaPlaylistBody, preferredQuality);
            if (pickedVariant == null || pickedVariant.isEmpty()) {
                throw new IllegalStateException("No playable HLS variant found");
            }
            HttpTextResult varRes = fetchTextInternal(pickedVariant, headersObj, taskId);
            if (varRes.body == null || !varRes.body.contains("#EXTM3U")) {
                throw new IllegalStateException("Invalid HLS variant playlist");
            }
            mediaPlaylistUrl = varRes.finalUrl;
            mediaPlaylistBody = varRes.body;
        }

        if (mediaPlaylistBody.contains("SAMPLE-AES")) {
            throw new UnsupportedOperationException("SAMPLE-AES requires FFmpeg demuxer");
        }

        String initMapUrl = null;
        long initRangeStart = -1L;
        long initRangeEnd = -1L;
        long mediaSequence = 0L;
        String currentKeyMethod = "NONE";
        byte[] currentKeyBytes = null;
        byte[] explicitIv = null;
        final Map<String, byte[]> keyCache = new ConcurrentHashMap<>();
        long nextByteOffset = 0L;
        long pendingRangeStart = -1L;
        long pendingRangeEnd = -1L;
        final List<HlsSegmentSpec> segments = new ArrayList<>();

        String[] rawLines = mediaPlaylistBody.split("\\r?\\n");
        for (String rawLine : rawLines) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;

            if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                try {
                    mediaSequence = Long.parseLong(line.substring("#EXT-X-MEDIA-SEQUENCE:".length()).trim());
                } catch (Throwable ignored) {
                }
                continue;
            }
            if (line.startsWith("#EXT-X-MAP:")) {
                String uriAttr = extractM3u8Attr(line, "URI");
                if (uriAttr != null && !uriAttr.isEmpty()) {
                    initMapUrl = new URL(new URL(mediaPlaylistUrl), uriAttr).toString();
                    String br = extractM3u8Attr(line, "BYTERANGE");
                    if (br != null && !br.isEmpty()) {
                        long[] parsed = parseHlsByteRange(br, 0L);
                        initRangeStart = parsed[0];
                        initRangeEnd = parsed[1];
                    }
                }
                continue;
            }
            if (line.startsWith("#EXT-X-KEY:")) {
                String method = extractM3u8Attr(line, "METHOD");
                currentKeyMethod = method != null ? method.toUpperCase(Locale.US) : "NONE";
                if ("NONE".equals(currentKeyMethod)) {
                    currentKeyBytes = null;
                    explicitIv = null;
                } else if ("AES-128".equals(currentKeyMethod)) {
                    String keyUriRel = extractM3u8Attr(line, "URI");
                    if (keyUriRel == null || keyUriRel.isEmpty()) {
                        throw new IllegalStateException("Missing AES-128 key URI");
                    }
                    String keyUrl = new URL(new URL(mediaPlaylistUrl), keyUriRel).toString();
                    currentKeyBytes = keyCache.get(keyUrl);
                    if (currentKeyBytes == null) {
                        currentKeyBytes = fetchBytesInternal(keyUrl, headersObj, -1L, -1L, taskId);
                        if (currentKeyBytes.length != 16) {
                            throw new IllegalStateException("Unexpected AES-128 key length: " + currentKeyBytes.length);
                        }
                        keyCache.put(keyUrl, currentKeyBytes);
                    }
                    String ivAttr = extractM3u8Attr(line, "IV");
                    explicitIv = (ivAttr != null && !ivAttr.isEmpty()) ? parseHexIv(ivAttr) : null;
                } else {
                    throw new UnsupportedOperationException("Unsupported HLS key method: " + currentKeyMethod);
                }
                continue;
            }
            if (line.startsWith("#EXT-X-BYTERANGE:")) {
                long[] br = parseHlsByteRange(line.substring("#EXT-X-BYTERANGE:".length()).trim(), nextByteOffset);
                pendingRangeStart = br[0];
                pendingRangeEnd = br[1];
                if (pendingRangeEnd >= pendingRangeStart) {
                    nextByteOffset = pendingRangeEnd + 1L;
                }
                continue;
            }
            if (line.startsWith("#")) {
                continue;
            }

            String segUrl = new URL(new URL(mediaPlaylistUrl), line).toString();
            byte[] segIv = null;
            if (currentKeyBytes != null) {
                segIv = explicitIv != null ? explicitIv : sequenceToIv(mediaSequence + segments.size());
            }
            segments.add(new HlsSegmentSpec(
                segments.size(),
                segUrl,
                pendingRangeStart,
                pendingRangeEnd,
                currentKeyBytes,
                segIv
            ));
            pendingRangeStart = -1L;
            pendingRangeEnd = -1L;
        }

        if (segments.isEmpty()) {
            throw new IllegalStateException("Empty HLS segment list");
        }

        final File segDir = new File(stagingDir, "hls_segs_" + System.currentTimeMillis());
        if (!segDir.exists()) {
            segDir.mkdirs();
        }
        final File joinedFile = new File(
            stagingDir,
            "hls_joined_" + System.currentTimeMillis() + (initMapUrl != null ? ".mp4" : ".ts")
        );

        final ExecutorService segPool = Executors.newFixedThreadPool(4);
        final boolean isFmp4 = initMapUrl != null;
        final int totalSegs = segments.size();
        final AtomicInteger completedSegs = new AtomicInteger(0);
        final AtomicLong totalBytes = new AtomicLong(0L);

        try {
            byte[] initBytes = null;
            if (initMapUrl != null) {
                initBytes = fetchBytesInternal(initMapUrl, headersObj, initRangeStart, initRangeEnd, taskId);
                totalBytes.addAndGet(initBytes.length);
            }

            final File[] partFiles = new File[totalSegs];
            List<Future<?>> futures = new ArrayList<>(totalSegs);
            for (final HlsSegmentSpec seg : segments) {
                final File partFile = new File(segDir, String.format(Locale.US, "seg_%06d.bin", seg.index));
                partFiles[seg.index] = partFile;
                futures.add(segPool.submit(new Callable<Void>() {
                    @Override
                    public Void call() throws Exception {
                        if (isTaskCancelled(taskId)) {
                            throw new InterruptedException("Dibatalkan oleh pengguna");
                        }
                        byte[] rawData = fetchBytesInternal(seg.url, headersObj, seg.rangeStart, seg.rangeEnd, taskId);
                        if (seg.aesKey != null && seg.aesIv != null) {
                            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
                            cipher.init(
                                Cipher.DECRYPT_MODE,
                                new SecretKeySpec(seg.aesKey, "AES"),
                                new IvParameterSpec(seg.aesIv)
                            );
                            rawData = cipher.doFinal(rawData);
                        }
                        int offset = (!isFmp4) ? findMpegTsSyncOffset(rawData, rawData.length) : 0;
                        try (FileOutputStream fos = new FileOutputStream(partFile)) {
                            fos.write(rawData, offset, rawData.length - offset);
                        }
                        long dlBytes = totalBytes.addAndGet(rawData.length - offset);
                        int done = completedSegs.incrementAndGet();
                        int pct = 2 + (int) Math.min(maxPctSpan - 3, Math.round((done * (double) (maxPctSpan - 4)) / totalSegs));
                        long estTotal = done > 0 ? Math.round((dlBytes / (double) done) * totalSegs) : 0L;
                        bridge.emitProgress(taskId, pct, dlBytes, estTotal);
                        return null;
                    }
                }));
            }

            for (Future<?> f : futures) {
                f.get();
            }
            if (isTaskCancelled(taskId)) {
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }

            try (FileOutputStream outFos = new FileOutputStream(joinedFile)) {
                if (initBytes != null) {
                    outFos.write(initBytes);
                }
                byte[] copyBuf = new byte[512 * 1024];
                for (File pf : partFiles) {
                    if (pf != null && pf.exists()) {
                        try (FileInputStream fis = new FileInputStream(pf)) {
                            int n;
                            while ((n = fis.read(copyBuf)) != -1) {
                                outFos.write(copyBuf, 0, n);
                            }
                        }
                        pf.delete();
                    }
                }
            }
            deleteDirRecursive(segDir);

            emitSnapshotProgress(taskId, snapshot, Math.min(97, maxPctSpan));
            updateNotificationDirectly(appCtx, mediaTitle, "Menyusun kontainer MP4...", "download", Math.min(97, maxPctSpan));

            String[][] bsfModes = isFmp4
                ? new String[][] { new String[0] }
                : new String[][] { new String[] { "-bsf:a", "aac_adtstoasc" }, new String[0] };

            boolean remuxOk = false;
            for (String[] bsfArgs : bsfModes) {
                if (isTaskCancelled(taskId)) {
                    throw new InterruptedException("Dibatalkan oleh pengguna");
                }
                if (outFile.exists()) outFile.delete();
                List<String> args = new ArrayList<>();
                args.add("-y");
                args.add("-i");
                args.add(joinedFile.getAbsolutePath());
                args.add("-c");
                args.add("copy");
                for (String bsf : bsfArgs) {
                    args.add(bsf);
                }
                args.add("-movflags");
                args.add("+faststart");
                args.add(outFile.getAbsolutePath());

                final CountDownLatch latch = new CountDownLatch(1);
                final FFmpegSession[] holder = new FFmpegSession[1];
                FFmpegSession launched = FFmpegKit.executeWithArgumentsAsync(
                    args.toArray(new String[0]),
                    new FFmpegSessionCompleteCallback() {
                        @Override
                        public void apply(FFmpegSession session) {
                            holder[0] = session;
                            latch.countDown();
                        }
                    }
                );
                if (launched != null && taskId != null) {
                    activeFfmpegSessionIds.put(taskId, launched.getSessionId());
                }
                latch.await();
                if (taskId != null) {
                    activeFfmpegSessionIds.remove(taskId);
                }
                FFmpegSession completed = holder[0];
                ReturnCode rc = completed != null ? completed.getReturnCode() : null;
                if (ReturnCode.isSuccess(rc) && outFile.exists() && outFile.length() > 0L) {
                    remuxOk = true;
                    break;
                }
            }
            if (!remuxOk) {
                throw new IllegalStateException("Local HLS MP4 remux failed");
            }
        } finally {
            segPool.shutdownNow();
            deleteDirRecursive(segDir);
            if (joinedFile.exists()) {
                joinedFile.delete();
            }
        }
    }

    private static void deleteDirRecursive(File dir) {
        if (dir == null || !dir.exists()) return;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File c : children) {
                if (c.isDirectory()) {
                    deleteDirRecursive(c);
                } else {
                    c.delete();
                }
            }
        }
        dir.delete();
    }

    private static int findMpegTsSyncOffset(byte[] data, int len) {
        if (data == null || len <= 0 || data[0] == 0x47) {
            return 0;
        }
        int limit = Math.min(1024, len - 377);
        for (int i = 1; i <= limit; i++) {
            if (data[i] == 0x47 && data[i + 188] == 0x47 && data[i + 376] == 0x47) {
                return i;
            }
        }
        return 0;
    }

    private static String extractM3u8Attr(String line, String attrName) {
        Pattern p = Pattern.compile(attrName + "=\"([^\"]*)\"|" + attrName + "=([^,\\s]+)");
        Matcher m = p.matcher(line);
        if (!m.find()) return null;
        return m.group(1) != null ? m.group(1) : m.group(2);
    }

    private static long[] parseHlsByteRange(String expr, long defaultOffset) {
        String[] parts = expr.split("@");
        long len = Long.parseLong(parts[0].trim());
        long start = parts.length > 1 ? Long.parseLong(parts[1].trim()) : defaultOffset;
        return new long[] { start, start + len - 1L };
    }

    private static byte[] parseHexIv(String hexRaw) {
        String clean = hexRaw.trim();
        if (clean.startsWith("0x") || clean.startsWith("0X")) {
            clean = clean.substring(2);
        }
        while (clean.length() < 32) {
            clean = "0" + clean;
        }
        byte[] out = new byte[16];
        for (int i = 0; i < 16; i++) {
            out[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static byte[] sequenceToIv(long seq) {
        byte[] iv = new byte[16];
        for (int i = 15; i >= 8; i--) {
            iv[i] = (byte) (seq & 0xFFL);
            seq >>>= 8;
        }
        return iv;
    }

    private static String pickHlsVariantFromMaster(String masterUrl, String masterBody, String preferredQuality) throws Exception {
        int targetH = 1080;
        if (preferredQuality != null) {
            String q = preferredQuality.toLowerCase(Locale.US);
            if (q.contains("2160") || q.contains("4k")) targetH = 2160;
            else if (q.contains("1440")) targetH = 1440;
            else if (q.contains("720")) targetH = 720;
            else if (q.contains("480")) targetH = 480;
            else if (q.contains("360")) targetH = 360;
            else if (q.contains("240")) targetH = 240;
        }

        String bestUrl = null;
        int bestScore = Integer.MIN_VALUE;
        String pendingAttrs = null;
        for (String raw : masterBody.split("\\r?\\n")) {
            String ln = raw.trim();
            if (ln.isEmpty()) continue;
            if (ln.startsWith("#EXT-X-STREAM-INF:")) {
                pendingAttrs = ln;
                continue;
            }
            if (ln.startsWith("#")) continue;
            if (pendingAttrs != null) {
                String varUrl = new URL(new URL(masterUrl), ln).toString();
                int h = 0;
                Matcher resM = Pattern.compile("RESOLUTION=\\d+x(\\d+)").matcher(pendingAttrs);
                if (resM.find()) {
                    h = Integer.parseInt(resM.group(1));
                }
                int bw = 0;
                Matcher bwM = Pattern.compile("BANDWIDTH=(\\d+)").matcher(pendingAttrs);
                if (bwM.find()) {
                    bw = Integer.parseInt(bwM.group(1));
                }
                int score = (h > 0 && h <= targetH) ? (1_000_000 + h * 1000 + (bw / 1000)) : (h > 0 ? (500_000 - h * 1000 + (bw / 1000)) : (bw / 1000));
                if (score > bestScore) {
                    bestScore = score;
                    bestUrl = varUrl;
                }
                pendingAttrs = null;
            }
        }
        return bestUrl;
    }

    private static final class HttpTextResult {
        final String finalUrl;
        final String body;

        HttpTextResult(String finalUrl, String body) {
            this.finalUrl = finalUrl;
            this.body = body;
        }
    }

    private static final class HttpBytesResult {
        final String finalUrl;
        final byte[] bytes;

        HttpBytesResult(String finalUrl, byte[] bytes) {
            this.finalUrl = finalUrl;
            this.bytes = bytes;
        }
    }

    private HttpTextResult fetchTextInternal(String rawUrl, JSONObject headersObj, String taskId) throws Exception {
        HttpBytesResult res = fetchBytesWithMetaInternal(rawUrl, headersObj, -1L, -1L, taskId);
        return new HttpTextResult(res.finalUrl, new String(res.bytes, StandardCharsets.UTF_8));
    }

    private byte[] fetchBytesInternal(
        String rawUrl,
        JSONObject headersObj,
        long rangeStart,
        long rangeEnd,
        String taskId
    ) throws Exception {
        return fetchBytesWithMetaInternal(rawUrl, headersObj, rangeStart, rangeEnd, taskId).bytes;
    }

    private HttpBytesResult fetchBytesWithMetaInternal(
        String rawUrl,
        JSONObject headersObj,
        long rangeStart,
        long rangeEnd,
        String taskId
    ) throws Exception {
        Exception lastErr = null;
        JSONObject activeHeaders = headersObj;
        boolean strippedCookie = false;
        for (int attempt = 0; attempt < 4; attempt++) {
            if (isTaskCancelled(taskId)) {
                throw new InterruptedException("Dibatalkan oleh pengguna");
            }
            HttpURLConnection conn = null;
            try {
                conn = openGetConnection(rawUrl, activeHeaders, rangeStart, rangeEnd);
                registerHttpConnection(taskId, conn);
                String finalUrl = conn.getURL() != null ? conn.getURL().toString() : rawUrl;
                String contentEnc = conn.getContentEncoding();
                InputStream rawIn = conn.getInputStream();
                InputStream in = ("gzip".equalsIgnoreCase(contentEnc)) ? new GZIPInputStream(rawIn) : rawIn;
                try (InputStream is = in; ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        if (isTaskCancelled(taskId)) {
                            throw new InterruptedException("Dibatalkan oleh pengguna");
                        }
                        baos.write(buf, 0, n);
                    }
                    return new HttpBytesResult(finalUrl, baos.toByteArray());
                }
            } catch (InterruptedException ie) {
                throw ie;
            } catch (Exception err) {
                lastErr = err;
                String msg = err.getMessage() != null ? err.getMessage() : "";
                if (!strippedCookie && (msg.contains("403") || msg.contains("400")) && activeHeaders != null && activeHeaders.has("Cookie")) {
                    strippedCookie = true;
                    try {
                        JSONObject noCookie = new JSONObject(activeHeaders.toString());
                        noCookie.remove("Cookie");
                        activeHeaders = noCookie;
                    } catch (Throwable ignored) {
                    }
                }
                if (attempt < 3) {
                    try {
                        Thread.sleep(350L * (attempt + 1));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new InterruptedException("Dibatalkan oleh pengguna");
                    }
                }
            } finally {
                if (conn != null) {
                    unregisterHttpConnection(taskId, conn);
                    conn.disconnect();
                }
            }
        }
        throw lastErr != null ? lastErr : new IllegalStateException("HTTP fetch failed");
    }

    private static String fetchTextViaAndroidHttp(String rawUrl, String headersJson) {
        HttpURLConnection conn = null;
        try {
            JSONObject headersObj = (headersJson != null && !headersJson.isEmpty()) ? new JSONObject(headersJson) : null;
            String currentUrl = rawUrl;
            for (int redirect = 0; redirect < 5; redirect++) {
                URL u = new URL(currentUrl);
                conn = (HttpURLConnection) u.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(15000);
                conn.setRequestMethod("GET");
                boolean hasUa = false;
                boolean hasCookie = false;
                if (headersObj != null) {
                    Iterator<String> keys = headersObj.keys();
                    while (keys.hasNext()) {
                        String k = keys.next();
                        if ("Accept-Encoding".equalsIgnoreCase(k)) continue;
                        String v = headersObj.optString(k, "");
                        if (!v.isEmpty()) {
                            conn.setRequestProperty(k, v);
                            if ("User-Agent".equalsIgnoreCase(k)) hasUa = true;
                            if ("Cookie".equalsIgnoreCase(k)) hasCookie = true;
                        }
                    }
                }
                if (!hasUa) {
                    conn.setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    );
                }
                if (!hasCookie) {
                    String cmCookies = WorkKitWebExtractor.getCookiesForUrl(currentUrl);
                    if (!cmCookies.isEmpty()) {
                        conn.setRequestProperty("Cookie", cmCookies);
                    }
                }
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    conn.disconnect();
                    conn = null;
                    if (loc == null || loc.isEmpty()) break;
                    currentUrl = new URL(u, loc).toString();
                    continue;
                }
                if (code >= 200 && code < 300) {
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        StringBuilder sb = new StringBuilder();
                        String ln;
                        while ((ln = br.readLine()) != null) {
                            sb.append(ln).append('\n');
                        }
                        JSONObject res = new JSONObject();
                        res.put("ok", true);
                        res.put("finalUrl", currentUrl);
                        res.put("body", sb.toString());
                        return res.toString();
                    }
                }
                break;
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return "";
    }

    private static boolean isSoftwareCodec(MediaCodecInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isSoftwareOnly();
        }
        String name = info.getName().toLowerCase();
        return name.startsWith("omx.google.") || name.startsWith("c2.android.") || name.contains(".sw.");
    }

    private static boolean supportsCbr(MediaCodecInfo info, String mimeType) {
        try {
            MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(mimeType);
            if (caps == null) return false;
            MediaCodecInfo.EncoderCapabilities encCaps = caps.getEncoderCapabilities();
            return encCaps != null && encCaps.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
        } catch (Throwable ignored) {
            return false;
        }
    }

    @UnstableApi
    private static EncoderSelector buildEncoderSelector(final boolean softwareOnly, final boolean preferCbr) {
        return new EncoderSelector() {
            @NonNull
            @Override
            public ImmutableList<MediaCodecInfo> selectEncoderInfos(@NonNull String mimeType) {
                ImmutableList<MediaCodecInfo> all = EncoderUtil.getSupportedEncoders(mimeType);
                List<MediaCodecInfo> roleMatched = new ArrayList<>();
                for (MediaCodecInfo info : all) {
                    boolean isSw = !EncoderUtil.isHardwareAccelerated(info, mimeType) || isSoftwareCodec(info);
                    if (softwareOnly == isSw) {
                        roleMatched.add(info);
                    }
                }
                List<MediaCodecInfo> base = roleMatched.isEmpty() ? all : roleMatched;
                if (!preferCbr) {
                    return ImmutableList.copyOf(base);
                }
                List<MediaCodecInfo> cbrFirst = new ArrayList<>();
                List<MediaCodecInfo> nonCbr = new ArrayList<>();
                for (MediaCodecInfo info : base) {
                    if (supportsCbr(info, mimeType)) {
                        cbrFirst.add(info);
                    } else {
                        nonCbr.add(info);
                    }
                }
                cbrFirst.addAll(nonCbr);
                return ImmutableList.copyOf(cbrFirst);
            }
        };
    }

    private void emitSnapshotProgress(String taskId, DownloadTaskSnapshot snapshot, int pct) {
        int clamped = Math.max(0, Math.min(99, pct));
        if (clamped > snapshot.progress) {
            snapshot.progress = clamped;
            DownloadCallback cb = taskCallbacks.get(taskId);
            if (cb != null) {
                cb.onProgress(taskId, clamped, clamped, 100);
            }
        }
    }

    @SuppressWarnings("UnsafeOptInUsageError")
    @UnstableApi
    private void runTransformJob(
        String clipsJson,
        int requestedWidth,
        int requestedHeight,
        int bitrateBps,
        int audioBitrateBps,
        String requestedVideoCodec,
        String speedModeRaw,
        boolean forceTranscode,
        String outFilenameRaw,
        String taskId,
        String targetDir,
        String mediaTitle,
        DownloadTaskSnapshot snapshot
    ) {
        final Context appCtx = getApplicationContext();
        final String safeFilename = outFilenameRaw.replaceAll("[^a-zA-Z0-9._-]", "_");
        final String finalFilename = safeFilename.toLowerCase().endsWith(".mp4")
            ? safeFilename
            : (safeFilename + ".mp4");
        final String speedMode = (speedModeRaw != null && !speedModeRaw.isEmpty()) ? speedModeRaw : "fast";

        try {
            final JSONArray clipsArr = new JSONArray(clipsJson);
            if (clipsArr.length() == 0) {
                throw new IllegalArgumentException("No input clips provided");
            }

            final Set<String> protectedPaths = new HashSet<>();
            final List<ClipProbeSpec> probedSpecs = new ArrayList<>();
            long totalExpectedDurMs = 0L;
            int highestW = 0;
            int highestH = 0;
            long maxPixels = 0L;
            float maxSourceFps = 0f;
            boolean anyAudio = false;
            boolean allHaveAudio = true;

            for (int i = 0; i < clipsArr.length(); i++) {
                JSONObject itemObj = clipsArr.getJSONObject(i);
                String path = itemObj.getString("path");
                protectedPaths.add(path);
                File f = new File(path);
                if (!f.exists() || f.length() <= 0L) {
                    throw new IllegalArgumentException("File sumber tidak ditemukan atau kosong: " + f.getName());
                }
                long startMs = Math.max(0L, itemObj.optLong("startMs", 0L));
                long endMs = itemObj.optLong("endMs", -1L);
                ClipProbeSpec spec = probeClipSpec(f, startMs, endMs);
                probedSpecs.add(spec);

                totalExpectedDurMs += spec.effectiveDurMs;
                if (spec.hasAudio) {
                    anyAudio = true;
                } else {
                    allHaveAudio = false;
                }
                if (spec.fps > maxSourceFps) {
                    maxSourceFps = spec.fps;
                }
                long px = (long) Math.max(0, spec.displayWidth) * Math.max(0, spec.displayHeight);
                if (px > maxPixels && spec.displayWidth > 0 && spec.displayHeight > 0) {
                    maxPixels = px;
                    highestW = spec.displayWidth;
                    highestH = spec.displayHeight;
                }
            }
            pruneWorkTempFiles(appCtx, protectedPaths);

            final File stagingDir = getWorkSubdir(appCtx, "transform_staging");
            if (!stagingDir.exists()) {
                stagingDir.mkdirs();
            }

            final boolean isCopySpeed = "copy".equalsIgnoreCase(speedMode);
            long estimatedBytes = (!isCopySpeed && bitrateBps > 0 && totalExpectedDurMs > 0L)
                ? (((long) (bitrateBps + Math.max(64_000, audioBitrateBps)) * totalExpectedDurMs) / 8000L)
                : 0L;
            long minNeededBytes = Math.max(48L * 1024L * 1024L, estimatedBytes + 24L * 1024L * 1024L);
            long usableBytes = stagingDir.getUsableSpace();
            if (usableBytes > 0L && usableBytes < minNeededBytes) {
                long needMb = Math.max(50L, minNeededBytes / (1024L * 1024L));
                long freeMb = usableBytes / (1024L * 1024L);
                throw new IllegalStateException(
                    "Penyimpanan perangkat hampir penuh (" + freeMb + " MB tersedia, butuh ~" + needMb + " MB)."
                );
            }

            int reqEvenW = requestedWidth > 0 ? Math.max(144, (requestedWidth / 2) * 2) : 0;
            int reqEvenH = requestedHeight > 0 ? Math.max(144, (requestedHeight / 2) * 2) : 0;
            if (clipsArr.length() >= 2 && (reqEvenW <= 0 || reqEvenH <= 0) && highestW > 0 && highestH > 0) {
                reqEvenW = Math.max(144, (highestW / 2) * 2);
                reqEvenH = Math.max(144, (highestH / 2) * 2);
            }
            final int evenWidth = reqEvenW;
            final int evenHeight = reqEvenH;

            final List<Effect> videoEffects = new ArrayList<>();
            if (forceTranscode) {
                float targetFps = (bitrateBps > 0 && bitrateBps < 750_000) ? 24f : 30f;
                if (maxSourceFps <= 0f || maxSourceFps > (targetFps + 1.5f)) {
                    videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(targetFps));
                }
                videoEffects.add(new Contrast(0.002f));
            }
            if (evenWidth > 0 && evenHeight > 0) {
                videoEffects.add(
                    Presentation.createForWidthAndHeight(evenWidth, evenHeight, Presentation.LAYOUT_SCALE_TO_FIT)
                );
            } else if (evenHeight > 0) {
                videoEffects.add(Presentation.createForHeight(evenHeight));
            }
            final Effects effects = new Effects(Collections.emptyList(), videoEffects);

            final List<EditedMediaItem> editedItems = new ArrayList<>();
            for (int i = 0; i < probedSpecs.size(); i++) {
                ClipProbeSpec spec = probedSpecs.get(i);
                MediaItem.Builder mediaBuilder = new MediaItem.Builder().setUri(Uri.fromFile(spec.file));
                if (spec.startMs > 0L || spec.endMs > spec.startMs) {
                    MediaItem.ClippingConfiguration.Builder clipBuilder = new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(Math.max(0L, spec.startMs));
                    if (spec.endMs > spec.startMs) {
                        clipBuilder.setEndPositionMs(spec.endMs);
                    }
                    mediaBuilder.setClippingConfiguration(clipBuilder.build());
                }

                EditedMediaItem edited = new EditedMediaItem.Builder(mediaBuilder.build())
                    .setEffects(effects)
                    .build();
                editedItems.add(edited);
            }

            final Composition composition = new Composition.Builder(new EditedMediaItemSequence(editedItems)).build();
            final String initialCodec = "hevc".equalsIgnoreCase(requestedVideoCodec) ? "hevc" : "h264";
            final ClipProbeSpec firstProbed = probedSpecs.get(0);
            final boolean homogeneousAudio = (clipsArr.length() == 1) || allHaveAudio || !anyAudio;

            final Runnable startMedia3Pipeline = () -> {
                if (forceTranscode && bitrateBps > 0 && !probedSpecs.isEmpty()) {
                    try {
                        long effectiveEndMs = (firstProbed.endMs > firstProbed.startMs)
                            ? firstProbed.endMs
                            : firstProbed.fileDurMs;
                        long effectiveDurMs = Math.max(0L, effectiveEndMs - firstProbed.startMs);
                        if (effectiveDurMs >= 16_000L) {
                            long probeStartMs = firstProbed.startMs + Math.min(5_000L, Math.max(0L, (effectiveDurMs - 6_000L) / 3L));
                            long probeEndMs = probeStartMs + 6_000L;
                            MediaItem probeItem = new MediaItem.Builder()
                                .setUri(Uri.fromFile(firstProbed.file))
                                .setClippingConfiguration(
                                    new MediaItem.ClippingConfiguration.Builder()
                                        .setStartPositionMs(probeStartMs)
                                        .setEndPositionMs(probeEndMs)
                                        .build()
                                )
                                .build();
                            EditedMediaItem probeEdited = new EditedMediaItem.Builder(probeItem)
                                .setEffects(effects)
                                .build();
                            Composition probeComposition = new Composition.Builder(
                                new EditedMediaItemSequence(Collections.singletonList(probeEdited))
                            ).build();

                            updateNotificationDirectly(appCtx, mediaTitle, "Memilih encoder tercepat yang presisi...", "convert", 2);
                            emitSnapshotProgress(taskId, snapshot, 2);
                            probeEncoderAndStart(
                                appCtx,
                                stagingDir,
                                probeComposition,
                                composition,
                                bitrateBps,
                                audioBitrateBps,
                                initialCodec,
                                false,
                                finalFilename,
                                taskId,
                                targetDir,
                                mediaTitle,
                                snapshot
                            );
                            return;
                        }
                    } catch (Throwable ignored) {
                    }
                }

                startTransformAttempt(
                    appCtx,
                    stagingDir,
                    composition,
                    bitrateBps,
                    audioBitrateBps,
                    forceTranscode,
                    initialCodec,
                    forceTranscode,
                    false,
                    false,
                    null,
                    finalFilename,
                    taskId,
                    targetDir,
                    mediaTitle,
                    snapshot
                );
            };

            final Runnable startFfmpegPipeline = () -> downloadExecutor.execute(() ->
                runFfmpegTransformJob(
                    appCtx,
                    stagingDir,
                    probedSpecs,
                    evenWidth,
                    evenHeight,
                    bitrateBps,
                    audioBitrateBps,
                    initialCodec,
                    isCopySpeed ? "fast" : speedMode,
                    finalFilename,
                    taskId,
                    targetDir,
                    mediaTitle,
                    snapshot,
                    startMedia3Pipeline
                )
            );

            final Runnable startAutoHwOrFfmpeg = () -> downloadExecutor.execute(() -> {
                if (bitrateBps > 0 && homogeneousAudio) {
                    try {
                        long effectiveEndMs = (firstProbed.endMs > firstProbed.startMs)
                            ? firstProbed.endMs
                            : firstProbed.fileDurMs;
                        long effectiveDurMs = Math.max(0L, effectiveEndMs - firstProbed.startMs);

                        if (effectiveDurMs >= 5_000L) {
                            long probeLenMs = 3_500L;
                            long probeStartMs = firstProbed.startMs + Math.min(4_000L, Math.max(0L, (effectiveDurMs - probeLenMs) / 2L));
                            long probeEndMs = Math.min(effectiveEndMs, probeStartMs + probeLenMs);
                            MediaItem probeItem = new MediaItem.Builder()
                                .setUri(Uri.fromFile(firstProbed.file))
                                .setClippingConfiguration(
                                    new MediaItem.ClippingConfiguration.Builder()
                                        .setStartPositionMs(probeStartMs)
                                        .setEndPositionMs(probeEndMs)
                                        .build()
                                )
                                .build();
                            EditedMediaItem probeEdited = new EditedMediaItem.Builder(probeItem)
                                .setEffects(effects)
                                .build();
                            Composition probeComposition = new Composition.Builder(
                                new EditedMediaItemSequence(Collections.singletonList(probeEdited))
                            ).build();

                            updateNotificationDirectly(appCtx, mediaTitle, "Menguji akselerasi hardware (cepat)...", "convert", 2);
                            emitSnapshotProgress(taskId, snapshot, 2);
                            probeFastHardwareThenRun(
                                appCtx,
                                stagingDir,
                                probeComposition,
                                composition,
                                bitrateBps,
                                audioBitrateBps,
                                initialCodec,
                                finalFilename,
                                taskId,
                                targetDir,
                                mediaTitle,
                                snapshot,
                                startFfmpegPipeline
                            );
                            return;
                        }
                    } catch (Throwable ignored) {
                    }
                }
                startFfmpegPipeline.run();
            });

            // Instant Copy mode: lossless FFmpeg stream-copy for single trim or compatible multi-clip merge,
            // falling back transparently to Auto HW -> FFmpeg if streams differ in resolution/codec/audio.
            if (isCopySpeed) {
                downloadExecutor.execute(() ->
                    runFfmpegCopyJob(
                        appCtx,
                        stagingDir,
                        probedSpecs,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot,
                        startAutoHwOrFfmpeg
                    )
                );
                return;
            }

            // Fast (Auto HW) mode on single-clip OR homogeneous-audio multi-clip composition:
            // probe Media3 Hardware for 3.5s first (5-10x faster), with clean fallback to FFmpeg.
            if ("fast".equalsIgnoreCase(speedMode) && forceTranscode && bitrateBps > 0 && homogeneousAudio) {
                startAutoHwOrFfmpeg.run();
                return;
            }

            if (forceTranscode && bitrateBps > 0 && clipsArr.length() >= 1) {
                startFfmpegPipeline.run();
                return;
            }

            startMedia3Pipeline.run();
        } catch (Throwable err) {
            String msg = err.getMessage() != null ? err.getMessage() : "Transform setup failed";
            snapshot.status = "failed";
            snapshot.progress = 0;
            snapshot.error = msg;
            DownloadCallback cb = taskCallbacks.remove(taskId);
            if (cb != null) {
                cb.onError(snapshot);
            }
            completeJob("Konversi MP4 Gagal", msg, false);
        }
    }

    private static String formatFfmpegSec(long ms) {
        return String.format(Locale.US, "%.3f", Math.max(0L, ms) / 1000.0);
    }

    private static long probeDurationMs(String filePath) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(filePath);
            String durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (durStr != null) {
                return Long.parseLong(durStr);
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
        return 0L;
    }

    private static int[] probeDisplaySize(String filePath) {
        int displayWidth = 0;
        int displayHeight = 0;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(filePath);
            String wStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String hStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            String rotStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
            int rawW = wStr != null ? Integer.parseInt(wStr) : 0;
            int rawH = hStr != null ? Integer.parseInt(hStr) : 0;
            int rot = rotStr != null ? Integer.parseInt(rotStr) : 0;
            if (rot == 90 || rot == 270) {
                displayWidth = rawH;
                displayHeight = rawW;
            } else {
                displayWidth = rawW;
                displayHeight = rawH;
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
        return new int[] { displayWidth, displayHeight };
    }

    private static boolean hasAudioTrack(String filePath) {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(filePath);
            int count = extractor.getTrackCount();
            for (int i = 0; i < count; i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
            return true;
        } finally {
            try {
                extractor.release();
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static float probeVideoFps(String filePath) {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(filePath);
            int count = extractor.getTrackCount();
            for (int i = 0; i < count; i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/") && format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                    int fps = format.getInteger(MediaFormat.KEY_FRAME_RATE);
                    if (fps > 0) {
                        return (float) fps;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                extractor.release();
            } catch (Throwable ignored) {
            }
        }
        return 0f;
    }

    private static final class ClipProbeSpec {
        final File file;
        final long startMs;
        final long endMs;
        final long fileDurMs;
        final long effectiveDurMs;
        final int displayWidth;
        final int displayHeight;
        final float fps;
        final boolean hasAudio;
        final String videoMime;
        final String audioMime;

        ClipProbeSpec(
            File file,
            long startMs,
            long endMs,
            long fileDurMs,
            long effectiveDurMs,
            int displayWidth,
            int displayHeight,
            float fps,
            boolean hasAudio,
            String videoMime,
            String audioMime
        ) {
            this.file = file;
            this.startMs = startMs;
            this.endMs = endMs;
            this.fileDurMs = fileDurMs;
            this.effectiveDurMs = effectiveDurMs;
            this.displayWidth = displayWidth;
            this.displayHeight = displayHeight;
            this.fps = fps;
            this.hasAudio = hasAudio;
            this.videoMime = videoMime;
            this.audioMime = audioMime;
        }
    }

    private static ClipProbeSpec probeClipSpec(File f, long startMs, long endMs) {
        String path = f.getAbsolutePath();
        long fileDurMs = 0L;
        int displayWidth = 0;
        int displayHeight = 0;
        float fps = 0f;
        boolean hasAudio = false;
        String videoMime = null;
        String audioMime = null;

        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            boolean mmrSet = false;
            try {
                mmr.setDataSource(path);
                mmrSet = true;
            } catch (Throwable pathErr) {
                try (FileInputStream fis = new FileInputStream(f)) {
                    mmr.setDataSource(fis.getFD());
                    mmrSet = true;
                } catch (Throwable ignored) {
                }
            }
            if (mmrSet) {
                String durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (durStr != null && !durStr.trim().isEmpty()) {
                    try {
                        fileDurMs = Long.parseLong(durStr.trim());
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    String wStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                    String hStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                    String rotStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                    int rawW = wStr != null ? Integer.parseInt(wStr.trim()) : 0;
                    int rawH = hStr != null ? Integer.parseInt(hStr.trim()) : 0;
                    int rot = rotStr != null ? Integer.parseInt(rotStr.trim()) : 0;
                    if (rawW > 0 && rawH > 0) {
                        if (rot == 90 || rot == 270) {
                            displayWidth = rawH;
                            displayHeight = rawW;
                        } else {
                            displayWidth = rawW;
                            displayHeight = rawH;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }

        MediaExtractor extractor = new MediaExtractor();
        try {
            boolean extSet = false;
            try {
                extractor.setDataSource(path);
                extSet = true;
            } catch (Throwable pathErr) {
                try (FileInputStream fis = new FileInputStream(f)) {
                    extractor.setDataSource(fis.getFD());
                    extSet = true;
                } catch (Throwable ignored) {
                }
            }
            if (extSet) {
                int count = extractor.getTrackCount();
                for (int i = 0; i < count; i++) {
                    MediaFormat format = extractor.getTrackFormat(i);
                    String mime = format.getString(MediaFormat.KEY_MIME);
                    if (mime == null) continue;
                    if (mime.startsWith("video/") && videoMime == null) {
                        videoMime = mime;
                        if ((displayWidth <= 0 || displayHeight <= 0)
                            && format.containsKey(MediaFormat.KEY_WIDTH)
                            && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                            int ew = format.getInteger(MediaFormat.KEY_WIDTH);
                            int eh = format.getInteger(MediaFormat.KEY_HEIGHT);
                            int rot = format.containsKey(MediaFormat.KEY_ROTATION)
                                ? format.getInteger(MediaFormat.KEY_ROTATION)
                                : 0;
                            if (ew > 0 && eh > 0) {
                                if (rot == 90 || rot == 270) {
                                    displayWidth = eh;
                                    displayHeight = ew;
                                } else {
                                    displayWidth = ew;
                                    displayHeight = eh;
                                }
                            }
                        }
                        if (fileDurMs <= 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                            long durUs = format.getLong(MediaFormat.KEY_DURATION);
                            if (durUs > 0L) {
                                fileDurMs = durUs / 1000L;
                            }
                        }
                        if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            try {
                                int fpsInt = format.getInteger(MediaFormat.KEY_FRAME_RATE);
                                if (fpsInt > 0) fps = (float) fpsInt;
                            } catch (Throwable castErr) {
                                try {
                                    float fpsFloat = format.getFloat(MediaFormat.KEY_FRAME_RATE);
                                    if (fpsFloat > 0f) fps = fpsFloat;
                                } catch (Throwable ignored2) {
                                }
                            }
                        }
                    } else if (mime.startsWith("audio/") && !hasAudio) {
                        hasAudio = true;
                        audioMime = mime;
                    }
                }
            }
        } catch (Throwable ignored) {
            hasAudio = true;
        } finally {
            try {
                extractor.release();
            } catch (Throwable ignored) {
            }
        }

        if (displayWidth <= 0 || displayHeight <= 0 || fileDurMs <= 0L || videoMime == null) {
            try {
                MediaInformationSession session = FFprobeKit.getMediaInformation(path);
                MediaInformation info = session != null ? session.getMediaInformation() : null;
                if (info != null) {
                    if (fileDurMs <= 0L) {
                        String durStr = info.getDuration();
                        if (durStr != null && !durStr.trim().isEmpty()) {
                            try {
                                double sec = Double.parseDouble(durStr.trim());
                                if (sec > 0.0) {
                                    fileDurMs = Math.round(sec * 1000.0);
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    List<StreamInformation> streams = info.getStreams();
                    if (streams != null) {
                        for (StreamInformation stream : streams) {
                            if (stream == null) continue;
                            String sType = stream.getType();
                            if ("video".equalsIgnoreCase(sType) && videoMime == null) {
                                videoMime = stream.getCodec();
                                if (displayWidth <= 0 || displayHeight <= 0) {
                                    Number wNum = stream.getWidth();
                                    Number hNum = stream.getHeight();
                                    int sw = wNum != null ? wNum.intValue() : 0;
                                    int sh = hNum != null ? hNum.intValue() : 0;
                                    if (sw > 0 && sh > 0) {
                                        displayWidth = sw;
                                        displayHeight = sh;
                                    }
                                }
                            } else if ("audio".equalsIgnoreCase(sType) && !hasAudio) {
                                hasAudio = true;
                                audioMime = stream.getCodec();
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        long clampedStart = Math.max(0L, startMs);
        long effectiveEndMs = (endMs > clampedStart) ? endMs : fileDurMs;
        long effectiveDurMs = effectiveEndMs > clampedStart ? Math.max(200L, effectiveEndMs - clampedStart) : 0L;

        return new ClipProbeSpec(
            f,
            clampedStart,
            endMs,
            fileDurMs,
            effectiveDurMs,
            displayWidth,
            displayHeight,
            fps,
            hasAudio,
            videoMime,
            audioMime
        );
    }

    private static boolean isSameCodecFamily(String mimeA, String mimeB) {
        if (mimeA == null || mimeB == null) return false;
        String a = mimeA.toLowerCase(Locale.US);
        String b = mimeB.toLowerCase(Locale.US);
        if (a.equals(b)) return true;
        if ((a.contains("avc") || a.contains("h264")) && (b.contains("avc") || b.contains("h264"))) return true;
        if (
            (a.contains("hevc") || a.contains("h265") || a.contains("hev1") || a.contains("hvc1")) &&
            (b.contains("hevc") || b.contains("h265") || b.contains("hev1") || b.contains("hvc1"))
        ) return true;
        if ((a.contains("mp4a") || a.contains("aac")) && (b.contains("mp4a") || b.contains("aac"))) return true;
        return false;
    }

    private boolean executeFfmpegCopyStep(
        final List<String> args,
        final String taskId,
        final long expectedStepDurMs,
        final int progressBase,
        final int progressSpan,
        final String notifLabel,
        final Context appCtx,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot,
        final String[] outLastError
    ) throws InterruptedException {
        final CountDownLatch latch = new CountDownLatch(1);
        final FFmpegSession[] holder = new FFmpegSession[1];
        final LinkedList<String> recentLogs = new LinkedList<>();

        FFmpegSession launched = FFmpegKit.executeWithArgumentsAsync(
            args.toArray(new String[0]),
            new FFmpegSessionCompleteCallback() {
                @Override
                public void apply(FFmpegSession session) {
                    holder[0] = session;
                    latch.countDown();
                }
            },
            new LogCallback() {
                @Override
                public void apply(Log log) {
                    if (log == null || log.getMessage() == null) return;
                    String msg = log.getMessage().trim();
                    if (msg.isEmpty()) return;
                    synchronized (recentLogs) {
                        if (recentLogs.size() >= 10) recentLogs.removeFirst();
                        recentLogs.addLast(msg);
                    }
                }
            },
            new StatisticsCallback() {
                @Override
                public void apply(Statistics statistics) {
                    if (statistics == null || expectedStepDurMs <= 0L) return;
                    double encodedMs = statistics.getTime();
                    if (encodedMs <= 0.0) return;
                    int pct = Math.max(
                        progressBase,
                        Math.min(98, progressBase + (int) Math.round((encodedMs * progressSpan) / expectedStepDurMs))
                    );
                    emitSnapshotProgress(taskId, snapshot, pct);
                    updateNotificationDirectly(appCtx, mediaTitle, pct + "% • " + notifLabel, "convert", pct);
                }
            }
        );

        if (launched != null && taskId != null) {
            activeFfmpegSessionIds.put(taskId, launched.getSessionId());
        }
        latch.await();
        if (taskId != null) {
            activeFfmpegSessionIds.remove(taskId);
        }

        FFmpegSession completed = holder[0];
        ReturnCode rc = completed != null ? completed.getReturnCode() : null;
        if (ReturnCode.isSuccess(rc)) {
            return true;
        }
        if (outLastError != null && outLastError.length > 0) {
            synchronized (recentLogs) {
                if (!recentLogs.isEmpty()) {
                    outLastError[0] = recentLogs.getLast();
                }
            }
        }
        return false;
    }

    private void runFfmpegCopyJob(
        final Context appCtx,
        final File stagingDir,
        final List<ClipProbeSpec> specs,
        final String finalFilename,
        final String taskId,
        final String targetDir,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot,
        final Runnable reencodeFallback
    ) {
        if (specs == null || specs.isEmpty()) {
            reencodeFallback.run();
            return;
        }
        if (isTaskCancelled(taskId)) {
            snapshot.status = "failed";
            snapshot.progress = 0;
            snapshot.error = "Dibatalkan oleh pengguna";
            DownloadCallback cb = taskCallbacks.remove(taskId);
            if (cb != null) cb.onError(snapshot);
            cancelledTaskIds.remove(taskId);
            completeJob("Ekspor Dibatalkan", mediaTitle, false);
            return;
        }

        final File outFile = new File(stagingDir, System.currentTimeMillis() + "_copy_" + finalFilename);
        if (outFile.exists()) outFile.delete();
        final List<File> tempParts = new ArrayList<>();
        final File concatListFile = new File(stagingDir, "concat_" + System.currentTimeMillis() + ".txt");

        try {
            long totalDurMs = 0L;
            for (ClipProbeSpec s : specs) {
                totalDurMs += s.effectiveDurMs;
            }

            if (specs.size() == 1) {
                ClipProbeSpec spec = specs.get(0);
                boolean hasStart = spec.startMs > 50L;
                boolean hasEnd = spec.endMs > spec.startMs && (spec.fileDurMs <= 0L || spec.endMs < spec.fileDurMs - 50L);

                updateNotificationDirectly(appCtx, mediaTitle, "Instant Trim (Stream Copy)...", "convert", 4);
                emitSnapshotProgress(taskId, snapshot, 4);

                List<String> args = new ArrayList<>();
                args.add("-y");
                args.add("-fflags");
                args.add("+genpts+discardcorrupt");
                args.add("-err_detect");
                args.add("ignore_err");
                if (hasStart) {
                    args.add("-ss");
                    args.add(formatFfmpegSec(spec.startMs));
                }
                if (hasEnd) {
                    args.add("-t");
                    args.add(formatFfmpegSec(spec.endMs - spec.startMs));
                }
                args.add("-i");
                args.add(spec.file.getAbsolutePath());
                args.add("-map");
                args.add("0:v:0");
                if (spec.hasAudio) {
                    args.add("-map");
                    args.add("0:a:0?");
                }
                args.add("-sn");
                args.add("-dn");
                args.add("-c");
                args.add("copy");
                if (hasStart) {
                    args.add("-avoid_negative_ts");
                    args.add("make_zero");
                }
                args.add("-movflags");
                args.add("+faststart");
                args.add(outFile.getAbsolutePath());

                String[] errOut = new String[1];
                boolean ok = executeFfmpegCopyStep(
                    args,
                    taskId,
                    Math.max(1000L, totalDurMs),
                    4,
                    94,
                    "Instant Copy",
                    appCtx,
                    mediaTitle,
                    snapshot,
                    errOut
                );

                if (isTaskCancelled(taskId)) {
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) cb.onError(snapshot);
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }

                if (ok && outFile.exists() && outFile.length() > 0L) {
                    updateNotificationDirectly(appCtx, mediaTitle, "Menyimpan MP4 Instant...", "convert", 99);
                    long outBytes = outFile.length();
                    String publicPath = saveToPublicMediaStore(appCtx, outFile, finalFilename, "video/mp4", targetDir);
                    outFile.delete();

                    snapshot.status = "success";
                    snapshot.progress = 100;
                    snapshot.downloadedBytes = outBytes;
                    snapshot.totalBytes = outBytes;
                    snapshot.publicPath = publicPath;
                    snapshot.filename = finalFilename;
                    snapshot.title = mediaTitle;
                    snapshot.mimeType = "video/mp4";
                    snapshot.encoderInfo = "ffmpeg stream-copy (lossless)";

                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) cb.onComplete(snapshot);
                    completeJob("Ekspor Instant Selesai", publicPath, true);
                    return;
                }
            } else {
                // Multi-clip concat copy: only eligible when codec family, resolution (±2px), and audio track layout match
                ClipProbeSpec base = specs.get(0);
                boolean compatible = base.videoMime != null && base.displayWidth > 0 && base.displayHeight > 0;
                for (int i = 1; i < specs.size() && compatible; i++) {
                    ClipProbeSpec s = specs.get(i);
                    if (!isSameCodecFamily(base.videoMime, s.videoMime)) {
                        compatible = false;
                        break;
                    }
                    if (
                        Math.abs(base.displayWidth - s.displayWidth) > 2 ||
                        Math.abs(base.displayHeight - s.displayHeight) > 2
                    ) {
                        compatible = false;
                        break;
                    }
                    if (base.hasAudio != s.hasAudio) {
                        compatible = false;
                        break;
                    }
                    if (base.hasAudio && !isSameCodecFamily(base.audioMime, s.audioMime)) {
                        compatible = false;
                        break;
                    }
                }

                if (!compatible) {
                    updateNotificationDirectly(
                        appCtx,
                        mediaTitle,
                        "Format klip berbeda — menggabungkan dengan encode cepat...",
                        "convert",
                        2
                    );
                    reencodeFallback.run();
                    return;
                }

                updateNotificationDirectly(appCtx, mediaTitle, "Instant Merge (" + specs.size() + " klip)...", "convert", 3);
                emitSnapshotProgress(taskId, snapshot, 3);

                List<String> concatPaths = new ArrayList<>();
                boolean anyTrimmed = false;
                for (ClipProbeSpec s : specs) {
                    boolean hasStart = s.startMs > 50L;
                    boolean hasEnd = s.endMs > s.startMs && (s.fileDurMs <= 0L || s.endMs < s.fileDurMs - 50L);
                    if (hasStart || hasEnd) {
                        anyTrimmed = true;
                        break;
                    }
                }

                for (int i = 0; i < specs.size(); i++) {
                    if (isTaskCancelled(taskId)) {
                        snapshot.status = "failed";
                        snapshot.progress = 0;
                        snapshot.error = "Dibatalkan oleh pengguna";
                        DownloadCallback cb = taskCallbacks.remove(taskId);
                        if (cb != null) cb.onError(snapshot);
                        cancelledTaskIds.remove(taskId);
                        completeJob("Ekspor Dibatalkan", mediaTitle, false);
                        return;
                    }

                    ClipProbeSpec spec = specs.get(i);
                    boolean hasStart = spec.startMs > 50L;
                    boolean hasEnd = spec.endMs > spec.startMs && (spec.fileDurMs <= 0L || spec.endMs < spec.fileDurMs - 50L);
                    if (!hasStart && !hasEnd) {
                        concatPaths.add(spec.file.getAbsolutePath());
                        continue;
                    }

                    File partFile = new File(stagingDir, "copy_part_" + System.currentTimeMillis() + "_" + i + ".mp4");
                    if (partFile.exists()) partFile.delete();
                    tempParts.add(partFile);

                    List<String> partArgs = new ArrayList<>();
                    partArgs.add("-y");
                    partArgs.add("-fflags");
                    partArgs.add("+genpts+discardcorrupt");
                    partArgs.add("-err_detect");
                    partArgs.add("ignore_err");
                    if (hasStart) {
                        partArgs.add("-ss");
                        partArgs.add(formatFfmpegSec(spec.startMs));
                    }
                    if (hasEnd) {
                        partArgs.add("-t");
                        partArgs.add(formatFfmpegSec(spec.endMs - spec.startMs));
                    }
                    partArgs.add("-i");
                    partArgs.add(spec.file.getAbsolutePath());
                    partArgs.add("-map");
                    partArgs.add("0:v:0");
                    if (spec.hasAudio) {
                        partArgs.add("-map");
                        partArgs.add("0:a:0?");
                    }
                    partArgs.add("-sn");
                    partArgs.add("-dn");
                    partArgs.add("-c");
                    partArgs.add("copy");
                    if (hasStart) {
                        partArgs.add("-avoid_negative_ts");
                        partArgs.add("make_zero");
                    }
                    partArgs.add(partFile.getAbsolutePath());

                    int basePct = 3 + ((i * 42) / Math.max(1, specs.size()));
                    int spanPct = Math.max(4, 42 / Math.max(1, specs.size()));
                    String[] errOut = new String[1];
                    boolean partOk = executeFfmpegCopyStep(
                        partArgs,
                        taskId,
                        Math.max(500L, spec.effectiveDurMs),
                        basePct,
                        spanPct,
                        "Menyiapkan klip " + (i + 1) + "/" + specs.size(),
                        appCtx,
                        mediaTitle,
                        snapshot,
                        errOut
                    );
                    if (!partOk || !partFile.exists() || partFile.length() == 0L) {
                        throw new IllegalStateException("Trim stream-copy gagal pada klip " + (i + 1));
                    }
                    concatPaths.add(partFile.getAbsolutePath());
                }

                if (isTaskCancelled(taskId)) {
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) cb.onError(snapshot);
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }

                try (
                    BufferedWriter writer = new BufferedWriter(
                        new OutputStreamWriter(new FileOutputStream(concatListFile), StandardCharsets.UTF_8)
                    )
                ) {
                    for (String p : concatPaths) {
                        String escaped = p.replace("'", "'\\''");
                        writer.write("file '" + escaped + "'\n");
                    }
                }

                List<String> concatArgs = new ArrayList<>();
                concatArgs.add("-y");
                concatArgs.add("-fflags");
                concatArgs.add("+genpts+discardcorrupt");
                concatArgs.add("-err_detect");
                concatArgs.add("ignore_err");
                concatArgs.add("-f");
                concatArgs.add("concat");
                concatArgs.add("-safe");
                concatArgs.add("0");
                concatArgs.add("-i");
                concatArgs.add(concatListFile.getAbsolutePath());
                concatArgs.add("-c");
                concatArgs.add("copy");
                concatArgs.add("-movflags");
                concatArgs.add("+faststart");
                concatArgs.add(outFile.getAbsolutePath());

                int concatStartPct = anyTrimmed ? 46 : 5;
                int concatSpanPct = 98 - concatStartPct;
                String[] errOut = new String[1];
                boolean concatOk = executeFfmpegCopyStep(
                    concatArgs,
                    taskId,
                    Math.max(1000L, totalDurMs),
                    concatStartPct,
                    concatSpanPct,
                    "Instant Merge",
                    appCtx,
                    mediaTitle,
                    snapshot,
                    errOut
                );

                if (isTaskCancelled(taskId)) {
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) cb.onError(snapshot);
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }

                if (concatOk && outFile.exists() && outFile.length() > 0L) {
                    updateNotificationDirectly(appCtx, mediaTitle, "Menyimpan MP4 Instant...", "convert", 99);
                    long outBytes = outFile.length();
                    String publicPath = saveToPublicMediaStore(appCtx, outFile, finalFilename, "video/mp4", targetDir);
                    outFile.delete();

                    snapshot.status = "success";
                    snapshot.progress = 100;
                    snapshot.downloadedBytes = outBytes;
                    snapshot.totalBytes = outBytes;
                    snapshot.publicPath = publicPath;
                    snapshot.filename = finalFilename;
                    snapshot.title = mediaTitle;
                    snapshot.mimeType = "video/mp4";
                    snapshot.encoderInfo = "ffmpeg concat-copy (lossless)";

                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) cb.onComplete(snapshot);
                    completeJob("Ekspor Instant Selesai", publicPath, true);
                    return;
                }
            }
        } catch (Throwable err) {
            if (isTaskCancelled(taskId)) {
                snapshot.status = "failed";
                snapshot.progress = 0;
                snapshot.error = "Dibatalkan oleh pengguna";
                DownloadCallback cb = taskCallbacks.remove(taskId);
                if (cb != null) cb.onError(snapshot);
                cancelledTaskIds.remove(taskId);
                completeJob("Ekspor Dibatalkan", mediaTitle, false);
                return;
            }
        } finally {
            for (File part : tempParts) {
                if (part.exists()) part.delete();
            }
            if (concatListFile.exists()) concatListFile.delete();
            if (outFile.exists()) outFile.delete();
        }

        updateNotificationDirectly(
            appCtx,
            mediaTitle,
            "Stream copy tidak kompatibel — beralih ke encode cepat...",
            "convert",
            2
        );
        reencodeFallback.run();
    }

    private void runFfmpegTransformJob(
        final Context appCtx,
        final File stagingDir,
        final List<ClipProbeSpec> clipSpecs,
        final int requestedEvenWidth,
        final int requestedEvenHeight,
        final int bitrateBps,
        final int audioBitrateBps,
        final String requestedCodec,
        final String speedModeRaw,
        final String finalFilename,
        final String taskId,
        final String targetDir,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot,
        final Runnable media3Fallback
    ) {
        final String speedMode = (speedModeRaw != null && !speedModeRaw.isEmpty()) ? speedModeRaw : "fast";
        final boolean isFastSpeed = "fast".equalsIgnoreCase(speedMode);
        final boolean isQualitySpeed = "quality".equalsIgnoreCase(speedMode);
        if (clipSpecs == null || clipSpecs.isEmpty()) {
            media3Fallback.run();
            return;
        }

        long totalExpectedDurMs = 0L;
        int highestW = 0;
        int highestH = 0;
        long maxPixels = 0L;
        boolean anyAudio = false;
        for (ClipProbeSpec spec : clipSpecs) {
            totalExpectedDurMs += spec.effectiveDurMs;
            if (spec.hasAudio) {
                anyAudio = true;
            }
            long px = (long) Math.max(0, spec.displayWidth) * Math.max(0, spec.displayHeight);
            if (px > maxPixels && spec.displayWidth > 0 && spec.displayHeight > 0) {
                maxPixels = px;
                highestW = spec.displayWidth;
                highestH = spec.displayHeight;
            }
        }

        final int outWidth;
        final int outHeight;
        if (requestedEvenWidth > 0 && requestedEvenHeight > 0) {
            outWidth = Math.max(144, (requestedEvenWidth / 2) * 2);
            outHeight = Math.max(144, (requestedEvenHeight / 2) * 2);
        } else if (highestW > 0 && highestH > 0) {
            outWidth = Math.max(144, (highestW / 2) * 2);
            outHeight = Math.max(144, (highestH / 2) * 2);
        } else {
            outWidth = 0;
            outHeight = 0;
        }

        final boolean isMultiClip = clipSpecs.size() > 1;
        final ClipProbeSpec firstSpec = clipSpecs.get(0);
        final float firstSourceFps = firstSpec.fps;
        final String primaryCodec = "hevc".equalsIgnoreCase(requestedCodec) ? "hevc" : "h264";
        final String[] codecsToTry = "hevc".equals(primaryCodec)
            ? new String[] { "hevc", "h264" }
            : new String[] { "h264" };

        String lastFfmpegError = "";

        for (String codecAttempt : codecsToTry) {
            if (isTaskCancelled(taskId)) {
                snapshot.status = "failed";
                snapshot.progress = 0;
                snapshot.error = "Dibatalkan oleh pengguna";
                DownloadCallback cb = taskCallbacks.remove(taskId);
                if (cb != null) {
                    cb.onError(snapshot);
                }
                cancelledTaskIds.remove(taskId);
                completeJob("Ekspor Dibatalkan", mediaTitle, false);
                return;
            }

            final boolean useHevc = "hevc".equals(codecAttempt);
            final File outFile = new File(stagingDir, System.currentTimeMillis() + "_" + finalFilename);
            if (outFile.exists()) {
                outFile.delete();
            }

            try {
                final long videoKbps = Math.max(120L, Math.round(bitrateBps / 1000.0));
                final long maxRateKbps = Math.max(videoKbps + 40L, Math.round((bitrateBps * 1.18) / 1000.0));
                final long bufSizeKbps = Math.max(videoKbps * 2L, Math.round((bitrateBps * 2.0) / 1000.0));
                final int audioKbps = Math.max(32, Math.min(192, (audioBitrateBps > 0 ? audioBitrateBps : 96_000) / 1000));
                final int maxFps = (bitrateBps < 750_000) ? 24 : 30;
                final String codecDisplay = useHevc ? "HEVC" : "H.264";
                final String gopStr = isFastSpeed ? "96" : (isQualitySpeed ? "48" : "72");

                updateNotificationDirectly(
                    appCtx,
                    mediaTitle,
                    "FFmpeg " + codecDisplay + " (" + videoKbps + " kbps)...",
                    "convert",
                    Math.max(2, snapshot.progress)
                );
                emitSnapshotProgress(taskId, snapshot, Math.max(2, snapshot.progress));

                List<String> args = new ArrayList<>();
                args.add("-y");
                args.add("-threads");
                args.add("0");
                args.add("-fflags");
                args.add("+genpts+discardcorrupt");
                args.add("-err_detect");
                args.add("ignore_err");

                if (!isMultiClip) {
                    if (firstSpec.startMs > 0L) {
                        args.add("-ss");
                        args.add(formatFfmpegSec(firstSpec.startMs));
                    }
                    if (firstSpec.endMs > firstSpec.startMs) {
                        args.add("-t");
                        args.add(formatFfmpegSec(firstSpec.endMs - firstSpec.startMs));
                    }
                    args.add("-i");
                    args.add(firstSpec.file.getAbsolutePath());
                    args.add("-map");
                    args.add("0:v:0");
                    if (firstSpec.hasAudio) {
                        args.add("-map");
                        args.add("0:a:0?");
                    }
                    args.add("-sn");
                    args.add("-dn");

                    int dw = firstSpec.displayWidth;
                    int dh = firstSpec.displayHeight;
                    List<String> vfParts = new ArrayList<>();
                    if (outWidth > 0 && outHeight > 0 && (dw <= 0 || outWidth != dw || outHeight != dh)) {
                        boolean sameAspect =
                            dw > 0 &&
                            dh > 0 &&
                            Math.abs((((double) dw) / dh) - (((double) outWidth) / outHeight)) < 0.025;
                        if (sameAspect) {
                            vfParts.add("scale=" + outWidth + ":" + outHeight + ":flags=bilinear");
                        } else {
                            vfParts.add(
                                "scale=w=" +
                                outWidth +
                                ":h=" +
                                outHeight +
                                ":force_original_aspect_ratio=decrease:flags=bilinear,pad=" +
                                outWidth +
                                ":" +
                                outHeight +
                                ":(ow-iw)/2:(oh-ih)/2:color=black,setsar=1"
                            );
                        }
                    } else if ((dw % 2 != 0) || (dh % 2 != 0)) {
                        vfParts.add("scale=trunc(iw/2)*2:trunc(ih/2)*2");
                    }
                    if (firstSourceFps > (maxFps + 1.5f)) {
                        vfParts.add("fps=" + maxFps);
                    }
                    if (!vfParts.isEmpty()) {
                        args.add("-vf");
                        args.add(TextUtils.join(",", vfParts));
                    }
                } else {
                    if (outWidth <= 0 || outHeight <= 0) {
                        throw new IllegalStateException("Target dimensions unavailable for multi-clip FFmpeg");
                    }

                    for (ClipProbeSpec spec : clipSpecs) {
                        if (spec.startMs > 0L) {
                            args.add("-ss");
                            args.add(formatFfmpegSec(spec.startMs));
                        }
                        if (spec.endMs > spec.startMs) {
                            args.add("-t");
                            args.add(formatFfmpegSec(spec.endMs - spec.startMs));
                        }
                        args.add("-i");
                        args.add(spec.file.getAbsolutePath());
                    }

                    StringBuilder fc = new StringBuilder();
                    StringBuilder concatInputs = new StringBuilder();
                    for (int i = 0; i < clipSpecs.size(); i++) {
                        ClipProbeSpec spec = clipSpecs.get(i);
                        List<String> clipFilters = new ArrayList<>();
                        if (spec.displayWidth <= 0 || spec.displayHeight <= 0 || spec.displayWidth != outWidth || spec.displayHeight != outHeight) {
                            boolean sameAspect =
                                spec.displayWidth > 0 &&
                                spec.displayHeight > 0 &&
                                Math.abs((((double) spec.displayWidth) / spec.displayHeight) - (((double) outWidth) / outHeight)) < 0.025;
                            if (sameAspect) {
                                clipFilters.add("scale=" + outWidth + ":" + outHeight + ":flags=bilinear");
                            } else {
                                clipFilters.add(
                                    "scale=w=" +
                                    outWidth +
                                    ":h=" +
                                    outHeight +
                                    ":force_original_aspect_ratio=decrease:flags=bilinear,pad=" +
                                    outWidth +
                                    ":" +
                                    outHeight +
                                    ":(ow-iw)/2:(oh-ih)/2:color=black"
                                );
                            }
                        }
                        clipFilters.add("setsar=1");
                        if (spec.fps <= 0f || spec.fps > (maxFps + 1.5f)) {
                            clipFilters.add("fps=" + maxFps);
                        }
                        clipFilters.add("setpts=PTS-STARTPTS");
                        clipFilters.add("format=yuv420p");

                        fc
                            .append("[")
                            .append(i)
                            .append(":v]")
                            .append(TextUtils.join(",", clipFilters))
                            .append("[v")
                            .append(i)
                            .append("];");

                        if (anyAudio) {
                            if (spec.hasAudio) {
                                fc
                                    .append("[")
                                    .append(i)
                                    .append(":a]aformat=sample_rates=44100:channel_layouts=stereo,asetpts=PTS-STARTPTS[a")
                                    .append(i)
                                    .append("];");
                            } else {
                                long silentDurMs = spec.effectiveDurMs > 0L ? spec.effectiveDurMs : 1000L;
                                fc
                                    .append("anullsrc=channel_layout=stereo:sample_rate=44100,atrim=duration=")
                                    .append(formatFfmpegSec(silentDurMs))
                                    .append("[a")
                                    .append(i)
                                    .append("];");
                            }
                            concatInputs.append("[v").append(i).append("][a").append(i).append("]");
                        } else {
                            concatInputs.append("[v").append(i).append("]");
                        }
                    }

                    if (anyAudio) {
                        fc
                            .append(concatInputs)
                            .append("concat=n=")
                            .append(clipSpecs.size())
                            .append(":v=1:a=1[vout][aout]");
                    } else {
                        fc
                            .append(concatInputs)
                            .append("concat=n=")
                            .append(clipSpecs.size())
                            .append(":v=1:a=0[vout]");
                    }

                    args.add("-filter_complex");
                    args.add(fc.toString());
                    args.add("-map");
                    args.add("[vout]");
                    if (anyAudio) {
                        args.add("-map");
                        args.add("[aout]");
                    }
                    args.add("-sn");
                    args.add("-dn");
                }

                if (useHevc) {
                    String x265Preset = isFastSpeed ? "ultrafast" : (isQualitySpeed ? "veryfast" : "superfast");
                    String x265Params = isFastSpeed
                        ? ("log-level=error:no-sao=1:rc-lookahead=10:ctu=32:max-tu-size=16:ref=1:rd=2:wpp=1:vbv-maxrate=" +
                            maxRateKbps +
                            ":vbv-bufsize=" +
                            bufSizeKbps)
                        : ("log-level=error:ctu=32:wpp=1:vbv-maxrate=" +
                            maxRateKbps +
                            ":vbv-bufsize=" +
                            bufSizeKbps);
                    args.add("-c:v");
                    args.add("libx265");
                    args.add("-preset");
                    args.add(x265Preset);
                    args.add("-pix_fmt");
                    args.add("yuv420p");
                    args.add("-tag:v");
                    args.add("hvc1");
                    args.add("-g");
                    args.add(gopStr);
                    args.add("-b:v");
                    args.add(videoKbps + "k");
                    args.add("-maxrate");
                    args.add(maxRateKbps + "k");
                    args.add("-bufsize");
                    args.add(bufSizeKbps + "k");
                    args.add("-x265-params");
                    args.add(x265Params);
                } else {
                    String x264Preset = isFastSpeed ? "superfast" : (isQualitySpeed ? "faster" : "veryfast");
                    args.add("-c:v");
                    args.add("libx264");
                    args.add("-preset");
                    args.add(x264Preset);
                    if (isFastSpeed) {
                        args.add("-tune");
                        args.add("fastdecode");
                        args.add("-x264-params");
                        args.add("rc-lookahead=10:ref=1");
                    }
                    args.add("-profile:v");
                    args.add("high");
                    args.add("-pix_fmt");
                    args.add("yuv420p");
                    args.add("-g");
                    args.add(gopStr);
                    args.add("-b:v");
                    args.add(videoKbps + "k");
                    args.add("-maxrate");
                    args.add(maxRateKbps + "k");
                    args.add("-bufsize");
                    args.add(bufSizeKbps + "k");
                }
                args.add("-threads");
                args.add("0");

                if (anyAudio) {
                    args.add("-c:a");
                    args.add("aac");
                    args.add("-b:a");
                    args.add(audioKbps + "k");
                    args.add("-ac");
                    args.add("2");
                    args.add("-ar");
                    args.add("44100");
                } else {
                    args.add("-an");
                }

                args.add("-max_muxing_queue_size");
                args.add("2048");
                args.add("-movflags");
                args.add("+faststart");
                args.add(outFile.getAbsolutePath());

                final long expectedDurMs = totalExpectedDurMs;
                final CountDownLatch latch = new CountDownLatch(1);
                final FFmpegSession[] sessionHolder = new FFmpegSession[1];
                final LinkedList<String> recentLogs = new LinkedList<>();

                FFmpegSession launchedSession = FFmpegKit.executeWithArgumentsAsync(
                    args.toArray(new String[0]),
                    new FFmpegSessionCompleteCallback() {
                        @Override
                        public void apply(FFmpegSession session) {
                            sessionHolder[0] = session;
                            latch.countDown();
                        }
                    },
                    new LogCallback() {
                        @Override
                        public void apply(Log log) {
                            if (log == null || log.getMessage() == null) return;
                            String msg = log.getMessage().trim();
                            if (msg.isEmpty()) return;
                            synchronized (recentLogs) {
                                if (recentLogs.size() >= 15) {
                                    recentLogs.removeFirst();
                                }
                                recentLogs.addLast(msg);
                            }
                        }
                    },
                    new StatisticsCallback() {
                        @Override
                        public void apply(Statistics statistics) {
                            if (statistics == null || expectedDurMs <= 0L) return;
                            double encodedMs = statistics.getTime();
                            if (encodedMs <= 0.0) return;
                            int pct = (int) Math.max(2, Math.min(98, Math.round((encodedMs * 97.0) / expectedDurMs)));
                            emitSnapshotProgress(taskId, snapshot, pct);
                            updateNotificationDirectly(
                                appCtx,
                                mediaTitle,
                                pct + "% • FFmpeg " + codecDisplay + " (" + videoKbps + " kbps)",
                                "convert",
                                pct
                            );
                        }
                    }
                );
                if (launchedSession != null && taskId != null) {
                    activeFfmpegSessionIds.put(taskId, launchedSession.getSessionId());
                }

                latch.await();
                if (taskId != null) {
                    activeFfmpegSessionIds.remove(taskId);
                }

                if (isTaskCancelled(taskId)) {
                    if (outFile.exists()) outFile.delete();
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) {
                        cb.onError(snapshot);
                    }
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }

                FFmpegSession completedSession = sessionHolder[0];
                ReturnCode rc = completedSession != null ? completedSession.getReturnCode() : null;
                if (ReturnCode.isSuccess(rc) && outFile.exists() && outFile.length() > 0) {
                    updateNotificationDirectly(appCtx, mediaTitle, "Menyimpan MP4 ke folder output...", "convert", 99);
                    long outBytes = outFile.length();
                    long outDurMs = probeDurationMs(outFile.getAbsolutePath());
                    long refDurMs = outDurMs > 0L ? outDurMs : expectedDurMs;
                    long measuredTotalKbps = refDurMs > 0L ? Math.round((outBytes * 8.0) / refDurMs) : videoKbps;
                    long measuredVideoKbps = anyAudio
                        ? Math.max(50L, measuredTotalKbps - audioKbps)
                        : measuredTotalKbps;

                    String publicPath = saveToPublicMediaStore(appCtx, outFile, finalFilename, "video/mp4", targetDir);
                    outFile.delete();

                    snapshot.status = "success";
                    snapshot.progress = 100;
                    snapshot.downloadedBytes = outBytes;
                    snapshot.totalBytes = outBytes;
                    snapshot.publicPath = publicPath;
                    snapshot.filename = finalFilename;
                    snapshot.title = mediaTitle;
                    snapshot.mimeType = "video/mp4";
                    snapshot.encoderInfo =
                        "ffmpeg " + (useHevc ? "libx265" : "libx264") + " [ABR] @ " + measuredVideoKbps + " kbps";

                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) {
                        cb.onComplete(snapshot);
                    }
                    completeJob("Konversi MP4 Selesai", publicPath, true);
                    return;
                }

                synchronized (recentLogs) {
                    if (!recentLogs.isEmpty()) {
                        lastFfmpegError = recentLogs.getLast();
                    }
                }
                if (outFile.exists()) {
                    outFile.delete();
                }
            } catch (Throwable err) {
                lastFfmpegError = err.getMessage() != null ? err.getMessage() : err.getClass().getSimpleName();
                if (taskId != null) {
                    activeFfmpegSessionIds.remove(taskId);
                }
                if (outFile.exists()) {
                    outFile.delete();
                }
                if (isTaskCancelled(taskId)) {
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) {
                        cb.onError(snapshot);
                    }
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }
                if (err instanceof UnsatisfiedLinkError) {
                    break;
                }
            }
        }

        // Fallback to Media3 Transformer only if FFmpegKit could not run on this device/input
        updateNotificationDirectly(
            appCtx,
            mediaTitle,
            lastFfmpegError.isEmpty() ? "Beralih ke encoder Media3..." : ("FFmpeg fallback: " + lastFfmpegError),
            "convert",
            2
        );
        media3Fallback.run();
    }

    @SuppressWarnings("UnsafeOptInUsageError")
    @UnstableApi
    private void probeFastHardwareThenRun(
        final Context appCtx,
        final File stagingDir,
        final Composition probeComposition,
        final Composition fullComposition,
        final int bitrateBps,
        final int audioBitrateBps,
        final String requestedCodec,
        final String finalFilename,
        final String taskId,
        final String targetDir,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot,
        final Runnable ffmpegFallback
    ) {
        if (isTaskCancelled(taskId)) {
            snapshot.status = "failed";
            snapshot.progress = 0;
            snapshot.error = "Dibatalkan oleh pengguna";
            DownloadCallback cb = taskCallbacks.remove(taskId);
            if (cb != null) {
                cb.onError(snapshot);
            }
            cancelledTaskIds.remove(taskId);
            completeJob("Ekspor Dibatalkan", mediaTitle, false);
            return;
        }

        final boolean isHevc = "hevc".equalsIgnoreCase(requestedCodec);
        final String targetMime = isHevc ? MimeTypes.VIDEO_H265 : MimeTypes.VIDEO_H264;
        final File probeOut = new File(stagingDir, "hw_probe_" + System.currentTimeMillis() + ".mp4");
        if (probeOut.exists()) {
            probeOut.delete();
        }

        DefaultEncoderFactory.Builder encoderBuilder = new DefaultEncoderFactory.Builder(appCtx)
            .setEnableFallback(true)
            .setVideoEncoderSelector(buildEncoderSelector(false, true));
        VideoEncoderSettings videoSettings = new VideoEncoderSettings.Builder()
            .setBitrate(bitrateBps)
            .setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
            .build();
        encoderBuilder.setRequestedVideoEncoderSettings(videoSettings);
        if (audioBitrateBps > 0) {
            encoderBuilder.setRequestedAudioEncoderSettings(
                new AudioEncoderSettings.Builder().setBitrate(audioBitrateBps).build()
            );
        }

        final AtomicBoolean probeFinished = new AtomicBoolean(false);
        final Transformer[] probeRef = new Transformer[1];
        final Runnable[] watchdogRef = new Runnable[1];

        final Transformer.Listener probeListener = new Transformer.Listener() {
            @Override
            public void onCompleted(@NonNull Composition comp, @NonNull ExportResult exportResult) {
                if (!probeFinished.compareAndSet(false, true)) return;
                activeMedia3Transformers.remove(taskId);
                if (watchdogRef[0] != null) {
                    mainHandler.removeCallbacks(watchdogRef[0]);
                }
                long outBytes = probeOut.length();
                if (probeOut.exists()) {
                    probeOut.delete();
                }
                if (isTaskCancelled(taskId)) {
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) {
                        cb.onError(snapshot);
                    }
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }

                long durMs = Math.max(1000L, exportResult.durationMs);
                long expectedBytes = ((long) (bitrateBps + Math.max(64_000, audioBitrateBps)) * durMs) / 8000L;
                long actualBps = exportResult.averageVideoBitrate;
                boolean transmuxed = exportResult.videoEncoderName == null;
                boolean overshot =
                    (actualBps > 0 && actualBps > (long) (bitrateBps * 1.18)) ||
                    (expectedBytes > 0 && outBytes > (long) (expectedBytes * 1.18));

                if (!transmuxed && !overshot) {
                    updateNotificationDirectly(
                        appCtx,
                        mediaTitle,
                        "Hardware " + (isHevc ? "HEVC" : "H.264") + " aktif (mode cepat)...",
                        "convert",
                        4
                    );
                    emitSnapshotProgress(taskId, snapshot, 4);
                    startTransformAttempt(
                        appCtx,
                        stagingDir,
                        fullComposition,
                        bitrateBps,
                        audioBitrateBps,
                        true,
                        requestedCodec,
                        true,
                        false,
                        true,
                        ffmpegFallback,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }

                // Device HW encoder ignored/clamped low bitrate -> switch immediately to tuned FFmpeg
                ffmpegFallback.run();
            }

            @Override
            public void onError(
                @NonNull Composition comp,
                @NonNull ExportResult exportResult,
                @NonNull ExportException exportException
            ) {
                if (!probeFinished.compareAndSet(false, true)) return;
                activeMedia3Transformers.remove(taskId);
                if (watchdogRef[0] != null) {
                    mainHandler.removeCallbacks(watchdogRef[0]);
                }
                if (probeOut.exists()) {
                    probeOut.delete();
                }
                if (isTaskCancelled(taskId)) {
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) {
                        cb.onError(snapshot);
                    }
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }
                ffmpegFallback.run();
            }
        };

        final Transformer probeTransformer = new Transformer.Builder(appCtx)
            .setLooper(Looper.getMainLooper())
            .setVideoMimeType(targetMime)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderBuilder.build())
            .addListener(probeListener)
            .build();
        probeRef[0] = probeTransformer;

        watchdogRef[0] = () -> {
            if (!probeFinished.compareAndSet(false, true)) return;
            activeMedia3Transformers.remove(taskId);
            try {
                if (probeRef[0] != null) {
                    probeRef[0].cancel();
                }
            } catch (Throwable ignored) {
            }
            if (probeOut.exists()) {
                probeOut.delete();
            }
            ffmpegFallback.run();
        };

        mainHandler.post(() -> {
            try {
                activeMedia3Transformers.put(taskId, probeTransformer);
                probeTransformer.start(probeComposition, probeOut.getAbsolutePath());
                mainHandler.postDelayed(watchdogRef[0], 7_000L);
            } catch (Throwable err) {
                activeMedia3Transformers.remove(taskId);
                if (probeFinished.compareAndSet(false, true)) {
                    mainHandler.removeCallbacks(watchdogRef[0]);
                    if (probeOut.exists()) probeOut.delete();
                    ffmpegFallback.run();
                }
            }
        });
    }

    @SuppressWarnings("UnsafeOptInUsageError")
    @UnstableApi
    private void probeEncoderAndStart(
        final Context appCtx,
        final File stagingDir,
        final Composition probeComposition,
        final Composition fullComposition,
        final int bitrateBps,
        final int audioBitrateBps,
        final String probeCodec,
        final boolean probeSoftware,
        final String finalFilename,
        final String taskId,
        final String targetDir,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot
    ) {
        final File probeOut = new File(stagingDir, "probe_" + System.currentTimeMillis() + ".mp4");
        if (probeOut.exists()) {
            probeOut.delete();
        }

        final boolean isHevc = "hevc".equalsIgnoreCase(probeCodec);
        final String targetMime = isHevc ? MimeTypes.VIDEO_H265 : MimeTypes.VIDEO_H264;
        final int probePct = probeSoftware ? (isHevc ? 7 : 5) : (isHevc ? 2 : 4);
        emitSnapshotProgress(taskId, snapshot, probePct);
        updateNotificationDirectly(
            appCtx,
            mediaTitle,
            "Menguji encoder " + (isHevc ? "HEVC" : "H.264") + (probeSoftware ? " SW" : " HW") + "...",
            "convert",
            probePct
        );

        DefaultEncoderFactory.Builder encoderBuilder = new DefaultEncoderFactory.Builder(appCtx)
            .setEnableFallback(true)
            .setVideoEncoderSelector(buildEncoderSelector(probeSoftware, true));
        VideoEncoderSettings videoSettings = new VideoEncoderSettings.Builder()
            .setBitrate(bitrateBps)
            .setBitrateMode(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
            .build();
        encoderBuilder.setRequestedVideoEncoderSettings(videoSettings);
        if (audioBitrateBps > 0) {
            encoderBuilder.setRequestedAudioEncoderSettings(
                new AudioEncoderSettings.Builder().setBitrate(audioBitrateBps).build()
            );
        }

        final AtomicBoolean probeFinished = new AtomicBoolean(false);
        final Transformer[] probeRef = new Transformer[1];
        final Runnable[] watchdogRef = new Runnable[1];

        final Runnable advanceProbeOrFallback = new Runnable() {
            @Override
            public void run() {
                if (!probeSoftware && isHevc) {
                    probeEncoderAndStart(
                        appCtx,
                        stagingDir,
                        probeComposition,
                        fullComposition,
                        bitrateBps,
                        audioBitrateBps,
                        "h264",
                        false,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }
                if (!probeSoftware) {
                    probeEncoderAndStart(
                        appCtx,
                        stagingDir,
                        probeComposition,
                        fullComposition,
                        bitrateBps,
                        audioBitrateBps,
                        "h264",
                        true,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }
                if (!isHevc) {
                    probeEncoderAndStart(
                        appCtx,
                        stagingDir,
                        probeComposition,
                        fullComposition,
                        bitrateBps,
                        audioBitrateBps,
                        "hevc",
                        true,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }
                updateNotificationDirectly(appCtx, mediaTitle, "Menggunakan encoder H.264 SW CBR...", "convert", 8);
                emitSnapshotProgress(taskId, snapshot, 8);
                startTransformAttempt(
                    appCtx,
                    stagingDir,
                    fullComposition,
                    bitrateBps,
                    audioBitrateBps,
                    true,
                    "h264",
                    true,
                    true,
                    true,
                    null,
                    finalFilename,
                    taskId,
                    targetDir,
                    mediaTitle,
                    snapshot
                );
            }
        };

        final Transformer.Listener probeListener = new Transformer.Listener() {
            @Override
            public void onCompleted(@NonNull Composition comp, @NonNull ExportResult exportResult) {
                if (!probeFinished.compareAndSet(false, true)) return;
                if (watchdogRef[0] != null) {
                    mainHandler.removeCallbacks(watchdogRef[0]);
                }
                long outBytes = probeOut.length();
                if (probeOut.exists()) {
                    probeOut.delete();
                }

                long durMs = Math.max(1000L, exportResult.durationMs);
                long expectedBytes = ((long) (bitrateBps + Math.max(64_000, audioBitrateBps)) * durMs) / 8000L;
                long actualBps = exportResult.averageVideoBitrate;
                boolean transmuxed = exportResult.videoEncoderName == null;
                boolean overshot =
                    (actualBps > 0 && actualBps > (long) (bitrateBps * 1.40)) ||
                    (expectedBytes > 0 && outBytes > (long) (expectedBytes * 1.40));

                if (!transmuxed && !overshot) {
                    startTransformAttempt(
                        appCtx,
                        stagingDir,
                        fullComposition,
                        bitrateBps,
                        audioBitrateBps,
                        true,
                        probeCodec,
                        true,
                        probeSoftware,
                        probeSoftware || !isHevc,
                        null,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }

                advanceProbeOrFallback.run();
            }

            @Override
            public void onError(
                @NonNull Composition comp,
                @NonNull ExportResult exportResult,
                @NonNull ExportException exportException
            ) {
                if (!probeFinished.compareAndSet(false, true)) return;
                if (watchdogRef[0] != null) {
                    mainHandler.removeCallbacks(watchdogRef[0]);
                }
                if (probeOut.exists()) {
                    probeOut.delete();
                }
                advanceProbeOrFallback.run();
            }
        };

        final Transformer probeTransformer = new Transformer.Builder(appCtx)
            .setLooper(Looper.getMainLooper())
            .setVideoMimeType(targetMime)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderBuilder.build())
            .addListener(probeListener)
            .build();
        probeRef[0] = probeTransformer;

        watchdogRef[0] = () -> {
            if (!probeFinished.compareAndSet(false, true)) return;
            try {
                if (probeRef[0] != null) {
                    probeRef[0].cancel();
                }
            } catch (Throwable ignored) {
            }
            if (probeOut.exists()) {
                probeOut.delete();
            }
            advanceProbeOrFallback.run();
        };

        mainHandler.post(() -> {
            try {
                probeTransformer.start(probeComposition, probeOut.getAbsolutePath());
                mainHandler.postDelayed(watchdogRef[0], probeSoftware ? 20_000L : 12_000L);
            } catch (Throwable err) {
                if (probeFinished.compareAndSet(false, true)) {
                    mainHandler.removeCallbacks(watchdogRef[0]);
                    if (probeOut.exists()) probeOut.delete();
                    advanceProbeOrFallback.run();
                }
            }
        });
    }

    @SuppressWarnings("UnsafeOptInUsageError")
    @UnstableApi
    private void startTransformAttempt(
        final Context appCtx,
        final File stagingDir,
        final Composition composition,
        final int bitrateBps,
        final int audioBitrateBps,
        final boolean forceTranscode,
        final String codecMode,
        final boolean useCbr,
        final boolean useSoftwareEncoder,
        final boolean triedFallbackCodec,
        final Runnable ffmpegFallbackIfFailed,
        final String finalFilename,
        final String taskId,
        final String targetDir,
        final String mediaTitle,
        final DownloadTaskSnapshot snapshot
    ) {
        final File outFile = new File(stagingDir, System.currentTimeMillis() + "_" + finalFilename);
        if (outFile.exists()) {
            outFile.delete();
        }

        final boolean useHevc = "hevc".equalsIgnoreCase(codecMode);
        final String targetVideoMime = useHevc ? MimeTypes.VIDEO_H265 : MimeTypes.VIDEO_H264;
        final String codecLabel = (useHevc ? "HEVC" : "H.264") + (useSoftwareEncoder ? " SW" : " HW") + (useCbr ? " CBR" : "");

        DefaultEncoderFactory.Builder encoderBuilder = new DefaultEncoderFactory.Builder(appCtx)
            .setEnableFallback(true)
            .setVideoEncoderSelector(buildEncoderSelector(useSoftwareEncoder, useCbr));

        if (bitrateBps > 0) {
            int mode = useCbr
                ? MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                : MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR;
            VideoEncoderSettings videoSettings = new VideoEncoderSettings.Builder()
                .setBitrate(bitrateBps)
                .setBitrateMode(mode)
                .build();
            encoderBuilder.setRequestedVideoEncoderSettings(videoSettings);
        }
        if (audioBitrateBps > 0) {
            AudioEncoderSettings audioSettings = new AudioEncoderSettings.Builder()
                .setBitrate(audioBitrateBps)
                .build();
            encoderBuilder.setRequestedAudioEncoderSettings(audioSettings);
        }

        final int baseProgress = Math.max(1, Math.min(10, snapshot.progress));
        final AtomicBoolean finished = new AtomicBoolean(false);
        final ProgressHolder progressHolder = new ProgressHolder();
        final Transformer[] transformerRef = new Transformer[1];
        final Runnable[] pollRef = new Runnable[1];

        Transformer.Listener listener = new Transformer.Listener() {
            @Override
            public void onCompleted(@NonNull Composition comp, @NonNull ExportResult exportResult) {
                if (!finished.compareAndSet(false, true)) return;
                activeMedia3Transformers.remove(taskId);
                if (pollRef[0] != null) {
                    mainHandler.removeCallbacks(pollRef[0]);
                }

                if (isTaskCancelled(taskId)) {
                    if (outFile.exists()) outFile.delete();
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) {
                        cb.onError(snapshot);
                    }
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }

                // If hardware (or SW HEVC) encoder ignored our target bitrate (or Media3 transmuxed),
                // recover cleanly to FFmpeg (when available) or SW H.264 CBR.
                if (forceTranscode && bitrateBps > 0) {
                    long actualVideoBitrate = exportResult.averageVideoBitrate;
                    long outBytes = outFile.length();
                    long durationMs = exportResult.durationMs;
                    long expectedTotalBytes = durationMs > 0
                        ? ((long) (bitrateBps + Math.max(64_000, audioBitrateBps)) * durationMs) / 8000L
                        : 0L;
                    boolean transmuxed = exportResult.videoEncoderName == null;
                    boolean bitrateIgnored =
                        (actualVideoBitrate > 0 && actualVideoBitrate > (long) (bitrateBps * 1.25)) ||
                        (expectedTotalBytes > 0 && outBytes > (long) (expectedTotalBytes * 1.25));

                    if (transmuxed || bitrateIgnored) {
                        if (outFile.exists()) {
                            outFile.delete();
                        }
                        if (ffmpegFallbackIfFailed != null && !useSoftwareEncoder) {
                            updateNotificationDirectly(
                                appCtx,
                                mediaTitle,
                                "Beralih ke FFmpeg presisi...",
                                "convert",
                                2
                            );
                            ffmpegFallbackIfFailed.run();
                            return;
                        }
                        if (!useSoftwareEncoder) {
                            snapshot.progress = 1;
                            updateNotificationDirectly(
                                appCtx,
                                mediaTitle,
                                "Mengompres ulang presisi (H.264 SW)...",
                                "convert",
                                1
                            );
                            startTransformAttempt(
                                appCtx,
                                stagingDir,
                                composition,
                                bitrateBps,
                                audioBitrateBps,
                                true,
                                "h264",
                                true,
                                true,
                                true,
                                null,
                                finalFilename,
                                taskId,
                                targetDir,
                                mediaTitle,
                                snapshot
                            );
                            return;
                        } else if (useHevc && !triedFallbackCodec) {
                            snapshot.progress = 1;
                            updateNotificationDirectly(
                                appCtx,
                                mediaTitle,
                                "Mengompres presisi dengan H.264 SW CBR...",
                                "convert",
                                1
                            );
                            startTransformAttempt(
                                appCtx,
                                stagingDir,
                                composition,
                                bitrateBps,
                                audioBitrateBps,
                                true,
                                "h264",
                                true,
                                true,
                                true,
                                null,
                                finalFilename,
                                taskId,
                                targetDir,
                                mediaTitle,
                                snapshot
                            );
                            return;
                        }
                    }
                }

                final String usedEncoderName = exportResult.videoEncoderName != null
                    ? exportResult.videoEncoderName
                    : "transmux";
                final long usedAvgBitrate = exportResult.averageVideoBitrate;

                downloadExecutor.execute(() -> {
                    try {
                        updateNotificationDirectly(appCtx, mediaTitle, "Menyimpan MP4 ke folder output...", "convert", 99);
                        String publicPath = saveToPublicMediaStore(appCtx, outFile, finalFilename, "video/mp4", targetDir);
                        long sizeBytes = outFile.length();
                        outFile.delete();

                        snapshot.status = "success";
                        snapshot.progress = 100;
                        snapshot.downloadedBytes = sizeBytes;
                        snapshot.totalBytes = sizeBytes;
                        snapshot.publicPath = publicPath;
                        snapshot.filename = finalFilename;
                        snapshot.title = mediaTitle;
                        snapshot.mimeType = "video/mp4";
                        snapshot.encoderInfo =
                            usedEncoderName +
                            (useCbr ? " [CBR]" : " [VBR]") +
                            (usedAvgBitrate > 0 ? (" @ " + (usedAvgBitrate / 1000) + " kbps") : "");

                        DownloadCallback cb = taskCallbacks.remove(taskId);
                        if (cb != null) {
                            cb.onComplete(snapshot);
                        }
                        completeJob("Konversi MP4 Selesai", publicPath, true);
                    } catch (Throwable err) {
                        String msg = err.getMessage() != null ? err.getMessage() : "Failed saving MP4 output";
                        outFile.delete();
                        snapshot.status = "failed";
                        snapshot.progress = 0;
                        snapshot.error = msg;
                        DownloadCallback cb = taskCallbacks.remove(taskId);
                        if (cb != null) {
                            cb.onError(snapshot);
                        }
                        completeJob("Konversi MP4 Gagal", msg, false);
                    }
                });
            }

            @Override
            public void onError(
                @NonNull Composition comp,
                @NonNull ExportResult exportResult,
                @NonNull ExportException exportException
            ) {
                if (!finished.compareAndSet(false, true)) return;
                activeMedia3Transformers.remove(taskId);
                if (pollRef[0] != null) {
                    mainHandler.removeCallbacks(pollRef[0]);
                }
                if (outFile.exists()) {
                    outFile.delete();
                }

                if (isTaskCancelled(taskId)) {
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = "Dibatalkan oleh pengguna";
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) {
                        cb.onError(snapshot);
                    }
                    cancelledTaskIds.remove(taskId);
                    completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    return;
                }

                // If Hardware Media3 fast-path failed (e.g. Asset loader error near EOF or decoder glitch),
                // recover cleanly with tolerant FFmpeg instead of retrying another Media3 AssetLoader pass!
                if (ffmpegFallbackIfFailed != null && !useSoftwareEncoder) {
                    updateNotificationDirectly(
                        appCtx,
                        mediaTitle,
                        "Hardware terkendala — melanjutkan dengan FFmpeg...",
                        "convert",
                        Math.max(2, snapshot.progress)
                    );
                    ffmpegFallbackIfFailed.run();
                    return;
                }

                String rawErrMsg = exportException.getMessage() != null ? exportException.getMessage() : "";
                boolean isAssetLoaderFailure = rawErrMsg.toLowerCase(Locale.US).contains("asset loader");

                if (!isAssetLoaderFailure && !useSoftwareEncoder && useCbr && forceTranscode) {
                    updateNotificationDirectly(appCtx, mediaTitle, "Beralih ke H.264 SW presisi...", "convert", 1);
                    startTransformAttempt(
                        appCtx,
                        stagingDir,
                        composition,
                        bitrateBps,
                        audioBitrateBps,
                        true,
                        "h264",
                        true,
                        true,
                        true,
                        null,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }

                if (!isAssetLoaderFailure && useSoftwareEncoder && useHevc && !triedFallbackCodec) {
                    updateNotificationDirectly(appCtx, mediaTitle, "Beralih ke H.264 SW untuk kompatibilitas...", "convert", 1);
                    startTransformAttempt(
                        appCtx,
                        stagingDir,
                        composition,
                        bitrateBps,
                        audioBitrateBps,
                        forceTranscode,
                        "h264",
                        useCbr,
                        true,
                        true,
                        null,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }

                if (!isAssetLoaderFailure && useSoftwareEncoder && useCbr) {
                    startTransformAttempt(
                        appCtx,
                        stagingDir,
                        composition,
                        bitrateBps,
                        audioBitrateBps,
                        forceTranscode,
                        codecMode,
                        false,
                        true,
                        true,
                        null,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }

                if (!isAssetLoaderFailure && !forceTranscode && useHevc && !triedFallbackCodec) {
                    updateNotificationDirectly(appCtx, mediaTitle, "Beralih ke H.264 untuk kompatibilitas perangkat...", "convert", 1);
                    startTransformAttempt(
                        appCtx,
                        stagingDir,
                        composition,
                        bitrateBps,
                        audioBitrateBps,
                        false,
                        "h264",
                        false,
                        false,
                        true,
                        null,
                        finalFilename,
                        taskId,
                        targetDir,
                        mediaTitle,
                        snapshot
                    );
                    return;
                }

                String msg = !rawErrMsg.isEmpty()
                    ? (isAssetLoaderFailure
                        ? ("Asset loader error (" + exportException.errorCode + "): file sumber terpotong/korup atau memori cache penuh.")
                        : rawErrMsg)
                    : ("Media3 transform error (" + exportException.errorCode + ")");
                snapshot.status = "failed";
                snapshot.progress = 0;
                snapshot.error = msg;

                DownloadCallback cb = taskCallbacks.remove(taskId);
                if (cb != null) {
                    cb.onError(snapshot);
                }
                completeJob("Konversi MP4 Gagal", msg, false);
            }
        };

        final Transformer transformer = new Transformer.Builder(appCtx)
            .setLooper(Looper.getMainLooper())
            .setVideoMimeType(targetVideoMime)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderBuilder.build())
            .addListener(listener)
            .build();
        transformerRef[0] = transformer;

        pollRef[0] = new Runnable() {
            @Override
            public void run() {
                if (finished.get() || transformerRef[0] == null) {
                    return;
                }
                if (isTaskCancelled(taskId)) {
                    if (finished.compareAndSet(false, true)) {
                        activeMedia3Transformers.remove(taskId);
                        try {
                            transformerRef[0].cancel();
                        } catch (Throwable ignored) {
                        }
                        if (outFile.exists()) outFile.delete();
                        snapshot.status = "failed";
                        snapshot.progress = 0;
                        snapshot.error = "Dibatalkan oleh pengguna";
                        DownloadCallback cb = taskCallbacks.remove(taskId);
                        if (cb != null) {
                            cb.onError(snapshot);
                        }
                        cancelledTaskIds.remove(taskId);
                        completeJob("Ekspor Dibatalkan", mediaTitle, false);
                    }
                    return;
                }
                try {
                    int state = transformerRef[0].getProgress(progressHolder);
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        int scaled = baseProgress + ((progressHolder.progress * (98 - baseProgress)) / 100);
                        int pct = Math.max(baseProgress, Math.min(98, scaled));
                        if (pct != snapshot.progress) {
                            snapshot.progress = pct;
                            updateNotificationDirectly(appCtx, mediaTitle, pct + "% • Encoding MP4 (" + codecLabel + ")", "convert", pct);
                            DownloadCallback cb = taskCallbacks.get(taskId);
                            if (cb != null) {
                                cb.onProgress(taskId, pct, pct, 100);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
                if (!finished.get()) {
                    mainHandler.postDelayed(this, 350);
                }
            }
        };

        mainHandler.post(() -> {
            try {
                activeMedia3Transformers.put(taskId, transformer);
                transformer.start(composition, outFile.getAbsolutePath());
                mainHandler.postDelayed(pollRef[0], 350);
            } catch (Throwable err) {
                activeMedia3Transformers.remove(taskId);
                if (finished.compareAndSet(false, true)) {
                    if (outFile.exists()) outFile.delete();
                    if (ffmpegFallbackIfFailed != null && !useSoftwareEncoder) {
                        ffmpegFallbackIfFailed.run();
                        return;
                    }
                    if (!useSoftwareEncoder && forceTranscode) {
                        startTransformAttempt(
                            appCtx,
                            stagingDir,
                            composition,
                            bitrateBps,
                            audioBitrateBps,
                            true,
                            codecMode,
                            true,
                            true,
                            triedFallbackCodec,
                            null,
                            finalFilename,
                            taskId,
                            targetDir,
                            mediaTitle,
                            snapshot
                        );
                        return;
                    }
                    if (useSoftwareEncoder && useHevc && !triedFallbackCodec) {
                        startTransformAttempt(
                            appCtx,
                            stagingDir,
                            composition,
                            bitrateBps,
                            audioBitrateBps,
                            forceTranscode,
                            "h264",
                            useCbr,
                            true,
                            true,
                            null,
                            finalFilename,
                            taskId,
                            targetDir,
                            mediaTitle,
                            snapshot
                        );
                        return;
                    }
                    if (useSoftwareEncoder && useCbr) {
                        startTransformAttempt(
                            appCtx,
                            stagingDir,
                            composition,
                            bitrateBps,
                            audioBitrateBps,
                            forceTranscode,
                            codecMode,
                            false,
                            true,
                            true,
                            null,
                            finalFilename,
                            taskId,
                            targetDir,
                            mediaTitle,
                            snapshot
                        );
                        return;
                    }
                    if (!forceTranscode && useHevc && !triedFallbackCodec) {
                        startTransformAttempt(
                            appCtx,
                            stagingDir,
                            composition,
                            bitrateBps,
                            audioBitrateBps,
                            false,
                            "h264",
                            false,
                            false,
                            true,
                            null,
                            finalFilename,
                            taskId,
                            targetDir,
                            mediaTitle,
                            snapshot
                        );
                        return;
                    }
                    String msg = err.getMessage() != null ? err.getMessage() : "Failed to start MP4 encoder";
                    snapshot.status = "failed";
                    snapshot.progress = 0;
                    snapshot.error = msg;
                    DownloadCallback cb = taskCallbacks.remove(taskId);
                    if (cb != null) {
                        cb.onError(snapshot);
                    }
                    completeJob("Konversi MP4 Gagal", msg, false);
                }
            }
        });
    }

    private void completeJob(String title, String detail, boolean success) {
        int remaining = Math.max(0, activeJobs.decrementAndGet());
        if (remaining == 0) {
            MainActivity.keepWebViewActiveInBackground = false;
            releaseLocks();
            stopForegroundCompat();
            postCompletionNotificationStatic(this, title, detail, success);
            stopSelf();
        } else {
            postCompletionNotificationStatic(this, title, detail, success);
        }
    }

    public static class JsEvalBridge {
        private final Context appCtx;

        public JsEvalBridge(Context appCtx) {
            this.appCtx = appCtx.getApplicationContext();
        }

        @SuppressWarnings("unused")
        public String evalJs(String script) throws Exception {
            return WorkKitJsBridge.evalJs(appCtx, script);
        }

        @SuppressWarnings("unused")
        public String fetchText(String rawUrl, String headersJson) {
            return fetchTextViaAndroidHttp(rawUrl, headersJson);
        }
    }

    public static class ProgressBridge {
        private final Context appCtx;
        private final String mediaTitle;
        private final DownloadTaskSnapshot snapshot;

        ProgressBridge(Context appCtx, String mediaTitle, DownloadTaskSnapshot snapshot) {
            this.appCtx = appCtx;
            this.mediaTitle = mediaTitle;
            this.snapshot = snapshot;
        }

        @SuppressWarnings("unused")
        public boolean isCancelled(String taskId) {
            return isTaskCancelled(taskId);
        }

        @SuppressWarnings("unused")
        public String evalJs(String script) throws Exception {
            return WorkKitJsBridge.evalJs(appCtx, script);
        }

        @SuppressWarnings("unused")
        public String fetchText(String rawUrl, String headersJson) {
            return fetchTextViaAndroidHttp(rawUrl, headersJson);
        }

        @SuppressWarnings("unused")
        public synchronized void emitProgress(String taskId, int progress, long downloadedBytes, long totalBytes) {
            if (isTaskCancelled(taskId)) return;
            int monotonic = Math.max(snapshot.progress, Math.max(1, Math.min(99, progress)));
            snapshot.progress = monotonic;
            if (downloadedBytes > snapshot.downloadedBytes) {
                snapshot.downloadedBytes = downloadedBytes;
            }
            if (totalBytes > 0) {
                snapshot.totalBytes = totalBytes;
            }

            updateNotificationDirectly(appCtx, mediaTitle, monotonic + "% • Berjalan di background", "download", monotonic);
            DownloadCallback cb = taskCallbacks.get(taskId);
            if (cb != null) {
                cb.onProgress(taskId, monotonic, snapshot.downloadedBytes, snapshot.totalBytes);
            }
        }
    }

    private void muxVideoAndAudio(File videoFile, File audioFile, File outputFile) throws Exception {
        MediaExtractor videoExtractor = new MediaExtractor();
        MediaExtractor audioExtractor = new MediaExtractor();
        MediaMuxer muxer = null;

        try {
            videoExtractor.setDataSource(videoFile.getAbsolutePath());
            audioExtractor.setDataSource(audioFile.getAbsolutePath());

            if (outputFile.exists()) {
                outputFile.delete();
            }
            muxer = new MediaMuxer(outputFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            int videoTrackIndex = -1;
            int maxInputSize = 2 * 1024 * 1024;
            for (int i = 0; i < videoExtractor.getTrackCount(); i++) {
                MediaFormat format = videoExtractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    videoExtractor.selectTrack(i);
                    videoTrackIndex = muxer.addTrack(format);
                    if (format.containsKey(MediaFormat.KEY_ROTATION)) {
                        muxer.setOrientationHint(format.getInteger(MediaFormat.KEY_ROTATION));
                    }
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        maxInputSize = Math.max(maxInputSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                    }
                    break;
                }
            }

            int audioTrackIndex = -1;
            for (int i = 0; i < audioExtractor.getTrackCount(); i++) {
                MediaFormat format = audioExtractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioExtractor.selectTrack(i);
                    audioTrackIndex = muxer.addTrack(format);
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        maxInputSize = Math.max(maxInputSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                    }
                    break;
                }
            }

            if (videoTrackIndex == -1 || audioTrackIndex == -1) {
                throw new Exception("Missing video or audio track for muxing");
            }

            muxer.start();

            ByteBuffer buffer = ByteBuffer.allocate(maxInputSize);
            MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();

            videoExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            while (true) {
                bufferInfo.offset = 0;
                int sampleSize = videoExtractor.readSampleData(buffer, 0);
                if (sampleSize < 0) break;
                bufferInfo.size = sampleSize;
                bufferInfo.presentationTimeUs = videoExtractor.getSampleTime();
                bufferInfo.flags = videoExtractor.getSampleFlags();
                muxer.writeSampleData(videoTrackIndex, buffer, bufferInfo);
                videoExtractor.advance();
            }

            audioExtractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            while (true) {
                bufferInfo.offset = 0;
                int sampleSize = audioExtractor.readSampleData(buffer, 0);
                if (sampleSize < 0) break;
                bufferInfo.size = sampleSize;
                bufferInfo.presentationTimeUs = audioExtractor.getSampleTime();
                bufferInfo.flags = audioExtractor.getSampleFlags();
                muxer.writeSampleData(audioTrackIndex, buffer, bufferInfo);
                audioExtractor.advance();
            }
        } finally {
            try {
                videoExtractor.release();
            } catch (Throwable ignored) {
            }
            try {
                audioExtractor.release();
            } catch (Throwable ignored) {
            }
            if (muxer != null) {
                try {
                    muxer.stop();
                } catch (Throwable ignored) {
                }
                try {
                    muxer.release();
                } catch (Throwable ignored) {
                }
            }
        }

        if (!outputFile.exists() || outputFile.length() == 0) {
            throw new Exception("Muxed MP4 file is empty");
        }
    }

    private HttpURLConnection openGetConnection(
        String rawUrl,
        JSONObject headersObj,
        long rangeStart,
        long rangeEnd
    ) throws Exception {
        String currentUrl = rawUrl;
        for (int redirect = 0; redirect < 5; redirect++) {
            URL url = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(25000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "*/*");
            if (rangeStart >= 0) {
                conn.setRequestProperty("Accept-Encoding", "identity");
            }
            if (rangeStart >= 0 && rangeEnd >= rangeStart) {
                conn.setRequestProperty("Range", "bytes=" + rangeStart + "-" + rangeEnd);
            } else if (rangeStart >= 0) {
                conn.setRequestProperty("Range", "bytes=" + rangeStart + "-");
            }

            boolean hasUa = false;
            boolean hasCookie = false;
            if (headersObj != null) {
                Iterator<String> keys = headersObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    if ("Accept-Encoding".equalsIgnoreCase(k) || "Range".equalsIgnoreCase(k)) {
                        continue;
                    }
                    String v = headersObj.optString(k, "");
                    if (!v.isEmpty()) {
                        conn.setRequestProperty(k, v);
                        if ("User-Agent".equalsIgnoreCase(k)) {
                            hasUa = true;
                        }
                        if ("Cookie".equalsIgnoreCase(k)) {
                            hasCookie = true;
                        }
                    }
                }
            }
            if (!hasUa) {
                conn.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                );
            }
            if (!hasCookie) {
                String cmCookies = WorkKitWebExtractor.getCookiesForUrl(currentUrl);
                if (!cmCookies.isEmpty()) {
                    conn.setRequestProperty("Cookie", cmCookies);
                }
            }

            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) {
                    throw new Exception("Redirect without Location header");
                }
                currentUrl = new URL(url, loc).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                String msg = conn.getResponseMessage();
                conn.disconnect();
                throw new Exception("HTTP Error " + code + (msg != null ? (" " + msg) : ""));
            }
            return conn;
        }
        throw new Exception("Too many redirects");
    }

    private static long parseTotalFromContentRange(String contentRange) {
        if (contentRange == null || contentRange.isEmpty()) return -1L;
        int slashIdx = contentRange.lastIndexOf('/');
        if (slashIdx < 0 || slashIdx + 1 >= contentRange.length()) return -1L;
        String tail = contentRange.substring(slashIdx + 1).trim();
        if ("*".equals(tail)) return -1L;
        try {
            return Long.parseLong(tail);
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    private void downloadWithHttpUrlConnection(
        String rawUrl,
        JSONObject headersObj,
        File destFile,
        ProgressBridge bridge,
        String taskId,
        int pctOffset,
        int pctSpan
    ) throws Exception {
        downloadWithHttpUrlConnection(rawUrl, headersObj, destFile, bridge, taskId, pctOffset, pctSpan, 0L);
    }

    private void downloadWithHttpUrlConnection(
        String rawUrl,
        JSONObject headersObj,
        File destFile,
        ProgressBridge bridge,
        String taskId,
        int pctOffset,
        int pctSpan,
        long knownSizeHint
    ) throws Exception {
        final long firstChunkEnd = 1048575L; // 1 MB initial probe/chunk
        final long workerChunkSize = 2L * 1024L * 1024L; // 2 MB bounded range chunks bypass YouTube >10MB CDN throttle
        final int workerThreads = 4;

        if (destFile.exists()) {
            destFile.delete();
        }

        HttpURLConnection firstConn = openGetConnection(rawUrl, headersObj, 0L, firstChunkEnd);
        registerHttpConnection(taskId, firstConn);

        int code = firstConn.getResponseCode();
        long contentRangeTotal = parseTotalFromContentRange(firstConn.getHeaderField("Content-Range"));
        long firstContentLen = firstConn.getContentLengthLong();
        final boolean hasExactRangeTotal = (code == 206 && contentRangeTotal > 0L);
        final long totalBytes = contentRangeTotal > 0L
            ? contentRangeTotal
            : (code == 200 && firstContentLen > 0L ? firstContentLen : Math.max(0L, knownSizeHint));

        final AtomicLong downloadedAtomic = new AtomicLong(0L);
        final AtomicInteger lastPct = new AtomicInteger(-1);
        final AtomicLong lastEmittedBytes = new AtomicLong(0L);

        long firstWritten = 0L;
        try (InputStream in = firstConn.getInputStream();
             RandomAccessFile raf = new RandomAccessFile(destFile, "rw")) {
            if (hasExactRangeTotal) {
                raf.setLength(contentRangeTotal);
            }
            byte[] buf = new byte[131072];
            int len;
            while ((len = in.read(buf)) != -1) {
                if (isTaskCancelled(taskId)) {
                    throw new InterruptedException("Dibatalkan oleh pengguna");
                }
                raf.write(buf, 0, len);
                firstWritten += len;
                long cur = downloadedAtomic.addAndGet(len);
                int rawPct = totalBytes > 0L ? (int) Math.min(99, Math.max(1, (cur * 100L) / totalBytes)) : 50;
                int scaledPct = Math.min(99, Math.max(1, pctOffset + (rawPct * pctSpan) / 100));
                long prevEmit = lastEmittedBytes.get();
                if (scaledPct != lastPct.get() || (cur - prevEmit) >= 262144L) {
                    lastPct.set(scaledPct);
                    lastEmittedBytes.set(cur);
                    bridge.emitProgress(taskId, scaledPct, cur, totalBytes);
                }
            }
        } finally {
            unregisterHttpConnection(taskId, firstConn);
            firstConn.disconnect();
        }

        // If server returned 200 OK (ignored Range), we already received the entire file.
        if (code != 206) {
            return;
        }

        // If server returned 206 but Content-Range total is unknown ("*"), stream the remainder via open-ended Range.
        if (!hasExactRangeTotal) {
            if (firstWritten == 0L) {
                return;
            }
            HttpURLConnection tailConn = openGetConnection(rawUrl, headersObj, firstWritten, -1L);
            registerHttpConnection(taskId, tailConn);
            try (InputStream in = tailConn.getInputStream();
                 RandomAccessFile raf = new RandomAccessFile(destFile, "rw")) {
                raf.seek(firstWritten);
                byte[] buf = new byte[131072];
                int len;
                while ((len = in.read(buf)) != -1) {
                    if (isTaskCancelled(taskId)) {
                        throw new InterruptedException("Dibatalkan oleh pengguna");
                    }
                    raf.write(buf, 0, len);
                    long cur = downloadedAtomic.addAndGet(len);
                    int rawPct = totalBytes > 0L ? (int) Math.min(99, Math.max(1, (cur * 100L) / totalBytes)) : 50;
                    int scaledPct = Math.min(99, Math.max(1, pctOffset + (rawPct * pctSpan) / 100));
                    long prevEmit = lastEmittedBytes.get();
                    if (scaledPct != lastPct.get() || (cur - prevEmit) >= 262144L) {
                        lastPct.set(scaledPct);
                        lastEmittedBytes.set(cur);
                        bridge.emitProgress(taskId, scaledPct, cur, totalBytes);
                    }
                }
            } finally {
                unregisterHttpConnection(taskId, tailConn);
                tailConn.disconnect();
            }
            return;
        }

        if (firstWritten >= totalBytes) {
            return;
        }

        // Parallel bounded 2 MB HTTP Range download for the rest of the file
        final List<long[]> chunks = new ArrayList<>();
        long cursor = firstWritten;
        while (cursor < totalBytes) {
            long end = Math.min(totalBytes - 1L, cursor + workerChunkSize - 1L);
            chunks.add(new long[] { cursor, end });
            cursor = end + 1L;
        }

        if (chunks.isEmpty()) {
            return;
        }

        final AtomicInteger chunkIdx = new AtomicInteger(0);
        final AtomicReference<Throwable> workerError = new AtomicReference<>(null);
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(workerThreads, chunks.size()));
        try {
            List<Future<?>> futures = new ArrayList<>();
            int poolSize = Math.min(workerThreads, chunks.size());
            for (int t = 0; t < poolSize; t++) {
                futures.add(pool.submit(() -> {
                    byte[] buf = new byte[131072];
                    while (true) {
                        if (isTaskCancelled(taskId) || workerError.get() != null) {
                            return;
                        }
                        int idx = chunkIdx.getAndIncrement();
                        if (idx >= chunks.size()) {
                            return;
                        }
                        long start = chunks.get(idx)[0];
                        long end = chunks.get(idx)[1];
                        long expectedLen = (end - start) + 1L;

                        Exception lastAttemptErr = null;
                        boolean chunkDone = false;
                        for (int attempt = 0; attempt < 2 && !chunkDone; attempt++) {
                            if (isTaskCancelled(taskId) || workerError.get() != null) {
                                return;
                            }
                            long writtenForChunk = 0L;
                            HttpURLConnection conn = null;
                            try {
                                conn = openGetConnection(rawUrl, headersObj, start, end);
                                if (conn.getResponseCode() != 206) {
                                    throw new Exception("Range chunk returned HTTP " + conn.getResponseCode());
                                }
                                registerHttpConnection(taskId, conn);
                                try (InputStream in = conn.getInputStream();
                                     RandomAccessFile raf = new RandomAccessFile(destFile, "rw")) {
                                    raf.seek(start);
                                    int len;
                                    while ((len = in.read(buf)) != -1) {
                                        if (isTaskCancelled(taskId) || workerError.get() != null) {
                                            throw new InterruptedException("Dibatalkan oleh pengguna");
                                        }
                                        raf.write(buf, 0, len);
                                        writtenForChunk += len;
                                        long cur = downloadedAtomic.addAndGet(len);
                                        int rawPct = (int) Math.min(99, Math.max(1, (cur * 100L) / totalBytes));
                                        int scaledPct = Math.min(99, Math.max(1, pctOffset + (rawPct * pctSpan) / 100));
                                        long prevEmit = lastEmittedBytes.get();
                                        if (scaledPct > lastPct.get() || (cur - prevEmit) >= 262144L) {
                                            lastPct.set(scaledPct);
                                            lastEmittedBytes.set(cur);
                                            bridge.emitProgress(taskId, scaledPct, cur, totalBytes);
                                        }
                                    }
                                }
                                if (writtenForChunk < expectedLen) {
                                    throw new Exception("Incomplete range chunk (" + writtenForChunk + "/" + expectedLen + ")");
                                }
                                chunkDone = true;
                            } catch (Exception err) {
                                lastAttemptErr = err;
                                if (writtenForChunk > 0L) {
                                    // Avoid inflating progress if we retry this chunk
                                    downloadedAtomic.addAndGet(-writtenForChunk);
                                }
                            } finally {
                                if (conn != null) {
                                    unregisterHttpConnection(taskId, conn);
                                    conn.disconnect();
                                }
                            }
                        }

                        if (!chunkDone) {
                            workerError.compareAndSet(null, lastAttemptErr != null ? lastAttemptErr : new Exception("Chunk download failed"));
                            return;
                        }
                    }
                }));
            }

            for (Future<?> f : futures) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }

        if (isTaskCancelled(taskId)) {
            throw new InterruptedException("Dibatalkan oleh pengguna");
        }
        Throwable err = workerError.get();
        if (err != null) {
            if (err instanceof Exception) {
                throw (Exception) err;
            }
            throw new Exception(err.getMessage(), err);
        }
    }

    public static String saveToPublicMediaStore(
        Context ctx,
        File sourceFile,
        String filename,
        String mimeType,
        String targetDirRaw
    ) {
        String cleanTarget = (targetDirRaw == null ? "Movies/WorkKit" : targetDirRaw.trim())
            .replaceAll("^/+|/+$", "");
        String lower = cleanTarget.toLowerCase();

        boolean isMovies = lower.startsWith("movies");
        boolean isMusic = lower.startsWith("music");

        String subPath = "WorkKit";
        int slashIdx = cleanTarget.indexOf('/');
        if (slashIdx >= 0 && slashIdx + 1 < cleanTarget.length()) {
            subPath = cleanTarget.substring(slashIdx + 1);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver resolver = ctx.getContentResolver();
            Uri collection;
            String relativePath;
            String displayFolder;

            if (isMovies || mimeType.startsWith("video/")) {
                collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
                relativePath = Environment.DIRECTORY_MOVIES + "/" + subPath;
                displayFolder = "Movies/" + subPath;
            } else if (isMusic || mimeType.startsWith("audio/")) {
                collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                relativePath = Environment.DIRECTORY_MUSIC + "/" + subPath;
                displayFolder = "Music/" + subPath;
            } else {
                collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
                relativePath = Environment.DIRECTORY_DOWNLOADS + "/" + subPath;
                displayFolder = "Download/" + subPath;
            }

            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);

            Uri itemUri = resolver.insert(collection, values);
            if (itemUri != null) {
                try (InputStream in = new FileInputStream(sourceFile);
                     OutputStream out = resolver.openOutputStream(itemUri)) {
                    if (out != null) {
                        byte[] buffer = new byte[524288];
                        int len;
                        while ((len = in.read(buffer)) != -1) {
                            out.write(buffer, 0, len);
                        }
                    }
                    values.clear();
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    resolver.update(itemUri, values, null, null);
                    return displayFolder + "/" + filename;
                } catch (Throwable err) {
                    resolver.delete(itemUri, null, null);
                }
            }
        } else {
            String baseDir = isMovies || mimeType.startsWith("video/")
                ? Environment.DIRECTORY_MOVIES
                : (isMusic || mimeType.startsWith("audio/") ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_DOWNLOADS);
            File outDir = new File(Environment.getExternalStoragePublicDirectory(baseDir), subPath);
            if (!outDir.exists()) {
                outDir.mkdirs();
            }
            File target = new File(outDir, filename);
            try (InputStream in = new FileInputStream(sourceFile);
                 OutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[524288];
                int len;
                while ((len = in.read(buffer)) != -1) {
                    out.write(buffer, 0, len);
                }
                return target.getAbsolutePath();
            } catch (Throwable ignored) {
            }
        }

        return sourceFile.getAbsolutePath();
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        super.onTimeout(startId, fgsType);
        activeJobs.set(0);
        for (Map.Entry<String, DownloadTaskSnapshot> entry : taskSnapshots.entrySet()) {
            DownloadTaskSnapshot snap = entry.getValue();
            if ("downloading".equals(snap.status)) {
                snap.status = "failed";
                snap.error = "Proses dihentikan oleh sistem Android (batas waktu background)";
                DownloadCallback cb = taskCallbacks.remove(entry.getKey());
                if (cb != null) {
                    cb.onError(snap);
                }
            }
        }
        MainActivity.keepWebViewActiveInBackground = false;
        releaseLocks();
        stopForegroundCompat();
        postCompletionNotificationStatic(
            this,
            "Proses Latar Belakang Dihentikan",
            "Batas waktu background Android tercapai.",
            false
        );
        stopSelf();
    }

    @Override
    public void onDestroy() {
        if (activeInstance == this) {
            activeInstance = null;
        }
        abandonMediaAudioFocus();
        releaseMediaSession();
        mediaPlaybackActive = false;
        MainActivity.keepWebViewActiveInBackground = false;
        releaseLocks();
        super.onDestroy();
    }

    private void requestMediaAudioFocus() {
        try {
            if (audioManager == null) {
                audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            }
            if (audioManager == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (audioFocusRequest == null) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build();
                    audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attrs)
                        .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
                        .build();
                }
                audioManager.requestAudioFocus(audioFocusRequest);
            } else {
                audioManager.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                );
            }
        } catch (Throwable ignored) {
        }
    }

    private void abandonMediaAudioFocus() {
        try {
            if (audioManager == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            } else {
                audioManager.abandonAudioFocus(audioFocusListener);
            }
        } catch (Throwable ignored) {
        }
    }

    private void ensureMediaSession() {
        if (mediaSession != null) return;
        mediaSession = new MediaSession(this, "WorkBenchMedia");
        mediaSession.setFlags(
            MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
        );
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                dispatchMediaAction("play");
                handleMediaStartOrUpdate(currentMediaTitle, currentMediaArtist, true, currentMediaPositionMs, currentMediaDurationMs);
            }

            @Override
            public void onPause() {
                dispatchMediaAction("pause");
                handleMediaStartOrUpdate(currentMediaTitle, currentMediaArtist, false, currentMediaPositionMs, currentMediaDurationMs);
            }

            @Override
            public void onSkipToNext() {
                dispatchMediaAction("next");
            }

            @Override
            public void onStop() {
                dispatchMediaAction("stop");
                handleMediaStop();
            }
        }, mainHandler);
        mediaSession.setActive(true);
    }

    private void releaseMediaSession() {
        if (mediaSession != null) {
            try {
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (Throwable ignored) {
            }
            mediaSession = null;
        }
    }

    private void dispatchMediaAction(String action) {
        WorkKitSmartBrowser.controlEmbeddedMedia(action);
        MediaSessionActionListener listener = mediaActionListener;
        if (listener != null) {
            listener.onAction(action);
        }
    }

    private void handleMediaStartOrUpdate(
        String title,
        String artist,
        boolean playing,
        long positionMs,
        long durationMs
    ) {
        if (title != null && !title.isEmpty()) currentMediaTitle = title;
        if (artist != null && !artist.isEmpty()) currentMediaArtist = artist;
        currentMediaPlaying = playing;
        currentMediaPositionMs = Math.max(0L, positionMs);
        if (durationMs > 0L) {
            currentMediaDurationMs = durationMs;
        }
        mediaPlaybackActive = true;
        MainActivity.keepWebViewActiveInBackground = playing;
        if (playing) {
            acquireLocks();
            requestMediaAudioFocus();
        }

        ensureMediaSession();
        MediaMetadata.Builder meta = new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, currentMediaTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, currentMediaArtist);
        if (currentMediaDurationMs > 0L) {
            meta.putLong(MediaMetadata.METADATA_KEY_DURATION, currentMediaDurationMs);
        }
        mediaSession.setMetadata(meta.build());

        int stateCode = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        long actions =
            PlaybackState.ACTION_PLAY |
            PlaybackState.ACTION_PAUSE |
            PlaybackState.ACTION_PLAY_PAUSE |
            PlaybackState.ACTION_SKIP_TO_NEXT |
            PlaybackState.ACTION_STOP;
        PlaybackState pbState = new PlaybackState.Builder()
            .setActions(actions)
            .setState(stateCode, currentMediaPositionMs, playing ? 1.0f : 0.0f)
            .build();
        mediaSession.setPlaybackState(pbState);
        mediaSession.setActive(true);

        Notification mediaNotif = buildMediaStyleNotification();
        if (activeJobs.get() > 0) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIFICATION_MEDIA_ID, mediaNotif);
            }
        } else {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(
                        NOTIFICATION_MEDIA_ID,
                        mediaNotif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    );
                } else {
                    startForeground(NOTIFICATION_MEDIA_ID, mediaNotif);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void handleMediaControlCommand(String cmd) {
        if ("play_pause".equals(cmd)) {
            boolean nextPlaying = !currentMediaPlaying;
            dispatchMediaAction(nextPlaying ? "play" : "pause");
            handleMediaStartOrUpdate(currentMediaTitle, currentMediaArtist, nextPlaying, currentMediaPositionMs, currentMediaDurationMs);
        } else if ("next".equals(cmd)) {
            dispatchMediaAction("next");
        } else if ("stop".equals(cmd)) {
            dispatchMediaAction("stop");
            handleMediaStop();
        }
    }

    private void handleMediaStop() {
        mediaPlaybackActive = false;
        currentMediaPlaying = false;
        currentMediaPositionMs = 0L;
        currentMediaDurationMs = 0L;
        abandonMediaAudioFocus();
        releaseMediaSession();
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(NOTIFICATION_MEDIA_ID);
        }
        if (activeJobs.get() <= 0) {
            MainActivity.keepWebViewActiveInBackground = false;
            releaseLocks();
            stopForegroundCompat();
            stopSelf();
        }
    }

    private PendingIntent createMediaActionIntent(String cmd, int reqCode) {
        Intent i = new Intent(this, WorkKitForegroundService.class);
        i.setAction(ACTION_MEDIA_CONTROL);
        i.putExtra(EXTRA_MEDIA_COMMAND, cmd);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getService(this, reqCode, i, flags);
    }

    private Notification buildMediaStyleNotification() {
        int toggleIcon = currentMediaPlaying
            ? android.R.drawable.ic_media_pause
            : android.R.drawable.ic_media_play;
        String toggleLabel = currentMediaPlaying ? "Pause" : "Play";

        Notification.Action playPauseAction = new Notification.Action.Builder(
            Icon.createWithResource(this, toggleIcon),
            toggleLabel,
            createMediaActionIntent("play_pause", 701)
        ).build();
        Notification.Action nextAction = new Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Next",
            createMediaActionIntent("next", 702)
        ).build();
        Notification.Action stopAction = new Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Tutup",
            createMediaActionIntent("stop", 703)
        ).build();

        Notification.MediaStyle style = new Notification.MediaStyle()
            .setMediaSession(mediaSession.getSessionToken())
            .setShowActionsInCompactView(0, 1, 2);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(this, CHANNEL_MEDIA_ID)
            : new Notification.Builder(this);

        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(currentMediaTitle)
            .setContentText(currentMediaArtist + (currentMediaPlaying ? " · Memutar di latar belakang" : " · Dijeda"))
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setContentIntent(createOpenAppPendingIntent(this))
            .setOngoing(currentMediaPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(style)
            .build();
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

    private void acquireLocks() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WorkBench:BackgroundTask");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(3 * 60 * 60 * 1000L);
            }
        } catch (Throwable ignored) {
        }

        try {
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    int mode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                        ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                        : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                    wifiLock = wm.createWifiLock(mode, "WorkBench:WifiLock");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) {
                wifiLock.acquire();
            }
        } catch (Throwable ignored) {
        }
    }

    private void releaseLocks() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (wifiLock != null && wifiLock.isHeld()) {
                wifiLock.release();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void ensureChannelsStatic(Context ctx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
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

            NotificationChannel mediaCh = new NotificationChannel(
                CHANNEL_MEDIA_ID,
                "Pemutar Media Latar Belakang",
                NotificationManager.IMPORTANCE_LOW
            );
            mediaCh.setDescription("Kontrol pemutaran YouTube & media bawaan Android (Dynamic Island / Media Player)");
            mediaCh.setShowBadge(false);
            nm.createNotificationChannel(mediaCh);
        }
    }

    private static PendingIntent createOpenAppPendingIntent(Context ctx) {
        Intent launchIntent = new Intent(ctx, MainActivity.class);
        launchIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.getActivity(ctx, 0, launchIntent, flags);
    }

    private static Notification buildOngoingNotificationStatic(
        Context ctx,
        String title,
        String detail,
        String kind,
        int progress
    ) {
        int smallIcon = "convert".equals(kind)
            ? android.R.drawable.stat_notify_sync
            : android.R.drawable.stat_sys_download;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(ctx, CHANNEL_ONGOING_ID)
            .setContentTitle(title)
            .setContentText(detail)
            .setSmallIcon(smallIcon)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(createOpenAppPendingIntent(ctx))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS);

        if (progress >= 0 && progress <= 100) {
            builder.setProgress(100, progress, false);
        } else {
            builder.setProgress(0, 0, true);
        }

        return builder.build();
    }

    private static void postCompletionNotificationStatic(Context ctx, String title, String detail, boolean success) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        int smallIcon = success
            ? android.R.drawable.stat_sys_download_done
            : android.R.drawable.stat_notify_error;

        Notification notification = new NotificationCompat.Builder(ctx, CHANNEL_DONE_ID)
            .setContentTitle(title)
            .setContentText(detail)
            .setSmallIcon(smallIcon)
            .setAutoCancel(true)
            .setContentIntent(createOpenAppPendingIntent(ctx))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build();

        try {
            nm.notify(NOTIFICATION_DONE_ID, notification);
        } catch (Throwable ignored) {
        }
    }
}
