package com.keyif.tv.ui

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import com.keyif.tv.cloudstream.BuiltInCloudStreamRepoSpec
import com.keyif.tv.cloudstream.CloudStreamManagerUiState
import com.keyif.tv.cloudstream.CloudStreamRepoConfig
import com.keyif.tv.cloudstream.LinkResolutionResult
import com.keyif.tv.cloudstream.MatchConfidence
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ProviderSearchStatus
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import com.keyif.tv.config.ProjectApiConfig
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.EmbedPlayerCatalog
import com.keyif.tv.domain.player.PlaybackQualityRange
import com.keyif.tv.ui.navigation.TvRoutes
import com.keyif.tv.ui.player.AutoSourceScanPhase
import com.keyif.tv.ui.player.TvPlayerAutoScanFailedOverlay
import com.keyif.tv.ui.player.TvPlayerAutoScanOverlay
import com.keyif.tv.ui.screens.LinkResolutionUiState
import com.keyif.tv.ui.screens.PlaybackQualitySettingsCard
import com.keyif.tv.ui.screens.ProviderRowUiState
import com.keyif.tv.ui.screens.RepositorySecurityConsentDialog
import com.keyif.tv.ui.screens.SourceSelectionScreenContent
import com.keyif.tv.ui.screens.SourceSelectionUiState
import com.keyif.tv.ui.screens.pluginManagementSettingsItems
import com.keyif.tv.ui.theme.KeyifTvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CloudStreamUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `RepositorySecurityConsentDialog discloses same-process risks and triggers accept or decline`() {
        var accepted = false
        var declined = false
        val repo = CloudStreamRepoConfig(
            url = "https://repo.example.com/repo.json",
            name = "Örnek Depo",
            consentGranted = false,
            shortCode = "ornek"
        )

        composeRule.setContent {
            KeyifTvTheme {
                RepositorySecurityConsentDialog(
                    repo = repo,
                    onAccept = { accepted = true },
                    onDismiss = { declined = true }
                )
            }
        }

        composeRule.onNodeWithTag("repo_security_consent_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("consent_repo_resolved_summary").assertIsDisplayed()
        composeRule.onNodeWithText("Kısa Kod: ornek", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Çözümlenen Adres: https://repo.example.com/repo.json", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("PathClassLoader", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("SHA-256", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("consent_accept_button").performClick()
        assertTrue(accepted)

        composeRule.onNodeWithTag("consent_decline_button").performClick()
        assertTrue(declined)
    }

    @Test
    fun `SourceSelectionScreenContent shows only matched provider rows, overall scan progress, resolved links, and built-in sources`() {
        val candidate = ProviderSearchResult(
            providerId = "FastProvider",
            providerName = "FastProvider",
            providerLang = "tr",
            title = "Interstellar",
            url = "https://fast.example.com/interstellar",
            year = 2014,
            tvTypeName = "Movie",
            matchScore = 115,
            matchConfidence = MatchConfidence.EXACT,
            matchReason = "Tam başlık eşleşmesi · Yıl (2014)"
        )
        val link = ResolvedCloudStreamLink(
            id = "l1",
            providerId = "FastProvider",
            providerName = "FastProvider",
            sourceName = "FastCDN",
            label = "Ana Sunucu",
            url = "https://cdn.example.com/master.m3u8",
            quality = 1080,
            qualityLabel = "1080p",
            streamTypeName = "HLS (M3U8)",
            isDirectStream = true,
            subtitles = listOf(ResolvedSubtitleTrack("https://cdn.example.com/tr.vtt", "tr", "Türkçe", "text/vtt"))
        )
        val state = SourceSelectionUiState(
            mediaId = 157336,
            mediaType = MediaType.MOVIE,
            season = 0,
            episode = 0,
            mediaTitle = "Interstellar",
            isSearchingProviders = true,
            hasActiveProviders = true,
            providerRows = listOf(
                ProviderRowUiState(
                    providerId = "FastProvider",
                    providerName = "FastProvider",
                    providerLang = "tr",
                    status = ProviderSearchStatus.MATCHED,
                    results = listOf(candidate),
                    latencyMs = 240L
                ),
                ProviderRowUiState(
                    providerId = "PendingProvider",
                    providerName = "PendingProvider",
                    providerLang = "en",
                    status = ProviderSearchStatus.PENDING
                ),
                ProviderRowUiState(
                    providerId = "SearchingProvider",
                    providerName = "SearchingProvider",
                    providerLang = "en",
                    status = ProviderSearchStatus.SEARCHING
                ),
                ProviderRowUiState(
                    providerId = "EmptyProvider",
                    providerName = "EmptyProvider",
                    providerLang = "en",
                    status = ProviderSearchStatus.EMPTY
                ),
                ProviderRowUiState(
                    providerId = "BrokenProvider",
                    providerName = "BrokenProvider",
                    providerLang = "en",
                    status = ProviderSearchStatus.ERROR,
                    errorMessage = "Zaman aşımı"
                )
            ),
            linkResolution = LinkResolutionUiState.Loaded(
                candidate = candidate,
                result = LinkResolutionResult(
                    providerId = "FastProvider",
                    providerName = "FastProvider",
                    loadedTitle = "Interstellar",
                    targetSeason = 0,
                    targetEpisode = 0,
                    links = listOf(link),
                    subtitles = link.subtitles
                )
            ),
            builtInSources = EmbedPlayerCatalog.getMoviePlayers(157336)
        )

        var selectedLinkIdx = -1
        var selectedBuiltInIdx = -1

        composeRule.setContent {
            KeyifTvTheme {
                SourceSelectionScreenContent(
                    state = state,
                    onBack = {},
                    onManagePlugins = {},
                    onRefreshAll = {},
                    onRetryProvider = {},
                    onSelectCandidate = {},
                    onDismissResolvedLinks = {},
                    onSelectResolvedLink = { selectedLinkIdx = it },
                    onSelectBuiltInSource = { selectedBuiltInIdx = it }
                )
            }
        }

        // Overall scan status & banner
        composeRule.onNodeWithTag("source_search_status_text")
            .assertIsDisplayed()
            .assertTextEquals("5 eklenti taranıyor · 1 eşleşme bulundu")
        composeRule.onNodeWithTag("cloudstream_scan_progress_banner").assertIsDisplayed()

        // Resolved links panel
        composeRule.onNodeWithTag("resolved_links_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("resolved_link_0").performClick()
        assertEquals(0, selectedLinkIdx)

        // Matched provider row MUST exist; PENDING/SEARCHING/EMPTY/ERROR rows MUST NOT exist
        composeRule.onNodeWithTag("source_selection_list")
            .performScrollToKey("cs_row_FastProvider")
        composeRule.onNodeWithTag("provider_row_FastProvider").assertIsDisplayed()
        composeRule.onNodeWithTag("provider_row_PendingProvider").assertDoesNotExist()
        composeRule.onNodeWithTag("provider_row_SearchingProvider").assertDoesNotExist()
        composeRule.onNodeWithTag("provider_row_EmptyProvider").assertDoesNotExist()
        composeRule.onNodeWithTag("provider_row_BrokenProvider").assertDoesNotExist()
        composeRule.onNodeWithText("Zaman aşımı", substring = true).assertDoesNotExist()

        // Built-in sources remain accessible
        composeRule.onNodeWithTag("source_selection_list")
            .performScrollToKey("builtin_vidlink_1")
        composeRule.onNodeWithTag("builtin_source_vidlink_1").performClick()
        assertEquals(0, selectedBuiltInIdx)
    }

    @Test
    fun `SourceSelectionScreenContent displays empty CloudStream message and quality-filtered links message`() {
        val candidate = ProviderSearchResult(
            providerId = "FastProvider",
            providerName = "FastProvider",
            providerLang = "tr",
            title = "Interstellar",
            url = "https://fast.example.com/interstellar",
            year = 2014,
            tvTypeName = "Movie",
            matchScore = 115,
            matchConfidence = MatchConfidence.EXACT,
            matchReason = "Tam başlık eşleşmesi"
        )
        var settingsOpened = false
        val state = SourceSelectionUiState(
            mediaId = 157336,
            mediaType = MediaType.MOVIE,
            season = 0,
            episode = 0,
            mediaTitle = "Interstellar",
            isSearchingProviders = false,
            hasActiveProviders = true,
            minPlaybackQuality = 720,
            maxPlaybackQuality = 1080,
            providerRows = listOf(
                ProviderRowUiState(
                    providerId = "EmptyProvider",
                    providerName = "EmptyProvider",
                    providerLang = "tr",
                    status = ProviderSearchStatus.EMPTY
                )
            ),
            linkResolution = LinkResolutionUiState.Loaded(
                candidate = candidate,
                result = LinkResolutionResult(
                    providerId = "FastProvider",
                    providerName = "FastProvider",
                    loadedTitle = "Interstellar",
                    targetSeason = 0,
                    targetEpisode = 0,
                    links = emptyList(),
                    subtitles = emptyList()
                ),
                totalLinksBeforeQualityFilter = 2
            ),
            builtInSources = emptyList()
        )

        composeRule.setContent {
            KeyifTvTheme {
                SourceSelectionScreenContent(
                    state = state,
                    onBack = {},
                    onManagePlugins = {},
                    onRefreshAll = {},
                    onRetryProvider = {},
                    onSelectCandidate = {},
                    onDismissResolvedLinks = {},
                    onSelectResolvedLink = {},
                    onSelectBuiltInSource = {},
                    onOpenPlaybackSettings = { settingsOpened = true }
                )
            }
        }

        composeRule.onNodeWithTag("resolved_links_empty_message")
            .assertIsDisplayed()
            .assertTextContains("720p – 1080p", substring = true)
        composeRule.onNodeWithTag("resolved_links_quality_settings_button").assertIsDisplayed().performClick()
        assertTrue(settingsOpened)

        composeRule.onNodeWithTag("source_selection_list")
            .performScrollToKey("cloudstream_no_matches_card")
        composeRule.onNodeWithTag("cloudstream_no_matches_card").assertIsDisplayed()
        composeRule.onNodeWithText("Bu içerik için uygun CloudStream kaynağı bulunamadı.").assertIsDisplayed()
    }

    @Test
    fun `PlaybackQualitySettingsCard displays min and max selectors, clamps inverted selection, and supports reset`() {
        var selectedMax = -1
        var selectedMin = -1
        var resetCalled = false

        composeRule.setContent {
            KeyifTvTheme {
                PlaybackQualitySettingsCard(
                    minQuality = 720,
                    maxQuality = 1080,
                    statusMessage = "Görüntü kalitesi aralığı güncellendi: 720p – 1080p",
                    onSelectMaxQuality = { selectedMax = it },
                    onSelectMinQuality = { selectedMin = it },
                    onResetDefaults = { resetCalled = true }
                )
            }
        }

        composeRule.onNodeWithTag("playback_quality_settings_card").assertIsDisplayed()
        composeRule.onNodeWithTag("playback_quality_range_summary").assertIsDisplayed()
        composeRule.onNodeWithText("720p – 1080p").assertIsDisplayed()
        composeRule.onNodeWithText("En yüksek görüntü kalitesi").assertIsDisplayed()
        composeRule.onNodeWithText("En düşük görüntü kalitesi").assertIsDisplayed()

        composeRule.onNodeWithTag("max_quality_chip_480").performClick()
        assertEquals(480, selectedMax)

        composeRule.onNodeWithTag("min_quality_chip_1440").performClick()
        assertEquals(1440, selectedMin)

        composeRule.onNodeWithTag("playback_quality_reset_button").performClick()
        assertTrue(resetCalled)
    }

    @Test
    fun `TvPlayerAutoScanOverlay displays status messages and triggers cancel`() {
        var cancelClicked = false

        composeRule.setContent {
            KeyifTvTheme {
                TvPlayerAutoScanOverlay(
                    mediaTitle = "Breaking Bad",
                    episodeLabel = "S02 B05",
                    scanningState = AutoSourceScanPhase.Scanning(
                        totalProviders = 12,
                        matchedCount = 3,
                        resolvingLinks = true,
                        activeProviderName = "FastProvider"
                    ),
                    onCancelAndBack = { cancelClicked = true }
                )
            }
        }

        composeRule.onNodeWithTag("player_autoscan_loading_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Kaynaklar aranıyor...").assertIsDisplayed()
        composeRule.onNodeWithText("12 sağlayıcı taranıyor").assertIsDisplayed()
        composeRule.onNodeWithText("3 uygun eşleşme bulundu").assertIsDisplayed()
        composeRule.onNodeWithText("Kaynak bağlantıları kontrol ediliyor... (FastProvider)").assertIsDisplayed()
        composeRule.onNodeWithTag("player_autoscan_cancel_button").performClick()
        assertTrue(cancelClicked)
    }

    @Test
    fun `TvPlayerAutoScanFailedOverlay displays failure actions and triggers callbacks`() {
        var retryClicked = false
        var manualClicked = false
        var settingsClicked = false
        var backClicked = false

        composeRule.setContent {
            KeyifTvTheme {
                TvPlayerAutoScanFailedOverlay(
                    mediaTitle = "Breaking Bad",
                    episodeLabel = "S02 B05",
                    failedState = AutoSourceScanPhase.Failed(
                        title = "Uygun kaynak bulunamadı",
                        message = "Tercih ettiğiniz 720p – 1080p aralığında oynatılabilir kaynak bulunamadı.",
                        qualityFilteredOut = true,
                        qualityRangeLabel = "720p – 1080p",
                        usedRange = PlaybackQualityRange(720, 1080)
                    ),
                    onRetry = { retryClicked = true },
                    onOpenManualSources = { manualClicked = true },
                    onOpenPlaybackSettings = { settingsClicked = true },
                    onBack = { backClicked = true }
                )
            }
        }

        composeRule.onNodeWithTag("player_autoscan_failed_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Uygun kaynak bulunamadı").assertIsDisplayed()
        composeRule.onNodeWithTag("player_autoscan_retry_button").performClick()
        assertTrue(retryClicked)
        composeRule.onNodeWithTag("player_autoscan_manual_sources_button").performClick()
        assertTrue(manualClicked)
        composeRule.onNodeWithTag("player_autoscan_quality_settings_button").performClick()
        assertTrue(settingsClicked)
        composeRule.onNodeWithTag("player_autoscan_back_button").performClick()
        assertTrue(backClicked)
    }

    @Test
    fun `TvRoutes player encodes autoCloudStream while preserving TV season episode and trailer route`() {
        val tvAutoRoute = TvRoutes.player(
            id = 1396,
            type = MediaType.TV,
            season = 3,
            episode = 7,
            autoCloudStream = true
        )
        assertEquals(
            "player/tv/1396?season=3&episode=7&trailerKey=&sessionId=&sourceIndex=0&autoCloudStream=true",
            tvAutoRoute
        )

        val trailerRoute = TvRoutes.player(
            id = 157336,
            type = MediaType.MOVIE,
            trailerKey = "zSWdZVtXT7E",
            autoCloudStream = false
        )
        assertEquals(
            "player/movie/157336?season=0&episode=0&trailerKey=zSWdZVtXT7E&sessionId=&sourceIndex=0&autoCloudStream=false",
            trailerRoute
        )
    }

    @Test
    fun `pluginManagementSettingsItems displays built-in badge, short code chips, short code badge, and restore action`() {
        assertEquals("https://repo.bigbullapp.com/repo.json", ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_URL)
        val builtInRepo = CloudStreamRepoConfig(
            url = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_URL,
            name = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_NAME,
            description = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_DESCRIPTION,
            enabled = true,
            consentGranted = true,
            isBuiltIn = true,
            shortCode = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_SHORT_CODE
        )
        val restorableSpec = BuiltInCloudStreamRepoSpec(
            url = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_URL,
            name = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_NAME
        )
        var restoredUrl = ""
        var clickedShortCode = ""

        composeRule.setContent {
            KeyifTvTheme {
                LazyColumn {
                    pluginManagementSettingsItems(
                        uiState = CloudStreamManagerUiState(
                            repositories = listOf(builtInRepo),
                            restorableBuiltInRepos = listOf(restorableSpec),
                            shortCodePresets = ProjectApiConfig.defaultCloudStreamShortCodePresets
                        ),
                        repoUrlDraft = "",
                        onRepoUrlDraftChange = {},
                        onAddRepository = {},
                        onRequestConsent = {},
                        onRevokeConsent = {},
                        onSyncRepository = {},
                        onToggleRepoEnabled = { _, _ -> },
                        onRemoveRepository = {},
                        onRestoreBuiltInRepository = { restoredUrl = it },
                        onQuickAddShortCode = { clickedShortCode = it },
                        onEnableOrRequestConsentPlugin = {},
                        onDisablePlugin = {},
                        onUpdatePlugin = {},
                        onUninstallPlugin = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("short_code_chip_bigbull").assertIsDisplayed().performClick()
        assertEquals("bigbull", clickedShortCode)

        composeRule.onNodeWithTag("repo_builtin_badge_BigBull App").assertIsDisplayed()
        composeRule.onNodeWithTag("repo_shortcode_badge_bigbull").assertIsDisplayed()
        composeRule.onNodeWithTag("restore_builtin_repo_button").assertIsDisplayed().performClick()
        assertEquals(ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_URL, restoredUrl)
    }
}
