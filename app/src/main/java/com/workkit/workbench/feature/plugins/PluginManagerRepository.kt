package com.workkit.workbench.feature.plugins

import android.app.Activity
import android.app.ActivityOptions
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
import com.workkit.workbench.R
import com.workkit.workbench.core.common.AppLogger
import com.workkit.workbench.domain.model.CoreAppReleaseInfo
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

    fun getInstalledCoreVersionName(): String = BuildConfig.VERSION_NAME

    fun getInstalledCoreVersionCode(): Long = BuildConfig.VERSION_CODE.toLong()

    fun isVideoGrabInstalled(): Boolean =
        inspectInstalledPlugin(WorkBenchPluginContract.VIDEO_GRAB_PACKAGE_NAME) != null

    fun isHealthPluginInstalled(): Boolean =
        inspectInstalledPlugin(WorkBenchPluginContract.HEALTH_API_PACKAGE_NAME) != null

    fun isMediaPluginInstalled(): Boolean =
        inspectInstalledPlugin(WorkBenchPluginContract.MEDIA_PACKAGE_NAME) != null

    fun isNetVncPluginInstalled(): Boolean =
        inspectInstalledPlugin(WorkBenchPluginContract.NET_VNC_PACKAGE_NAME) != null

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
        val fallback = PluginManifestHelper.defaultFallbackEntries()
        val mergedByPkg = linkedMapOf<String, RemotePluginEntry>()
        fallback.forEach { mergedByPkg[it.packageName] = it }
        entries.forEach { mergedByPkg[it.packageName] = it }
        return mergedByPkg.values.map { entry ->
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
                "Katalog dimuat (${manifest.plugins.size} plugin" +
                    (if (manifest.coreApp != null) ", Core v${manifest.coreApp.versionName}" else "") +
                    ")",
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
    ): Result<File> = downloadAndVerifyApk(
        id = entry.id,
        displayName = entry.name,
        versionName = entry.versionName,
        versionCode = entry.versionCode,
        downloadUrl = entry.downloadUrl,
        expectedSizeBytes = entry.sizeBytes,
        expectedSha256 = entry.sha256,
        onProgress = onProgress,
    )

    suspend fun downloadAndVerifyCoreUpdate(
        coreRelease: CoreAppReleaseInfo,
        onProgress: (progressPct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = downloadAndVerifyApk(
        id = "workbench-core",
        displayName = "WorkBench Core",
        versionName = coreRelease.versionName,
        versionCode = coreRelease.versionCode,
        downloadUrl = coreRelease.downloadUrl,
        expectedSizeBytes = coreRelease.sizeBytes,
        expectedSha256 = coreRelease.sha256,
        onProgress = onProgress,
    )

    private suspend fun downloadAndVerifyApk(
        id: String,
        displayName: String,
        versionName: String,
        versionCode: Long,
        downloadUrl: String,
        expectedSizeBytes: Long,
        expectedSha256: String,
        onProgress: (progressPct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!PluginManifestHelper.validateDownloadUrl(downloadUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException("URL unduhan APK tidak valid (wajib HTTPS dan berakhiran .apk).")
            )
        }
        if (!PluginManifestHelper.isValidSha256Hex(expectedSha256)) {
            return@withContext Result.failure(
                IllegalArgumentException("Checksum SHA-256 $displayName tidak valid di plugins.json.")
            )
        }

        val apkDir = File(context.cacheDir, "plugin_apks").apply { mkdirs() }
        val safeId = PluginManifestHelper.isSafeId(id)
        val outFile = File(apkDir, "${safeId}-${versionCode}.apk")
        val tmpFile = File(apkDir, "${safeId}-${versionCode}.apk.part")

        try {
            appLogger.log("Plugin Manager", "DOWNLOAD_START", "Mengunduh $displayName v$versionName")
            val request = Request.Builder()
                .url(downloadUrl.trim())
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("Gagal mengunduh $displayName (HTTP ${response.code}).")
                }
                val body = response.body ?: throw IllegalStateException("Isi unduhan kosong.")
                val total = if (body.contentLength() > 0L) body.contentLength() else expectedSizeBytes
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
                if (!actualSha256.equals(expectedSha256.trim(), ignoreCase = true)) {
                    runCatching { tmpFile.delete() }
                    throw SecurityException("Verifikasi SHA-256 gagal. Berkas APK $displayName dibuang demi keamanan.")
                }

                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
                // Remove older cached installers for this same module/app id
                apkDir.listFiles()?.forEach { candidate ->
                    if (candidate.isFile &&
                        candidate.name != outFile.name &&
                        candidate.name.startsWith("${safeId}-") &&
                        candidate.name.endsWith(".apk")
                    ) {
                        runCatching { candidate.delete() }
                    }
                }
            }

            onProgress(100, outFile.length(), outFile.length())
            appLogger.log(
                "Plugin Manager",
                "DOWNLOAD_OK",
                "Unduhan & SHA-256 terverifikasi: $displayName v$versionName",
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
                e.message ?: "Gagal mengunduh $displayName",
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
            throw IllegalStateException("Berkas APK tidak ditemukan.")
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

    suspend fun cleanupInstalledOrStaleApks(activeDownloadId: String? = null) = withContext(Dispatchers.IO) {
        cleanupInstalledOrStaleApks(context, activeDownloadId)
    }

    fun openVideoGrab(
        initialUrl: String? = null,
        videoOutputDir: String,
        audioOutputDir: String,
        autoRegisterGallery: Boolean,
        darkTheme: Boolean,
        callerActivity: Activity? = null,
    ): Boolean {
        val intent = Intent(WorkBenchPluginContract.ACTION_OPEN_VIDEO_GRAB).apply {
            setPackage(WorkBenchPluginContract.VIDEO_GRAB_PACKAGE_NAME)
            if (callerActivity == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (!initialUrl.isNullOrBlank()) {
                putExtra(WorkBenchPluginContract.EXTRA_INITIAL_URL, initialUrl.trim())
            }
            putExtra(WorkBenchPluginContract.EXTRA_VIDEO_OUTPUT_DIR, videoOutputDir)
            putExtra(WorkBenchPluginContract.EXTRA_AUDIO_OUTPUT_DIR, audioOutputDir)
            putExtra(WorkBenchPluginContract.EXTRA_AUTO_REGISTER_GALLERY, autoRegisterGallery)
            putExtra(WorkBenchPluginContract.EXTRA_DARK_THEME, darkTheme)
        }
        return launchPluginIntent(intent, callerActivity)
    }

    fun openHealthPlugin(
        darkTheme: Boolean,
        callerActivity: Activity? = null,
    ): Boolean {
        val intent = Intent(WorkBenchPluginContract.ACTION_OPEN_HEALTH_API).apply {
            setPackage(WorkBenchPluginContract.HEALTH_API_PACKAGE_NAME)
            if (callerActivity == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            putExtra(WorkBenchPluginContract.EXTRA_DARK_THEME, darkTheme)
        }
        return launchPluginIntent(intent, callerActivity)
    }

    fun openMediaPlugin(
        mode: String,
        videoOutputDir: String,
        autoRegisterGallery: Boolean,
        darkTheme: Boolean,
        callerActivity: Activity? = null,
    ): Boolean {
        val intent = Intent(WorkBenchPluginContract.ACTION_OPEN_MEDIA_STUDIO).apply {
            setPackage(WorkBenchPluginContract.MEDIA_PACKAGE_NAME)
            if (callerActivity == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            putExtra(WorkBenchPluginContract.EXTRA_MEDIA_MODE, mode)
            putExtra(WorkBenchPluginContract.EXTRA_VIDEO_OUTPUT_DIR, videoOutputDir)
            putExtra(WorkBenchPluginContract.EXTRA_AUTO_REGISTER_GALLERY, autoRegisterGallery)
            putExtra(WorkBenchPluginContract.EXTRA_DARK_THEME, darkTheme)
        }
        return launchPluginIntent(intent, callerActivity)
    }

    fun openNetVncPlugin(
        darkTheme: Boolean,
        callerActivity: Activity? = null,
    ): Boolean {
        val intent = Intent(WorkBenchPluginContract.ACTION_OPEN_NET_VNC).apply {
            setPackage(WorkBenchPluginContract.NET_VNC_PACKAGE_NAME)
            if (callerActivity == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            putExtra(WorkBenchPluginContract.EXTRA_DARK_THEME, darkTheme)
        }
        return launchPluginIntent(intent, callerActivity)
    }

    private fun launchPluginIntent(intent: Intent, callerActivity: Activity?): Boolean {
        return try {
            if (callerActivity != null) {
                val options = ActivityOptions.makeCustomAnimation(
                    callerActivity,
                    R.anim.plugin_slide_in_right,
                    R.anim.plugin_slide_out_left,
                ).toBundle()
                callerActivity.startActivity(intent, options)
            } else {
                context.startActivity(intent)
            }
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

    companion object {
        private const val APK_CACHE_DIR = "plugin_apks"
        private const val CORE_APK_ID = "workbench-core"
        private const val STALE_APK_MAX_AGE_MS = 24L * 60L * 60L * 1000L
        private const val STALE_PART_MAX_AGE_MS = 10L * 60L * 1000L
        private val APK_FILENAME_REGEX = Regex("""^(.+)-(\d+)\.apk$""")

        private val PLUGIN_ID_TO_PACKAGE: Map<String, String> by lazy {
            PluginManifestHelper.defaultFallbackEntries().associate { entry ->
                PluginManifestHelper.isSafeId(entry.id) to entry.packageName
            }
        }

        /**
         * Safely removes cached APK installers once installed (or superseded/stale),
         * freeing storage without breaking an in-flight PackageInstaller read.
         */
        fun cleanupInstalledOrStaleApks(context: Context, activeDownloadId: String? = null) {
            val apkDir = File(context.cacheDir, APK_CACHE_DIR)
            if (!apkDir.exists() || !apkDir.isDirectory) return
            val now = System.currentTimeMillis()
            val activeSafeId = activeDownloadId?.let { id ->
                if (id == "__workbench_core__") CORE_APK_ID else PluginManifestHelper.isSafeId(id)
            }
            val pm = context.packageManager

            apkDir.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                val name = file.name
                val ageMs = now - file.lastModified()

                if (name.endsWith(".apk.part")) {
                    val isForActive = activeSafeId != null && name.startsWith("${activeSafeId}-")
                    if (!isForActive && ageMs > STALE_PART_MAX_AGE_MS) {
                        runCatching { file.delete() }
                    }
                    return@forEach
                }

                if (!name.endsWith(".apk")) return@forEach
                val match = APK_FILENAME_REGEX.matchEntire(name)
                if (match == null) {
                    if (ageMs > STALE_APK_MAX_AGE_MS) runCatching { file.delete() }
                    return@forEach
                }

                val safeId = match.groupValues[1]
                val fileVersionCode = match.groupValues[2].toLongOrNull() ?: 0L
                val shouldDelete = when {
                    safeId == CORE_APK_ID && BuildConfig.VERSION_CODE.toLong() >= fileVersionCode -> true
                    PLUGIN_ID_TO_PACKAGE[safeId]?.let { pkg ->
                        val installedCode = installedVersionCode(pm, pkg)
                        installedCode != null && installedCode >= fileVersionCode
                    } == true -> true
                    ageMs > STALE_APK_MAX_AGE_MS && safeId != activeSafeId -> true
                    else -> false
                }
                if (shouldDelete) {
                    runCatching { file.delete() }
                }
            }
        }

        @Suppress("DEPRECATION")
        private fun installedVersionCode(pm: PackageManager, packageName: String): Long? {
            return runCatching {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    pm.getPackageInfo(packageName, 0)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    info.versionCode.toLong()
                }
            }.getOrNull()
        }
    }
}
