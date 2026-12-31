package com.workkit.workbench.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginManifestHelperTest {

    private val validSha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    @Test
    fun parseManifest_filtersInvalidEntriesAndKeepsValid() {
        val raw = """
            {
              "schemaVersion": 2,
              "updatedAt": "2026-12-31 01:00 UTC",
              "unknownFutureField": true,
              "coreApp": {
                "versionName": "2.0.0-native+10",
                "versionCode": 20000010,
                "downloadUrl": "https://github.com/user/WorkKit/releases/download/latest/WorkBench-release.apk",
                "sizeBytes": 62914560,
                "sha256": "$validSha"
              },
              "plugins": [
                {
                  "id": "videograb",
                  "name": "Video Grab",
                  "packageName": "com.workkit.workbench.plugin.videograb",
                  "versionName": "1.0.5",
                  "versionCode": 21050000,
                  "downloadUrl": "https://github.com/user/WorkKit/releases/download/latest/WorkBench-VideoGrab-release.apk",
                  "sizeBytes": 41943040,
                  "sha256": "$validSha",
                  "minCoreVersionCode": 1
                },
                {
                  "id": "",
                  "name": "Broken",
                  "packageName": "com.example.broken",
                  "versionName": "0.0.1",
                  "versionCode": 0,
                  "downloadUrl": "",
                  "sha256": ""
                }
              ]
            }
        """.trimIndent()

        val result = PluginManifestHelper.parseManifest(raw)
        assertTrue(result.isSuccess)
        val manifest = result.getOrThrow()
        assertEquals(1, manifest.plugins.size)
        assertEquals("videograb", manifest.plugins.first().id)
        assertEquals(21050000L, manifest.plugins.first().versionCode)
        assertEquals(20000010L, manifest.coreApp?.versionCode)
        assertEquals(
            CoreUpdateStatus.UNKNOWN,
            PluginManifestHelper.computeCoreUpdateStatus(null, 20000005L)
        )
        assertEquals(
            CoreUpdateStatus.UPDATE_AVAILABLE,
            PluginManifestHelper.computeCoreUpdateStatus(manifest.coreApp, 20000005L)
        )
        assertEquals(
            CoreUpdateStatus.UP_TO_DATE,
            PluginManifestHelper.computeCoreUpdateStatus(manifest.coreApp, 20000010L)
        )
    }

    @Test
    fun validateDownloadUrl_requiresHttpsAndApkSuffix() {
        assertTrue(
            PluginManifestHelper.validateDownloadUrl(
                "https://github.com/user/WorkKit/releases/download/latest/WorkBench-VideoGrab-release.apk"
            )
        )
        assertFalse(
            PluginManifestHelper.validateDownloadUrl(
                "http://github.com/user/WorkKit/releases/download/latest/WorkBench-VideoGrab-release.apk"
            )
        )
        assertFalse(
            PluginManifestHelper.validateDownloadUrl(
                "https://github.com/user/WorkKit/releases/download/latest/plugin.zip"
            )
        )
        assertFalse(PluginManifestHelper.validateDownloadUrl("   "))
    }

    @Test
    fun normalizeManifestUrl_supportsRepoSlugAndGithubUrl() {
        assertEquals(
            "https://github.com/owner/WorkKit/releases/download/latest/plugins.json",
            PluginManifestHelper.normalizeManifestUrl("owner/WorkKit")
        )
        assertEquals(
            "https://github.com/owner/WorkKit/releases/download/latest/plugins.json",
            PluginManifestHelper.normalizeManifestUrl("https://github.com/owner/WorkKit/")
        )
        assertEquals(
            "https://example.com/custom/plugins.json",
            PluginManifestHelper.normalizeManifestUrl("https://example.com/custom/plugins.json")
        )
        assertNull(PluginManifestHelper.normalizeManifestUrl("http://example.com/plugins.json"))
        assertNull(PluginManifestHelper.normalizeManifestUrl("not a url"))
    }

    @Test
    fun computeInstallStatus_coversAllStates() {
        val entry = RemotePluginEntry(
            id = "videograb",
            name = "Video Grab",
            packageName = WorkBenchPluginContract.VIDEO_GRAB_PACKAGE_NAME,
            versionName = "1.0.10",
            versionCode = 20000010L,
            downloadUrl = "https://github.com/owner/WorkKit/releases/download/latest/WorkBench-VideoGrab-release.apk",
            sha256 = validSha,
            minCoreVersionCode = 100,
        )

        assertEquals(
            PluginInstallStatus.INCOMPATIBLE,
            PluginManifestHelper.computeInstallStatus(entry, installed = null, coreVersionCode = 99)
        )
        assertEquals(
            PluginInstallStatus.NOT_INSTALLED,
            PluginManifestHelper.computeInstallStatus(entry, installed = null, coreVersionCode = 100)
        )
        assertEquals(
            PluginInstallStatus.UPDATE_AVAILABLE,
            PluginManifestHelper.computeInstallStatus(
                entry,
                installed = InstalledPluginInfo(entry.packageName, "1.0.5", 20000005L),
                coreVersionCode = 100,
            )
        )
        assertEquals(
            PluginInstallStatus.INSTALLED,
            PluginManifestHelper.computeInstallStatus(
                entry,
                installed = InstalledPluginInfo(entry.packageName, "1.0.10", 20000010L),
                coreVersionCode = 100,
            )
        )
    }

    @Test
    fun isValidSha256Hex_and_isSafeId_and_formatBytes() {
        assertTrue(PluginManifestHelper.isValidSha256Hex(validSha))
        assertTrue(PluginManifestHelper.isValidSha256Hex(validSha.uppercase()))
        assertFalse(PluginManifestHelper.isValidSha256Hex("abc123"))
        assertEquals("video_grab_2", PluginManifestHelper.isSafeId("Video/Grab 2"))
        assertEquals("plugin", PluginManifestHelper.isSafeId(""))
        assertEquals("", PluginManifestHelper.formatBytes(0L))
        assertEquals("512 B", PluginManifestHelper.formatBytes(512L))
        assertEquals("4.0 MB", PluginManifestHelper.formatBytes(4L * 1024L * 1024L))
    }

    @Test
    fun defaultFallbackEntries_and_toggleableBuiltins_matchCurrentSplit() {
        val ids = PluginManifestHelper.defaultFallbackEntries().map { it.id }
        assertEquals(
            listOf(
                WorkBenchPluginContract.VIDEO_GRAB_PLUGIN_ID,
                WorkBenchPluginContract.HEALTH_API_PLUGIN_ID,
                WorkBenchPluginContract.MEDIA_PLUGIN_ID,
                WorkBenchPluginContract.NET_VNC_PLUGIN_ID,
            ),
            ids,
        )
        assertEquals(
            listOf(
                ToolId.IMAGE_CONVERTER,
                ToolId.DOWNLOAD_MANAGER,
            ),
            WorkBenchPluginContract.TOGGLEABLE_BUILTIN_MODULES,
        )
    }
}
