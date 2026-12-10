@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.cloudstream.CloudStreamInstalledPluginConfig
import com.keyif.tv.cloudstream.CloudStreamManagerUiState
import com.keyif.tv.cloudstream.CloudStreamPluginManager
import com.keyif.tv.cloudstream.CloudStreamRepoConfig
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.AppCacheStats
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.LocalDatabaseStats
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvOverscan
import kotlinx.coroutines.launch

enum class SettingsTab(
    val labelTr: String,
    val testTag: String
) {
    ACCOUNT("Hesap", "settings_tab_account"),
    API("API", "settings_tab_api"),
    PLUGINS("Eklentiler", "settings_tab_plugins"),
    PLAYBACK("Oynatma", "settings_tab_playback"),
    RECOMMENDATION("Öneri", "settings_tab_recommendation"),
    FILTERS("Filtre", "settings_tab_filters"),
    CACHE("Önbellek", "settings_tab_cache")
}

@Composable
fun SettingsScreen(
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
    pluginManager: CloudStreamPluginManager? = null,
    initialTabKey: String = ""
) {
    val prefs = snapshot.preferences
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialTab = remember(initialTabKey) {
        SettingsTab.entries.firstOrNull { it.name.equals(initialTabKey, ignoreCase = true) }
            ?: SettingsTab.ACCOUNT
    }
    var selectedTab by rememberSaveable(initialTabKey) { mutableStateOf(initialTab) }

    LaunchedEffect(initialTabKey) {
        val matched = SettingsTab.entries.firstOrNull { it.name.equals(initialTabKey, ignoreCase = true) }
        if (matched != null) {
            selectedTab = matched
        }
    }

    val tmdbAccountState = rememberTmdbAccountSettingsState()
    var apiKeyDraft by remember(prefs.tmdbApiKey) { mutableStateOf(prefs.tmdbApiKey) }
    var apiStatusMessage by remember { mutableStateOf<String?>(null) }
    var presetStatusMessage by remember { mutableStateOf<String?>(null) }
    var playbackStatusMessage by remember { mutableStateOf<String?>(null) }
    var isSyncing by remember { mutableStateOf(false) }

    var repoUrlDraft by rememberSaveable { mutableStateOf("") }
    var pendingConsentRepo by remember { mutableStateOf<CloudStreamRepoConfig?>(null) }
    var pendingEnableAfterConsentPluginId by remember { mutableStateOf<String?>(null) }

    val pluginStateFlow = pluginManager?.state
    val pluginUiState by if (pluginStateFlow != null) {
        pluginStateFlow.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(CloudStreamManagerUiState()) }
    }

    LaunchedEffect(pluginManager) {
        pluginManager?.initializeFromStorage()
    }

    var dbStats by remember { mutableStateOf<LocalDatabaseStats?>(null) }
    var appCacheStats by remember { mutableStateOf<AppCacheStats?>(null) }
    var isClearingImageCache by remember { mutableStateOf(false) }
    var isClearingDataCache by remember { mutableStateOf(false) }
    var cacheStatusMessage by remember { mutableStateOf<String?>(null) }
    var allGenres by remember { mutableStateOf(GenreCatalog.allTmdbGenres) }

    val refreshLocalStats: suspend () -> Unit = {
        dbStats = repository.getLocalDatabaseStats()
        appCacheStats = repository.getAppCacheStats(context)
    }

    LaunchedEffect(prefs.tmdbApiKey) {
        allGenres = repository.loadAllTmdbGenres()
    }

    LaunchedEffect(
        snapshot.catalog.size,
        snapshot.interactions.size,
        snapshot.favorites.size,
        snapshot.episodeHistories.size
    ) {
        refreshLocalStats()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact single-row top header + horizontal tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = TvOverscan.Horizontal,
                        end = TvOverscan.Horizontal,
                        top = TvOverscan.Vertical,
                        bottom = 10.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Ayarlar",
                    style = MaterialTheme.typography.titleLarge,
                    color = KeyifTvColors.TextPrimary
                )

                Box(modifier = Modifier.weight(1f)) {
                    SettingsTopTabBar(
                        selectedTab = selectedTab,
                        onSelectTab = { selectedTab = it }
                    )
                }
            }

            // Focused single-category content area
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(animationSpec = tween(100)) togetherWith fadeOut(animationSpec = tween(80))
                },
                modifier = Modifier.weight(1f),
                label = "settingsTabContent"
            ) { activeTab ->
                val tabListState = rememberLazyListState()

                LaunchedEffect(activeTab) {
                    tabListState.scrollToItem(0)
                }

                LazyColumn(
                    state = tabListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = TvOverscan.Horizontal,
                        end = TvOverscan.Horizontal,
                        top = 4.dp,
                        bottom = TvOverscan.Vertical
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (activeTab) {
                        SettingsTab.ACCOUNT -> {
                            tmdbAccountSettingsItems(
                                snapshot = snapshot,
                                repository = repository,
                                scope = scope,
                                state = tmdbAccountState,
                                onOpenConnectionSettings = {
                                    selectedTab = SettingsTab.API
                                }
                            )
                        }

                        SettingsTab.API -> {
                            apiConnectionSettingsItems(
                                context = context,
                                prefs = prefs,
                                repository = repository,
                                scope = scope,
                                apiKeyDraft = apiKeyDraft,
                                onApiKeyDraftChange = { apiKeyDraft = it },
                                isSyncing = isSyncing,
                                onSetSyncing = { isSyncing = it },
                                statusMessage = apiStatusMessage,
                                onSetStatusMessage = { apiStatusMessage = it },
                                tmdbAccountState = tmdbAccountState,
                                onRefreshStats = refreshLocalStats
                            )
                        }

                        SettingsTab.PLUGINS -> {
                            pluginManagementSettingsItems(
                                uiState = pluginUiState,
                                repoUrlDraft = repoUrlDraft,
                                onRepoUrlDraftChange = { repoUrlDraft = it },
                                onAddRepository = {
                                    val mgr = pluginManager ?: return@pluginManagementSettingsItems
                                    val cleanUrl = repoUrlDraft.trim()
                                    if (cleanUrl.isNotEmpty()) {
                                        scope.launch {
                                            mgr.addRepository(cleanUrl).onSuccess { added ->
                                                repoUrlDraft = ""
                                                pendingConsentRepo = added
                                            }
                                        }
                                    }
                                },
                                onRequestConsent = { repo ->
                                    pendingEnableAfterConsentPluginId = null
                                    pendingConsentRepo = repo
                                },
                                onRevokeConsent = { repoUrl ->
                                    scope.launch { pluginManager?.revokeRepositoryConsent(repoUrl) }
                                },
                                onSyncRepository = { repoUrl ->
                                    scope.launch { pluginManager?.syncRepository(repoUrl) }
                                },
                                onToggleRepoEnabled = { repoUrl, nextEnabled ->
                                    scope.launch { pluginManager?.toggleRepositoryEnabled(repoUrl, nextEnabled) }
                                },
                                onRemoveRepository = { repoUrl ->
                                    scope.launch { pluginManager?.removeRepository(repoUrl) }
                                },
                                onRestoreBuiltInRepository = { repoUrl ->
                                    scope.launch { pluginManager?.restoreBuiltInRepository(repoUrl) }
                                },
                                onQuickAddShortCode = { shortCode ->
                                    val mgr = pluginManager ?: return@pluginManagementSettingsItems
                                    repoUrlDraft = shortCode
                                    scope.launch {
                                        mgr.addRepository(shortCode).onSuccess { added ->
                                            repoUrlDraft = ""
                                            pendingConsentRepo = added
                                        }
                                    }
                                },
                                onEnableOrRequestConsentPlugin = { plugin: CloudStreamInstalledPluginConfig ->
                                    val mgr = pluginManager ?: return@pluginManagementSettingsItems
                                    val repo = pluginUiState.repositories.firstOrNull {
                                        it.url.equals(plugin.repoUrl, ignoreCase = true)
                                    }
                                    if (repo != null && !repo.consentGranted) {
                                        pendingEnableAfterConsentPluginId = plugin.pluginId
                                        pendingConsentRepo = repo
                                    } else {
                                        scope.launch { mgr.enablePlugin(plugin.pluginId) }
                                    }
                                },
                                onDisablePlugin = { pluginId ->
                                    scope.launch { pluginManager?.disablePlugin(pluginId) }
                                },
                                onUpdatePlugin = { pluginId ->
                                    scope.launch { pluginManager?.updatePlugin(pluginId) }
                                },
                                onUninstallPlugin = { pluginId ->
                                    scope.launch { pluginManager?.uninstallPlugin(pluginId) }
                                }
                            )
                        }

                        SettingsTab.PLAYBACK -> {
                            playbackQualitySettingsItems(
                                prefs = prefs,
                                repository = repository,
                                scope = scope,
                                statusMessage = playbackStatusMessage,
                                onSetStatusMessage = { playbackStatusMessage = it }
                            )
                        }

                        SettingsTab.RECOMMENDATION -> {
                            recommendationSettingsItems(
                                prefs = prefs,
                                repository = repository,
                                scope = scope,
                                presetStatusMessage = presetStatusMessage,
                                onSetPresetStatusMessage = { presetStatusMessage = it }
                            )
                        }

                        SettingsTab.FILTERS -> {
                            filterSettingsItems(
                                prefs = prefs,
                                allGenres = allGenres,
                                repository = repository,
                                scope = scope
                            )
                        }

                        SettingsTab.CACHE -> {
                            cacheManagementSettingsItems(
                                context = context,
                                snapshot = snapshot,
                                repository = repository,
                                scope = scope,
                                dbStats = dbStats,
                                appCacheStats = appCacheStats,
                                onSetAppCacheStats = { appCacheStats = it },
                                isClearingImageCache = isClearingImageCache,
                                onSetClearingImageCache = { isClearingImageCache = it },
                                isClearingDataCache = isClearingDataCache,
                                onSetClearingDataCache = { isClearingDataCache = it },
                                cacheStatusMessage = cacheStatusMessage,
                                onSetCacheStatusMessage = { cacheStatusMessage = it }
                            )
                        }
                    }
                }
            }
        }

        val consentRepo = pendingConsentRepo
        if (consentRepo != null) {
            RepositorySecurityConsentDialog(
                repo = consentRepo,
                onAccept = {
                    val targetRepoUrl = consentRepo.url
                    val pluginToEnable = pendingEnableAfterConsentPluginId
                    pendingConsentRepo = null
                    pendingEnableAfterConsentPluginId = null
                    scope.launch {
                        pluginManager?.grantRepositoryConsent(targetRepoUrl)
                        if (pluginToEnable != null) {
                            pluginManager?.enablePlugin(pluginToEnable)
                        }
                    }
                },
                onDismiss = {
                    pendingConsentRepo = null
                    pendingEnableAfterConsentPluginId = null
                }
            )
        }
    }
}

@Composable
private fun SettingsTopTabBar(
    selectedTab: SettingsTab,
    onSelectTab: (SettingsTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
            .padding(6.dp)
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(SettingsTab.entries, key = { it.name }) { tab ->
                CompactSettingsTabChip(
                    label = tab.labelTr,
                    selected = selectedTab == tab,
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier.testTag(tab.testTag)
                )
            }
        }
    }
}

@Composable
private fun CompactSettingsTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(8.dp)

    val containerColor = when {
        selected -> KeyifTvColors.PrimaryAmber
        isFocused || isHovered -> KeyifTvColors.SurfaceFocused
        else -> Color.Transparent
    }
    val contentColor = when {
        selected -> Color(0xFF0B0E14)
        isFocused || isHovered -> KeyifTvColors.TextPrimary
        else -> KeyifTvColors.TextSecondary
    }
    val borderColor = when {
        isFocused && selected -> Color.White
        isFocused -> KeyifTvColors.PrimaryAmber
        isHovered -> KeyifTvColors.PrimaryAmber.copy(alpha = 0.65f)
        else -> Color.Transparent
    }
    val borderWidth = if (isFocused || isHovered) 1.5.dp else 0.dp

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(containerColor, shape)
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(borderWidth, borderColor, shape)
                } else {
                    Modifier
                }
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = contentColor,
            maxLines = 1
        )
    }
}
