package com.keyif.tv.ui.player

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Capability detector + bounded LRU frame preview extractor for progressive, seekable, non-DRM streams.
 * Safely returns false/null on HLS, DASH, DRM, or WebView sources so no broken preview is displayed.
 */
object PlayerSeekPreviewSupport {

    fun isFramePreviewSupported(link: ResolvedCloudStreamLink?): Boolean {
        if (link == null) return false
        if (!link.isDirectStream) return false
        if (link.drmConfig != null) return false
        val urlLower = link.url.trim().lowercase(Locale.ROOT)
        val typeLower = link.streamTypeName.trim().lowercase(Locale.ROOT)
        if (urlLower.isBlank()) return false
        if (urlLower.contains(".m3u8") || typeLower.contains("hls")) return false
        if (urlLower.contains(".mpd") || typeLower.contains("dash")) return false
        if (!(urlLower.startsWith("http://") || urlLower.startsWith("https://") || urlLower.startsWith("file://"))) {
            return false
        }
        return true
    }

    /**
     * Rounds scrub timestamp to a 2-second bucket so repeated D-pad seeks reuse cached thumbnails.
     */
    fun bucketPositionMs(positionMs: Long): Long {
        val safe = positionMs.coerceAtLeast(0L)
        return (safe / 2_000L) * 2_000L
    }
}

class PlayerSeekPreviewCache(
    private val maxEntries: Int = 20
) {
    private val cache = object : LinkedHashMap<Long, Bitmap>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Bitmap>?): Boolean {
            val shouldRemove = size > maxEntries
            if (shouldRemove) {
                eldest?.value?.let { bmp ->
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            return shouldRemove
        }
    }

    @Synchronized
    fun get(bucketMs: Long): Bitmap? {
        val bmp = cache[bucketMs] ?: return null
        return if (bmp.isRecycled) {
            cache.remove(bucketMs)
            null
        } else {
            bmp
        }
    }

    @Synchronized
    fun put(bucketMs: Long, bitmap: Bitmap) {
        cache[bucketMs] = bitmap
    }

    @Synchronized
    fun clear() {
        cache.values.forEach { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        cache.clear()
    }

    suspend fun extractFrame(
        url: String,
        headers: Map<String, String>,
        targetPositionMs: Long
    ): Bitmap? = withContext(Dispatchers.IO) {
        val bucketMs = PlayerSeekPreviewSupport.bucketPositionMs(targetPositionMs)
        get(bucketMs)?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        try {
            if (url.startsWith("file://")) {
                retriever.setDataSource(url.removePrefix("file://"))
            } else {
                retriever.setDataSource(url, headers)
            }
            val timeUs = bucketMs * 1_000L
            val rawFrame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    224,
                    126
                )
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            if (rawFrame != null) {
                put(bucketMs, rawFrame)
            }
            rawFrame
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
