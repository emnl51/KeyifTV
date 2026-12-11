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
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.cloudstream.MatchConfidence
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.domain.player.EmbedPlayerCatalog
import com.keyif.tv.domain.player.PlayerAudioTrack
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerSubtitleTrack
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.domain.player.PlayerVideoQualityTrack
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
    fun `Unified CloudStreamInternalPlayerOverlay renders top bar, center controls, seekbar, and 6-button bottom strip`() {
        var isMedia3 by mutableStateOf(true)
        var mediaType by mutableStateOf(MediaType.MOVIE)
        var openedMenu by mutableStateOf<PlayerTopRightMenu?>(null)
        val trackState by mutableStateOf(
            PlayerTrackState(
                isPlaying = true,
                videoQualityLabel = "1080p",
                isAutoVideoQualitySelected = true,
                playbackSpeed = 1.25f,
                resizeMode = com.keyif.tv.domain.player.PlayerResizeMode.FIT,
                audioTracks = listOf(
                    PlayerAudioTrack("a0", 0, 0, "tr", "Türkçe", "Stereo", "AAC", isSupported = true, isSelected = true),
                    PlayerAudioTrack("a1", 0, 1, "en", "İngilizce", "5.1", "E-AC-3", isSupported = true, isSelected = false)
                ),
                subtitleTracks = listOf(
                    PlayerSubtitleTrack("s0", 1, 0, "tr", "Türkçe", SubtitleSourceType.EXTERNAL_CLOUDSTREAM, "text/vtt", isSupported = true, isSelected = true)
                )
            )
        )

        composeRule.setContent {
            KeyifTvTheme {
                val focusTargets = remember { PlayerControlFocusTargets() }
                CloudStreamInternalPlayerOverlay(
                    mediaTitle = "Test Yapım",
                    mediaType = mediaType,
                    episodeLabel = if (mediaType == MediaType.TV) "S01 B02" else "",
                    qualityBadge = "1080p",
                    activeSourceTitle = "Test Kaynak",
                    statusSubtitleText = "Test Kaynak · İzlenen: 01:00",
                    isTrailerMode = false,
                    isMedia3Active = isMedia3,
                    isBuffering = false,
                    controlsVisible = true,
                    isControlsLocked = false,
                    lockBadgeVisible = false,
                    controlsFocusAllowed = true,
                    activeMenu = PlayerTopRightMenu.NONE,
                    trackState = trackState,
                    positionMs = 60_000L,
                    durationMs = 180_000L,
                    bufferedPositionMs = 90_000L,
                    isSeeking = false,
                    seekPreviewPositionMs = 60_000L,
                    seekDeltaAccumulatedMs = 0L,
                    seekPreviewBitmap = null,
                    rollbackNoticeMessage = null,
                    osdEvent = null,
                    focusTargets = focusTargets,
                    onExit = {},
                    onUnlockControls = {},
                    onToggleLockControls = {},
                    onTogglePlayPause = {},
                    onSeekBy = {},
                    onScrubStep = {},
                    onScrubTo = { _, _ -> },
                    onOpenMenu = { menu, _ -> openedMenu = menu },
                    onUserInteraction = {}
                )
            }
        }

        // Movie Media3 mode shows center controls, timeline, 6-button strip, and track summary
        composeRule.onNodeWithTag("player_center_controls").assertIsDisplayed()
        composeRule.onNodeWithTag("player_seek_back_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_play_pause_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_seek_forward_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_seek_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("player_bottom_lock_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_bottom_resize_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_bottom_speed_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_bottom_subtitle_button").assertIsDisplayed().performClick()
        assertEquals(PlayerTopRightMenu.SUBTITLES, openedMenu)
        composeRule.onNodeWithTag("player_bottom_source_button").assertIsDisplayed().performClick()
        assertEquals(PlayerTopRightMenu.SOURCES, openedMenu)
        composeRule.onNodeWithTag("player_bottom_tracks_button").assertIsDisplayed().performClick()
        assertEquals(PlayerTopRightMenu.AUDIO, openedMenu)
        composeRule.onNodeWithTag("player_episodes_menu_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_media3_hint_label").assertIsDisplayed()

        // TV Media3 mode shows Bölümler button in Top Bar
        composeRule.runOnIdle {
            mediaType = MediaType.TV
        }
        composeRule.onNodeWithTag("player_episodes_menu_button").assertIsDisplayed().performClick()
        assertEquals(PlayerTopRightMenu.EPISODES, openedMenu)

        // WebView mode hides Media3 center/seekbar/audio-subtitle controls honestly
        composeRule.runOnIdle {
            isMedia3 = false
        }
        composeRule.onNodeWithTag("player_center_controls").assertDoesNotExist()
        composeRule.onNodeWithTag("player_seek_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("player_webview_mode_label").assertIsDisplayed()
        composeRule.onNodeWithText("Web Oynatıcı · Test Kaynak").assertIsDisplayed()
    }

    @Test
    fun `Media3 PlayerView enforces single Compose control layer and applies resize modes`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val playerView = androidx.media3.ui.PlayerView(context)
        configureComposeControlledPlayerView(
            playerView,
            com.keyif.tv.domain.player.PlayerResizeMode.ZOOM
        )

        assertTrue(!playerView.useController)
        assertTrue(!playerView.controllerAutoShow)
        assertTrue(!playerView.isFocusable)
        assertEquals(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS, playerView.descendantFocusability)
        assertEquals(
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            playerView.resizeMode
        )

        configureComposeControlledPlayerView(
            playerView,
            com.keyif.tv.domain.player.PlayerResizeMode.FILL
        )
        assertEquals(
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL,
            playerView.resizeMode
        )
    }

    @Test
    fun `Unified Subtitles and Audio menu covers Altyazı, Ses-Dil, Arama, Senk, Görünüm, and Dosya tabs`() {
        var trackState by mutableStateOf(PlayerTrackState())
        var offsetMs by mutableLongStateOf(0L)
        var appearance by mutableStateOf(SubtitleAppearanceSettings())
        var searchState by mutableStateOf<SubtitleSearchUiState>(SubtitleSearchUiState.Idle)
        var selectedSub: PlayerSubtitleTrack? = null
        var disabledCalled = false
        var selectedAudio: PlayerAudioTrack? = null
        var autoAudioClicked = false
        var sourcesRedirected = false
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
                    onSelectAudioTrack = { selectedAudio = it },
                    onSelectAutoAudioTrack = { autoAudioClicked = true },
                    onOpenSourcesFromAudio = { sourcesRedirected = true },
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

        // Tab 1: Altyazı -> empty state initially
        composeRule.onNodeWithText("Altyazı / Ses").assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitle_tab_select").assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitle_empty_state").assertIsDisplayed()

        // Populate with pending external, embedded, unsupported ParserException tracks, and multi-audio + dub link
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
        val trAudio = PlayerAudioTrack("a_tr", 0, 0, "tr", "Türkçe", "5.1", "E-AC-3", isSupported = true, isSelected = true)
        val enAudio = PlayerAudioTrack("a_en", 0, 1, "en", "İngilizce", "Stereo", "AAC", isSupported = true, isSelected = false)
        val dubInfo = com.keyif.tv.domain.player.SeparateDubLinkInfo(
            linkIndex = 1,
            label = "VidyTR · 1080p",
            language = "Türkçe Dublaj",
            qualityLabel = "1080p"
        )
        composeRule.runOnIdle {
            trackState = PlayerTrackState(
                audioTracks = listOf(trAudio, enAudio),
                isAutoAudioSelected = false,
                separateDubLinks = listOf(dubInfo),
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

        // Tab 2: Ses / Dil -> switches audio tracks and triggers separate dub source redirect
        composeRule.onNodeWithTag("player_subtitle_tab_audio").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_audio_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("player_audio_auto_button").performClick()
        assertTrue(autoAudioClicked)
        composeRule.onNodeWithTag("player_audio_track_1").performClick()
        assertEquals(enAudio, selectedAudio)
        composeRule.onNodeWithTag("player_audio_open_sources_button").performScrollTo().performClick()
        assertTrue(sourcesRedirected)

        // Tab 3: Arama -> runs search & selects item
        composeRule.onNodeWithTag("player_subtitle_tab_search").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(searchTriggeredCount >= 1)
        composeRule.onNodeWithTag("player_subtitle_search_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("player_subtitle_search_result_0").assertIsDisplayed().performClick()
        assertEquals("https://subs.example.com/tr.srt", pickedSearchResult?.downloadUrl)

        // Tab 4: Senk -> ±250 ms & reset
        composeRule.onNodeWithTag("player_subtitle_tab_sync").performScrollTo().performClick()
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

        // Tab 5: Görünüm -> updates size, color preset & background opacity
        composeRule.onNodeWithTag("player_subtitle_tab_style").performScrollTo().performClick()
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

        // Tab 6: Dosya -> invokes picker callback
        composeRule.onNodeWithTag("player_subtitle_tab_local").performScrollTo().performClick()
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
    fun `Sources menu lists resolved links with provider, quality, metadata language, dub info, candidates, and built-in sources`() {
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
        val dubbedLink = ResolvedCloudStreamLink(
            id = "l2",
            providerId = "P1",
            providerName = "Provider One",
            sourceName = "VidyTR Dublaj",
            label = "1080p Dublaj",
            url = "https://cdn.example.com/2.m3u8",
            qualityLabel = "1080p",
            language = "Türkçe",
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
        var pickedQuality: PlayerVideoQualityTrack? = null
        var autoQualityPicked = false
        val qualityTracks = listOf(
            PlayerVideoQualityTrack("v0", 0, 0, 1920, 1080, 5_000_000, "1080p", isSupported = true, isSelected = true),
            PlayerVideoQualityTrack("v1", 0, 1, 1280, 720, 2_500_000, "720p", isSupported = true, isSelected = false)
        )

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = PlayerTopRightMenu.SOURCES,
                    sources = EmbedPlayerCatalog.getMoviePlayers(100),
                    selectedSourceIndex = 0,
                    onSelectSource = { pickedBuiltin = it },
                    cloudStreamProviderName = "Provider One",
                    cloudStreamLinks = listOf(activeLink, dubbedLink),
                    selectedCloudStreamIndex = 0,
                    usingCloudStreamSource = true,
                    providerCandidates = listOf(otherCandidate),
                    onSelectProviderCandidate = { pickedCandidate = it },
                    trackState = PlayerTrackState(
                        videoQualityTracks = qualityTracks,
                        isAutoVideoQualitySelected = true,
                        videoQualityLabel = "1080p"
                    ),
                    onSelectVideoQualityTrack = { pickedQuality = it },
                    onSelectAutoVideoQuality = { autoQualityPicked = true },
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

        composeRule.onNodeWithTag("player_video_quality_section").assertIsDisplayed()
        composeRule.onNodeWithTag("player_video_quality_auto").assertIsDisplayed().performClick()
        assertTrue(autoQualityPicked)
        composeRule.onNodeWithTag("player_video_quality_1").assertIsDisplayed().performClick()
        assertEquals(qualityTracks[1], pickedQuality)

        composeRule.onNodeWithTag("player_cs_link_0").assertIsDisplayed()
        composeRule.onNodeWithText("Provider One · HLS (M3U8) · TR Altyazılı", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("player_cs_link_1").assertIsDisplayed()
        composeRule.onNodeWithText("Provider One · HLS (M3U8) · Türkçe · Dublaj", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("player_cs_candidate_0").assertIsDisplayed().performScrollTo().performClick()
        assertEquals(otherCandidate, pickedCandidate)
        assertEquals(-1, pickedBuiltin)
    }

    @Test
    fun `Episodes drawer preserves Previous and Next episode navigation buttons`() {
        var prevCount = 0
        var nextCount = 0

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = PlayerTopRightMenu.EPISODES,
                    sources = emptyList(),
                    selectedSourceIndex = 0,
                    onSelectSource = {},
                    seasons = emptyList(),
                    drawerSeasonNumber = 1,
                    onSelectSeason = {},
                    episodes = emptyList(),
                    episodesLoading = false,
                    activeSeason = 1,
                    activeEpisode = 3,
                    episodeHistoryMap = emptyMap(),
                    onSelectEpisode = { _, _ -> },
                    onPreviousEpisode = { prevCount++ },
                    onNextEpisode = { nextCount++ },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag("player_prev_episode_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("player_next_episode_button").assertIsDisplayed().performClick()
        assertEquals(1, prevCount)
        assertEquals(1, nextCount)
    }

    @Test
    fun `Auto-hide timer waits 4 seconds, pauses when playback is paused or menu is open, and hides after closing menu`() {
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
                        trackState = PlayerTrackState(isPlaying = isPlaying)
                    )
                }
            }
        }

        // Paused -> remains visible past 4s
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(4_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()

        // Playing with menu open -> remains visible past 4s
        isPlaying = true
        menuOpen = true
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(4_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()

        // Menu closes while playing -> still visible at 2.5s, hides cleanly after 4s
        menuOpen = false
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(2_500L)
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(1_800L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("player_bottom_control_bar").assertDoesNotExist()
        assertNull(
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("player_bottom_control_bar"))
                .fetchSemanticsNodes()
                .firstOrNull()
        )
    }

    @Test
    fun `WebView playback keeps overlay honest without Media3 subtitle-speed-resize controls`() {
        composeRule.setContent {
            KeyifTvTheme {
                val focusTargets = remember { PlayerControlFocusTargets() }
                CloudStreamInternalPlayerOverlay(
                    mediaTitle = "Web Dizi",
                    mediaType = MediaType.TV,
                    episodeLabel = "S01 B01",
                    qualityBadge = "Web",
                    activeSourceTitle = "VidLink",
                    statusSubtitleText = "VidLink · İzlenen: 00:10",
                    isTrailerMode = false,
                    isMedia3Active = false,
                    isBuffering = false,
                    controlsVisible = true,
                    isControlsLocked = false,
                    lockBadgeVisible = false,
                    controlsFocusAllowed = true,
                    activeMenu = PlayerTopRightMenu.NONE,
                    trackState = PlayerTrackState(),
                    positionMs = 0L,
                    durationMs = 0L,
                    bufferedPositionMs = 0L,
                    isSeeking = false,
                    seekPreviewPositionMs = 0L,
                    seekDeltaAccumulatedMs = 0L,
                    seekPreviewBitmap = null,
                    rollbackNoticeMessage = null,
                    osdEvent = null,
                    focusTargets = focusTargets,
                    onExit = {},
                    onUnlockControls = {},
                    onToggleLockControls = {},
                    onTogglePlayPause = {},
                    onSeekBy = {},
                    onScrubStep = {},
                    onScrubTo = { _, _ -> },
                    onOpenMenu = { _, _ -> },
                    onUserInteraction = {}
                )
            }
        }

        composeRule.onNodeWithTag("player_bottom_speed_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_bottom_resize_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_bottom_subtitle_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_bottom_tracks_button").assertDoesNotExist()
        composeRule.onNodeWithTag("player_sources_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_episodes_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_webview_mode_label").assertIsDisplayed()
    }

    @Test
    fun `Audio menu distinguishes empty, single-unsupported, single-supported, missing-language, error-banner, and multi-track states`() {
        var trackState by mutableStateOf(PlayerTrackState())

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = PlayerTopRightMenu.AUDIO,
                    sources = emptyList(),
                    selectedSourceIndex = 0,
                    onSelectSource = {},
                    trackState = trackState,
                    onSelectAudioTrack = {},
                    onSelectAutoAudioTrack = {},
                    onOpenSourcesFromAudio = {},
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

        // State 1: Empty audio tracks
        composeRule.onNodeWithTag("player_audio_empty_state").assertIsDisplayed()

        // State 2: Single UNSUPPORTED track must NOT render as a normal playable single-track card
        composeRule.runOnIdle {
            trackState = PlayerTrackState(
                audioTracks = listOf(
                    PlayerAudioTrack(
                        id = "bad_single",
                        groupIndex = 0,
                        trackIndex = 0,
                        languageCode = "en",
                        displayName = "İngilizce",
                        channelLayoutLabel = "7.1",
                        codecLabel = "TrueHD",
                        isSupported = false,
                        isSelected = false
                    )
                )
            )
        }
        composeRule.onNodeWithTag("player_audio_unsupported_state").assertIsDisplayed()
        composeRule.onNodeWithTag("player_audio_single_track_info").assertDoesNotExist()
        composeRule.onNodeWithTag("player_audio_unsupported_track_0").assertIsDisplayed()

        // State 3: Single supported track with missing language metadata
        composeRule.runOnIdle {
            trackState = PlayerTrackState(
                audioTracks = listOf(
                    PlayerAudioTrack(
                        id = "ok_single_nolang",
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
                )
            )
        }
        composeRule.onNodeWithTag("player_audio_single_track_info").assertIsDisplayed()
        composeRule.onNodeWithText("Parça dil bilgisi bulunmuyor", substring = true).assertIsDisplayed()

        // State 4 & 5 & 6: Multiple tracks (same language variants + unsupported + error banner + preferred auto badge)
        composeRule.runOnIdle {
            trackState = PlayerTrackState(
                audioTracks = listOf(
                    PlayerAudioTrack("a0", 0, 0, "tr", "Türkçe", "5.1", "E-AC-3", isSupported = true, isSelected = true),
                    PlayerAudioTrack("a1", 0, 1, "tr", "Türkçe", "Stereo", "AAC", isSupported = true, isSelected = false),
                    PlayerAudioTrack("a2", 1, 0, "en", "İngilizce", "7.1", "DTS-HD", isSupported = false, isSelected = false)
                ),
                isAutoAudioSelected = true,
                preferredAudioAutoSelected = true,
                activeAudioError = "Seçilen ses parçası etkinleştirilemedi."
            )
        }
        composeRule.onNodeWithTag("player_audio_error_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("player_audio_auto_button").assertIsDisplayed()
        composeRule.onNodeWithTag("player_audio_group_header_0").assertIsDisplayed()
        composeRule.onNodeWithText("Tercih · Çalıyor").assertIsDisplayed()
        composeRule.onNodeWithText("Desteklenmiyor").assertIsDisplayed()
    }

    @Test
    fun `PreferredAudioLanguageSettingsCard displays presets and updates chosen audio language`() {
        var selectedLang by mutableStateOf("")

        composeRule.setContent {
            KeyifTvTheme {
                com.keyif.tv.ui.screens.PreferredAudioLanguageSettingsCard(
                    preferredAudioLanguage = selectedLang,
                    onSelectAudioLanguage = { selectedLang = it }
                )
            }
        }

        composeRule.onNodeWithTag("preferred_audio_language_settings_card").assertIsDisplayed()
        composeRule.onNodeWithTag("preferred_audio_lang_chip_auto").assertIsDisplayed()
        composeRule.onNodeWithTag("preferred_audio_lang_chip_tr").assertIsDisplayed().performClick()
        assertEquals("tr", selectedLang)

        composeRule.onNodeWithTag("preferred_audio_lang_chip_en").assertIsDisplayed().performClick()
        assertEquals("en", selectedLang)
    }
}
