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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

@CapacitorPlugin(name = "WorkKitNative")
public class WorkKitNativePlugin extends Plugin {

    private final ExecutorService executor = Executors.newCachedThreadPool();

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
                if (!json.optBoolean("ok", false)) {
                    call.reject(json.optString("error", "Download failed"));
                    return;
                }

                String filePath = json.getString("filePath");
                String filename = json.getString("filename");
                String mimeType = json.optString("mimeType", "video/mp4");
                File sourceFile = new File(filePath);

                String publicPath = saveToDownloadsWorkKit(sourceFile, filename, mimeType);

                JSObject ret = new JSObject();
                ret.put("ok", true);
                ret.put("filePath", sourceFile.getAbsolutePath());
                ret.put("publicPath", publicPath);
                ret.put("filename", filename);
                ret.put("title", json.optString("title", filename));
                ret.put("sizeBytes", sourceFile.length());
                ret.put("mimeType", mimeType);
                call.resolve(ret);
            } catch (Throwable err) {
                call.reject(err.getMessage() != null ? err.getMessage() : "Native download error");
            }
        });
    }

    private String saveToDownloadsWorkKit(File sourceFile, String filename, String mimeType) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContext().getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, filename);
                values.put(MediaStore.Downloads.MIME_TYPE, mimeType);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/WorkKit");
                values.put(MediaStore.Downloads.IS_PENDING, 1);

                Uri itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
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
                    }
                    values.clear();
                    values.put(MediaStore.Downloads.IS_PENDING, 0);
                    resolver.update(itemUri, values, null, null);
                    return "Downloads/WorkKit/" + filename;
                }
            } else {
                File dlDir = new File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "WorkKit"
                );
                if (!dlDir.exists()) {
                    dlDir.mkdirs();
                }
                File target = new File(dlDir, filename);
                try (InputStream in = new FileInputStream(sourceFile);
                     OutputStream out = new FileOutputStream(target)) {
                    byte[] buffer = new byte[16384];
                    int len;
                    while ((len = in.read(buffer)) != -1) {
                        out.write(buffer, 0, len);
                    }
                }
                return target.getAbsolutePath();
            }
        } catch (Throwable ignored) {
            // Fall back to app cache path if MediaStore insertion fails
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
