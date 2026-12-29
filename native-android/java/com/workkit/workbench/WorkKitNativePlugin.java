package com.workkit.workbench;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.MimeTypeMap;
import androidx.activity.result.ActivityResult;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.MediaInformation;
import com.arthenica.ffmpegkit.MediaInformationSession;
import com.arthenica.ffmpegkit.StreamInformation;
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
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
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
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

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
        final String cleanUrl = url.trim();
        executor.execute(() -> {
            try {
                final Context appCtx = getContext().getApplicationContext();
                Python py = WorkKitForegroundService.ensurePython(appCtx);
                PyObject mod = py.getModule("videograb_extractor");
                Object jsBridge = new WorkKitForegroundService.JsEvalBridge(appCtx);

                String cachedWebCtx = WorkKitWebExtractor.getCachedContextJson(cleanUrl);
                String rawJson = mod.callAttr(
                    "inspect_url_with_context",
                    cleanUrl,
                    jsBridge,
                    cachedWebCtx
                ).toString();
                JSObject parsed = new JSObject(rawJson);

                if (!parsed.optBoolean("ok", false) && cachedWebCtx != null && !cachedWebCtx.isEmpty()) {
                    WorkKitWebExtractor.invalidateCache(cleanUrl);
                }

                if (!parsed.optBoolean("ok", false)
                    && !parsed.optBoolean("cancelled", false)
                    && (parsed.optBoolean("needsWebView", false) || (cachedWebCtx != null && !cachedWebCtx.isEmpty()))) {
                    String freshWebCtx = WorkKitWebExtractor.extractContextJson(
                        getActivity(),
                        appCtx,
                        cleanUrl,
                        true,
                        true
                    );
                    if (freshWebCtx != null && !freshWebCtx.isEmpty()) {
                        rawJson = mod.callAttr(
                            "inspect_url_with_context",
                            cleanUrl,
                            jsBridge,
                            freshWebCtx
                        ).toString();
                        parsed = new JSObject(rawJson);
                    }
                }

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
        String kind = call.getString("kind", "video");
        boolean isImage = "image".equalsIgnoreCase(kind);
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setType("*/*");
        if (!isImage) {
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "video/*", "application/octet-stream" });
        }
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        startActivityForResult(call, intent, "handlePickFromFilesResult");
    }

    @PluginMethod
    public void pickFromGallery(PluginCall call) {
        boolean multiple = Boolean.TRUE.equals(call.getBoolean("multiple", false));
        String kind = call.getString("kind", "video");
        boolean isImage = "image".equalsIgnoreCase(kind);
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (isImage) {
            intent.setType("image/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "image/*", "image/heic", "image/heif" });
        } else {
            intent.setType("video/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "video/*" });
        }
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        startActivityForResult(call, intent, "handlePickFromFilesResult");
    }

    @PluginMethod
    public void probeVideoMetadata(PluginCall call) {
        String path = call.getString("path", "");
        if (path == null || path.trim().isEmpty()) {
            call.reject("path is required");
            return;
        }
        executor.execute(() -> {
            try {
                File f = new File(path.trim());
                if (!f.exists() || f.length() <= 0L) {
                    call.reject("File video tidak ditemukan atau kosong");
                    return;
                }
                JSObject ret = new JSObject();
                ret.put("path", f.getAbsolutePath());
                ret.put("name", f.getName());
                ret.put("size", f.length());
                probeLocalVideoMetadata(f, f.getName(), null, ret);
                call.resolve(ret);
            } catch (Throwable err) {
                call.reject(err.getMessage() != null ? err.getMessage() : "Failed to probe video metadata");
            }
        });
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

        final boolean isImagePick = "image".equalsIgnoreCase(call.getString("kind", "video"));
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
                    String ext = extractExtensionLower(displayName);
                    if (mimeType == null || mimeType.isEmpty() || "application/octet-stream".equalsIgnoreCase(mimeType)) {
                        if (isImagePick) {
                            if ("heic".equals(ext)) mimeType = "image/heic";
                            else if ("heif".equals(ext) || "hif".equals(ext)) mimeType = "image/heif";
                            else if ("heifz".equals(ext)) mimeType = "application/octet-stream";
                            else if ("webp".equals(ext)) mimeType = "image/webp";
                            else if ("avif".equals(ext)) mimeType = "image/avif";
                            else if ("svg".equals(ext)) mimeType = "image/svg+xml";
                        }
                        if ((mimeType == null || mimeType.isEmpty() || "application/octet-stream".equalsIgnoreCase(mimeType)) && !ext.isEmpty()) {
                            String inferred = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                            if (inferred != null && !inferred.isEmpty()) {
                                mimeType = inferred;
                            }
                        }
                    }
                    if (mimeType == null || mimeType.isEmpty()) {
                        mimeType = isImagePick ? "application/octet-stream" : "video/mp4";
                    }

                    String sanitized = displayName.replaceAll("[^a-zA-Z0-9._-]", "_");
                    String safeName = isImagePick
                            ? ensureImageExtension(sanitized, mimeType)
                            : ensureVideoExtension(sanitized, mimeType);
                    File outFile = new File(workDir, System.currentTimeMillis() + "_" + safeName);
                    long copiedBytes = copyUriToFile(resolver, uri, outFile);
                    if (copiedBytes <= 0L || !outFile.exists() || outFile.length() <= 0L) {
                        if (outFile.exists()) outFile.delete();
                        throw new IllegalStateException((isImagePick ? "File gambar" : "File video") + " kosong atau tidak dapat dibaca: " + displayName);
                    }

                    JSObject fileObj = new JSObject();
                    fileObj.put("name", displayName);
                    fileObj.put("path", outFile.getAbsolutePath());
                    fileObj.put("size", outFile.length());
                    fileObj.put("mimeType", mimeType);
                    if (!isImagePick) {
                        probeLocalVideoMetadata(outFile, displayName, mimeType, fileObj);
                    }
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

    private static String extractExtensionLower(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot + 1 >= name.length()) return "";
        return name.substring(dot + 1).trim().toLowerCase(Locale.US);
    }

    private static String ensureImageExtension(String safeName, String mimeType) {
        String lower = safeName.toLowerCase(Locale.US);
        String[] exts = new String[] {
            ".heifz", ".heic", ".heif", ".hif", ".jpg", ".jpeg", ".png", ".webp", ".avif", ".gif", ".bmp", ".svg"
        };
        for (String ext : exts) {
            if (lower.endsWith(ext)) {
                int cut = safeName.length() - ext.length();
                return safeName.substring(0, cut) + ext;
            }
        }
        String mime = mimeType != null ? mimeType.toLowerCase(Locale.US) : "";
        if (mime.contains("heic")) return safeName + ".heic";
        if (mime.contains("heif")) return safeName + ".heif";
        if (mime.contains("png")) return safeName + ".png";
        if (mime.contains("webp")) return safeName + ".webp";
        if (mime.contains("avif")) return safeName + ".avif";
        if (mime.contains("gif")) return safeName + ".gif";
        if (mime.contains("bmp")) return safeName + ".bmp";
        if (mime.contains("svg")) return safeName + ".svg";
        if (mime.contains("jpeg") || mime.contains("jpg")) return safeName + ".jpg";
        return safeName;
    }

    private static String ensureVideoExtension(String safeName, String mimeType) {
        String lower = safeName.toLowerCase(Locale.US);
        String[] exts = new String[] { ".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi", ".3gp", ".ts" };
        for (String ext : exts) {
            if (lower.endsWith(ext)) {
                int cut = safeName.length() - ext.length();
                return safeName.substring(0, cut) + ext;
            }
        }
        String mime = mimeType != null ? mimeType.toLowerCase(Locale.US) : "";
        if (mime.contains("webm")) return safeName + ".webm";
        if (mime.contains("matroska")) return safeName + ".mkv";
        if (mime.contains("quicktime")) return safeName + ".mov";
        return safeName + ".mp4";
    }

    private static long copyUriToFile(ContentResolver resolver, Uri uri, File outFile) throws Exception {
        InputStream in = null;
        AssetFileDescriptor afd = null;
        Throwable openErr = null;
        try {
            try {
                in = resolver.openInputStream(uri);
            } catch (Throwable err) {
                openErr = err;
            }
            if (in == null) {
                try {
                    afd = resolver.openAssetFileDescriptor(uri, "r");
                    if (afd != null) {
                        in = afd.createInputStream();
                    }
                } catch (Throwable err) {
                    if (openErr == null) openErr = err;
                }
            }
            if (in == null) {
                String reason = openErr != null && openErr.getMessage() != null ? (" (" + openErr.getMessage() + ")") : "";
                throw new IllegalStateException("Tidak dapat membuka stream file dari URI" + reason);
            }
            long total = 0L;
            try (OutputStream out = new FileOutputStream(outFile)) {
                byte[] buffer = new byte[524288];
                int len;
                while ((len = in.read(buffer)) != -1) {
                    if (len > 0) {
                        out.write(buffer, 0, len);
                        total += len;
                    }
                }
                out.flush();
            }
            return total;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignored) {
                }
            }
            if (afd != null) {
                try {
                    afd.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static long parsePositiveLong(String raw, long fallback) {
        if (raw == null) return fallback;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return fallback;
        try {
            long val = Long.parseLong(trimmed);
            return val > 0L ? val : fallback;
        } catch (Throwable ignored) {
            try {
                double d = Double.parseDouble(trimmed);
                return d > 0.0 ? Math.round(d) : fallback;
            } catch (Throwable ignored2) {
                return fallback;
            }
        }
    }

    private static String mapCodecNameToLabel(String rawCodec) {
        if (rawCodec == null) return null;
        String lower = rawCodec.toLowerCase(Locale.US);
        if (lower.contains("hevc") || lower.contains("h265") || lower.contains("hvc1") || lower.contains("hev1")) {
            return "H.265 (HEVC)";
        }
        if (lower.contains("avc") || lower.contains("h264")) {
            return "H.264 (AVC)";
        }
        if (lower.contains("vp9")) {
            return "VP9";
        }
        if (lower.contains("vp8")) {
            return "VP8";
        }
        if (lower.contains("av01") || lower.contains("av1")) {
            return "AV1";
        }
        if (lower.contains("mp4v") || lower.contains("mpeg4")) {
            return "MPEG-4";
        }
        return null;
    }

    private static void probeLocalVideoMetadata(File file, String displayName, String mimeType, JSObject outObj) {
        int displayWidth = 0;
        int displayHeight = 0;
        long durMs = 0L;
        String thumbnailDataUrl = null;
        String codecLabel = null;
        List<String> probeErrors = new ArrayList<>();

        // Tier 1: MediaMetadataRetriever (path, then FileDescriptor fallback)
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            boolean sourceSet = false;
            try {
                mmr.setDataSource(file.getAbsolutePath());
                sourceSet = true;
            } catch (Throwable pathErr) {
                try (FileInputStream fis = new FileInputStream(file)) {
                    mmr.setDataSource(fis.getFD());
                    sourceSet = true;
                } catch (Throwable fdErr) {
                    probeErrors.add("MMR:" + (fdErr.getMessage() != null ? fdErr.getMessage() : fdErr.getClass().getSimpleName()));
                }
            }

            if (sourceSet) {
                durMs = parsePositiveLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION), 0L);
                int rawW = (int) parsePositiveLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH), 0L);
                int rawH = (int) parsePositiveLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT), 0L);
                int rot = (int) parsePositiveLong(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION), 0L);
                if (rawW > 0 && rawH > 0) {
                    if (rot == 90 || rot == 270) {
                        displayWidth = rawH;
                        displayHeight = rawW;
                    } else {
                        displayWidth = rawW;
                        displayHeight = rawH;
                    }
                }

                try {
                    long frameTimeUs = durMs > 1000L ? Math.min(durMs * 400L, 1_500_000L) : 0L;
                    Bitmap frame = mmr.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (frame == null) {
                        frame = mmr.getFrameAtTime(-1L);
                    }
                    if (frame != null) {
                        int fw = Math.max(1, frame.getWidth());
                        int fh = Math.max(1, frame.getHeight());
                        float scale = Math.min(160f / fw, 160f / fh);
                        Bitmap scaled = frame;
                        if (scale < 1f) {
                            int sw = Math.max(2, Math.round(fw * scale));
                            int sh = Math.max(2, Math.round(fh * scale));
                            scaled = Bitmap.createScaledBitmap(frame, sw, sh, true);
                        }
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        scaled.compress(Bitmap.CompressFormat.JPEG, 68, baos);
                        byte[] jpeg = baos.toByteArray();
                        if (jpeg.length > 0) {
                            thumbnailDataUrl = "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP);
                        }
                        if (scaled != frame) {
                            scaled.recycle();
                        }
                        frame.recycle();
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable err) {
            probeErrors.add("MMR:" + (err.getMessage() != null ? err.getMessage() : err.getClass().getSimpleName()));
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }

        // Tier 2: MediaExtractor (track dimensions, rotation, duration, and MIME codec)
        MediaExtractor extractor = new MediaExtractor();
        try {
            boolean extSet = false;
            try {
                extractor.setDataSource(file.getAbsolutePath());
                extSet = true;
            } catch (Throwable pathErr) {
                try (FileInputStream fis = new FileInputStream(file)) {
                    extractor.setDataSource(fis.getFD());
                    extSet = true;
                } catch (Throwable fdErr) {
                    probeErrors.add("Extractor:" + (fdErr.getMessage() != null ? fdErr.getMessage() : fdErr.getClass().getSimpleName()));
                }
            }

            if (extSet) {
                int count = extractor.getTrackCount();
                for (int i = 0; i < count; i++) {
                    MediaFormat format = extractor.getTrackFormat(i);
                    String trackMime = format.getString(MediaFormat.KEY_MIME);
                    if (trackMime != null && trackMime.startsWith("video/")) {
                        if (codecLabel == null) {
                            codecLabel = mapCodecNameToLabel(trackMime);
                        }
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
                        if (durMs <= 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                            long durUs = format.getLong(MediaFormat.KEY_DURATION);
                            if (durUs > 0L) {
                                durMs = durUs / 1000L;
                            }
                        }
                        break;
                    }
                }
            }
        } catch (Throwable err) {
            probeErrors.add("Extractor:" + (err.getMessage() != null ? err.getMessage() : err.getClass().getSimpleName()));
        } finally {
            try {
                extractor.release();
            } catch (Throwable ignored) {
            }
        }

        // Tier 3: FFprobeKit fallback for containers/codecs unsupported by Android MediaExtractor (MKV/AVI/10-bit HEVC/VP9/AV1)
        if (displayWidth <= 0 || displayHeight <= 0 || durMs <= 0L || codecLabel == null) {
            try {
                MediaInformationSession session = FFprobeKit.getMediaInformation(file.getAbsolutePath());
                MediaInformation info = session != null ? session.getMediaInformation() : null;
                if (info != null) {
                    if (durMs <= 0L) {
                        String durStr = info.getDuration();
                        if (durStr != null && !durStr.trim().isEmpty()) {
                            try {
                                double sec = Double.parseDouble(durStr.trim());
                                if (sec > 0.0) {
                                    durMs = Math.round(sec * 1000.0);
                                }
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                    List<StreamInformation> streams = info.getStreams();
                    if (streams != null) {
                        for (StreamInformation stream : streams) {
                            if (stream == null) continue;
                            if ("video".equalsIgnoreCase(stream.getType())) {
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
                                if (codecLabel == null) {
                                    codecLabel = mapCodecNameToLabel(stream.getCodec());
                                }
                                break;
                            }
                        }
                    }
                } else if (session != null) {
                    String errMsg = session.getFailStackTrace();
                    if (errMsg == null || errMsg.trim().isEmpty()) {
                        errMsg = session.getLogsAsString();
                    }
                    if (errMsg != null && !errMsg.trim().isEmpty()) {
                        probeErrors.add("FFprobe:" + errMsg.trim());
                    }
                }
            } catch (Throwable err) {
                probeErrors.add("FFprobe:" + (err.getMessage() != null ? err.getMessage() : err.getClass().getSimpleName()));
            }
        }

        if (displayWidth > 0 && displayHeight > 0 && durMs <= 0L) {
            durMs = 10_000L;
        }

        if (displayWidth > 0 && displayHeight > 0) {
            outObj.put("width", displayWidth);
            outObj.put("height", displayHeight);
        }
        if (durMs > 0L) {
            outObj.put("durationSec", durMs / 1000.0);
        }
        if (codecLabel != null) {
            outObj.put("codecLabel", codecLabel);
        }
        if (thumbnailDataUrl != null) {
            outObj.put("thumbnailDataUrl", thumbnailDataUrl);
        }
        if ((displayWidth <= 0 || displayHeight <= 0 || durMs <= 0L) && !probeErrors.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < probeErrors.size(); i++) {
                if (i > 0) sb.append(" | ");
                sb.append(probeErrors.get(i));
            }
            outObj.put("probeError", sb.toString());
        }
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
            if ("DELETE".equals(safeMethod) && body != null && !body.isEmpty()) {
                try {
                    Python py = WorkKitForegroundService.ensurePython(getContext().getApplicationContext());
                    PyObject bridge = py.getModule("http_bridge");
                    String headersJson = headersObj != null ? headersObj.toString() : "{}";
                    String rawRes = bridge.callAttr(
                        "http_request_bridge",
                        targetUrl.trim(),
                        safeMethod,
                        headersJson,
                        body
                    ).toString();
                    JSObject parsed = new JSObject(rawRes);
                    parsed.put("elapsedMs", System.currentTimeMillis() - started);
                    call.resolve(parsed);
                    return;
                } catch (Throwable ignored) {
                    // Fall through to HttpURLConnection attempt below
                }
            }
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

    @PluginMethod
    public void openSmartBrowser(PluginCall call) {
        String url = call.getString("url", "");
        boolean adShield = Boolean.TRUE.equals(call.getBoolean("adShield", true));
        if (url == null || url.trim().isEmpty()) {
            call.reject("URL is required");
            return;
        }
        final String cleanUrl = url.trim();
        WorkKitSmartBrowser.open(
            getActivity(),
            cleanUrl,
            adShield,
            new WorkKitSmartBrowser.EventSink() {
                @Override
                public void onEvent(String type, JSObject payload) {
                    JSObject ev = payload != null ? payload : new JSObject();
                    ev.put("type", type);
                    notifyListeners("smartBrowserEvent", ev);
                }

                @Override
                public void onClosed(String finalUrl, String title, JSArray detectedMedia) {
                    JSObject ret = new JSObject();
                    ret.put("finalUrl", finalUrl != null ? finalUrl : cleanUrl);
                    ret.put("title", title != null ? title : "");
                    ret.put("detectedMedia", detectedMedia != null ? detectedMedia : new JSArray());
                    call.resolve(ret);
                }

                @Override
                public void onError(String message) {
                    call.reject(message != null ? message : "Native Smart Browser failed");
                }
            }
        );
    }

    private void ensureOsMediaAndPipListeners() {
        MainActivity.setPipStateListener(inPipMode -> {
            JSObject ev = new JSObject();
            ev.put("inPip", inPipMode);
            notifyListeners("pictureInPictureChanged", ev);
        });
        WorkKitForegroundService.setMediaSessionActionListener(action -> {
            WorkKitSmartBrowser.controlEmbeddedMedia(action);
            JSObject ev = new JSObject();
            ev.put("action", action);
            notifyListeners("mediaPlaybackAction", ev);
        });
    }

    private WorkKitSmartBrowser.EventSink createEmbeddedEventSink() {
        return new WorkKitSmartBrowser.EventSink() {
            @Override
            public void onEvent(String type, JSObject payload) {
                JSObject ev = payload != null ? payload : new JSObject();
                ev.put("type", type);
                notifyListeners("smartBrowserEvent", ev);
            }

            @Override
            public void onClosed(String finalUrl, String title, JSArray detectedMedia) {
                // Embedded mode lifecycle is managed explicitly via closeEmbeddedBrowser
            }

            @Override
            public void onError(String message) {
                // Handled inline where applicable
            }
        };
    }

    @PluginMethod
    public void openEmbeddedBrowser(PluginCall call) {
        String tabId = call.getString("tabId", "tab_home");
        String url = call.getString("url", "https://www.google.com");
        boolean adShield = Boolean.TRUE.equals(call.getBoolean("adShield", true));
        boolean desktopMode = Boolean.TRUE.equals(call.getBoolean("desktopMode", false));
        boolean privacyMode = Boolean.TRUE.equals(call.getBoolean("privacyMode", false));
        boolean visible = !Boolean.FALSE.equals(call.getBoolean("visible", true));
        float x = call.getFloat("x", 0f);
        float y = call.getFloat("y", 160f);
        float width = call.getFloat("width", 360f);
        float height = call.getFloat("height", 480f);

        ensureOsMediaAndPipListeners();
        final AtomicBoolean settled = new AtomicBoolean(false);
        final WorkKitSmartBrowser.EventSink baseSink = createEmbeddedEventSink();

        WorkKitSmartBrowser.attachOrUpdateEmbedded(
            getActivity(),
            tabId != null && !tabId.trim().isEmpty() ? tabId.trim() : "tab_home",
            url != null ? url.trim() : "https://www.google.com",
            adShield,
            desktopMode,
            privacyMode,
            x,
            y,
            width,
            height,
            visible,
            new WorkKitSmartBrowser.EventSink() {
                @Override
                public void onEvent(String type, JSObject payload) {
                    baseSink.onEvent(type, payload);
                }

                @Override
                public void onClosed(String finalUrl, String title, JSArray detectedMedia) {
                    baseSink.onClosed(finalUrl, title, detectedMedia);
                }

                @Override
                public void onError(String message) {
                    if (settled.compareAndSet(false, true)) {
                        call.reject(message != null ? message : "Embedded Smart Browser failed");
                    }
                }
            }
        );

        if (settled.compareAndSet(false, true)) {
            JSObject ret = new JSObject();
            ret.put("ok", true);
            call.resolve(ret);
        }
    }

    @PluginMethod
    public void switchEmbeddedTab(PluginCall call) {
        String tabId = call.getString("tabId", "");
        if (tabId == null || tabId.trim().isEmpty()) {
            call.reject("tabId is required");
            return;
        }
        String url = call.getString("url", "https://www.google.com");
        boolean adShield = Boolean.TRUE.equals(call.getBoolean("adShield", true));
        boolean desktopMode = Boolean.TRUE.equals(call.getBoolean("desktopMode", false));
        boolean privacyMode = Boolean.TRUE.equals(call.getBoolean("privacyMode", false));

        ensureOsMediaAndPipListeners();
        WorkKitSmartBrowser.switchEmbeddedTab(
            getActivity(),
            tabId.trim(),
            url != null ? url.trim() : "https://www.google.com",
            adShield,
            desktopMode,
            privacyMode,
            createEmbeddedEventSink(),
            (canGoBack, canGoForward, currentUrl, currentTitle, isPrivate) -> {
                JSObject ret = new JSObject();
                ret.put("ok", true);
                ret.put("canGoBack", canGoBack);
                ret.put("canGoForward", canGoForward);
                ret.put("currentUrl", currentUrl != null ? currentUrl : "");
                ret.put("currentTitle", currentTitle != null ? currentTitle : "");
                ret.put("isPrivate", isPrivate);
                call.resolve(ret);
            }
        );
    }

    @PluginMethod
    public void closeEmbeddedTab(PluginCall call) {
        String tabId = call.getString("tabId", "");
        if (tabId != null && !tabId.trim().isEmpty()) {
            WorkKitSmartBrowser.closeEmbeddedTab(tabId.trim());
        }
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void closePrivateSession(PluginCall call) {
        List<String> tabIds = new ArrayList<>();
        JSArray arr = call.getArray("tabIds");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                try {
                    String id = arr.getString(i);
                    if (id != null && !id.trim().isEmpty()) {
                        tabIds.add(id.trim());
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        boolean strictAll = Boolean.TRUE.equals(call.getBoolean("strictAllSiteData", false));
        int cleared = WorkKitSmartBrowser.closePrivateSession(
            getContext().getApplicationContext(),
            tabIds,
            strictAll
        );
        JSObject ret = new JSObject();
        ret.put("ok", true);
        ret.put("clearedDomains", cleared);
        call.resolve(ret);
    }

    @PluginMethod
    public void navigateEmbeddedBrowser(PluginCall call) {
        String url = call.getString("url", "");
        String tabId = call.getString("tabId", "");
        if (url == null || url.trim().isEmpty()) {
            call.reject("URL is required");
            return;
        }
        WorkKitSmartBrowser.navigateEmbedded(url.trim(), tabId);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void exitEmbeddedFullscreen(PluginCall call) {
        Activity act = getActivity();
        if (act == null || act.isFinishing()) {
            JSObject ret = new JSObject();
            ret.put("exited", false);
            call.resolve(ret);
            return;
        }
        act.runOnUiThread(() -> {
            boolean exited = WorkKitSmartBrowser.exitEmbeddedFullscreen();
            JSObject ret = new JSObject();
            ret.put("exited", exited);
            call.resolve(ret);
        });
    }

    @PluginMethod
    public void embeddedBrowserBack(PluginCall call) {
        final String tabId = call.getString("tabId", "");
        Activity act = getActivity();
        if (act == null || act.isFinishing()) {
            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("wentBack", false);
            ret.put("canGoBack", false);
            ret.put("canGoForward", false);
            call.resolve(ret);
            return;
        }
        act.runOnUiThread(() -> {
            boolean wentBack = WorkKitSmartBrowser.goBackEmbeddedNow(tabId);
            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("wentBack", wentBack);
            ret.put("canGoBack", WorkKitSmartBrowser.canGoBackEmbeddedNow(tabId));
            ret.put("canGoForward", WorkKitSmartBrowser.canGoForwardEmbeddedNow(tabId));
            call.resolve(ret);
        });
    }

    @PluginMethod
    public void embeddedBrowserForward(PluginCall call) {
        final String tabId = call.getString("tabId", "");
        Activity act = getActivity();
        if (act == null || act.isFinishing()) {
            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("wentForward", false);
            ret.put("canGoBack", false);
            ret.put("canGoForward", false);
            call.resolve(ret);
            return;
        }
        act.runOnUiThread(() -> {
            boolean wentForward = WorkKitSmartBrowser.goForwardEmbeddedNow(tabId);
            JSObject ret = new JSObject();
            ret.put("ok", true);
            ret.put("wentForward", wentForward);
            ret.put("canGoBack", WorkKitSmartBrowser.canGoBackEmbeddedNow(tabId));
            ret.put("canGoForward", WorkKitSmartBrowser.canGoForwardEmbeddedNow(tabId));
            call.resolve(ret);
        });
    }

    @PluginMethod
    public void embeddedBrowserReload(PluginCall call) {
        String tabId = call.getString("tabId", "");
        WorkKitSmartBrowser.reloadEmbedded(tabId);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void embeddedBrowserStop(PluginCall call) {
        String tabId = call.getString("tabId", "");
        WorkKitSmartBrowser.stopEmbedded(tabId);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void setEmbeddedBrowserVisible(PluginCall call) {
        boolean visible = !Boolean.FALSE.equals(call.getBoolean("visible", true));
        float x = call.getFloat("x", 0f);
        float y = call.getFloat("y", 0f);
        float width = call.getFloat("width", 0f);
        float height = call.getFloat("height", 0f);
        WorkKitSmartBrowser.setEmbeddedVisible(visible, x, y, width, height);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void setEmbeddedBrowserAdShield(PluginCall call) {
        boolean adShield = Boolean.TRUE.equals(call.getBoolean("adShield", true));
        WorkKitSmartBrowser.setEmbeddedAdShield(adShield);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void setEmbeddedDesktopMode(PluginCall call) {
        boolean desktopMode = Boolean.TRUE.equals(call.getBoolean("desktopMode", false));
        boolean manual = Boolean.TRUE.equals(call.getBoolean("manual", true));
        WorkKitSmartBrowser.setEmbeddedDesktopMode(desktopMode, manual);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void setEmbeddedPrivacyMode(PluginCall call) {
        boolean privacyMode = Boolean.TRUE.equals(call.getBoolean("privacyMode", false));
        WorkKitSmartBrowser.setEmbeddedPrivacyMode(privacyMode);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        ret.put("privacyMode", privacyMode);
        call.resolve(ret);
    }

    @PluginMethod
    public void setEmbeddedBrowserConfig(PluginCall call) {
        boolean popupProtection = Boolean.TRUE.equals(call.getBoolean("popupProtectionEnabled", true));
        String popupMode = call.getString("popupHandlingMode", "block-suspicious");
        boolean duplicateTab = Boolean.TRUE.equals(call.getBoolean("duplicateTabProtectionEnabled", true));
        boolean cfCompat = Boolean.TRUE.equals(call.getBoolean("cloudflareCompatibilityEnabled", true));
        boolean cfException = Boolean.TRUE.equals(call.getBoolean("cloudflareChallengeExceptionEnabled", true));
        String privPolicy = call.getString("privateSessionPolicy", "session-domains");
        boolean diagLogging = Boolean.TRUE.equals(call.getBoolean("diagnosticLoggingEnabled", true));
        WorkKitSmartBrowser.setEmbeddedBrowserConfig(
            popupProtection,
            popupMode,
            duplicateTab,
            cfCompat,
            cfException,
            privPolicy,
            diagLogging
        );
        if (hasCallOption(call, "adBlockingEnabled")
            || hasCallOption(call, "trackerBlockingEnabled")
            || hasCallOption(call, "strictTrackingProtection")
            || hasCallOption(call, "cosmeticFilteringEnabled")
            || hasCallOption(call, "smartScoringEnabled")
            || hasCallOption(call, "adSpyglassProtectionEnabled")
            || hasCallOption(call, "notificationPromptGuardEnabled")
            || hasCallOption(call, "redirectProtectionLevel")
            || hasCallOption(call, "adBlockDiagnosticMode")) {
            WorkKitSmartBrowser.setAdBlockAdvancedConfig(
                Boolean.TRUE.equals(call.getBoolean("adBlockingEnabled", true)),
                Boolean.TRUE.equals(call.getBoolean("trackerBlockingEnabled", true)),
                Boolean.TRUE.equals(call.getBoolean("strictTrackingProtection", false)),
                Boolean.TRUE.equals(call.getBoolean("cosmeticFilteringEnabled", true)),
                Boolean.TRUE.equals(call.getBoolean("smartScoringEnabled", true)),
                Boolean.TRUE.equals(call.getBoolean("adSpyglassProtectionEnabled", true)),
                Boolean.TRUE.equals(call.getBoolean("notificationPromptGuardEnabled", true)),
                call.getString("redirectProtectionLevel", "balanced"),
                Boolean.TRUE.equals(call.getBoolean("adBlockDiagnosticMode", false))
            );
        }
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    private static boolean hasCallOption(PluginCall call, String key) {
        if (call == null || key == null) {
            return false;
        }
        JSObject data = call.getData();
        return data != null && data.has(key) && !data.isNull(key);
    }

    private static List<String> parseJsonStringArray(String rawJson) {
        List<String> out = new ArrayList<>();
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return out;
        }
        try {
            JSONArray arr = new JSONArray(rawJson);
            for (int i = 0; i < arr.length(); i++) {
                String val = arr.optString(i, "").trim();
                if (!val.isEmpty()) {
                    out.add(val);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    @PluginMethod
    public void syncAdBlockRules(PluginCall call) {
        final String blockedDomainsJson = call.getString("blockedDomainsJson", "[]");
        final String trackerDomainsJson = call.getString("trackerDomainsJson", "[]");
        final String exceptionDomainsJson = call.getString("exceptionDomainsJson", "[]");
        final String urlPatternsJson = call.getString("urlPatternsJson", "[]");
        final String importantPatternsJson = call.getString("importantPatternsJson", "[]");
        final String perSiteExceptionsJson = call.getString("perSiteExceptionsJson", "[]");
        final String domShieldScript = call.getString("domShieldScript", "");
        final String configJson = call.getString("configJson", "");
        final Context appCtx = getContext() != null ? getContext().getApplicationContext() : null;

        executor.execute(() -> {
            List<String> blockedDomains = parseJsonStringArray(blockedDomainsJson);
            List<String> trackerDomains = parseJsonStringArray(trackerDomainsJson);
            List<String> exceptionDomains = parseJsonStringArray(exceptionDomainsJson);
            List<String> urlPatterns = parseJsonStringArray(urlPatternsJson);
            List<String> importantPatterns = parseJsonStringArray(importantPatternsJson);
            List<String> perSiteExceptions = parseJsonStringArray(perSiteExceptionsJson);

            if (configJson != null && !configJson.trim().isEmpty()) {
                try {
                    JSONObject cfg = new JSONObject(configJson);
                    WorkKitSmartBrowser.setAdBlockAdvancedConfig(
                        cfg.optBoolean("adBlockingEnabled", true),
                        cfg.optBoolean("trackerBlockingEnabled", true),
                        cfg.optBoolean("strictTrackingProtection", false),
                        cfg.optBoolean("cosmeticFilteringEnabled", true),
                        cfg.optBoolean("smartScoringEnabled", true),
                        cfg.optBoolean("adSpyglassProtectionEnabled", true),
                        cfg.optBoolean("notificationPromptGuardEnabled", true),
                        cfg.optString("redirectProtectionLevel", "balanced"),
                        cfg.optBoolean("adBlockDiagnosticMode", false)
                    );
                } catch (Throwable ignored) {
                }
            }

            WorkKitSmartBrowser.syncAdBlockRulesAsync(
                appCtx,
                blockedDomains,
                trackerDomains,
                exceptionDomains,
                urlPatterns,
                importantPatterns,
                perSiteExceptions,
                domShieldScript,
                (syncedRules, skippedBecauseBusy, error) -> {
                    JSObject ret = new JSObject();
                    ret.put("ok", error == null);
                    ret.put("syncedRules", syncedRules);
                    ret.put("skippedBecauseBusy", skippedBecauseBusy);
                    if (error != null) {
                        ret.put("error", error);
                    }
                    call.resolve(ret);
                }
            );
        });
    }

    @PluginMethod
    public void setDohConfig(PluginCall call) {
        Context appCtx = getContext() != null ? getContext().getApplicationContext() : null;
        boolean enabled = Boolean.TRUE.equals(call.getBoolean("enabled", true));
        String provider = WorkKitDohResolver.normalizeProvider(call.getString("provider", WorkKitDohResolver.PROVIDER_CLOUDFLARE));
        String customUrl = call.getString("customUrl", "");
        if (customUrl == null) customUrl = "";
        customUrl = customUrl.trim();

        if (enabled && WorkKitDohResolver.PROVIDER_CUSTOM.equals(provider) && !WorkKitDohResolver.isValidPublicDohHttpsUrl(customUrl)) {
            JSObject ret = new JSObject();
            ret.put("ok", false);
            ret.put("error", "URL DoH kustom harus berupa URL HTTPS publik yang valid.");
            call.resolve(ret);
            return;
        }

        WorkKitDohResolver.configure(appCtx, enabled, provider, customUrl);
        WorkKitLocalDohProxy.syncWithDohConfig(appCtx);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        ret.put("enabled", WorkKitDohResolver.isEnabled());
        ret.put("provider", WorkKitDohResolver.getProvider());
        ret.put("endpoint", WorkKitDohResolver.getActiveEndpoint());
        ret.put("mode", WorkKitLocalDohProxy.getStatusMode());
        ret.put("proxyActive", WorkKitLocalDohProxy.isProxyActive());
        ret.put("proxyPort", WorkKitLocalDohProxy.getListenPort());
        ret.put("lastError", WorkKitLocalDohProxy.getLastError());
        call.resolve(ret);
    }

    @PluginMethod
    public void getDohStatus(PluginCall call) {
        Context appCtx = getContext() != null ? getContext().getApplicationContext() : null;
        WorkKitDohResolver.ensureLoaded(appCtx);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        ret.put("enabled", WorkKitDohResolver.isEnabled());
        ret.put("provider", WorkKitDohResolver.getProvider());
        ret.put("customUrl", WorkKitDohResolver.getCustomUrl());
        ret.put("endpoint", WorkKitDohResolver.getActiveEndpoint());
        ret.put("mode", WorkKitLocalDohProxy.getStatusMode());
        ret.put("proxyActive", WorkKitLocalDohProxy.isProxyActive());
        ret.put("proxyPort", WorkKitLocalDohProxy.getListenPort());
        ret.put("resolvedCount", WorkKitLocalDohProxy.getResolvedViaDohCount());
        ret.put("lastError", WorkKitLocalDohProxy.getLastError());
        ret.put("lastResolved", WorkKitLocalDohProxy.getLastResolvedInfo());
        ret.put("summary", WorkKitLocalDohProxy.getStatusSummary());
        call.resolve(ret);
    }

    @PluginMethod
    public void resolveDoh(PluginCall call) {
        final Context appCtx = getContext() != null ? getContext().getApplicationContext() : null;
        final String domain = call.getString("domain", "example.com");
        executor.execute(() -> {
            WorkKitDohResolver.ensureLoaded(appCtx);
            List<String> ips = WorkKitDohResolver.resolveHost(domain);
            JSArray arr = new JSArray();
            for (String ip : ips) {
                arr.put(ip);
            }
            JSObject ret = new JSObject();
            ret.put("ok", !ips.isEmpty());
            ret.put("domain", domain);
            ret.put("resolvedIps", arr);
            ret.put("endpoint", WorkKitDohResolver.getActiveEndpoint());
            call.resolve(ret);
        });
    }

    @PluginMethod
    public void testDohConnection(PluginCall call) {
        final Context appCtx = getContext() != null ? getContext().getApplicationContext() : null;
        final String provider = call.getString("provider", WorkKitDohResolver.PROVIDER_CLOUDFLARE);
        final String endpoint = call.getString("endpoint", "");
        final String domain = call.getString("domain", "example.com");
        executor.execute(() -> {
            WorkKitDohResolver.ensureLoaded(appCtx);
            WorkKitDohResolver.DohTestOutcome outcome = WorkKitDohResolver.testConnection(domain, provider, endpoint);
            JSArray arr = new JSArray();
            for (String ip : outcome.resolvedIps) {
                arr.put(ip);
            }
            JSObject ret = new JSObject();
            ret.put("ok", outcome.ok);
            ret.put("provider", outcome.provider);
            ret.put("endpoint", outcome.endpoint);
            ret.put("domain", domain);
            ret.put("resolvedIps", arr);
            ret.put("latencyMs", outcome.latencyMs);
            if (outcome.error != null) {
                ret.put("error", outcome.error);
            }
            call.resolve(ret);
        });
    }

    @PluginMethod
    public void clearAdBlockRuntimeState(PluginCall call) {
        String tabId = call.getString("tabId", "");
        WorkKitSmartBrowser.clearAdBlockRuntimeState(tabId);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void getBrowserDiagnostics(PluginCall call) {
        final String tabId = call.getString("tabId", "");
        Activity act = getActivity();
        if (act == null || act.isFinishing()) {
            call.resolve(WorkKitSmartBrowser.getBrowserDiagnostics(getContext().getApplicationContext(), tabId));
            return;
        }
        act.runOnUiThread(() -> {
            JSObject diag = WorkKitSmartBrowser.getBrowserDiagnostics(getContext().getApplicationContext(), tabId);
            call.resolve(diag);
        });
    }

    @PluginMethod
    public void getBrowserCookies(PluginCall call) {
        List<String> extraUrls = new ArrayList<>();
        JSArray arr = call.getArray("urls");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                try {
                    String u = arr.getString(i);
                    if (u != null && !u.trim().isEmpty()) {
                        extraUrls.add(u.trim());
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        JSObject summary = WorkKitSmartBrowser.getBrowserCookiesSummary(
            getContext().getApplicationContext(),
            extraUrls
        );
        call.resolve(summary);
    }

    @PluginMethod
    public void clearBrowserCookies(PluginCall call) {
        String domain = call.getString("domain", "");
        WorkKitSmartBrowser.clearBrowserCookies(getContext().getApplicationContext(), domain);
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void clearBrowserSiteData(PluginCall call) {
        WorkKitSmartBrowser.clearBrowserSiteData(getContext().getApplicationContext());
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void closeEmbeddedBrowser(PluginCall call) {
        WorkKitSmartBrowser.closeEmbedded();
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void enterPictureInPicture(PluginCall call) {
        final Activity act = getActivity();
        if (!(act instanceof MainActivity)) {
            JSObject ret = new JSObject();
            ret.put("supported", false);
            call.resolve(ret);
            return;
        }
        ensureOsMediaAndPipListeners();
        act.runOnUiThread(() -> {
            MainActivity ma = (MainActivity) act;
            ma.updatePipAutoEnter(true);
            MainActivity.keepWebViewActiveInBackground = true;
            boolean ok = ma.enterSystemPipMode();
            JSObject ret = new JSObject();
            ret.put("supported", ok);
            call.resolve(ret);
        });
    }

    @PluginMethod
    public void setMediaPlaybackState(PluginCall call) {
        String title = call.getString("title", "YouTube Ad-Free");
        String artist = call.getString("artist", "WorkBench Smart Browser");
        boolean isPlaying = Boolean.TRUE.equals(call.getBoolean("isPlaying", true));
        boolean autoPip = Boolean.TRUE.equals(call.getBoolean("autoPip", isPlaying));

        ensureOsMediaAndPipListeners();
        MainActivity.keepWebViewActiveInBackground = isPlaying;
        Activity act = getActivity();
        if (act instanceof MainActivity) {
            ((MainActivity) act).updatePipAutoEnter(autoPip);
        }
        WorkKitForegroundService.startOrUpdateMediaPlayback(
            getContext(),
            title,
            artist,
            isPlaying
        );
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void stopMediaPlaybackService(PluginCall call) {
        MainActivity.keepWebViewActiveInBackground = false;
        Activity act = getActivity();
        if (act instanceof MainActivity) {
            ((MainActivity) act).updatePipAutoEnter(false);
        }
        WorkKitForegroundService.stopMediaPlayback(getContext());
        JSObject ret = new JSObject();
        ret.put("ok", true);
        call.resolve(ret);
    }
}
