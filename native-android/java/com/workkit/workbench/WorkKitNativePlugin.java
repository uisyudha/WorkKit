package com.workkit.workbench;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.MimeTypeMap;
import androidx.activity.result.ActivityResult;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@CapacitorPlugin(name = "WorkKitNative")
public class WorkKitNativePlugin extends Plugin {

    private static final int REQ_POST_NOTIFICATIONS = 9042;

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Map<String, File> pendingSaveUploads = new ConcurrentHashMap<>();

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) {
            return;
        }
        try {
            Activity activity = getActivity();
            if (activity == null) return;
            String perm = "android.permission.POST_NOTIFICATIONS";
            if (ContextCompat.checkSelfPermission(activity, perm) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(activity, new String[] { perm }, REQ_POST_NOTIFICATIONS);
            }
        } catch (Throwable ignored) {
        }
    }

    @PluginMethod
    public void startBackgroundTask(PluginCall call) {
        requestNotificationPermissionIfNeeded();
        String title = call.getString("title", "WorkBench berjalan di background");
        String detail = call.getString("detail", "Memproses di latar belakang...");
        String kind = call.getString("kind", "convert");
        int progress = call.getInt("progress", 0);

        try {
            Context ctx = getContext().getApplicationContext();
            Intent intent = new Intent(ctx, WorkKitForegroundService.class);
            intent.setAction(WorkKitForegroundService.ACTION_START_OR_UPDATE);
            intent.putExtra(WorkKitForegroundService.EXTRA_TITLE, title);
            intent.putExtra(WorkKitForegroundService.EXTRA_DETAIL, detail);
            intent.putExtra(WorkKitForegroundService.EXTRA_KIND, kind);
            intent.putExtra(WorkKitForegroundService.EXTRA_PROGRESS, progress);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (Throwable ignored) {
        }
        call.resolve();
    }

    @PluginMethod
    public void updateBackgroundTask(PluginCall call) {
        String title = call.getString("title", "WorkBench berjalan di background");
        String detail = call.getString("detail", "Memproses...");
        String kind = call.getString("kind", "convert");
        int progress = call.getInt("progress", -1);
        WorkKitForegroundService.updateNotificationDirectly(
            getContext().getApplicationContext(),
            title,
            detail,
            kind,
            progress
        );
        call.resolve();
    }

    @PluginMethod
    public void finishBackgroundTask(PluginCall call) {
        String title = call.getString("title", "");
        String detail = call.getString("detail", "");
        boolean success = Boolean.TRUE.equals(call.getBoolean("success", true));
        WorkKitForegroundService.finishActive(getContext().getApplicationContext(), title, detail, success);
        call.resolve();
    }

    @PluginMethod
    public void hasNativeExtractor(PluginCall call) {
        executor.execute(() -> {
            try {
                Python py = WorkKitForegroundService.ensurePython(getContext());
                py.getModule("videograb_extractor");
                JSObject ret = new JSObject();
                ret.put("available", true);
                call.resolve(ret);
            } catch (Throwable err) {
                JSObject ret = new JSObject();
                ret.put("available", false);
                ret.put("error", err.getMessage());
                call.resolve(ret);
            }
        });
    }

    @PluginMethod
    public void inspectMedia(PluginCall call) {
        String url = call.getString("url", "");
        if (url == null || url.trim().isEmpty()) {
            call.reject("URL is required");
            return;
        }
        executor.execute(() -> {
            try {
                final Context appCtx = getContext().getApplicationContext();
                Python py = WorkKitForegroundService.ensurePython(appCtx);
                PyObject mod = py.getModule("videograb_extractor");
                Object jsBridge = new WorkKitForegroundService.JsEvalBridge(appCtx);
                String rawJson = mod.callAttr("inspect_url", url.trim(), jsBridge).toString();
                JSObject parsed = new JSObject(rawJson);
                if (!parsed.optBoolean("ok", false)) {
                    call.reject(parsed.optString("error", "Failed to inspect URL"));
                    return;
                }
                call.resolve(parsed);
            } catch (Throwable err) {
                call.reject(err.getMessage() != null ? err.getMessage() : "Python inspect error");
            }
        });
    }

    @PluginMethod
    public void downloadMedia(PluginCall call) {
        String url = call.getString("url", "");
        String mode = call.getString("mode", "mp4");
        String quality = call.getString("quality", "1080p");
        String taskId = call.getString("taskId", "");
        String targetDir = call.getString(
            "targetDir",
            "mp3".equals(mode) ? "Music/WorkKit" : "Movies/WorkKit"
        );
        String labelTitle = call.getString("title", "mp3".equals(mode) ? "Mengunduh Audio" : "Mengunduh Video");
        String formatId = call.getString("formatId", "");
        boolean convertToMp3 = Boolean.TRUE.equals(call.getBoolean("convertToMp3", false));
        int audioBitrate = call.getInt("audioBitrate", 192);

        if (url == null || url.trim().isEmpty()) {
            call.reject("URL is required");
            return;
        }

        requestNotificationPermissionIfNeeded();

        WorkKitForegroundService.setDownloadCallback(taskId, new WorkKitForegroundService.DownloadCallback() {
            @Override
            public void onProgress(String id, int progress, long downloadedBytes, long totalBytes) {
                JSObject data = new JSObject();
                data.put("taskId", id);
                data.put("progress", progress);
                data.put("downloadedBytes", downloadedBytes);
                data.put("totalBytes", totalBytes);
                notifyListeners("videograbProgress", data);
            }

            @Override
            public void onComplete(WorkKitForegroundService.DownloadTaskSnapshot snapshot) {
                JSObject ret = new JSObject();
                ret.put("ok", true);
                ret.put("filePath", snapshot.filePath);
                ret.put("publicPath", snapshot.publicPath);
                ret.put("filename", snapshot.filename);
                ret.put("title", snapshot.title);
                ret.put("sizeBytes", snapshot.totalBytes);
                ret.put("mimeType", snapshot.mimeType);
                call.resolve(ret);
            }

            @Override
            public void onError(WorkKitForegroundService.DownloadTaskSnapshot snapshot) {
                call.reject(snapshot.error != null && !snapshot.error.isEmpty() ? snapshot.error : "Download failed");
            }
        });

        try {
            Context ctx = getContext().getApplicationContext();
            Intent intent = new Intent(ctx, WorkKitForegroundService.class);
            intent.setAction(WorkKitForegroundService.ACTION_RUN_DOWNLOAD);
            intent.putExtra(WorkKitForegroundService.EXTRA_URL, url.trim());
            intent.putExtra(WorkKitForegroundService.EXTRA_MODE, mode);
            intent.putExtra(WorkKitForegroundService.EXTRA_QUALITY, quality);
            intent.putExtra(WorkKitForegroundService.EXTRA_TASK_ID, taskId);
            intent.putExtra(WorkKitForegroundService.EXTRA_TARGET_DIR, targetDir);
            intent.putExtra(WorkKitForegroundService.EXTRA_FORMAT_ID, formatId);
            intent.putExtra(WorkKitForegroundService.EXTRA_CONVERT_TO_MP3, convertToMp3);
            intent.putExtra(WorkKitForegroundService.EXTRA_AUDIO_BITRATE, audioBitrate);
            intent.putExtra(WorkKitForegroundService.EXTRA_TITLE, labelTitle);
            intent.putExtra(WorkKitForegroundService.EXTRA_DETAIL, "Menyiapkan stream...");
            intent.putExtra(WorkKitForegroundService.EXTRA_KIND, "download");
            intent.putExtra(WorkKitForegroundService.EXTRA_PROGRESS, 1);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (Throwable err) {
            WorkKitForegroundService.setDownloadCallback(taskId, null);
            call.reject(err.getMessage() != null ? err.getMessage() : "Failed to start background download service");
        }
    }

    @PluginMethod
    public void cancelTask(PluginCall call) {
        String taskId = call.getString("taskId", "");
        if (taskId != null && !taskId.trim().isEmpty()) {
            WorkKitForegroundService.cancelTask(getContext().getApplicationContext(), taskId.trim());
        }
        JSObject ret = new JSObject();
        ret.put("cancelled", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void getDownloadTaskState(PluginCall call) {
        String taskId = call.getString("taskId", "");
        WorkKitForegroundService.DownloadTaskSnapshot snap = WorkKitForegroundService.getTaskSnapshot(taskId);
        JSObject ret = new JSObject();
        if (snap == null) {
            ret.put("found", false);
            call.resolve(ret);
            return;
        }
        ret.put("found", true);
        ret.put("status", snap.status);
        ret.put("progress", snap.progress);
        ret.put("downloadedBytes", snap.downloadedBytes);
        ret.put("totalBytes", snap.totalBytes);
        ret.put("filePath", snap.filePath);
        ret.put("publicPath", snap.publicPath);
        ret.put("filename", snap.filename);
        ret.put("title", snap.title);
        ret.put("mimeType", snap.mimeType);
        ret.put("encoderInfo", snap.encoderInfo);
        ret.put("error", snap.error);
        call.resolve(ret);
    }

    @PluginMethod
    public void beginSaveMedia(PluginCall call) {
        String filename = call.getString("filename", "output.mp4").replaceAll("[^a-zA-Z0-9._-]", "_");
        Context appCtx = getContext().getApplicationContext();
        WorkKitForegroundService.pruneWorkTempFiles(appCtx, Collections.emptySet());
        File dir = WorkKitForegroundService.getWorkSubdir(appCtx, "export_staging");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        String uploadId = UUID.randomUUID().toString();
        File tempFile = new File(dir, uploadId + "_" + filename);
        if (tempFile.exists()) {
            tempFile.delete();
        }
        pendingSaveUploads.put(uploadId, tempFile);
        JSObject ret = new JSObject();
        ret.put("uploadId", uploadId);
        call.resolve(ret);
    }

    @PluginMethod
    public void appendSaveMediaChunk(PluginCall call) {
        String uploadId = call.getString("uploadId", "");
        String base64Chunk = call.getString("chunkBase64", "");
        File tempFile = pendingSaveUploads.get(uploadId);
        if (tempFile == null) {
            call.reject("Invalid uploadId");
            return;
        }
        executor.execute(() -> {
            try {
                byte[] bytes = Base64.decode(base64Chunk, Base64.DEFAULT);
                try (OutputStream out = new FileOutputStream(tempFile, true)) {
                    out.write(bytes);
                }
                call.resolve();
            } catch (Throwable err) {
                call.reject(err.getMessage() != null ? err.getMessage() : "Chunk write failed");
            }
        });
    }

    @PluginMethod
    public void finishSaveMedia(PluginCall call) {
        String uploadId = call.getString("uploadId", "");
        String filename = call.getString("filename", "output.mp4").replaceAll("[^a-zA-Z0-9._-]", "_");
        String mimeType = call.getString("mimeType", "video/mp4");
        String targetDir = call.getString("targetDir", "Movies/WorkKit");

        File tempFile = pendingSaveUploads.remove(uploadId);
        if (tempFile == null || !tempFile.exists()) {
            call.reject("Staged export file not found");
            return;
        }

        executor.execute(() -> {
            try {
                String publicPath = WorkKitForegroundService.saveToPublicMediaStore(
                    getContext().getApplicationContext(),
                    tempFile,
                    filename,
                    mimeType,
                    targetDir
                );
                long sizeBytes = tempFile.length();
                tempFile.delete();

                JSObject ret = new JSObject();
                ret.put("publicPath", publicPath);
                ret.put("filename", filename);
                ret.put("sizeBytes", sizeBytes);
                call.resolve(ret);
            } catch (Throwable err) {
                call.reject(err.getMessage() != null ? err.getMessage() : "Failed saving file to storage");
            }
        });
    }

    @PluginMethod
    public void finishStageMedia(PluginCall call) {
        String uploadId = call.getString("uploadId", "");
        File tempFile = pendingSaveUploads.remove(uploadId);
        if (tempFile == null || !tempFile.exists()) {
            call.reject("Staged input file not found");
            return;
        }
        JSObject ret = new JSObject();
        ret.put("stagedPath", tempFile.getAbsolutePath());
        call.resolve(ret);
    }

    @PluginMethod
    public void transformMedia(PluginCall call) {
        String taskId = call.getString("taskId", "");
        String clipsJson = call.getString("clipsJson", "[]");
        int targetWidth = call.getInt("targetWidth", 0);
        int targetHeight = call.getInt("targetHeight", 0);
        int bitrate = call.getInt("bitrate", 1_600_000);
        int audioBitrate = call.getInt("audioBitrate", 0);
        String videoCodec = call.getString("videoCodec", "h264");
        String speedMode = call.getString("speedMode", "fast");
        boolean forceTranscode = Boolean.TRUE.equals(call.getBoolean("forceTranscode", false));
        String filename = call.getString("filename", "compressed.mp4");
        String targetDir = call.getString("targetDir", "Movies/WorkKit");
        String title = call.getString("title", "Mengonversi Video ke MP4");

        if (taskId == null || taskId.trim().isEmpty()) {
            call.reject("taskId is required");
            return;
        }

        requestNotificationPermissionIfNeeded();

        WorkKitForegroundService.setDownloadCallback(taskId, new WorkKitForegroundService.DownloadCallback() {
            @Override
            public void onProgress(String id, int progress, long downloadedBytes, long totalBytes) {
                JSObject data = new JSObject();
                data.put("taskId", id);
                data.put("progress", progress);
                data.put("downloadedBytes", downloadedBytes);
                data.put("totalBytes", totalBytes);
                notifyListeners("videograbProgress", data);
            }

            @Override
            public void onComplete(WorkKitForegroundService.DownloadTaskSnapshot snapshot) {
                JSObject ret = new JSObject();
                ret.put("ok", true);
                ret.put("publicPath", snapshot.publicPath);
                ret.put("filename", snapshot.filename);
                ret.put("sizeBytes", snapshot.totalBytes);
                ret.put("mimeType", snapshot.mimeType);
                ret.put("encoderInfo", snapshot.encoderInfo);
                call.resolve(ret);
            }

            @Override
            public void onError(WorkKitForegroundService.DownloadTaskSnapshot snapshot) {
                call.reject(snapshot.error != null && !snapshot.error.isEmpty() ? snapshot.error : "MP4 conversion failed");
            }
        });

        try {
            Context ctx = getContext().getApplicationContext();
            Intent intent = new Intent(ctx, WorkKitForegroundService.class);
            intent.setAction(WorkKitForegroundService.ACTION_RUN_TRANSFORM);
            intent.putExtra(WorkKitForegroundService.EXTRA_TASK_ID, taskId);
            intent.putExtra(WorkKitForegroundService.EXTRA_CLIPS_JSON, clipsJson);
            intent.putExtra(WorkKitForegroundService.EXTRA_TARGET_WIDTH, targetWidth);
            intent.putExtra(WorkKitForegroundService.EXTRA_TARGET_HEIGHT, targetHeight);
            intent.putExtra(WorkKitForegroundService.EXTRA_BITRATE, bitrate);
            intent.putExtra(WorkKitForegroundService.EXTRA_AUDIO_BITRATE, audioBitrate);
            intent.putExtra(WorkKitForegroundService.EXTRA_VIDEO_CODEC, videoCodec);
            intent.putExtra(WorkKitForegroundService.EXTRA_SPEED_MODE, speedMode);
            intent.putExtra(WorkKitForegroundService.EXTRA_FORCE_TRANSCODE, forceTranscode);
            intent.putExtra(WorkKitForegroundService.EXTRA_OUT_FILENAME, filename);
            intent.putExtra(WorkKitForegroundService.EXTRA_TARGET_DIR, targetDir);
            intent.putExtra(WorkKitForegroundService.EXTRA_TITLE, title);
            intent.putExtra(WorkKitForegroundService.EXTRA_DETAIL, "Menyiapkan encoder MP4 (" + ("hevc".equalsIgnoreCase(videoCodec) ? "HEVC" : "H.264") + ")...");
            intent.putExtra(WorkKitForegroundService.EXTRA_KIND, "convert");
            intent.putExtra(WorkKitForegroundService.EXTRA_PROGRESS, 1);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (Throwable err) {
            WorkKitForegroundService.setDownloadCallback(taskId, null);
            call.reject(err.getMessage() != null ? err.getMessage() : "Failed to start MP4 transform service");
        }
    }

    @PluginMethod
    public void pickFromFiles(PluginCall call) {
        boolean multiple = Boolean.TRUE.equals(call.getBoolean("multiple", false));
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "video/*", "application/octet-stream" });
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        startActivityForResult(call, intent, "handlePickFromFilesResult");
    }

    @PluginMethod
    public void pickFromGallery(PluginCall call) {
        boolean multiple = Boolean.TRUE.equals(call.getBoolean("multiple", false));
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "video/*" });
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        startActivityForResult(call, intent, "handlePickFromFilesResult");
    }

    @ActivityCallback
    private void handlePickFromFilesResult(PluginCall call, ActivityResult result) {
        if (call == null) {
            return;
        }
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
            JSObject cancelled = new JSObject();
            cancelled.put("cancelled", true);
            cancelled.put("files", new JSArray());
            call.resolve(cancelled);
            return;
        }

        Intent data = result.getData();
        List<Uri> uris = new ArrayList<>();
        ClipData clipData = data.getClipData();
        if (clipData != null) {
            for (int i = 0; i < clipData.getItemCount(); i++) {
                Uri itemUri = clipData.getItemAt(i).getUri();
                if (itemUri != null) {
                    uris.add(itemUri);
                }
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }

        executor.execute(() -> {
            try {
                Context appCtx = getContext().getApplicationContext();
                WorkKitForegroundService.pruneWorkTempFiles(appCtx, Collections.emptySet());
                File workDir = WorkKitForegroundService.getWorkSubdir(appCtx, "picked_media");
                if (!workDir.exists()) {
                    workDir.mkdirs();
                }

                ContentResolver resolver = appCtx.getContentResolver();
                JSArray filesArr = new JSArray();

                for (Uri uri : uris) {
                    String displayName = resolveDisplayName(resolver, uri);
                    String mimeType = resolver.getType(uri);
                    if (mimeType == null || mimeType.isEmpty()) {
                        String ext = MimeTypeMap.getFileExtensionFromUrl(displayName);
                        mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                    }
                    if (mimeType == null || mimeType.isEmpty()) {
                        mimeType = "video/mp4";
                    }

                    String safeName = displayName.replaceAll("[^a-zA-Z0-9._-]", "_");
                    File outFile = new File(workDir, System.currentTimeMillis() + "_" + safeName);
                    try (InputStream in = resolver.openInputStream(uri);
                         OutputStream out = new FileOutputStream(outFile)) {
                        if (in != null) {
                            byte[] buffer = new byte[524288];
                            int len;
                            while ((len = in.read(buffer)) != -1) {
                                out.write(buffer, 0, len);
                            }
                        }
                    }

                    JSObject fileObj = new JSObject();
                    fileObj.put("name", displayName);
                    fileObj.put("path", outFile.getAbsolutePath());
                    fileObj.put("size", outFile.length());
                    fileObj.put("mimeType", mimeType);
                    filesArr.put(fileObj);
                }

                JSObject ret = new JSObject();
                ret.put("cancelled", false);
                ret.put("files", filesArr);
                call.resolve(ret);
            } catch (Throwable err) {
                call.reject(err.getMessage() != null ? err.getMessage() : "Failed to read selected file");
            }
        });
    }

    private String resolveDisplayName(ContentResolver resolver, Uri uri) {
        String name = null;
        try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    name = cursor.getString(idx);
                }
            }
        } catch (Throwable ignored) {
        }
        if (name == null || name.isEmpty()) {
            String last = uri.getLastPathSegment();
            name = (last != null && !last.isEmpty()) ? last : ("video_" + System.currentTimeMillis() + ".mp4");
        }
        return name;
    }

    @PluginMethod
    public void httpRequest(PluginCall call) {
        String targetUrl = call.getString("url", "");
        String method = call.getString("method", "GET");
        JSObject headersObj = call.getObject("headers", new JSObject());
        String body = call.getString("body", null);

        if (targetUrl == null || targetUrl.trim().isEmpty()) {
            call.reject("URL is required");
            return;
        }

        final String safeMethod = (method != null && !method.trim().isEmpty())
            ? method.trim().toUpperCase()
            : "GET";

        executor.execute(() -> {
            long started = System.currentTimeMillis();
            HttpURLConnection conn = null;
            try {
                URL url = new URL(targetUrl.trim());
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestMethod(safeMethod);

                if (headersObj != null) {
                    Iterator<String> keys = headersObj.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        String val = headersObj.optString(key, "");
                        if (key != null && !key.trim().isEmpty() && !val.isEmpty()) {
                            conn.setRequestProperty(key, val);
                        }
                    }
                }

                if (!"GET".equals(safeMethod) && !"HEAD".equals(safeMethod) && body != null) {
                    conn.setDoOutput(true);
                    byte[] payload = body.getBytes(StandardCharsets.UTF_8);
                    conn.setFixedLengthStreamingMode(payload.length);
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(payload);
                    }
                }

                int status = conn.getResponseCode();
                String statusText = conn.getResponseMessage();
                InputStream stream = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                StringBuilder sb = new StringBuilder();
                if (stream != null) {
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            if (sb.length() > 0) sb.append('\n');
                            sb.append(line);
                        }
                    }
                }

                long elapsedMs = System.currentTimeMillis() - started;
                JSObject ret = new JSObject();
                ret.put("status", status);
                ret.put("statusText", statusText != null ? statusText : "");
                ret.put("elapsedMs", elapsedMs);
                ret.put("body", sb.toString());
                call.resolve(ret);
            } catch (Throwable err) {
                long elapsedMs = System.currentTimeMillis() - started;
                JSObject ret = new JSObject();
                ret.put("status", 502);
                ret.put("statusText", "Network Error");
                ret.put("elapsedMs", elapsedMs);
                ret.put("error", err.getMessage() != null ? err.getMessage() : "Native HTTP request failed");
                call.resolve(ret);
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }
}
