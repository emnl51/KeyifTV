package com.keyif.tv.domain.player

import com.keyif.tv.cloudstream.MatchConfidence
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackQualityFilterTest {

    private fun link(
        id: String,
        quality: Int,
        qualityLabel: String = if (quality == 2160) "4K (2160p)" else "${quality}p",
        url: String = "https://cdn.example.com/$id.m3u8",
        isDirectStream: Boolean = true
    ) = ResolvedCloudStreamLink(
        id = id,
        providerId = "P1",
        providerName = "P1",
        sourceName = "CDN-$id",
        label = "Source $id",
        url = url,
        quality = quality,
        qualityLabel = qualityLabel,
        streamTypeName = if (isDirectStream) "HLS (M3U8)" else "Harici Sayfa",
        isDirectStream = isDirectStream
    )

    private fun candidate(
        providerId: String,
        confidence: MatchConfidence,
        score: Int
    ) = ProviderSearchResult(
        providerId = providerId,
        providerName = providerId,
        providerLang = "tr",
        title = "Example",
        url = "https://ex.com/$providerId",
        year = 2024,
        tvTypeName = "Movie",
        matchScore = score,
        matchConfidence = confidence,
        matchReason = "Test"
    )

    @Test
    fun `normalizeRange and adjustment helpers prevent min greater than max`() {
        val inverted = PlaybackQualityFilter.normalizeRange(minQuality = 1440, maxQuality = 720)
        assertEquals(720, inverted.minQuality)
        assertEquals(720, inverted.maxQuality)

        val minMovedAboveMax = PlaybackQualityFilter.adjustForMinChange(currentMaxQuality = 720, newMinQuality = 1080)
        assertEquals(1080, minMovedAboveMax.minQuality)
        assertEquals(1080, minMovedAboveMax.maxQuality)

        val maxMovedBelowMin = PlaybackQualityFilter.adjustForMaxChange(currentMinQuality = 1080, newMaxQuality = 480)
        assertEquals(480, maxMovedBelowMin.minQuality)
        assertEquals(480, maxMovedBelowMin.maxQuality)
    }

    @Test
    fun `isKnownQuality rejects unknown 400 and Oto values while accepting standard resolutions`() {
        assertFalse(PlaybackQualityFilter.isKnownQuality(link("q0", 0, "0p")))
        assertFalse(PlaybackQualityFilter.isKnownQuality(link("qneg", -1, "Oto")))
        assertFalse(PlaybackQualityFilter.isKnownQuality(link("q400", 400, "400p")))
        assertFalse(PlaybackQualityFilter.isKnownQuality(link("q400_oto", 400, "Oto")))
        assertFalse(PlaybackQualityFilter.isKnownQuality(link("q720_oto", 720, "Oto")))

        assertTrue(PlaybackQualityFilter.isKnownQuality(link("q360", 360, "360p")))
        assertTrue(PlaybackQualityFilter.isKnownQuality(link("q480", 480, "480p")))
        assertTrue(PlaybackQualityFilter.isKnownQuality(link("q720", 720, "720p")))
        assertTrue(PlaybackQualityFilter.isKnownQuality(link("q1080", 1080, "1080p")))
        assertTrue(PlaybackQualityFilter.isKnownQuality(link("q1440", 1440, "1440p")))
        assertTrue(PlaybackQualityFilter.isKnownQuality(link("q2160", 2160, "4K (2160p)")))
    }

    @Test
    fun `filterAndRankAutoLinks enforces inclusive range, direct stream, http url, and descending quality order`() {
        val links = listOf(
            link("uhd", 2160),
            link("fhd", 1080),
            link("hd", 720),
            link("sd", 480),
            link("unknown", 400, qualityLabel = "Oto"),
            link("non_direct", 1080, isDirectStream = false),
            link("blank", 1080, url = "  "),
            link("non_http", 1080, url = "magnet:?xt=urn:btih:1234")
        )

        val filtered = PlaybackQualityFilter.filterAndRankAutoLinks(
            links = links,
            minQuality = 720,
            maxQuality = 1080
        )

        assertEquals(listOf("fhd", "hd"), filtered.map { it.id })
    }

    @Test
    fun `filterManualLinks keeps direct and non-direct valid quality links within inclusive range`() {
        val links = listOf(
            link("uhd", 2160),
            link("fhd_embed", 1080, isDirectStream = false),
            link("hd", 720),
            link("sd", 360),
            link("unknown", 400, qualityLabel = "Oto")
        )

        val filtered = PlaybackQualityFilter.filterManualLinks(
            links = links,
            minQuality = 720,
            maxQuality = 1080
        )

        assertEquals(listOf("fhd_embed", "hd"), filtered.map { it.id })
    }

    @Test
    fun `rankAutoPlayCandidates excludes ambiguous matches and sorts EXACT before HIGH before CANDIDATE`() {
        val ranked = PlaybackQualityFilter.rankAutoPlayCandidates(
            listOf(
                candidate("AmbiguousHighScore", MatchConfidence.AMBIGUOUS, 120),
                candidate("Cand90", MatchConfidence.CANDIDATE, 90),
                candidate("High85", MatchConfidence.HIGH, 85),
                candidate("Exact95", MatchConfidence.EXACT, 95),
                candidate("Exact110", MatchConfidence.EXACT, 110)
            )
        )

        assertEquals(
            listOf("Exact110", "Exact95", "High85", "Cand90"),
            ranked.map { it.providerId }
        )
    }
}
