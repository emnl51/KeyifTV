package com.keyif.tv.ui.player

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.ExternalPlayerCapabilities
import com.keyif.tv.domain.player.ExternalPlayerDescriptor
import com.keyif.tv.domain.player.KnownExternalPlayer
import com.keyif.tv.domain.player.PlayerResizeMode
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.ui.screens.PlaybackDefaultsSettingsCard
import com.keyif.tv.ui.screens.PlayerRoutingSettingsCard
import com.keyif.tv.ui.theme.KeyifTvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land")
class CloudStreamPlayerSuiteRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `Bottom strip enforces exact CloudStream order and Lock, Seek Preview, OSD, Speed, and Resize menus work`() {
        var locked by mutableStateOf(false)
        var lockBadge by mutableStateOf(false)
        var isSeeking by mutableStateOf(false)
        var speed by mutableFloatStateOf(1.0f)
        var resizeMode by mutableStateOf(PlayerResizeMode.FIT)
        var activeMenu by mutableStateOf(PlayerTopRightMenu.NONE)
        var osd by mutableStateOf<PlayerOsdEvent?>(null)

        composeRule.setContent {
            KeyifTvTheme {
                val focusTargets = remember { PlayerControlFocusTargets() }
                CloudStreamInternalPlayerOverlay(
                    mediaTitle = "CloudStream Redesign",
                    mediaType = MediaType.MOVIE,
                    episodeLabel = "",
                    qualityBadge = "1080p",
                    activeSourceTitle = "FastCDN · 1080p",
                    statusSubtitleText = "FastCDN · 1080p",
                    isTrailerMode = false,
                    isMedia3Active = true,
                    isBuffering = true,
                    controlsVisible = true,
                    isControlsLocked = locked,
                    lockBadgeVisible = lockBadge,
                    controlsFocusAllowed = true,
                    activeMenu = activeMenu,
                    trackState = PlayerTrackState(
                        isPlaying = true,
                        playbackSpeed = speed,
                        resizeMode = resizeMode
                    ),
                    positionMs = 95_000L,
                    durationMs = 300_000L,
                    bufferedPositionMs = 150_000L,
                    isSeeking = isSeeking,
                    seekPreviewPositionMs = 115_000L,
                    seekDeltaAccumulatedMs = 20_000L,
                    seekPreviewBitmap = null,
                    rollbackNoticeMessage = null,
                    osdEvent = osd,
                    focusTargets = focusTargets,
                    onExit = {},
                    onUnlockControls = {
                        locked = false
                        lockBadge = false
                    },
                    onToggleLockControls = {
                        locked = true
                        lockBadge = true
                    },
                    onTogglePlayPause = {},
                    onSeekBy = {},
                    onScrubStep = {},
                    onScrubTo = { _, _ -> },
                    onOpenMenu = { menu, _ -> activeMenu = menu },
                    onUserInteraction = {}
                )
            }
        }

        // Verify exact CloudStream horizontal order:
        // 1. Lock -> 2. Resize -> 3. Speed -> 4. Subtitle -> 5. Source -> 6. Tracks
        val orderedTags = listOf(
            "player_bottom_lock_button",
            "player_bottom_resize_button",
            "player_bottom_speed_button",
            "player_bottom_subtitle_button",
            "player_bottom_source_button",
            "player_bottom_tracks_button"
        )
        val leftCoords = orderedTags.map { tag ->
            composeRule.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.left
        }
        for (i in 0 until leftCoords.lastIndex) {
            assertTrue(
                "Expected ${orderedTags[i]} (${leftCoords[i]}) to be left of ${orderedTags[i + 1]} (${leftCoords[i + 1]})",
                leftCoords[i] < leftCoords[i + 1]
            )
        }

        // Verify center buffering chip, elapsed & remaining timestamps
        composeRule.onNodeWithTag("player_center_buffering_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("player_elapsed_time").assertIsDisplayed()
        composeRule.onNodeWithTag("player_remaining_time").assertIsDisplayed()

        // Seeking displays preview card with timestamp & accumulated delta
        composeRule.runOnIdle { isSeeking = true }
        composeRule.onNodeWithTag("player_seek_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("player_seek_preview_time").assertIsDisplayed()
        composeRule.onNodeWithText("+20 sn").assertIsDisplayed()

        // Lock button hides full controls and reveals unlock pill
        composeRule.onNodeWithTag("player_bottom_lock_button").performClick()
        composeRule.onNodeWithTag("player_bottom_control_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("player_locked_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("player_unlock_button").performClick()
        composeRule.onNodeWithTag("player_bottom_control_bar").assertIsDisplayed()

        // OSD pill displays properly
        composeRule.runOnIdle {
            osd = PlayerOsdEvent(iconType = PlayerOsdIconType.SPEED, title = "Oynatma Hızı", detail = "1.5x")
        }
        composeRule.onNodeWithTag("player_transient_osd").assertIsDisplayed()
        composeRule.onNodeWithText("Oynatma Hızı · 1.5x").assertIsDisplayed()
    }

    @Test
    fun `Speed and Resize menus apply selection and save defaults, and Sources exposes External Player action`() {
        var activeMenu by mutableStateOf(PlayerTopRightMenu.SPEED)
        var speed by mutableFloatStateOf(1.0f)
        var savedDefaultSpeed by mutableFloatStateOf(1.0f)
        var resizeMode by mutableStateOf(PlayerResizeMode.FIT)
        var savedDefaultResize by mutableStateOf(PlayerResizeMode.FIT)
        var canOpenExternal by mutableStateOf(true)
        var externalReason by mutableStateOf<String?>(null)
        var openExternalClicks = 0

        composeRule.setContent {
            KeyifTvTheme {
                PlayerTopRightMenuHost(
                    activeMenu = activeMenu,
                    sources = emptyList(),
                    selectedSourceIndex = 0,
                    onSelectSource = {},
                    cloudStreamLinks = listOf(
                        ResolvedCloudStreamLink(
                            id = "l1",
                            providerId = "P1",
                            providerName = "P1",
                            sourceName = "CDN",
                            label = "1080p",
                            url = "https://cdn.example.com/movie.mp4",
                            qualityLabel = "1080p"
                        )
                    ),
                    selectedCloudStreamIndex = 0,
                    usingCloudStreamSource = true,
                    trackState = PlayerTrackState(playbackSpeed = speed, resizeMode = resizeMode),
                    onSelectPlaybackSpeed = { speed = it },
                    onSaveDefaultPlaybackSpeed = { savedDefaultSpeed = it },
                    onSelectResizeMode = { resizeMode = it },
                    onSaveDefaultResizeMode = { savedDefaultResize = it },
                    canOpenExternalPlayer = canOpenExternal,
                    externalPlayerUnavailableReason = externalReason,
                    onOpenExternalPlayer = { openExternalClicks++ },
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

        // Speed menu
        composeRule.onNodeWithTag("player_speed_option_1.5x").assertIsDisplayed().performClick()
        assertEquals(1.5f, speed, 0.01f)
        composeRule.onNodeWithTag("player_speed_save_default_button").performClick()
        assertEquals(1.5f, savedDefaultSpeed, 0.01f)

        // Resize menu
        composeRule.runOnIdle { activeMenu = PlayerTopRightMenu.RESIZE }
        composeRule.onNodeWithTag("player_resize_option_ratio_16_9").assertIsDisplayed().performClick()
        assertEquals(PlayerResizeMode.RATIO_16_9, resizeMode)
        composeRule.onNodeWithTag("player_resize_save_default_button").performClick()
        assertEquals(PlayerResizeMode.RATIO_16_9, savedDefaultResize)

        // Sources external player bridge
        composeRule.runOnIdle { activeMenu = PlayerTopRightMenu.SOURCES }
        composeRule.onNodeWithTag("player_open_external_from_sources").assertIsDisplayed().performClick()
        assertEquals(1, openExternalClicks)

        // Blocked DRM reason disables button and shows explanation
        composeRule.runOnIdle {
            canOpenExternal = false
            externalReason = "DRM korumalı içerikler yalnızca dahili oynatıcıda açılır."
        }
        composeRule.onNodeWithTag("player_open_external_from_sources").assertIsNotEnabled()
        composeRule.onNodeWithTag("player_external_unavailable_reason").assertIsDisplayed()
    }

    @Test
    fun `ExternalPlayerChooserOverlay and ExternalPlayerStatusOverlay handle AlwaysAsk and fallback actions`() {
        var choseInternal = false
        var chosenPlayer: ExternalPlayerDescriptor? = null
        var showStatus by mutableStateOf(false)
        var statusChooseOtherClicked = false

        val vlc = ExternalPlayerDescriptor(
            packageName = KnownExternalPlayer.VLC.packageName,
            displayName = "VLC",
            isInstalled = true,
            isKnownPreset = true,
            capabilities = ExternalPlayerCapabilities(false, false, false, true, true, true)
        )
        val just = ExternalPlayerDescriptor(
            packageName = KnownExternalPlayer.JUST_PLAYER.packageName,
            displayName = "Just Player",
            isInstalled = true,
            isKnownPreset = true,
            capabilities = ExternalPlayerCapabilities(true, true, true, true, true, true)
        )

        composeRule.setContent {
            KeyifTvTheme {
                if (!showStatus) {
                    ExternalPlayerChooserOverlay(
                        mediaTitle = "Test Film",
                        episodeLabel = "",
                        sourceTitle = "DirectCDN · 1080p",
                        installedPlayers = listOf(vlc, just),
                        compatibilityWarnings = mapOf(
                            vlc.packageName to "VLC kaynak Referer başlığını iletemiyor."
                        ),
                        onSelectInternalPlayer = { choseInternal = true },
                        onSelectExternalPlayer = { chosenPlayer = it },
                        onCancel = {}
                    )
                } else {
                    ExternalPlayerStatusOverlay(
                        title = "Harici Oynatıcıdan Dönüldü",
                        message = "Just Player oturumu kapandı · 12:30 konumunda.",
                        isBlockedError = false,
                        onContinueInternal = { choseInternal = true },
                        onChooseAnotherPlayer = { statusChooseOtherClicked = true },
                        onBack = {}
                    )
                }
            }
        }

        // VLC disabled due to warning; Just Player enabled; Internal available
        composeRule.onNodeWithTag("chooser_external_${vlc.packageName}").assertIsNotEnabled()
        composeRule.onNodeWithTag("chooser_external_${just.packageName}").performClick()
        assertEquals(just.packageName, chosenPlayer?.packageName)
        composeRule.onNodeWithTag("chooser_internal_player_button").performClick()
        assertTrue(choseInternal)

        // Status overlay
        choseInternal = false
        composeRule.runOnIdle { showStatus = true }
        composeRule.onNodeWithTag("external_player_status_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("external_choose_other_button").performClick()
        assertTrue(statusChooseOtherClicked)
        composeRule.onNodeWithTag("external_fallback_internal_button").performClick()
        assertTrue(choseInternal)
    }

    @Test
    fun `Settings PlayerRoutingSettingsCard and PlaybackDefaultsSettingsCard update preferences interactively`() {
        var mode by mutableStateOf(com.keyif.tv.domain.player.PlayerMode.INTERNAL)
        var preferredPkg by mutableStateOf("")
        var subLang by mutableStateOf("")
        var speed by mutableFloatStateOf(1.0f)
        var resize by mutableStateOf(PlayerResizeMode.FIT)
        var offsetMs by mutableLongStateOf(0L)

        val vlc = ExternalPlayerDescriptor(
            packageName = KnownExternalPlayer.VLC.packageName,
            displayName = "VLC",
            isInstalled = true,
            isKnownPreset = true,
            capabilities = ExternalPlayerCapabilities(false, false, false, true, true, true)
        )

        composeRule.setContent {
            KeyifTvTheme {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxSize()
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    PlayerRoutingSettingsCard(
                        playerMode = mode,
                        preferredExternalPackage = preferredPkg,
                        discoveredPlayers = listOf(vlc),
                        onSelectPlayerMode = { mode = it },
                        onSelectExternalPlayer = { pkg, _ -> preferredPkg = pkg }
                    )
                    PlaybackDefaultsSettingsCard(
                        preferredSubtitleLanguage = subLang,
                        defaultSpeed = speed,
                        defaultResizeMode = resize,
                        defaultSubtitleOffsetMs = offsetMs,
                        onSelectSubtitleLanguage = { code, _ -> subLang = code },
                        onSelectDefaultSpeed = { speed = it },
                        onSelectDefaultResizeMode = { resize = it },
                        onAdjustDefaultSubtitleOffset = { offsetMs = it }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("player_mode_chip_external").performScrollTo().performClick()
        assertEquals(com.keyif.tv.domain.player.PlayerMode.EXTERNAL, mode)
        composeRule.onNodeWithTag("preferred_external_chip_${vlc.packageName}").performScrollTo().performClick()
        assertEquals(vlc.packageName, preferredPkg)

        composeRule.onNodeWithTag("preferred_sub_lang_chip_off").performScrollTo().performClick()
        assertEquals("off", subLang)
        composeRule.onNodeWithTag("default_speed_chip_1.25x").performScrollTo().performClick()
        assertEquals(1.25f, speed, 0.01f)
        composeRule.onNodeWithTag("default_resize_chip_zoom").performScrollTo().performClick()
        assertEquals(PlayerResizeMode.ZOOM, resize)
        composeRule.onNodeWithTag("default_sub_offset_plus_button").performScrollTo().performClick()
        assertEquals(250L, offsetMs)
    }
}
