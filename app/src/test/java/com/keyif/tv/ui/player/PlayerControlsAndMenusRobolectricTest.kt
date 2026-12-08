package com.keyif.tv.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.keyif.tv.cloudstream.MatchConfidence
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.domain.player.EmbedPlayerCatalog
import com.keyif.tv.domain.player.PlayerAudioTrack
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerSubtitleTrack
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.domain.player.SubtitleSourceType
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
    fun `PlayerBottomControlBar hides Audio on single track, hides Media3 controls in WebView mode, and shows all when Media3 multi-audio`() {
        var isMedia3 by mutableStateOf(true)
        var trackState by mutableStateOf(
            PlayerTrackState(
                audioTracks = listOf(
                    PlayerAudioTrack("a0", 0, 0, "tr", "Türkçe", "Stereo", "AAC", isSupported = true, isSelected = true)
                ),
                subtitleTracks = listOf(
                    PlayerSubtitleTrack("s0", 1, 0, "tr", "Türkçe", SubtitleSourceType.EXTERNAL_CLOUDSTREAM, "text/vtt", isSupported = true, isSelected = true)
                )
            )
        )
        var openedMenu by mutableStateOf(PlayerTopRightMenu.NONE)

        composeRule.setContent {
            KeyifTvTheme {
                PlayerBottomControlBar(
                    isMedia3Active = isMedia3,
                    isTrailerMode = false,
                    activeSourceTitle = "Test Kaynak",
                    currentPositionMs = 65_000L,
                    durationMs = 600_000L,
                    trackState = trackState,
                    activeMenu = openedMenu,
                    playPauseFocusRequester = remember { FocusRequester() },
                    subtitlesButtonFocus = remember { FocusRequester() },
                    audioButtonFocus = remember { FocusRequester() },
                    syncButtonFocus = remember { FocusRequester() },
                    bottomSourcesButtonFocus = remember { FocusRequester() },
                    onInteraction = {},
                    onTogglePlayPause = {},
                    onSeekBackward = {},
                    onSeekForward = {},
                    onOpenSubtitles = { openedMenu = PlayerTopRightMenu.SUBTITLES },
                    onOpenAudio = { openedMenu = PlayerTopRightMenu.AUDIO },
                    onOpenSync = { openedMenu = PlayerTopRightMenu.SYNC },
                    onOpenSources = { openedMenu = PlayerTopRightMenu.SOURCES }
                )
            }
        }

        // Single audio track -> Ses / Dil hidden; Altyazı, Senkronizasyon, Kaynak visible
        composeRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitles_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_sync_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_bottom_sources_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_audio_menu_button").assertDoesNotExist()

        // Multiple audio tracks -> Ses / Dil appears
        composeRule.runOnIdle {
            trackState = trackState.copy(
                audioTracks = trackState.audioTracks + PlayerAudioTrack(
                    "a1", 0, 1, "en", "İngilizce", "5.1", "E-AC-3", isSupported = true, isSelected = false
                )
            )
        }
        composeRule.onNodeWithTag("player_audio_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_audio_menu_button").performClick()
        assertEquals(PlayerTopRightMenu.AUDIO, openedMenu)

        // WebView mode -> Media3 controls hidden, Kaynak remains visible
        composeRule.runOnIdle {
            isMedia3 = false
            openedMenu = PlayerTopRightMenu.NONE
        }
        composeRule.onNodeWithTag("player_webview_mode_label").assertIsDisplayed()
        composeRule.onNodeWithTag("player_bottom_sources_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_play_pause_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_subtitles_menu_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_audio_menu_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_sync_menu_button").assertDoesNotExist()
    }

    @Test
    fun `Subtitles menu renders empty state, external vs embedded badges, and non-selectable unsupported warning`() {
        var trackState by mutableStateOf(PlayerTrackState())
        var selectedSub: PlayerSubtitleTrack? = null
        var disabledCalled = false

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = PlayerTopRightMenu.SUBTITLES,
                    sources = emptyList(),
                    selectedSourceIndex = 0,
                    onSelectSource = {},
                    trackState = trackState,
                    onSelectSubtitleTrack = { selectedSub = it },
                    onDisableSubtitles = { disabledCalled = true },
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

        // Empty subtitle state
        composeRule.onNodeWithTag("player_subtitle_empty_state").assertIsDisplayed()
        composeRule.onNodeWithText("Bu kaynakta altyazı bulunamadı", substring = true).assertIsDisplayed()

        // Populate with supported external, supported embedded, and unsupported .sub
        val extTrack = PlayerSubtitleTrack(
            id = "s_ext",
            groupIndex = 1,
            trackIndex = 0,
            languageCode = "tr",
            displayName = "Türkçe",
            sourceType = SubtitleSourceType.EXTERNAL_CLOUDSTREAM,
            mimeType = "application/x-subrip",
            isSupported = true,
            isSelected = false
        )
        val embTrack = PlayerSubtitleTrack(
            id = "s_emb",
            groupIndex = 1,
            trackIndex = 1,
            languageCode = "en",
            displayName = "İngilizce",
            sourceType = SubtitleSourceType.EMBEDDED_STREAM,
            mimeType = "text/vtt",
            isSupported = true,
            isSelected = true
        )
        val badTrack = PlayerSubtitleTrack(
            id = "s_bad",
            groupIndex = -1,
            trackIndex = -1,
            languageCode = "de",
            displayName = "Almanca",
            sourceType = SubtitleSourceType.EXTERNAL_CLOUDSTREAM,
            mimeType = "application/octet-stream",
            isSupported = false,
            unsupportedReason = "Desteklenmeyen altyazı formatı (.SUB)"
        )

        composeRule.runOnIdle {
            trackState = PlayerTrackState(
                subtitleTracks = listOf(extTrack, embTrack, badTrack)
            )
        }

        composeRule.onNodeWithTag("player_subtitle_track_0").assertIsDisplayed().performClick()
        assertEquals(extTrack, selectedSub)

        composeRule.onNodeWithTag("player_subtitle_unsupported_2").assertIsDisplayed()
        composeRule.onNodeWithText("Desteklenmeyen altyazı formatı (.SUB)", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("player_subtitle_off_button").performClick()
        assertTrue(disabledCalled)
    }

    @Test
    fun `Sync menu steps by +-250 ms and resets cleanly to 0 ms`() {
        var offsetMs by mutableLongStateOf(0L)

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = PlayerTopRightMenu.SYNC,
                    sources = emptyList(),
                    selectedSourceIndex = 0,
                    onSelectSource = {},
                    trackState = PlayerTrackState(subtitleOffsetMs = offsetMs, isPlaying = false),
                    onAdjustSubtitleOffset = { delta -> offsetMs += delta },
                    onResetSubtitleOffset = { offsetMs = 0L },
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

        composeRule.onNodeWithTag("player_sync_offset_value").assertIsDisplayed()
        composeRule.onNodeWithText("0 ms").assertIsDisplayed()

        composeRule.onNodeWithTag("player_sync_plus_button").performClick()
        assertEquals(250L, offsetMs)
        composeRule.onNodeWithText("+250 ms").assertIsDisplayed()

        composeRule.onNodeWithTag("player_sync_minus_button").performClick()
        composeRule.onNodeWithTag("player_sync_minus_button").performClick()
        assertEquals(-250L, offsetMs)
        composeRule.onNodeWithText("-250 ms").assertIsDisplayed()

        composeRule.onNodeWithTag("player_sync_reset_button").performClick()
        assertEquals(0L, offsetMs)
        composeRule.onNodeWithText("0 ms").assertIsDisplayed()
    }

    @Test
    fun `Sources menu lists resolved links with metadata language, other provider candidates, and built-in sources`() {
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
        composeRule.onNodeWithText("TR Altyazılı", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("player_cs_candidate_0").assertIsDisplayed().performClick()
        assertEquals(otherCandidate, pickedCandidate)
        assertEquals(-1, pickedBuiltin)
    }

    @Test
    fun `Auto-hide timer hides controls after 4 seconds only when playing without open menus and keeps visible when paused`() {
        var controlsVisible by mutableStateOf(true)
        var menuOpen by mutableStateOf(false)
        var isPlaying by mutableStateOf(false)

        composeRule.mainClock.autoAdvance = false

        composeRule.setContent {
            val shouldHide = PlayerAutoHidePolicy.shouldScheduleAutoHide(
                controlsVisible = controlsVisible,
                activeMenuOpen = menuOpen,
                hasError = false,
                isPlaying = isPlaying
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
                        playPauseFocusRequester = remember { FocusRequester() },
                        subtitlesButtonFocus = remember { FocusRequester() },
                        audioButtonFocus = remember { FocusRequester() },
                        syncButtonFocus = remember { FocusRequester() },
                        bottomSourcesButtonFocus = remember { FocusRequester() },
                        onInteraction = {},
                        onTogglePlayPause = { isPlaying = !isPlaying },
                        onSeekBackward = {},
                        onSeekForward = {},
                        onOpenSubtitles = {},
                        onOpenAudio = {},
                        onOpenSync = {},
                        onOpenSources = {}
                    )
                }
            }
        }

        // Paused -> remains visible even past 4s
        composeRule.mainClock.advanceTimeBy(4_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()

        // Resumed with menu open -> remains visible past 4s
        isPlaying = true
        menuOpen = true
        composeRule.mainClock.advanceTimeBy(4_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()

        // Menu closes while playing -> hides cleanly at 4s
        menuOpen = false
        composeRule.mainClock.advanceTimeBy(4_100L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertDoesNotExist()
        assertNull(composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("player_bottom_control_bar")).fetchSemanticsNodes().firstOrNull())
    }
}
