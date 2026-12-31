package com.workkit.workbench.feature.plugins

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.workkit.workbench.BuildConfig
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.domain.model.InstalledPluginInfo
import com.workkit.workbench.domain.model.LogLevel
import com.workkit.workbench.domain.model.PluginItemState
import com.workkit.workbench.domain.model.PluginManifest
import com.workkit.workbench.domain.model.PluginManifestHelper
import com.workkit.workbench.domain.model.RemotePluginEntry
import com.workkit.workbench.domain.model.WorkBenchPluginContract
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PluginManagerRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val appLogger: AppLogger,
) {
    fun resolveManifestUrl(customUrl: String): String {
        val cleanedCustom = customUrl.trim()
        if (cleanedCustom.isNotEmpty()) {
            return PluginManifestHelper.normalizeManifestUrl(cleanedCustom) ?: cleanedCustom
        }
        return BuildConfig.DEFAULT_PLUGIN_MANIFEST_URL
    }

    fun isVideoGrabInstalled(): Boolean =
        inspectInstalledPlugin(WorkBenchPluginContract.VIDEO_GRAB_PACKAGE_NAME) != null

    fun inspectInstalledPlugin(packageName: String): InstalledPluginInfo? {
        return runCatching {
            val info = getPackageInfoCompat(packageName)
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            InstalledPluginInfo(
                packageName = info.packageName,
                versionName = info.versionName ?: "—",
                versionCode = versionCode,
                certSha256 = extractCertSha256(info),
            )
        }.getOrNull()
    }

    fun getCoreSigningCertSha256(): String? =
        inspectInstalledPlugin(context.packageName)?.certSha256

    fun buildItemStates(entries: List<RemotePluginEntry>): List<PluginItemState> {
        val coreCert = getCoreSigningCertSha256()
        val effectiveEntries = entries.ifEmpty { PluginManifestHelper.defaultFallbackEntries() }
        return effectiveEntries.map { entry ->
            val installed = inspectInstalledPlugin(entry.packageName)
            val status = PluginManifestHelper.computeInstallStatus(
                entry = entry,
                installed = installed,
                coreVersionCode = BuildConfig.VERSION_CODE,
            )
            val sigMatches = installed == null ||
                coreCert.isNullOrBlank() ||
                installed.certSha256.isNullOrBlank() ||
                coreCert.equals(installed.certSha256, ignoreCase = true)
            PluginItemState(
                entry = entry,
                installed = installed,
                status = status,
                signatureMatchesCore = sigMatches,
            )
        }
    }

    suspend fun fetchManifest(manifestUrl: String): Result<PluginManifest> = withContext(Dispatchers.IO) {
        val normalized = PluginManifestHelper.normalizeManifestUrl(manifestUrl)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Sumber katalog GitHub belum valid. Gunakan format owner/repo atau URL https://.../plugins.json.")
            )

        runCatching {
            val request = Request.Builder()
                .url(normalized)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .build()
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Gagal mengambil plugins.json (HTTP ${response.code}).")
                }
                val body = response.body?.string().orEmpty()
                PluginManifestHelper.parseManifest(body).getOrThrow()
            }
        }.onSuccess { manifest ->
            appLogger.log(
                "Plugin Manager",
                "MANIFEST_OK",
                "Katalog dimuat (${manifest.plugins.size} plugin tersedia)",
                LogLevel.SUCCESS,
            )
        }.onFailure { err ->
            appLogger.log(
                "Plugin Manager",
                "MANIFEST_FAIL",
                err.message ?: "Gagal memuat katalog plugin",
                LogLevel.WARNING,
            )
        }
    }

    suspend fun downloadAndVerifyPlugin(
        entry: RemotePluginEntry,
        onProgress: (progressPct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!PluginManifestHelper.validateDownloadUrl(entry.downloadUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("URL unduhan plugin tidak valid (wajib HTTPS dan berakhiran .apk).")
            )
        }
        if (!PluginManifestHelper.isValidSha256Hex(entry.sha256)) {
            return@withContext Result.failure(
                IllegalArgumentException("Checksum SHA-256 plugin tidak valid di plugins.json.")
            )
        }

        val apkDir = File(context.cacheDir, "plugin_apks").apply { mkdirs() }
        val safeId = PluginManifestHelper.isSafeId(entry.id)
        val outFile = File(apkDir, "${safeId}-${entry.versionCode}.apk")
        val tmpFile = File(apkDir, "${safeId}-${entry.versionCode}.apk.part")

        try {
            appLogger.log("Plugin Manager", "DOWNLOAD_START", "Mengunduh ${entry.name} v${entry.versionName}")
            val request = Request.Builder()
                .url(entry.downloadUrl.trim())
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Gagal mengunduh plugin (HTTP ${response.code}).")
                }
                val body = response.body ?: throw IllegalStateException("Isi unduhan kosong.")
                val total = if (body.contentLength() > 0L) body.contentLength() else entry.sizeBytes
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(64 * 1024)
                var downloaded = 0L
                var lastPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            val pct = if (total > 0L) {
                                ((downloaded.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                            } else {
                                ((downloaded / 262_144L) % 95).toInt()
                            }
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct, downloaded, total)
                            }
                        }
                        output.flush()
                    }
                }

                val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualSha256.equals(entry.sha256.trim(), ignoreCase = true)) {
                    runCatching { tmpFile.delete() }
                    throw SecurityException("Verifikasi SHA-256 gagal. Berkas APK plugin dibuang demi keamanan.")
                }

                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
            }

            onProgress(100, outFile.length(), outFile.length())
            appLogger.log(
                "Plugin Manager",
                "DOWNLOAD_OK",
                "Unduhan & SHA-256 terverifikasi: ${entry.name} v${entry.versionName}",
                LogLevel.SUCCESS,
            )
            Result.success(outFile)
        } catch (e: CancellationException) {
            runCatching { tmpFile.delete() }
            throw e
        } catch (e: Throwable) {
            runCatching { tmpFile.delete() }
            appLogger.log(
                "Plugin Manager",
                "DOWNLOAD_FAIL",
                e.message ?: "Gagal mengunduh plugin ${entry.name}",
                LogLevel.ERROR,
            )
            Result.failure(e)
        }
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
        }
    }

    fun launchPluginInstaller(apkFile: File): Result<Unit> = runCatching {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            throw IllegalStateException("Berkas APK plugin tidak ditemukan.")
        }
        if (!canInstallPackages()) {
            openInstallUnknownAppsSettings()
            throw IllegalStateException("Izinkan WorkBench memasang aplikasi dari sumber ini, lalu ketuk Pasang lagi.")
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    fun openVideoGrab(
        initialUrl: String? = null,
        videoOutputDir: String,
        audioOutputDir: String,
        autoRegisterGallery: Boolean,
        darkTheme: Boolean,
    ): Boolean {
        val intent = Intent(WorkBenchPluginContract.ACTION_OPEN_VIDEO_GRAB).apply {
            setPackage(WorkBenchPluginContract.VIDEO_GRAB_PACKAGE_NAME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!initialUrl.isNullOrBlank()) {
                putExtra(WorkBenchPluginContract.EXTRA_INITIAL_URL, initialUrl.trim())
            }
            putExtra(WorkBenchPluginContract.EXTRA_VIDEO_OUTPUT_DIR, videoOutputDir)
            putExtra(WorkBenchPluginContract.EXTRA_AUDIO_OUTPUT_DIR, audioOutputDir)
            putExtra(WorkBenchPluginContract.EXTRA_AUTO_REGISTER_GALLERY, autoRegisterGallery)
            putExtra(WorkBenchPluginContract.EXTRA_DARK_THEME, darkTheme)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    fun openPluginUninstall(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    @Suppress("DEPRECATION")
    private fun getPackageInfoCompat(packageName: String): PackageInfo {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        } else {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256(info: PackageInfo): String? {
        val sigBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.let { signing ->
                if (signing.hasMultipleSigners()) {
                    signing.apkContentsSigners.firstOrNull()?.toByteArray()
                } else {
                    signing.signingCertificateHistory.firstOrNull()?.toByteArray()
                }
            }
        } else {
            info.signatures?.firstOrNull()?.toByteArray()
        }
        if (sigBytes == null || sigBytes.isEmpty()) return null
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            md.digest(sigBytes).joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
