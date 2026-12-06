@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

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
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.AppCacheStats
import com.cinandro.tv.domain.model.GenreCatalog
import com.cinandro.tv.domain.model.LocalDatabaseStats
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan

private enum class SettingsTab(
    val labelTr: String,
    val testTag: String
) {
    ACCOUNT("Hesap", "settings_tab_account"),
    API("API", "settings_tab_api"),
    RECOMMENDATION("Öneri", "settings_tab_recommendation"),
    FILTERS("Filtre", "settings_tab_filters"),
    SOURCES("Kaynak", "settings_tab_sources"),
    CACHE("Önbellek", "settings_tab_cache")
}

@Composable
fun SettingsScreen(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    onOpenPlugins: () -> Unit = {}
) {
    val prefs = snapshot.preferences
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableStateOf(SettingsTab.ACCOUNT) }

    val tmdbAccountState = rememberTmdbAccountSettingsState()
    var apiKeyDraft by remember(prefs.tmdbApiKey) { mutableStateOf(prefs.tmdbApiKey) }
    var apiStatusMessage by remember { mutableStateOf<String?>(null) }
    var presetStatusMessage by remember { mutableStateOf<String?>(null) }
    var isSyncing by remember { mutableStateOf(false) }

    var dbStats by remember { mutableStateOf<LocalDatabaseStats?>(null) }
    var appCacheStats by remember { mutableStateOf<AppCacheStats?>(null) }
    var isClearingImageCache by remember { mutableStateOf(false) }
    var isClearingDataCache by remember { mutableStateOf(false) }
    var cacheStatusMessage by remember { mutableStateOf<String?>(null) }

    var repoInputDraft by remember { mutableStateOf("") }
    var isAddingRepo by remember { mutableStateOf(false) }
    var refreshingRepoId by remember { mutableStateOf<String?>(null) }
    var selectedRepoFilterId by remember { mutableStateOf<String?>(null) }
    var sourceSearchQuery by remember { mutableStateOf("") }
    var editingTemplateSourceId by remember { mutableStateOf<String?>(null) }
    var repoStatusMessage by remember { mutableStateOf<String?>(null) }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background)
    ) {
        // Fixed compact top header + horizontal 6-tab bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = TvOverscan.Horizontal,
                    end = TvOverscan.Horizontal,
                    top = TvOverscan.Vertical,
                    bottom = 14.dp
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Ayarlar",
                        style = MaterialTheme.typography.headlineMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = "Kategoriler arası geçiş yapmak için üst sekmeleri kullanın",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            SettingsTopTabBar(
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it }
            )
        }

        // Focused single-category content area
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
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
                verticalArrangement = Arrangement.spacedBy(20.dp)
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

                    SettingsTab.SOURCES -> {
                        cloudStreamRepoSettingsItems(
                            snapshot = snapshot,
                            repository = repository,
                            scope = scope,
                            repoInputDraft = repoInputDraft,
                            onRepoInputChange = { repoInputDraft = it },
                            isAddingRepo = isAddingRepo,
                            onSetAddingRepo = { isAddingRepo = it },
                            refreshingRepoId = refreshingRepoId,
                            onSetRefreshingRepoId = { refreshingRepoId = it },
                            selectedRepoFilterId = selectedRepoFilterId,
                            onSelectRepoFilterId = { selectedRepoFilterId = it },
                            sourceSearchQuery = sourceSearchQuery,
                            onSourceSearchQueryChange = { sourceSearchQuery = it },
                            editingTemplateSourceId = editingTemplateSourceId,
                            onSetEditingTemplateSourceId = { editingTemplateSourceId = it },
                            repoStatusMessage = repoStatusMessage,
                            onSetRepoStatusMessage = { repoStatusMessage = it },
                            onOpenPluginsManager = onOpenPlugins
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
}

@Composable
private fun SettingsTopTabBar(
    selectedTab: SettingsTab,
    onSelectTab: (SettingsTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(CinandroColors.Surface, RoundedCornerShape(12.dp))
            .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(12.dp))
            .padding(6.dp)
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .focusRestorer(),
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
        selected -> CinandroColors.PrimaryAmber
        isFocused || isHovered -> CinandroColors.SurfaceFocused
        else -> Color.Transparent
    }
    val contentColor = when {
        selected -> Color(0xFF0B0E14)
        isFocused || isHovered -> CinandroColors.TextPrimary
        else -> CinandroColors.TextSecondary
    }
    val borderColor = when {
        isFocused && selected -> Color.White
        isFocused -> CinandroColors.PrimaryAmber
        isHovered -> CinandroColors.PrimaryAmber.copy(alpha = 0.65f)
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
