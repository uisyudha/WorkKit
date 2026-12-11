package com.workkit.workbench;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.MimeTypeMap;
import androidx.activity.result.ActivityResult;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

@CapacitorPlugin(name = "WorkKitNative")
public class WorkKitNativePlugin extends Plugin {

    private static final int REQ_POST_NOTIFICATIONS = 9042;

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Map<String, File> pendingSaveUploads = new ConcurrentHashMap<>();

    private volatile String activeDownloadTitle = "Mengunduh Media";
    private volatile long lastForegroundNotifyMs = 0L;

    private synchronized Python ensurePython() {
        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(getContext().getApplicationContext()));
        }
        return Python.getInstance();
    }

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

    private void sendServiceUpdate(String title, String detail, String kind, int progress) {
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
    }

    private void sendServiceFinish(String title, String detail, boolean success) {
        try {
            Context ctx = getContext().getApplicationContext();
            WorkKitForegroundService.finishActive(ctx, title, detail, success);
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
        lastForegroundNotifyMs = System.currentTimeMillis();
        sendServiceUpdate(title, detail, kind, progress);
        call.resolve();
    }

    @PluginMethod
    public void updateBackgroundTask(PluginCall call) {
        String title = call.getString("title", "WorkBench berjalan di background");
        String detail = call.getString("detail", "Memproses...");
        String kind = call.getString("kind", "convert");
        int progress = call.getInt("progress", -1);
        long now = System.currentTimeMillis();
        if (now - lastForegroundNotifyMs >= 350 || progress >= 99) {
            lastForegroundNotifyMs = now;
            sendServiceUpdate(title, detail, kind, progress);
        }
        call.resolve();
    }

    @PluginMethod
    public void finishBackgroundTask(PluginCall call) {
        String title = call.getString("title", "");
        String detail = call.getString("detail", "");
        boolean success = Boolean.TRUE.equals(call.getBoolean("success", true));
        sendServiceFinish(title, detail, success);
        call.resolve();
    }

    @SuppressWarnings("unused")
    public void emitProgress(String taskId, int progress, long downloadedBytes, long totalBytes) {
        JSObject data = new JSObject();
        data.put("taskId", taskId);
        data.put("progress", progress);
        data.put("downloadedBytes", downloadedBytes);
        data.put("totalBytes", totalBytes);
        notifyListeners("videograbProgress", data);

        long now = System.currentTimeMillis();
        if (now - lastForegroundNotifyMs >= 400 || progress >= 99) {
            lastForegroundNotifyMs = now;
            String detail = progress + "% • Berjalan di background";
            sendServiceUpdate(activeDownloadTitle, detail, "download", progress);
        }
    }

    @PluginMethod
    public void hasNativeExtractor(PluginCall call) {
        executor.execute(() -> {
            try {
                Python py = ensurePython();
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
                Python py = ensurePython();
                PyObject mod = py.getModule("videograb_extractor");
                String rawJson = mod.callAttr("inspect_url", url.trim()).toString();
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

        if (url == null || url.trim().isEmpty()) {
            call.reject("URL is required");
            return;
        }

        requestNotificationPermissionIfNeeded();
        activeDownloadTitle = labelTitle;
        lastForegroundNotifyMs = System.currentTimeMillis();
        sendServiceUpdate(activeDownloadTitle, "Menyiapkan stream...", "download", 2);

        executor.execute(() -> {
            try {
                Python py = ensurePython();
                PyObject mod = py.getModule("videograb_extractor");
                File stagingDir = new File(getContext().getCacheDir(), "videograb_dl");
                if (!stagingDir.exists()) {
                    stagingDir.mkdirs();
                }

                String rawJson = mod.callAttr(
                    "download_media",
                    url.trim(),
                    stagingDir.getAbsolutePath(),
                    mode,
                    quality,
                    this,
                    taskId
                ).toString();

                JSONObject json = new JSONObject(rawJson);
                if (json.optBoolean("ok", false)) {
                    String filename = json.getString("filename").replaceAll("[^a-zA-Z0-9._-]", "_");
                    String mimeType = json.optString("mimeType", "video/mp4");
                    String title = json.optString("title", filename);
                    File finalFile;

                    if (json.optBoolean("needsMux", false)) {
                        File videoPart = new File(json.getString("videoPath"));
                        File audioPart = new File(json.getString("audioPath"));
                        finalFile = new File(stagingDir, filename);
                        sendServiceUpdate(activeDownloadTitle, "Menggabungkan video & audio...", "download", 98);
                        muxVideoAndAudio(videoPart, audioPart, finalFile);
                        videoPart.delete();
                        audioPart.delete();
                    } else {
                        finalFile = new File(json.getString("filePath"));
                    }

                    String publicPath = saveToPublicMediaStore(finalFile, filename, mimeType, targetDir);
                    long sizeBytes = finalFile.length();
                    sendServiceFinish("Download Selesai", publicPath, true);

                    JSObject ret = new JSObject();
                    ret.put("ok", true);
                    ret.put("filePath", finalFile.getAbsolutePath());
                    ret.put("publicPath", publicPath);
                    ret.put("filename", filename);
                    ret.put("title", title);
                    ret.put("sizeBytes", sizeBytes);
                    ret.put("mimeType", mimeType);
                    call.resolve(ret);
                    return;
                }

                // Multi-candidate fallback using Android's native BoringSSL HttpURLConnection + MediaMuxer
                JSONArray candidates = json.optJSONArray("fallbackCandidates");
                String lastFallbackErr = null;
                if (candidates != null) {
                    for (int i = 0; i < candidates.length(); i++) {
                        JSONObject cand = candidates.optJSONObject(i);
                        if (cand == null) continue;
                        String candType = cand.optString("type", "progressive");
                        String filename = cand.optString("filename", "workkit_media.mp4")
                            .replaceAll("[^a-zA-Z0-9._-]", "_");
                        String mimeType = cand.optString("mimeType", "video/mp4");
                        String title = cand.optString("title", filename);

                        File outFile = new File(stagingDir, filename);
                        File tmpVid = new File(stagingDir, "fb_v_" + System.currentTimeMillis() + ".mp4");
                        File tmpAud = new File(stagingDir, "fb_a_" + System.currentTimeMillis() + ".m4a");

                        try {
                            if ("dash_pair".equals(candType)) {
                                String vUrl = cand.getString("videoUrl");
                                String aUrl = cand.getString("audioUrl");
                                JSONObject vHeaders = cand.optJSONObject("videoHeaders");
                                JSONObject aHeaders = cand.optJSONObject("audioHeaders");

                                downloadWithHttpUrlConnection(vUrl, vHeaders, tmpVid, taskId, 0, 75);
                                downloadWithHttpUrlConnection(aUrl, aHeaders, tmpAud, taskId, 75, 23);
                                sendServiceUpdate(activeDownloadTitle, "Menggabungkan video & audio...", "download", 98);
                                muxVideoAndAudio(tmpVid, tmpAud, outFile);
                                tmpVid.delete();
                                tmpAud.delete();
                            } else {
                                String streamUrl = cand.getString("streamUrl");
                                JSONObject headersObj = cand.optJSONObject("headers");
                                downloadWithHttpUrlConnection(streamUrl, headersObj, outFile, taskId, 0, 99);
                            }

                            String publicPath = saveToPublicMediaStore(outFile, filename, mimeType, targetDir);
                            long sizeBytes = outFile.length();
                            sendServiceFinish("Download Selesai", publicPath, true);

                            JSObject ret = new JSObject();
                            ret.put("ok", true);
                            ret.put("filePath", outFile.getAbsolutePath());
                            ret.put("publicPath", publicPath);
                            ret.put("filename", filename);
                            ret.put("title", title);
                            ret.put("sizeBytes", sizeBytes);
                            ret.put("mimeType", mimeType);
                            call.resolve(ret);
                            return;
                        } catch (Throwable candErr) {
                            lastFallbackErr = candErr.getMessage();
                            if (tmpVid.exists()) tmpVid.delete();
                            if (tmpAud.exists()) tmpAud.delete();
                            if (outFile.exists()) outFile.delete();
                        }
                    }
                }

                String origErr = json.optString("error", "Download failed");
                String finalErr = lastFallbackErr != null
                    ? (origErr + " (Native HTTP fallback: " + lastFallbackErr + ")")
                    : origErr;
                sendServiceFinish("Download Gagal", finalErr, false);
                call.reject(finalErr);
            } catch (Throwable err) {
                String msg = err.getMessage() != null ? err.getMessage() : "Native download error";
                sendServiceFinish("Download Gagal", msg, false);
                call.reject(msg);
            }
        });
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
                if (sampleSize < 0) {
                    break;
                }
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
                if (sampleSize < 0) {
                    break;
                }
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

    private void downloadWithHttpUrlConnection(
        String rawUrl,
        JSONObject headersObj,
        File destFile,
        String taskId,
        int pctOffset,
        int pctSpan
    ) throws Exception {
        String currentUrl = rawUrl;
        HttpURLConnection conn = null;
        for (int redirect = 0; redirect < 5; redirect++) {
            URL url = new URL(currentUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("Accept-Encoding", "identity");

            boolean hasUa = false;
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
                    }
                }
            }
            if (!hasUa) {
                conn.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                );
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
                currentUrl = loc;
                continue;
            }
            if (code < 200 || code >= 300) {
                String msg = conn.getResponseMessage();
                conn.disconnect();
                throw new Exception("HTTP Error " + code + (msg != null ? (" " + msg) : ""));
            }
            break;
        }

        if (conn == null) {
            throw new Exception("Connection failed");
        }

        long total = conn.getContentLengthLong();
        long downloaded = 0;
        int lastPct = -1;
        try (InputStream in = conn.getInputStream();
             OutputStream out = new FileOutputStream(destFile)) {
            byte[] buf = new byte[32768];
            int len;
            while ((len = in.read(buf)) != -1) {
                out.write(buf, 0, len);
                downloaded += len;
                int rawPct = total > 0 ? (int) Math.min(99, Math.max(1, (downloaded * 100) / total)) : 50;
                int scaledPct = Math.min(99, Math.max(1, pctOffset + (rawPct * pctSpan) / 100));
                if (scaledPct != lastPct) {
                    lastPct = scaledPct;
                    emitProgress(taskId, scaledPct, downloaded, Math.max(0, total));
                }
            }
        } finally {
            conn.disconnect();
        }
    }

    @PluginMethod
    public void beginSaveMedia(PluginCall call) {
        String filename = call.getString("filename", "output.mp4").replaceAll("[^a-zA-Z0-9._-]", "_");
        File dir = new File(getContext().getCacheDir(), "export_staging");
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
                String publicPath = saveToPublicMediaStore(tempFile, filename, mimeType, targetDir);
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

    private String saveToPublicMediaStore(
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
            ContentResolver resolver = getContext().getContentResolver();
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
                        byte[] buffer = new byte[16384];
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
                byte[] buffer = new byte[16384];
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
                File cacheDir = new File(getContext().getCacheDir(), "picked_media");
                if (!cacheDir.exists()) {
                    cacheDir.mkdirs();
                }

                ContentResolver resolver = getContext().getContentResolver();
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
                    File outFile = new File(cacheDir, System.currentTimeMillis() + "_" + safeName);
                    try (InputStream in = resolver.openInputStream(uri);
                         OutputStream out = new FileOutputStream(outFile)) {
                        if (in != null) {
                            byte[] buffer = new byte[16384];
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
}
