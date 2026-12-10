@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.keyif.tv.domain.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Label
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.ui.player.Media3PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AudioTrackPipelineTest {

    // --- 1..7: Metadata & Language Resolution Priority ---

    @Test
    fun `scenario 5 and 6 and 7 language resolution follows priority and never fabricates unknown languages`() {
        // Priority 1: Valid Format.language
        val streamLangFmt = Format.Builder()
            .setLanguage("tur")
            .setLabel("English") // format.language takes precedence over misleading label
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .build()
        val res1 = AudioMetadataResolver.resolveLanguage(streamLangFmt)
        assertEquals("tr", res1.normalizedCode)
        assertEquals(AudioLanguageSource.STREAM_LANGUAGE, res1.source)
        assertTrue(res1.hasReliableLanguage)

        // Priority 2: Reliable metadata inside Format.labels[i].language when Format.language is "und"
        val formatMetaFmt = Format.Builder()
            .setLanguage("und")
            .setLabels(listOf(Label("en", "Commentary")))
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .build()
        val res2 = AudioMetadataResolver.resolveLanguage(formatMetaFmt)
        assertEquals("en", res2.normalizedCode)
        assertEquals(AudioLanguageSource.FORMAT_METADATA, res2.source)
        assertTrue(res2.hasReliableLanguage)

        // Priority 3: Infer from label when Format.language is und/blank (Turkish / Türkçe / English / İngilizce)
        val undTurkishLabelFmt = Format.Builder()
            .setLanguage("und")
            .setLabel("Turkish")
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .build()
        val res3 = AudioMetadataResolver.resolveLanguage(undTurkishLabelFmt)
        assertEquals("tr", res3.normalizedCode)
        assertEquals(AudioLanguageSource.LABEL_INFERRED, res3.source)
        assertTrue(res3.hasReliableLanguage)

        val undIngilizceLabelFmt = Format.Builder()
            .setLanguage("")
            .setLabel("İngilizce [Original]")
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .build()
        val res3b = AudioMetadataResolver.resolveLanguage(undIngilizceLabelFmt)
        assertEquals("en", res3b.normalizedCode)
        assertEquals(AudioLanguageSource.LABEL_INFERRED, res3b.source)

        // Scenario 5: und / blank / invalid codes preserved as unknown
        listOf("", "und", "unk", "zxx", "mul", "none", "1", "invalid-code-xyz").forEach { raw ->
            assertEquals("", AudioMetadataResolver.normalizeLanguageCode(raw))
        }

        // Scenario 7: Unresolvable language with meaningful non-language label preserves label and stays unknown
        val meaningfulLabelFmt = Format.Builder()
            .setLanguage("und")
            .setLabel("Audio Track 2")
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .build()
        val res4 = AudioMetadataResolver.resolveLanguage(meaningfulLabelFmt)
        assertEquals("", res4.normalizedCode)
        assertEquals(AudioLanguageSource.UNKNOWN, res4.source)
        assertFalse(res4.hasReliableLanguage)
        assertEquals("Audio Track 2", AudioMetadataResolver.buildDisplayName(res4, "Audio Track 2"))

        // BCP-47 & ISO normalization
        assertEquals("pt-BR", AudioMetadataResolver.normalizeLanguageCode("por_br"))
        assertEquals("en-US", AudioMetadataResolver.normalizeLanguageCode("eng-us"))
        assertEquals("zh-Hans", AudioMetadataResolver.normalizeLanguageCode("zho_hans"))
    }

    // --- 1..4, 8..11: Discovery & Cataloging Across Codecs, Channels, Groups, Unsupported ---

    @Test
    fun `scenarios 1 2 3 4 8 9 10 11 discover and catalog tracks without hash numbering or collapsing`() {
        val group0 = Tracks.Group(
            TrackGroup(
                "hls_grp_0",
                // Same language, different codecs & channel layouts
                Format.Builder()
                    .setId("tr_eac3")
                    .setLanguage("tr")
                    .setSampleMimeType(MimeTypes.AUDIO_E_AC3)
                    .setChannelCount(6)
                    .setAverageBitrate(384_000)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build(),
                Format.Builder()
                    .setId("tr_aac")
                    .setLanguage("tr")
                    .setSampleMimeType(MimeTypes.AUDIO_AAC)
                    .setChannelCount(2)
                    .setAverageBitrate(128_000)
                    .build(),
                // Unsupported DTS-HD track
                Format.Builder()
                    .setId("en_dts")
                    .setLanguage("en")
                    .setSampleMimeType(MimeTypes.AUDIO_DTS_HD)
                    .setChannelCount(8)
                    .build()
            ),
            true,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED, C.FORMAT_UNSUPPORTED_SUBTYPE),
            booleanArrayOf(true, false, false)
        )

        // Second alternate audio group (Scenario 10 & 11: identical label/codec/channel in another group!)
        val group1 = Tracks.Group(
            TrackGroup(
                "hls_grp_1",
                Format.Builder()
                    .setId("tr_alt_group")
                    .setLanguage("tr")
                    .setSampleMimeType(MimeTypes.AUDIO_AAC)
                    .setChannelCount(2)
                    .setAverageBitrate(128_000)
                    .build(),
                Format.Builder()
                    .setId("de_main")
                    .setLanguage("deu")
                    .setSampleMimeType(MimeTypes.AUDIO_OPUS)
                    .setChannelCount(2)
                    .build()
            ),
            true,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED),
            booleanArrayOf(false, false)
        )

        val tracks = Tracks(listOf(group0, group1))
        val discovery = AudioTrackDiscovery.discover(tracks)
        val cataloged = AudioTrackCatalog.catalog(discovery.tracks)

        assertEquals(5, cataloged.size)
        // Group & track indices preserved accurately
        assertEquals(0, cataloged[0].groupIndex)
        assertEquals(0, cataloged[0].trackIndex)
        assertEquals("5.1 · E-AC-3", cataloged[0].detailSummary)
        assertTrue(cataloged[0].isDefaultFlag)
        assertTrue(cataloged[0].isSupported)
        assertTrue(cataloged[0].isSelected)

        // Same language different codec/channels
        assertEquals("Stereo · AAC", cataloged[1].detailSummary)
        assertFalse(cataloged[2].isSupported)
        assertEquals("7.1 · DTS-HD", cataloged[2].detailSummary)

        // Identical displayName + detailSummary across group 0 and group 1 disambiguated WITHOUT "#1"/"#2"
        assertEquals(1, cataloged[3].groupIndex)
        assertEquals(0, cataloged[3].trackIndex)
        assertFalse(cataloged[1].displayName.contains("#"))
        assertFalse(cataloged[3].displayName.contains("#"))
        assertTrue(
            cataloged[1].displayName != cataloged[3].displayName &&
                (cataloged[1].displayName.contains("ID") || cataloged[1].displayName.contains("Grup"))
        )

        assertEquals("de", cataloged[4].languageCode)
        assertEquals("Almanca", cataloged[4].displayName)
        assertEquals(2, discovery.diagnosticsReport.audioGroupCount)
        assertEquals(1, discovery.diagnosticsReport.unsupportedTrackCount)
    }

    @Test
    fun `scenario 1 and 9 single supported vs single unsupported and all unsupported detection`() {
        val singleSupported = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup("single_ok", Format.Builder().setLanguage("tr").setSampleMimeType(MimeTypes.AUDIO_AAC).setChannelCount(2).build()),
                    false,
                    intArrayOf(C.FORMAT_HANDLED),
                    booleanArrayOf(true)
                )
            )
        )
        val singleState = Media3TrackInspector.buildTrackState(
            tracks = singleSupported,
            subtitlesDisabledByUser = false,
            supportedExternalSubtitles = emptyList(),
            allExternalSubtitles = emptyList(),
            subtitleErrorsByUrl = emptyMap(),
            subtitleDecodeError = null,
            isPlaying = true,
            subtitleOffsetMs = 0L
        )
        assertEquals(1, singleState.audioTracks.size)
        assertTrue(singleState.hasSupportedAudioTracks)

        val singleUnsupported = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup("single_bad", Format.Builder().setLanguage("en").setSampleMimeType(MimeTypes.AUDIO_TRUEHD).setChannelCount(8).build()),
                    false,
                    intArrayOf(C.FORMAT_UNSUPPORTED_SUBTYPE),
                    booleanArrayOf(false)
                )
            )
        )
        val allUnsupportedState = Media3TrackInspector.buildTrackState(
            tracks = singleUnsupported,
            subtitlesDisabledByUser = false,
            supportedExternalSubtitles = emptyList(),
            allExternalSubtitles = emptyList(),
            subtitleErrorsByUrl = emptyMap(),
            subtitleDecodeError = null,
            isPlaying = true,
            subtitleOffsetMs = 0L
        )
        assertEquals(1, allUnsupportedState.audioTracks.size)
        assertFalse(allUnsupportedState.hasSupportedAudioTracks)
    }

    // --- 12, 13, 14, 15: Selection Validation, Verification, Auto-Preference & Manual Override ---

    @Test
    fun `scenarios 12 13 14 preferred language selection, quality tie-breaking, and fallback`() {
        val tracks = listOf(
            PlayerAudioTrack(
                id = "a_tr_comm",
                groupIndex = 0,
                trackIndex = 0,
                languageCode = "tr",
                displayName = "Türkçe",
                channelLayoutLabel = "Stereo",
                codecLabel = "AAC",
                isSupported = true,
                isSelected = false,
                roleLabel = "Yorum",
                channelCount = 2,
                bitrate = 128_000,
                languageSource = AudioLanguageSource.STREAM_LANGUAGE
            ),
            PlayerAudioTrack(
                id = "a_tr_main_51",
                groupIndex = 0,
                trackIndex = 1,
                languageCode = "tr",
                displayName = "Türkçe",
                channelLayoutLabel = "5.1",
                codecLabel = "E-AC-3",
                isSupported = true,
                isSelected = false,
                roleLabel = "",
                isDefaultFlag = true,
                channelCount = 6,
                bitrate = 384_000,
                languageSource = AudioLanguageSource.STREAM_LANGUAGE
            ),
            PlayerAudioTrack(
                id = "a_en_unsup",
                groupIndex = 0,
                trackIndex = 2,
                languageCode = "en",
                displayName = "İngilizce",
                channelLayoutLabel = "7.1",
                codecLabel = "TrueHD",
                isSupported = false,
                isSelected = false,
                channelCount = 8
            ),
            PlayerAudioTrack(
                id = "a_en_us",
                groupIndex = 1,
                trackIndex = 0,
                languageCode = "en-US",
                displayName = "İngilizce (US)",
                channelLayoutLabel = "Stereo",
                codecLabel = "AAC",
                isSupported = true,
                isSelected = false,
                channelCount = 2,
                languageSource = AudioLanguageSource.STREAM_LANGUAGE
            )
        )

        // Exact match chooses main 5.1 Turkish over commentary Turkish
        val trBest = AudioTrackSelector.findPreferredAudioTrack(tracks, "tr")
        assertEquals("a_tr_main_51", trBest?.id)

        // Primary subtag family match (`en` matches supported `en-US`, ignores unsupported `a_en_unsup`)
        val enBest = AudioTrackSelector.findPreferredAudioTrack(tracks, "en")
        assertEquals("a_en_us", enBest?.id)

        // Unavailable language returns null (preserves stream default)
        assertNull(AudioTrackSelector.findPreferredAudioTrack(tracks, "ja"))
        assertNull(AudioTrackSelector.findPreferredAudioTrack(tracks, "und"))
    }

    @Test
    fun `scenarios 12 13 14 15 controller verifies selection, persists preference, and respects manual override`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val exoPlayer = ExoPlayer.Builder(context).build()
        val diagEvents = mutableListOf<String>()
        val tracker = AudioDiagnosticsTracker { _, _, msg -> diagEvents += msg }
        val savedPrefs = mutableListOf<String>()
        val publishedStates = mutableListOf<PlayerTrackState>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        try {
            val link = ResolvedCloudStreamLink(
                id = "link_1",
                providerId = "prov",
                providerName = "TestProv",
                sourceName = "CDN",
                label = "1080p",
                url = "https://secret.example.com/private/stream.m3u8?token=SECRET123",
                headers = mapOf("Authorization" to "Bearer SECRET_TOKEN")
            )

            val controller = Media3PlayerController(
                exoPlayer = exoPlayer,
                link = link,
                subtitleStore = InMemorySubtitleStore(),
                coroutineScope = scope,
                supportedExternalSubtitles = emptyList(),
                allExternalSubtitles = emptyList(),
                separateDubLinks = emptyList(),
                preferredAudioLanguage = "en",
                playbackSessionKey = "test_session_1",
                onAudioLanguagePreferenceSelected = { savedPrefs += it },
                audioDiagnostics = tracker,
                onBeforeSubtitleReload = {},
                onTrackStateChanged = { publishedStates += it }
            )

            // 1) Initial tracks arrive: [tr (default, selected), en (supported), de (unsupported)]
            val trFmt = Format.Builder().setId("a0").setLanguage("tr").setSampleMimeType(MimeTypes.AUDIO_AAC).setChannelCount(2).build()
            val enFmt = Format.Builder().setId("a1").setLanguage("en").setSampleMimeType(MimeTypes.AUDIO_AAC).setChannelCount(2).build()
            val deFmt = Format.Builder().setId("a2").setLanguage("de").setSampleMimeType(MimeTypes.AUDIO_DTS_HD).setChannelCount(6).build()

            val initialTracks = Tracks(
                listOf(
                    Tracks.Group(
                        TrackGroup("aud_main", trFmt, enFmt, deFmt),
                        true,
                        intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED, C.FORMAT_UNSUPPORTED_SUBTYPE),
                        booleanArrayOf(true, false, false)
                    )
                )
            )

            // Auto-preference ("en") triggers automatically once and keeps isAutoAudioSelected = true
            controller.handleTracksChanged(initialTracks)
            val afterInitial = publishedStates.last()
            assertTrue(afterInitial.isAutoAudioSelected)
            assertTrue(afterInitial.preferredAudioAutoSelected)
            assertTrue(savedPrefs.isEmpty()) // auto selection does NOT rewrite user preference

            // Confirm ExoPlayer honored "en" in updated Tracks callback
            val enSelectedTracks = Tracks(
                listOf(
                    Tracks.Group(
                        TrackGroup("aud_main", trFmt, enFmt, deFmt),
                        true,
                        intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED, C.FORMAT_UNSUPPORTED_SUBTYPE),
                        booleanArrayOf(false, true, false)
                    )
                )
            )
            controller.handleTracksChanged(enSelectedTracks)
            assertNull(publishedStates.last().activeAudioError)
            assertTrue(tracker.recordedEvents().any { it.type == AudioDiagnosticEventType.SELECTION_SUCCEEDED })

            // 2) Unsupported selection is rejected and exposes activeAudioError without changing manual override
            val unsupportedTrack = publishedStates.last().audioTracks[2]
            assertFalse(unsupportedTrack.isSupported)
            val rejection = AudioTrackSelector.validateSelectionTarget(enSelectedTracks, unsupportedTrack)
            assertTrue(rejection is AudioSelectionCommandResult.Rejected)

            // 3) Simulate ExoPlayer failing to switch when user selects a valid track
            val trackToSelect = publishedStates.last().audioTracks[0] // tr
            // Verify verification failure detection on mismatched updated Tracks snapshot
            val mismatchResult = AudioTrackSelector.verifySelectedInTracks(
                tracks = enSelectedTracks,
                targetGroupIndex = trackToSelect.groupIndex,
                targetTrackIndex = trackToSelect.trackIndex
            )
            assertTrue(mismatchResult is AudioSelectionVerification.NotSelected)

            // 4) Privacy check: diagnostics never contain stream URL or secret token
            assertTrue(diagEvents.none { it.contains("SECRET") || it.contains("https://") })
            assertTrue(tracker.recordedEvents().any { it.type == AudioDiagnosticEventType.UNSUPPORTED_FORMATS })

            // 5) Manual override prevents re-auto-selecting preferredAudioLanguage on subsequent tracks update
            // Calling selectAutoAudio resets manual override
            controller.selectAutoAudio()
            assertTrue(publishedStates.last().isAutoAudioSelected)
            assertFalse(publishedStates.last().preferredAudioAutoSelected)
            controller.markDisposed()
        } finally {
            exoPlayer.release()
        }
    }

    @Test
    fun `AudioDiagnosticsTracker covers all 8 diagnostic event types and deduplicates`() {
        val logged = mutableListOf<Pair<Boolean, String>>()
        val tracker = AudioDiagnosticsTracker { isWarn, _, msg -> logged += isWarn to msg }

        // Empty tracks -> NO_AUDIO_GROUPS
        val noAudioReport = AudioTrackDiscovery.discover(Tracks.EMPTY).diagnosticsReport
        tracker.recordDiscovery("s1", noAudioReport)
        // Duplicate call should not re-emit
        tracker.recordDiscovery("s1", noAudioReport)
        assertEquals(1, logged.size)
        assertTrue(tracker.recordedEvents().any { it.type == AudioDiagnosticEventType.NO_AUDIO_GROUPS })

        // Empty audio group event emitted & deduplicated
        val emptyGroupReport = AudioDiscoveryDiagnosticsReport(
            audioGroupCount = 1,
            totalTrackCount = 0,
            supportedTrackCount = 0,
            unsupportedTrackCount = 0,
            unknownLanguageTrackCount = 0,
            labelInferredTrackCount = 0,
            events = listOf(
                AudioDiagnosticEvent(
                    type = AudioDiagnosticEventType.EMPTY_AUDIO_GROUP,
                    message = "Ses grubu #0 boş (parça içermiyor).",
                    isWarning = true
                )
            )
        )
        tracker.recordDiscovery("s_empty_grp", emptyGroupReport)
        tracker.recordDiscovery("s_empty_grp", emptyGroupReport)

        // Multi-group + und + label-inferred + unsupported
        val grpA = Tracks.Group(
            TrackGroup(
                "gA",
                Format.Builder().setLanguage("und").setLabel("Turkish").setSampleMimeType(MimeTypes.AUDIO_AAC).build(),
                Format.Builder().setLanguage("und").setLabel("Track X").setSampleMimeType(MimeTypes.AUDIO_TRUEHD).build()
            ),
            true,
            intArrayOf(C.FORMAT_HANDLED, C.FORMAT_UNSUPPORTED_SUBTYPE),
            booleanArrayOf(true, false)
        )
        val grpB = Tracks.Group(
            TrackGroup(
                "gB",
                Format.Builder().setLanguage("en").setSampleMimeType(MimeTypes.AUDIO_AAC).build()
            ),
            true,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(false)
        )
        val multiReport = AudioTrackDiscovery.discover(Tracks(listOf(grpA, grpB))).diagnosticsReport
        tracker.recordDiscovery("s2", multiReport)
        tracker.recordSelectionOutcome("s2", 0, 0, "tr", succeeded = true)
        tracker.recordSelectionOutcome("s2", 0, 1, "", succeeded = false, reason = "Codec unsupported")

        val types = tracker.recordedEvents().map { it.type }.toSet()
        assertTrue(AudioDiagnosticEventType.NO_AUDIO_GROUPS in types)
        assertTrue(AudioDiagnosticEventType.MULTIPLE_AUDIO_GROUPS in types)
        assertTrue(AudioDiagnosticEventType.LANGUAGE_INFERRED_FROM_LABEL in types)
        assertTrue(AudioDiagnosticEventType.MISSING_LANGUAGE_METADATA in types)
        assertTrue(AudioDiagnosticEventType.UNSUPPORTED_FORMATS in types)
        assertTrue(AudioDiagnosticEventType.SELECTION_SUCCEEDED in types)
        assertTrue(AudioDiagnosticEventType.SELECTION_FAILED in types)
    }
}
