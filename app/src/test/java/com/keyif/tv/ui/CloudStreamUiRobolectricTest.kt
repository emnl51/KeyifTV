package com.keyif.tv.ui

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.assertIsDisplayed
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
import com.keyif.tv.ui.screens.LinkResolutionUiState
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
    fun `SourceSelectionScreenContent shows progressive provider rows, resolved links, and built-in sources`() {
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
            isSearchingProviders = false,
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
        var retriedProvider = ""

        composeRule.setContent {
            KeyifTvTheme {
                SourceSelectionScreenContent(
                    state = state,
                    onBack = {},
                    onManagePlugins = {},
                    onRefreshAll = {},
                    onRetryProvider = { retriedProvider = it },
                    onSelectCandidate = {},
                    onDismissResolvedLinks = {},
                    onSelectResolvedLink = { selectedLinkIdx = it },
                    onSelectBuiltInSource = { selectedBuiltInIdx = it }
                )
            }
        }

        composeRule.onNodeWithTag("resolved_links_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("resolved_link_0").performClick()
        assertEquals(0, selectedLinkIdx)

        composeRule.onNodeWithTag("source_selection_list")
            .performScrollToKey("cs_row_BrokenProvider")
        composeRule.onNodeWithTag("retry_provider_BrokenProvider").performClick()
        assertEquals("BrokenProvider", retriedProvider)

        composeRule.onNodeWithTag("source_selection_list")
            .performScrollToKey("builtin_vidlink_1")
        composeRule.onNodeWithTag("builtin_source_vidlink_1")
            .performClick()
        assertEquals(0, selectedBuiltInIdx)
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
