@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.keyif.tv.domain.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import com.keyif.tv.cloudstream.MatchConfidence
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import com.keyif.tv.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerTrackAndSyncTest {

    @Test
    fun `SubtitleCueTimeline handles +250 ms delay, -250 ms advance, reset to 0 ms, and open-ended cues`() {
        val timeline = SubtitleCueTimeline()
        val cue1 = Cue.Builder().setText("Birinci replik").build()
        val cue2 = Cue.Builder().setText("İkinci replik").build()

        // Cue 1: 10.0s .. 12.0s; Cue 2: open-ended starting 15.0s; empty cue clears at 17.0s
        timeline.addCues(startTimeUs = 10_000_000L, durationUs = 2_000_000L, cues = listOf(cue1))
        timeline.addCues(startTimeUs = 15_000_000L, durationUs = C.TIME_UNSET, cues = listOf(cue2))
        timeline.addCues(startTimeUs = 17_000_000L, durationUs = 0L, cues = emptyList())

        // Baseline (0 ms): cue1 active at 10.1s
        assertEquals(listOf("Birinci replik"), timeline.cuesAt(10_100_000L - 0L).map { it.text.toString() })

        // Delayed (+500 ms -> effective = pos - 500_000): at 10.1s, effective = 9.6s (not yet shown!)
        assertTrue(timeline.cuesAt(10_100_000L - 500_000L).isEmpty())
        // At 10.6s with +500 ms offset, effective = 10.1s (now shown!)
        assertEquals(listOf("Birinci replik"), timeline.cuesAt(10_600_000L - 500_000L).map { it.text.toString() })

        // Early (-250 ms -> effective = pos + 250_000): at 9.8s, effective = 10.05s (already shown!)
        assertEquals(listOf("Birinci replik"), timeline.cuesAt(9_800_000L - (-250_000L)).map { it.text.toString() })

        // Open-ended cue2 runs from 15.0s until empty cue closed it at 17.0s
        assertEquals(listOf("İkinci replik"), timeline.cuesAt(16_000_000L).map { it.text.toString() })
        assertTrue(timeline.cuesAt(17_000_000L).isEmpty())

        // Reset to 0 ms immediately restores original boundary
        assertTrue(timeline.cuesAt(9_800_000L - 0L).isEmpty())
        assertEquals(listOf("Birinci replik"), timeline.cuesAt(10_100_000L - 0L).map { it.text.toString() })
    }

    @Test
    fun `Media3TrackInspector separates audio languages without link-language leakage and distinguishes external vs embedded subtitles`() {
        val audioGroup = Tracks.Group(
            TrackGroup(
                "aud",
                Format.Builder()
                    .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
                    .setLanguage("tr")
                    .setChannelCount(6)
                    .build(),
                Format.Builder()
                    .setSampleMimeType(MimeTypes.AUDIO_AAC)
                    .setLanguage("en")
                    .setChannelCount(2)
                    .build(),
                Format.Builder()
                    .setSampleMimeType(MimeTypes.AUDIO_OPUS)
                    .setLanguage("und")
                    .setChannelCount(2)
                    .build()
            ),
            true,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED, C.FORMAT_HANDLED),
            booleanArrayOf(true, false, false)
        )

        val externalTracks = listOf(
            ResolvedSubtitleTrack(
                url = "https://sub.example.com/tr.srt",
                language = "tr",
                label = "Türkçe",
                mimeType = MimeTypes.APPLICATION_SUBRIP,
                isSupported = true
            ),
            ResolvedSubtitleTrack(
                url = "https://sub.example.com/bad.sub",
                language = "de",
                label = "Almanca",
                mimeType = "application/octet-stream",
                isSupported = false,
                unsupportedReason = "Desteklenmeyen altyazı formatı (.SUB)"
            )
        )

        val supportedExternal = externalTracks.filter { it.isSupported }
        val textGroup = Tracks.Group(
            TrackGroup(
                "txt",
                Format.Builder()
                    .setId("cs_ext_0")
                    .setSampleMimeType(MimeTypes.APPLICATION_SUBRIP)
                    .setLanguage("tr")
                    .setLabel("Türkçe")
                    .build(),
                Format.Builder()
                    .setId("emb_0")
                    .setSampleMimeType(MimeTypes.TEXT_VTT)
                    .setLanguage("en")
                    .setLabel("CC")
                    .build()
            ),
            true,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED),
            booleanArrayOf(true, false)
        )

        val tracks = Tracks(listOf(audioGroup, textGroup))
        val state = Media3TrackInspector.buildTrackState(
            tracks = tracks,
            subtitlesDisabledByUser = false,
            supportedExternalSubtitles = supportedExternal,
            allExternalSubtitles = externalTracks,
            subtitleErrorsByUrl = emptyMap(),
            subtitleDecodeError = null,
            isPlaying = true,
            subtitleOffsetMs = 250L
        )

        assertTrue(state.hasMultipleAudioTracks)
        assertEquals(3, state.audioTracks.size)
        assertEquals("Türkçe", state.audioTracks[0].displayName)
        assertEquals("5.1 · E-AC-3", state.audioTracks[0].detailSummary)
        assertTrue(state.audioTracks[0].isSelected)

        assertEquals("İngilizce", state.audioTracks[1].displayName)
        assertEquals("Stereo · AAC", state.audioTracks[1].detailSummary)

        assertEquals("Bilinmeyen Dil", state.audioTracks[2].displayName)
        assertEquals("Stereo · Opus", state.audioTracks[2].detailSummary)

        assertEquals(3, state.subtitleTracks.size)
        assertEquals(SubtitleSourceType.EXTERNAL_CLOUDSTREAM, state.subtitleTracks[0].sourceType)
        assertTrue(state.subtitleTracks[0].isSupported)
        assertTrue(state.subtitleTracks[0].isSelected)

        assertEquals(SubtitleSourceType.EMBEDDED_STREAM, state.subtitleTracks[1].sourceType)
        assertTrue(state.subtitleTracks[1].isSupported)
        assertEquals("İngilizce (CC)", state.subtitleTracks[1].displayName)

        assertEquals(SubtitleSourceType.EXTERNAL_CLOUDSTREAM, state.subtitleTracks[2].sourceType)
        assertFalse(state.subtitleTracks[2].isSupported)
        assertEquals("Desteklenmeyen altyazı formatı (.SUB)", state.subtitleTracks[2].unsupportedReason)
        assertEquals(250L, state.subtitleOffsetMs)
    }

    @Test
    fun `Media3TrackInspector hides multi-audio flag for single track and handles no-subtitle stream`() {
        val singleAudio = Tracks.Group(
            TrackGroup(
                "aud",
                Format.Builder()
                    .setSampleMimeType(MimeTypes.AUDIO_AAC)
                    .setLanguage(null)
                    .setChannelCount(2)
                    .build()
            ),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(true)
        )
        val state = Media3TrackInspector.buildTrackState(
            tracks = Tracks(listOf(singleAudio)),
            subtitlesDisabledByUser = false,
            supportedExternalSubtitles = emptyList(),
            allExternalSubtitles = emptyList(),
            subtitleErrorsByUrl = emptyMap(),
            subtitleDecodeError = null,
            isPlaying = false,
            subtitleOffsetMs = 0L
        )

        assertFalse(state.hasMultipleAudioTracks)
        assertEquals(1, state.audioTracks.size)
        assertEquals("Bilinmeyen Dil", state.audioTracks.first().displayName)
        assertTrue(state.subtitleTracks.isEmpty())
        assertFalse(state.hasSupportedSubtitles)
        assertFalse(state.isPlaying)
    }

    @Test
    fun `PlayerAutoHidePolicy enforces 4 second timer only while playing with no open menu or error`() {
        assertEquals(4_000L, PlayerAutoHidePolicy.AUTO_HIDE_DELAY_MS)
        assertEquals(250L, PlayerAutoHidePolicy.SUBTITLE_SYNC_STEP_MS)

        assertTrue(
            PlayerAutoHidePolicy.shouldScheduleAutoHide(
                controlsVisible = true,
                activeMenuOpen = false,
                hasError = false,
                isPlaying = true
            )
        )
        assertFalse(
            PlayerAutoHidePolicy.shouldScheduleAutoHide(
                controlsVisible = true,
                activeMenuOpen = false,
                hasError = false,
                isPlaying = false
            )
        )
        assertFalse(
            PlayerAutoHidePolicy.shouldScheduleAutoHide(
                controlsVisible = true,
                activeMenuOpen = true,
                hasError = false,
                isPlaying = true
            )
        )
        assertFalse(
            PlayerAutoHidePolicy.shouldScheduleAutoHide(
                controlsVisible = true,
                activeMenuOpen = false,
                hasError = true,
                isPlaying = true
            )
        )
        assertEquals("-250 ms", PlayerAutoHidePolicy.formatOffsetMs(-250L))
        assertEquals("0 ms", PlayerAutoHidePolicy.formatOffsetMs(0L))
        assertEquals("+500 ms", PlayerAutoHidePolicy.formatOffsetMs(500L))
    }

    @Test
    fun `PlaybackSessionStore keeps providerCandidates and updates links in-place for provider switching`() {
        val store = PlaybackSessionStore()
        val c1 = ProviderSearchResult(
            providerId = "P1",
            providerName = "Provider One",
            providerLang = "tr",
            title = "Sample",
            url = "https://p1.example.com/item",
            matchConfidence = MatchConfidence.EXACT
        )
        val c2 = ProviderSearchResult(
            providerId = "P2",
            providerName = "Provider Two",
            providerLang = "en",
            title = "Sample",
            url = "https://p2.example.com/item",
            matchConfidence = MatchConfidence.HIGH
        )
        val link1 = ResolvedCloudStreamLink(
            id = "l1",
            providerId = "P1",
            providerName = "Provider One",
            sourceName = "CDN1",
            label = "1080p",
            url = "https://cdn1.example.com/master.m3u8"
        )
        val link2 = ResolvedCloudStreamLink(
            id = "l2",
            providerId = "P2",
            providerName = "Provider Two",
            sourceName = "CDN2",
            label = "720p",
            url = "https://cdn2.example.com/master.m3u8"
        )

        val session = store.createSession(
            mediaId = 42,
            mediaType = MediaType.TV,
            season = 1,
            episode = 3,
            providerName = "Provider One",
            loadedTitle = "Sample",
            links = listOf(link1),
            providerCandidates = listOf(c1, c2)
        )
        assertEquals(2, session.providerCandidates.size)

        val updated = store.updateSessionLinks(
            sessionId = session.sessionId,
            providerName = "Provider Two",
            loadedTitle = "Sample",
            links = listOf(link2),
            selectedIndex = 0
        )
        assertEquals("Provider Two", updated?.providerName)
        assertEquals("https://cdn2.example.com/master.m3u8", updated?.activeLink?.url)
        assertEquals(2, updated?.providerCandidates?.size)
    }
}
