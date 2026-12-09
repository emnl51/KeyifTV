package com.keyif.tv.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.keyif.tv.cloudstream.MatchConfidence
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.domain.player.EmbedPlayerCatalog
import com.keyif.tv.domain.player.PlayerAudioTrack
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerSubtitleTrack
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.domain.player.SubtitleAppearanceSettings
import com.keyif.tv.domain.player.SubtitleBackgroundOpacity
import com.keyif.tv.domain.player.SubtitleSearchResult
import com.keyif.tv.domain.player.SubtitleSearchUiState
import com.keyif.tv.domain.player.SubtitleSourceType
import com.keyif.tv.domain.player.SubtitleStylePreset
import com.keyif.tv.domain.player.SubtitleTextSizePreset
import com.keyif.tv.ui.theme.KeyifTvTheme
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land")
class PlayerControlsAndMenusRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Unified PlayerBottomControlBar includes playback, Altyazi, SesParca, Kaynak, Sabitle and hides Media3 controls in WebView mode`() {
        var isMedia3 by mutableStateOf(true)
        var isPlaying by mutableStateOf(true)
        var controlsLocked by mutableStateOf(false)
        var trackState by mutableStateOf(
            PlayerTrackState(
                isPlaying = true,
                audioTracks = listOf(
                    PlayerAudioTrack("a0", 0, 0, "tr", "Türkçe", "Stereo", "AAC", isSupported = true, isSelected = true),
                    PlayerAudioTrack("a1", 0, 1, "en", "İngilizce", "5.1", "E-AC-3", isSupported = true, isSelected = false)
                ),
                subtitleTracks = listOf(
                    PlayerSubtitleTrack("s0", 1, 0, "tr", "Türkçe", SubtitleSourceType.EXTERNAL_CLOUDSTREAM, "text/vtt", isSupported = true, isSelected = true)
                )
            )
        )
        var openedMenu by mutableStateOf(PlayerTopRightMenu.NONE)
        var seekBackCount = 0
        var seekFwdCount = 0
        var nativeMedia3Opened = 0

        composeRule.setContent {
            KeyifTvTheme {
                PlayerBottomControlBar(
                    isMedia3Active = isMedia3,
                    isTrailerMode = false,
                    activeSourceTitle = "Test Kaynak",
                    currentPositionMs = 65_000L,
                    durationMs = 600_000L,
                    trackState = trackState.copy(isPlaying = isPlaying),
                    activeMenu = openedMenu,
                    controlsLocked = controlsLocked,
                    playPauseFocusRequester = remember { FocusRequester() },
                    seekBarFocusRequester = remember { FocusRequester() },
                    subtitlesButtonFocus = remember { FocusRequester() },
                    nativeMedia3ButtonFocus = remember { FocusRequester() },
                    bottomSourcesButtonFocus = remember { FocusRequester() },
                    lockControlsButtonFocus = remember { FocusRequester() },
                    onInteraction = {},
                    onTogglePlayPause = { isPlaying = !isPlaying },
                    onSeekBackward = { seekBackCount++ },
                    onSeekForward = { seekFwdCount++ },
                    onSeekToPosition = {},
                    onOpenSubtitles = { openedMenu = PlayerTopRightMenu.SUBTITLES },
                    onOpenNativeMedia3Controls = { nativeMedia3Opened++ },
                    onOpenSources = { openedMenu = PlayerTopRightMenu.SOURCES },
                    onToggleControlsLock = { controlsLocked = !controlsLocked }
                )
            }
        }

        // Timeline + unified single bottom row: -10 sn, Duraklat/Oynat, +10 sn, Altyazı, Ses / Parça, Kaynak, Sabitle
        composeRule.onNodeWithTag("player_position_label").assertIsDisplayed()
        composeRule.onNodeWithTag("player_seek_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("player_duration_label").assertIsDisplayed()
        composeRule.onNodeWithText("01:05").assertIsDisplayed()
        composeRule.onNodeWithText("10:00").assertIsDisplayed()

        composeRule.onNodeWithTag("player_seek_back_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("player_seek_forward_button").assertIsDisplayed().performClick()
        assertEquals(1, seekBackCount)
        assertEquals(1, seekFwdCount)
        composeRule.onNodeWithText("Oynat").assertIsDisplayed()

        composeRule.onNodeWithTag("player_subtitles_menu_button").assertIsDisplayed().performClick()
        assertEquals(PlayerTopRightMenu.SUBTITLES, openedMenu)
        composeRule.onNodeWithTag("player_native_media3_button").assertIsDisplayed().performClick()
        assertEquals(1, nativeMedia3Opened)
        composeRule.onNodeWithTag("player_bottom_sources_button").assertIsDisplayed().performClick()
        assertEquals(PlayerTopRightMenu.SOURCES, openedMenu)
        composeRule.onNodeWithTag("player_lock_controls_button").assertIsDisplayed().performClick()
        assertTrue(controlsLocked)
        composeRule.onNodeWithText("Sabit").assertIsDisplayed()

        // WebView mode -> Media3 playback/subtitle/native-audio buttons hidden, Kaynak & Sabitle remain visible
        composeRule.runOnIdle {
            isMedia3 = false
            openedMenu = PlayerTopRightMenu.NONE
        }
        composeRule.onNodeWithTag("player_webview_mode_label").assertIsDisplayed()
        composeRule.onNodeWithTag("player_bottom_sources_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_lock_controls_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_seek_back_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_play_pause_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_seek_forward_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_subtitles_menu_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_native_media3_button").assertDoesNotExist()
    }

    @Test
    fun `Unified Subtitles menu covers Selection, Search, Sync, Appearance, and Local File tabs`() {
        var trackState by mutableStateOf(PlayerTrackState())
        var offsetMs by mutableLongStateOf(0L)
        var appearance by mutableStateOf(SubtitleAppearanceSettings())
        var searchState by mutableStateOf<SubtitleSearchUiState>(SubtitleSearchUiState.Idle)
        var selectedSub: PlayerSubtitleTrack? = null
        var disabledCalled = false
        var pickedSearchResult: SubtitleSearchResult? = null
        var pickLocalFileCalled = false
        var searchTriggeredCount = 0

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = PlayerTopRightMenu.SUBTITLES,
                    sources = emptyList(),
                    selectedSourceIndex = 0,
                    onSelectSource = {},
                    trackState = trackState.copy(subtitleOffsetMs = offsetMs),
                    onSelectSubtitleTrack = { selectedSub = it },
                    onDisableSubtitles = { disabledCalled = true },
                    onAdjustSubtitleOffset = { delta -> offsetMs += delta },
                    onResetSubtitleOffset = { offsetMs = 0L },
                    subtitleSearchState = searchState,
                    subtitleSearchContextLabel = "Örnek Dizi · S01B02 · tt1234567",
                    subtitleAppearance = appearance,
                    onSearchSubtitles = { _, _ ->
                        searchTriggeredCount++
                        searchState = SubtitleSearchUiState.Results(
                            items = listOf(
                                SubtitleSearchResult(
                                    id = "os_0",
                                    languageCode = "tr",
                                    languageLabel = "Türkçe",
                                    title = "Örnek Dizi S01E02",
                                    downloadUrl = "https://subs.example.com/tr.srt",
                                    providerLabel = "OpenSubtitles",
                                    formatHint = "SRT"
                                )
                            ),
                            querySummary = "Örnek Dizi"
                        )
                    },
                    onSelectSearchedSubtitle = { pickedSearchResult = it },
                    onUpdateSubtitleAppearance = { appearance = it },
                    onPickLocalSubtitleFile = { pickLocalFileCalled = true },
                    seasons = emptyList(),
                    drawerSeasonNumber = 1,
                    onSelectSeason = {},
                    episodes = emptyList(),
                    episodesLoading = false,
                    activeSeason = 0,
                    activeEpisode = 0,
                    episodeHistoryMap = emptyMap(),
                    onSelectEpisode = { _, _ -> },
                    onPreviousEpisode = {},
                    onNextEpisode = {},
                    onDismiss = {}
                )
            }
        }

        // Tab 1: Seçim -> empty state initially
        composeRule.onNodeWithTag("player_subtitle_tab_select").assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitle_empty_state").assertIsDisplayed()

        // Populate with pending external, embedded, and unsupported ParserException tracks
        val pendingExtTrack = PlayerSubtitleTrack(
            id = "s_ext",
            groupIndex = -1,
            trackIndex = -1,
            languageCode = "tr",
            displayName = "Türkçe",
            sourceType = SubtitleSourceType.EXTERNAL_CLOUDSTREAM,
            mimeType = "",
            isSupported = true,
            isSelected = false,
            externalUrl = "https://subs.example.com/dl?id=1",
            formatPendingVerification = true
        )
        val embeddedTrack = PlayerSubtitleTrack(
            id = "s_emb",
            groupIndex = 1,
            trackIndex = 0,
            languageCode = "en",
            displayName = "İngilizce (CC)",
            sourceType = SubtitleSourceType.EMBEDDED_STREAM,
            mimeType = "text/vtt",
            isSupported = true,
            isSelected = true
        )
        val parserErrTrack = PlayerSubtitleTrack(
            id = "s_bad",
            groupIndex = -1,
            trackIndex = -1,
            languageCode = "de",
            displayName = "Almanca",
            sourceType = SubtitleSourceType.EXTERNAL_CLOUDSTREAM,
            mimeType = "application/x-subrip",
            isSupported = false,
            unsupportedReason = "Altyazı ayrıştırılamadı (ParserException): geçersiz søzdizimi"
        )
        composeRule.runOnIdle {
            trackState = PlayerTrackState(
                subtitleTracks = listOf(pendingExtTrack, embeddedTrack, parserErrTrack),
                activeSubtitleError = "Altyazı ayrıştırılamadı (ParserException): geçersiz søzdizimi"
            )
        }

        composeRule.onNodeWithTag("player_subtitle_error_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Harici · CloudStream · Seçilince doğrulanır", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Gömülü · Akış · WebVTT", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitle_track_0").performClick()
        assertEquals(pendingExtTrack, selectedSub)
        composeRule.onNodeWithTag("player_subtitle_unsupported_2").assertIsDisplayed()
        composeRule.onAllNodesWithText("ParserException", substring = true).assertCountEquals(2)
        composeRule.onNodeWithTag("player_subtitle_off_button").performClick()
        assertTrue(disabledCalled)

        // Tab 2: Arama -> runs search & selects item
        composeRule.onNodeWithTag("player_subtitle_tab_search").performClick()
        composeRule.waitForIdle()
        assertTrue(searchTriggeredCount >= 1)
        composeRule.onNodeWithTag("player_subtitle_search_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitle_search_result_0").assertIsDisplayed().performClick()
        assertEquals("https://subs.example.com/tr.srt", pickedSearchResult?.downloadUrl)

        // Tab 3: Senkronizasyon -> ±250 ms & reset
        composeRule.onNodeWithTag("player_subtitle_tab_sync").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_sync_offset_value").assertIsDisplayed()
        composeRule.onNodeWithTag("player_sync_plus_button").performClick()
        assertEquals(250L, offsetMs)
        composeRule.onNodeWithText("+250 ms").assertIsDisplayed()
        composeRule.onNodeWithTag("player_sync_minus_button").performClick()
        composeRule.onNodeWithTag("player_sync_minus_button").performClick()
        assertEquals(-250L, offsetMs)
        composeRule.onNodeWithTag("player_sync_reset_button").performClick()
        assertEquals(0L, offsetMs)

        // Tab 4: Görünüm -> updates size, color preset & background opacity
        composeRule.onNodeWithTag("player_subtitle_tab_style").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_subtitle_style_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitle_size_large").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_subtitle_color_yellow_classic").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_subtitle_bg_medium").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(SubtitleTextSizePreset.LARGE, appearance.textSize)
        assertEquals(SubtitleStylePreset.YELLOW_CLASSIC, appearance.stylePreset)
        assertEquals(SubtitleBackgroundOpacity.MEDIUM, appearance.backgroundOpacity)

        // Tab 5: Dosyadan -> invokes picker callback
        composeRule.onNodeWithTag("player_subtitle_tab_local").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_subtitle_local_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitle_pick_file_button").assertIsDisplayed().performClick()
        assertTrue(pickLocalFileCalled)
    }

    @Test
    fun `Audio floating card preserves single-track info, multi-track switching, and separate dub redirect`() {
        var trackState by mutableStateOf(
            PlayerTrackState(
                audioTracks = listOf(
                    PlayerAudioTrack(
                        id = "a0",
                        groupIndex = 0,
                        trackIndex = 0,
                        languageCode = "",
                        displayName = "Bilinmeyen Dil",
                        channelLayoutLabel = "Stereo",
                        codecLabel = "AAC",
                        isSupported = true,
                        isSelected = true,
                        hasLanguageMetadata = false
                    )
                ),
                separateDubLinks = listOf(
                    com.keyif.tv.domain.player.SeparateDubLinkInfo(
                        linkIndex = 1,
                        label = "VidyTR · 1080p",
                        language = "Türkçe Dublaj",
                        qualityLabel = "1080p"
                    )
                )
            )
        )
        var pickedTrack: PlayerAudioTrack? = null
        var autoClicked = false
        var sourcesRedirected = false

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = PlayerTopRightMenu.AUDIO,
                    sources = emptyList(),
                    selectedSourceIndex = 0,
                    onSelectSource = {},
                    trackState = trackState,
                    onSelectAudioTrack = { pickedTrack = it },
                    onSelectAutoAudioTrack = { autoClicked = true },
                    onOpenSourcesFromAudio = { sourcesRedirected = true },
                    seasons = emptyList(),
                    drawerSeasonNumber = 1,
                    onSelectSeason = {},
                    episodes = emptyList(),
                    episodesLoading = false,
                    activeSeason = 0,
                    activeEpisode = 0,
                    episodeHistoryMap = emptyMap(),
                    onSelectEpisode = { _, _ -> },
                    onPreviousEpisode = {},
                    onNextEpisode = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("player_audio_single_track_info").assertIsDisplayed()
        composeRule.onNodeWithTag("player_audio_separate_dubs_card").assertIsDisplayed()
        composeRule.onNodeWithTag("player_audio_open_sources_button").performClick()
        assertTrue(sourcesRedirected)

        val trTrack = PlayerAudioTrack("a_tr", 0, 0, "tr", "Türkçe", "5.1", "E-AC-3", isSupported = true, isSelected = true)
        val enTrack = PlayerAudioTrack("a_en", 0, 1, "en", "İngilizce", "Stereo", "AAC", isSupported = true, isSelected = false)
        composeRule.runOnIdle {
            trackState = trackState.copy(audioTracks = listOf(trTrack, enTrack), isAutoAudioSelected = false)
        }
        composeRule.onNodeWithTag("player_audio_auto_button").performClick()
        assertTrue(autoClicked)
        composeRule.onNodeWithTag("player_audio_track_1").performClick()
        assertEquals(enTrack, pickedTrack)
    }

    @Test
    fun `Sources menu lists resolved links with provider, quality, metadata language, candidates, and built-in sources`() {
        val activeLink = ResolvedCloudStreamLink(
            id = "l1",
            providerId = "P1",
            providerName = "Provider One",
            sourceName = "FastCDN",
            label = "1080p",
            url = "https://cdn.example.com/1.m3u8",
            qualityLabel = "1080p",
            language = "TR Altyazılı",
            streamTypeName = "HLS (M3U8)"
        )
        val otherCandidate = ProviderSearchResult(
            providerId = "P2",
            providerName = "Provider Two",
            providerLang = "tr",
            title = "Örnek Film",
            url = "https://p2.example.com/film",
            year = 2024,
            matchConfidence = MatchConfidence.EXACT,
            matchReason = "Tam eşleşme"
        )
        var pickedCandidate: ProviderSearchResult? = null
        var pickedBuiltin = -1

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = PlayerTopRightMenu.SOURCES,
                    sources = EmbedPlayerCatalog.getMoviePlayers(100),
                    selectedSourceIndex = 0,
                    onSelectSource = { pickedBuiltin = it },
                    cloudStreamProviderName = "Provider One",
                    cloudStreamLinks = listOf(activeLink),
                    selectedCloudStreamIndex = 0,
                    usingCloudStreamSource = true,
                    providerCandidates = listOf(otherCandidate),
                    onSelectProviderCandidate = { pickedCandidate = it },
                    seasons = emptyList(),
                    drawerSeasonNumber = 1,
                    onSelectSeason = {},
                    episodes = emptyList(),
                    episodesLoading = false,
                    activeSeason = 0,
                    activeEpisode = 0,
                    episodeHistoryMap = emptyMap(),
                    onSelectEpisode = { _, _ -> },
                    onPreviousEpisode = {},
                    onNextEpisode = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("player_cs_link_0").assertIsDisplayed()
        composeRule.onNodeWithText("Provider One · HLS (M3U8) · TR Altyazılı", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("player_cs_candidate_0").assertIsDisplayed().performClick()
        assertEquals(otherCandidate, pickedCandidate)
        assertEquals(-1, pickedBuiltin)
    }

    @Test
    fun `Auto-hide timer waits 8 seconds, pauses when locked or playing paused or menu open, and hides when unlocked`() {
        var controlsVisible by mutableStateOf(true)
        var controlsLocked by mutableStateOf(false)
        var menuOpen by mutableStateOf(false)
        var isPlaying by mutableStateOf(false)

        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            val shouldHide = PlayerAutoHidePolicy.shouldScheduleAutoHide(
                controlsVisible = controlsVisible,
                activeMenuOpen = menuOpen,
                hasError = false,
                isPlaying = isPlaying,
                controlsLocked = controlsLocked
            )
            androidx.compose.runtime.LaunchedEffect(shouldHide) {
                if (shouldHide) {
                    delay(PlayerAutoHidePolicy.AUTO_HIDE_DELAY_MS)
                    controlsVisible = false
                }
            }
            KeyifTvTheme {
                if (controlsVisible) {
                    PlayerBottomControlBar(
                        isMedia3Active = true,
                        isTrailerMode = false,
                        activeSourceTitle = "Test",
                        currentPositionMs = 10_000L,
                        durationMs = 100_000L,
                        trackState = PlayerTrackState(isPlaying = isPlaying),
                        activeMenu = if (menuOpen) PlayerTopRightMenu.SOURCES else PlayerTopRightMenu.NONE,
                        controlsLocked = controlsLocked,
                        playPauseFocusRequester = remember { FocusRequester() },
                        seekBarFocusRequester = remember { FocusRequester() },
                        subtitlesButtonFocus = remember { FocusRequester() },
                        nativeMedia3ButtonFocus = remember { FocusRequester() },
                        bottomSourcesButtonFocus = remember { FocusRequester() },
                        lockControlsButtonFocus = remember { FocusRequester() },
                        onInteraction = {},
                        onTogglePlayPause = { isPlaying = !isPlaying },
                        onSeekBackward = {},
                        onSeekForward = {},
                        onSeekToPosition = {},
                        onOpenSubtitles = {},
                        onOpenNativeMedia3Controls = {},
                        onOpenSources = {},
                        onToggleControlsLock = { controlsLocked = !controlsLocked }
                    )
                }
            }
        }

        // Paused -> remains visible past 8s
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(8_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()

        // Resumed with controlsLocked = true -> remains visible past 8s
        isPlaying = true
        controlsLocked = true
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(8_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()

        // Unlocked with menu open -> remains visible past 8s
        controlsLocked = false
        menuOpen = true
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(8_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()

        // Menu closes while playing & unlocked -> still visible at 4.5s, hides cleanly after 8s
        menuOpen = false
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(4_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(3_800L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_bottom_control_bar").assertDoesNotExist()
        assertNull(
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("player_bottom_control_bar"))
                .fetchSemanticsNodes()
                .firstOrNull()
        )
    }
}
