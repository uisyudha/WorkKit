package com.workkit.workbench.feature.downloads

data class ByteRangeSegment(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
) {
    val lengthBytes: Long
        get() = (endByte - startByte + 1L).coerceAtLeast(0L)
}

/**
 * Pure-Kotlin planner that splits HTTP Range-capable downloads into 1..6 parallel segments.
 */
object DownloadSegmentPlanner {
    const val MIN_THREADS = 1
    const val MAX_THREADS = 6
    const val MIN_MULTITHREAD_FILE_BYTES = 1_048_576L // 1 MB
    const val MIN_CHUNK_BYTES = 262_144L // 256 KB

    fun clampThreads(requested: Int): Int = requested.coerceIn(MIN_THREADS, MAX_THREADS)

    fun shouldUseSegmented(
        totalBytes: Long,
        supportsRange: Boolean,
        requestedThreads: Int,
    ): Boolean {
        return supportsRange &&
            totalBytes >= MIN_MULTITHREAD_FILE_BYTES &&
            clampThreads(requestedThreads) > 1
    }

    fun computeSegments(
        totalBytes: Long,
        requestedThreads: Int,
        minChunkBytes: Long = MIN_CHUNK_BYTES,
    ): List<ByteRangeSegment> {
        if (totalBytes <= 0L) return emptyList()
        val safeThreads = clampThreads(requestedThreads)
        val maxByChunkSize = (totalBytes / minChunkBytes.coerceAtLeast(1L)).toInt().coerceAtLeast(1)
        val count = safeThreads.coerceAtMost(maxByChunkSize).coerceAtLeast(1)

        if (count == 1) {
            return listOf(ByteRangeSegment(index = 0, startByte = 0L, endByte = totalBytes - 1L))
        }

        val chunkSize = totalBytes / count
        return (0 until count).map { idx ->
            val start = idx * chunkSize
            val end = if (idx == count - 1) totalBytes - 1L else start + chunkSize - 1L
            ByteRangeSegment(index = idx, startByte = start, endByte = end)
        }
    }

    fun computeCombinedProgress(downloadedBytes: Long, totalBytes: Long): Int {
        if (totalBytes <= 0L) return 0
        return ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
    }
}
