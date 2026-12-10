package com.keyif.tv.domain.player

import com.keyif.tv.cloudstream.MatchConfidence
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.lagradost.cloudstream3.Qualities

data class PlaybackQualityRange(
    val minQuality: Int,
    val maxQuality: Int
) {
    val formattedRange: String
        get() = "${PlaybackQualityFilter.formatQualityLabel(minQuality)} – ${PlaybackQualityFilter.formatQualityLabel(maxQuality)}"
}

/**
 * Centralized inclusive playback quality filter and candidate ranking policy
 * shared across Settings, SourceSelectionScreen, and automatic player discovery.
 */
object PlaybackQualityFilter {

    const val DEFAULT_MIN_QUALITY = 360
    const val DEFAULT_MAX_QUALITY = 2160
    const val UNKNOWN_QUALITY_VALUE = 400 // Qualities.Unknown.value

    /**
     * Ordered descending for settings selection UI (4K -> 360p).
     */
    val SUPPORTED_QUALITY_LEVELS_DESC: List<Int> = listOf(
        Qualities.P2160.value,
        Qualities.P1440.value,
        Qualities.P1080.value,
        Qualities.P720.value,
        Qualities.P480.value,
        Qualities.P360.value
    )

    val SUPPORTED_QUALITY_LEVELS_ASC: List<Int> = SUPPORTED_QUALITY_LEVELS_DESC.reversed()

    fun formatQualityLabel(quality: Int): String = when (quality) {
        Qualities.P2160.value -> "4K (2160p)"
        Qualities.P1440.value -> "1440p"
        Qualities.P1080.value -> "1080p"
        Qualities.P720.value -> "720p"
        Qualities.P480.value -> "480p"
        Qualities.P360.value -> "360p"
        else -> "${quality}p"
    }

    fun formatShortQualityLabel(quality: Int): String = when (quality) {
        Qualities.P2160.value -> "2160p"
        Qualities.P1440.value -> "1440p"
        Qualities.P1080.value -> "1080p"
        Qualities.P720.value -> "720p"
        Qualities.P480.value -> "480p"
        Qualities.P360.value -> "360p"
        else -> "${quality}p"
    }

    fun snapToSupportedQuality(rawQuality: Int, fallback: Int): Int {
        if (rawQuality in SUPPORTED_QUALITY_LEVELS_ASC) return rawQuality
        return SUPPORTED_QUALITY_LEVELS_ASC.minByOrNull { kotlin.math.abs(it - rawQuality) } ?: fallback
    }

    fun normalizeRange(minQuality: Int, maxQuality: Int): PlaybackQualityRange {
        val safeMin = snapToSupportedQuality(minQuality, DEFAULT_MIN_QUALITY)
        val safeMax = snapToSupportedQuality(maxQuality, DEFAULT_MAX_QUALITY)
        return if (safeMin <= safeMax) {
            PlaybackQualityRange(minQuality = safeMin, maxQuality = safeMax)
        } else {
            PlaybackQualityRange(minQuality = safeMax, maxQuality = safeMax)
        }
    }

    fun adjustForMinChange(currentMaxQuality: Int, newMinQuality: Int): PlaybackQualityRange {
        val safeMin = snapToSupportedQuality(newMinQuality, DEFAULT_MIN_QUALITY)
        val safeMax = snapToSupportedQuality(currentMaxQuality, DEFAULT_MAX_QUALITY)
        return if (safeMin > safeMax) {
            PlaybackQualityRange(minQuality = safeMin, maxQuality = safeMin)
        } else {
            PlaybackQualityRange(minQuality = safeMin, maxQuality = safeMax)
        }
    }

    fun adjustForMaxChange(currentMinQuality: Int, newMaxQuality: Int): PlaybackQualityRange {
        val safeMin = snapToSupportedQuality(currentMinQuality, DEFAULT_MIN_QUALITY)
        val safeMax = snapToSupportedQuality(newMaxQuality, DEFAULT_MAX_QUALITY)
        return if (safeMax < safeMin) {
            PlaybackQualityRange(minQuality = safeMax, maxQuality = safeMax)
        } else {
            PlaybackQualityRange(minQuality = safeMin, maxQuality = safeMax)
        }
    }

    fun isKnownQuality(link: ResolvedCloudStreamLink): Boolean {
        if (link.quality <= 0) return false
        if (link.quality == UNKNOWN_QUALITY_VALUE) return false
        if (link.qualityLabel.equals("Oto", ignoreCase = true)) return false
        return true
    }

    fun matchesQualityRange(
        link: ResolvedCloudStreamLink,
        minQuality: Int,
        maxQuality: Int
    ): Boolean {
        if (!isKnownQuality(link)) return false
        val range = normalizeRange(minQuality, maxQuality)
        return link.quality in range.minQuality..range.maxQuality
    }

    fun isHttpStreamUrl(url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        return clean.startsWith("https://", ignoreCase = true) ||
            clean.startsWith("http://", ignoreCase = true)
    }

    /**
     * Filters links for manual CloudStream source listing without silently exceeding user bounds.
     */
    fun filterManualLinks(
        links: List<ResolvedCloudStreamLink>,
        minQuality: Int,
        maxQuality: Int
    ): List<ResolvedCloudStreamLink> {
        val range = normalizeRange(minQuality, maxQuality)
        return links.filter { link ->
            isHttpStreamUrl(link.url) && matchesQualityRange(link, range.minQuality, range.maxQuality)
        }
    }

    /**
     * Filters and ranks links for automatic playback:
     * - non-empty HTTP/HTTPS direct stream URL
     * - known numeric quality strictly within [minQuality, maxQuality]
     * - highest quality first within the provider's valid links
     */
    fun filterAndRankAutoLinks(
        links: List<ResolvedCloudStreamLink>,
        minQuality: Int,
        maxQuality: Int
    ): List<ResolvedCloudStreamLink> {
        val range = normalizeRange(minQuality, maxQuality)
        return links
            .filter { link ->
                link.isDirectStream &&
                    isHttpStreamUrl(link.url) &&
                    matchesQualityRange(link, range.minQuality, range.maxQuality)
            }
            .sortedByDescending { it.quality }
    }

    /**
     * Ranks confident search candidates for automatic playback.
     * AMBIGUOUS candidates are excluded from automatic playback to prevent wrong content playback.
     */
    fun rankAutoPlayCandidates(candidates: List<ProviderSearchResult>): List<ProviderSearchResult> {
        return candidates
            .asSequence()
            .filter { it.matchConfidence != MatchConfidence.AMBIGUOUS && it.url.isNotBlank() }
            .distinctBy { it.stableKey }
            .sortedWith(
                compareBy<ProviderSearchResult> { confidencePriority(it.matchConfidence) }
                    .thenByDescending { it.matchScore }
                    .thenBy { it.providerName }
            )
            .toList()
    }

    private fun confidencePriority(confidence: MatchConfidence): Int = when (confidence) {
        MatchConfidence.EXACT -> 0
        MatchConfidence.HIGH -> 1
        MatchConfidence.CANDIDATE -> 2
        MatchConfidence.AMBIGUOUS -> 3
    }
}
