package com.workkit.workbench.feature.imageconverter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageConverterPlannerTest {

    @Test
    fun `detectDisplayFormat recognizes HEIC, HEIFZ, standard formats, and MIME fallback`() {
        assertEquals("HEIC", ImageConverterPlanner.detectDisplayFormat("IMG_001.heic", null))
        assertEquals("HEIFZ", ImageConverterPlanner.detectDisplayFormat("archive.HEIFZ", ""))
        assertEquals("JPG", ImageConverterPlanner.detectDisplayFormat("photo.jpeg", null))
        assertEquals("WEBP", ImageConverterPlanner.detectDisplayFormat("banner", "image/webp"))
        assertEquals("AVIF", ImageConverterPlanner.detectDisplayFormat("modern.avif", "image/avif"))
        assertEquals("IMG", ImageConverterPlanner.detectDisplayFormat("unknown", ""))
    }

    @Test
    fun `hasIsoHeifSignature validates ftyp brands accurately`() {
        val heicHeader = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'h'.code.toByte(), 'e'.code.toByte(), 'i'.code.toByte(), 'c'.code.toByte(),
        )
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
        assertTrue(ImageConverterPlanner.hasIsoHeifSignature(heicHeader))
        assertFalse(ImageConverterPlanner.hasIsoHeifSignature(pngHeader))
        assertFalse(ImageConverterPlanner.hasIsoHeifSignature(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `computeTargetDimensions handles no-resize, aspect-locked downscale, and exact size`() {
        val keepOrig = ImageConverterPlanner.computeTargetDimensions(
            4000, 3000,
            ImageConvertOptions(resizeEnabled = false),
        )
        assertEquals(ImageDimensions(4000, 3000), keepOrig)

        val locked = ImageConverterPlanner.computeTargetDimensions(
            4000, 3000,
            ImageConvertOptions(resizeEnabled = true, maintainAspectRatio = true, maxWidth = 1000),
        )
        assertEquals(ImageDimensions(1000, 750), locked)

        val noUpscale = ImageConverterPlanner.computeTargetDimensions(
            800, 600,
            ImageConvertOptions(resizeEnabled = true, maintainAspectRatio = true, maxWidth = 1920),
        )
        assertEquals(ImageDimensions(800, 600), noUpscale)

        val exact = ImageConverterPlanner.computeTargetDimensions(
            4000, 3000,
            ImageConvertOptions(resizeEnabled = true, maintainAspectRatio = false, maxWidth = 1080, maxHeight = 1920),
        )
        assertEquals(ImageDimensions(1080, 1920), exact)
    }

    @Test
    fun `passthrough applies only when format matches, quality is 100, and resize is disabled`() {
        assertTrue(
            ImageConverterPlanner.shouldPassthroughOriginal(
                "JPG",
                ImageConvertOptions(format = ImageOutputFormat.JPG, quality = 100, resizeEnabled = false),
            )
        )
        assertFalse(
            ImageConverterPlanner.shouldPassthroughOriginal(
                "HEIC",
                ImageConvertOptions(format = ImageOutputFormat.JPG, quality = 100, resizeEnabled = false),
            )
        )
        assertFalse(
            ImageConverterPlanner.shouldPassthroughOriginal(
                "JPG",
                ImageConvertOptions(format = ImageOutputFormat.JPG, quality = 85, resizeEnabled = false),
            )
        )
        assertFalse(
            ImageConverterPlanner.shouldPassthroughOriginal(
                "JPG",
                ImageConvertOptions(format = ImageOutputFormat.JPG, quality = 100, resizeEnabled = true),
            )
        )
    }

    @Test
    fun `resolvePublicSaveTarget maps PDF away from Pictures and never uses Android data`() {
        val picJpg = ImageConverterPlanner.resolvePublicSaveTarget(ImageSaveFolder.PICTURES, ImageOutputFormat.JPG)
        assertEquals("Pictures/WorkKit", picJpg.displayDir)
        assertEquals("Pictures/WorkKit/", picJpg.relativePath)
        assertNull(picJpg.fallbackNote)
        assertFalse(picJpg.displayDir.contains("Android/data"))

        val picPdf = ImageConverterPlanner.resolvePublicSaveTarget(ImageSaveFolder.PICTURES, ImageOutputFormat.PDF)
        assertEquals("Documents/WorkKit", picPdf.displayDir)
        assertEquals("Documents/WorkKit/", picPdf.relativePath)
        assertNotNull(picPdf.fallbackNote)

        val dlWebp = ImageConverterPlanner.resolvePublicSaveTarget(ImageSaveFolder.DOWNLOAD, ImageOutputFormat.WEBP)
        assertEquals("Download/WorkKit", dlWebp.displayDir)
    }

    @Test
    fun `buildOutputFilename and savings percent behave accurately`() {
        assertEquals("foto_liburan.webp", ImageConverterPlanner.buildOutputFilename("foto_liburan.heic", ImageOutputFormat.WEBP))
        assertEquals(
            "WorkBench_Gabungan_4_Gambar.pdf",
            ImageConverterPlanner.buildOutputFilename("a.png", ImageOutputFormat.PDF, combinedCount = 4),
        )
        assertEquals(50, ImageConverterPlanner.computeSavingsPercent(1_000_000L, 500_000L))
        assertEquals(-20, ImageConverterPlanner.computeSavingsPercent(1_000_000L, 1_200_000L))
        assertEquals("2.00 MB", ImageConverterPlanner.formatBytes(2L * 1_048_576L))
    }
}
