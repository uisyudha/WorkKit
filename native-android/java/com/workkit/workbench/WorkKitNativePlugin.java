package com.workkit.workbench;

import android.app.Activity;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.MimeTypeMap;
import androidx.activity.result.ActivityResult;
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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

@CapacitorPlugin(name = "WorkKitNative")
public class WorkKitNativePlugin extends Plugin {

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final Map<String, File> pendingSaveUploads = new ConcurrentHashMap<>();

    private synchronized Python ensurePython() {
        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(getContext().getApplicationContext()));
        }
        return Python.getInstance();
    }

    @SuppressWarnings("unused")
    public void emitProgress(String taskId, int progress, long downloadedBytes, long totalBytes) {
        JSObject data = new JSObject();
        data.put("taskId", taskId);
        data.put("progress", progress);
        data.put("downloadedBytes", downloadedBytes);
        data.put("totalBytes", totalBytes);
        notifyListeners("videograbProgress", data);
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
            "mp3".equals(mode) ? "Music/WorkKit" : "Downloads/WorkKit"
        );

        if (url == null || url.trim().isEmpty()) {
            call.reject("URL is required");
            return;
        }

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
                    String filePath = json.getString("filePath");
                    String filename = json.getString("filename");
                    String mimeType = json.optString("mimeType", "video/mp4");
                    File sourceFile = new File(filePath);
                    String publicPath = saveToPublicMediaStore(sourceFile, filename, mimeType, targetDir);

                    JSObject ret = new JSObject();
                    ret.put("ok", true);
                    ret.put("filePath", sourceFile.getAbsolutePath());
                    ret.put("publicPath", publicPath);
                    ret.put("filename", filename);
                    ret.put("title", json.optString("title", filename));
                    ret.put("sizeBytes", sourceFile.length());
                    ret.put("mimeType", mimeType);
                    call.resolve(ret);
                    return;
                }

                // Fallback: try Android's native BoringSSL HttpURLConnection if yt-dlp extracted a candidate stream URL
                JSONObject candidate = json.optJSONObject("fallbackCandidate");
                if (candidate != null && candidate.has("streamUrl")) {
                    try {
                        String streamUrl = candidate.getString("streamUrl");
                        String filename = candidate.optString("filename", "workkit_media.mp4")
                            .replaceAll("[^a-zA-Z0-9._-]", "_");
                        String mimeType = candidate.optString("mimeType", "video/mp4");
                        String title = candidate.optString("title", filename);
                        JSONObject headersObj = candidate.optJSONObject("headers");

                        File fallbackOut = new File(stagingDir, filename);
                        downloadWithHttpUrlConnection(streamUrl, headersObj, fallbackOut, taskId);
                        String publicPath = saveToPublicMediaStore(fallbackOut, filename, mimeType, targetDir);

                        JSObject ret = new JSObject();
                        ret.put("ok", true);
                        ret.put("filePath", fallbackOut.getAbsolutePath());
                        ret.put("publicPath", publicPath);
                        ret.put("filename", filename);
                        ret.put("title", title);
                        ret.put("sizeBytes", fallbackOut.length());
                        ret.put("mimeType", mimeType);
                        call.resolve(ret);
                        return;
                    } catch (Throwable fallbackErr) {
                        String origErr = json.optString("error", "Download failed");
                        call.reject(origErr + " (Native HTTP fallback: " + fallbackErr.getMessage() + ")");
                        return;
                    }
                }

                call.reject(json.optString("error", "Download failed"));
            } catch (Throwable err) {
                call.reject(err.getMessage() != null ? err.getMessage() : "Native download error");
            }
        });
    }

    private void downloadWithHttpUrlConnection(
        String rawUrl,
        JSONObject headersObj,
        File destFile,
        String taskId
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

            boolean hasUa = false;
            if (headersObj != null) {
                Iterator<String> keys = headersObj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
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
                int pct = total > 0 ? (int) Math.min(99, Math.max(1, (downloaded * 100) / total)) : 50;
                if (pct != lastPct) {
                    lastPct = pct;
                    emitProgress(taskId, pct, downloaded, Math.max(0, total));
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
