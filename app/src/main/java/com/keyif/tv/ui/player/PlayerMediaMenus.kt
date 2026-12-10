@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.domain.player.AudioLanguageSource
import com.keyif.tv.domain.player.AudioMetadataResolver
import com.keyif.tv.domain.player.PlayerAudioTrack
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerSubtitleTrack
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.domain.player.SubtitleAppearanceSettings
import com.keyif.tv.domain.player.SubtitleBackgroundOpacity
import com.keyif.tv.domain.player.SubtitleSearchResult
import com.keyif.tv.domain.player.SubtitleSearchUiState
import com.keyif.tv.domain.player.SubtitleSourceType
import java.util.Locale
import com.keyif.tv.domain.player.SubtitleStylePreset
import com.keyif.tv.domain.player.SubtitleTextSizePreset
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.theme.KeyifTvColors

enum class SubtitleMenuTab(val label: String, val tagSuffix: String) {
    SELECT("Altyazı", "select"),
    AUDIO("Ses / Dil", "audio"),
    SEARCH("Arama", "search"),
    SYNC("Senk", "sync"),
    STYLE("Görünüm", "style"),
    LOCAL("Dosya", "local")
}

@Composable
internal fun SubtitlesFloatingCardContent(
    trackState: PlayerTrackState,
    closeFocusRequester: FocusRequester,
    primaryContentFocusRequester: FocusRequester = remember { FocusRequester() },
    initialTab: SubtitleMenuTab = SubtitleMenuTab.SELECT,
    subtitleSearchState: SubtitleSearchUiState = SubtitleSearchUiState.Idle,
    subtitleSearchContextLabel: String = "",
    subtitleAppearance: SubtitleAppearanceSettings = SubtitleAppearanceSettings(),
    onInteraction: () -> Unit = {},
    onSelectAudio: (PlayerAudioTrack) -> Unit = {},
    onSelectAutoAudio: () -> Unit = {},
    onOpenSources: () -> Unit = {},
    onSelectSubtitle: (PlayerSubtitleTrack) -> Unit,
    onDisableSubtitles: () -> Unit,
    onAdjustSubtitleOffset: (Long) -> Unit = {},
    onResetSubtitleOffset: () -> Unit = {},
    onSearchSubtitles: (languageCode: String, query: String) -> Unit = { _, _ -> },
    onSelectSearchedSubtitle: (SubtitleSearchResult) -> Unit = {},
    onUpdateSubtitleAppearance: (SubtitleAppearanceSettings) -> Unit = {},
    onPickLocalSubtitleFile: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var searchLangFilter by remember { mutableStateOf("") }
    var searchQueryText by remember { mutableStateOf("") }

    LaunchedEffect(activeTab) {
        if (activeTab == SubtitleMenuTab.SEARCH && subtitleSearchState is SubtitleSearchUiState.Idle) {
            onSearchSubtitles(searchLangFilter, searchQueryText)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (activeTab == SubtitleMenuTab.AUDIO) Icons.Filled.Audiotrack else Icons.Filled.Subtitles,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Altyazı / Ses",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val summary = if (activeTab == SubtitleMenuTab.AUDIO) {
                    when (trackState.audioTracks.size) {
                        0 -> "Ses parçası bilgisi bulunmuyor"
                        1 -> "Tek ses parçası mevcut"
                        else -> "${trackState.audioTracks.size} ses parçası algılandı"
                    }
                } else {
                    when {
                        trackState.subtitleLoadingUrl != null -> "Altyazı indiriliyor ve doğrulanıyor..."
                        trackState.subtitlesDisabled -> "Altyazı kapalı"
                        trackState.selectedSubtitleTrack != null ->
                            "Aktif: ${trackState.selectedSubtitleTrack!!.displayName}"
                        trackState.subtitleTracks.isEmpty() -> "Altyazı bulunmadı · Arama veya dosya ekleyin"
                        else -> "${trackState.subtitleTracks.count { it.isSupported }} kullanılabilir altyazı"
                    }
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (trackState.subtitleLoadingUrl != null) {
                        KeyifTvColors.PrimaryAmber
                    } else {
                        KeyifTvColors.TextSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        KeyifTvOutlinedButton(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .focusRequester(closeFocusRequester)
                .testTag("player_close_menu_button")
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(16.dp))
            Text("Kapat", modifier = Modifier.padding(start = 4.dp))
        }
    }

    // Unified 5-tab bar under Altyazı
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .focusRestorer()
    ) {
        items(SubtitleMenuTab.entries, key = { it.name }) { tab ->
            KeyifTvFilterChip(
                selected = activeTab == tab,
                onClick = {
                    onInteraction()
                    activeTab = tab
                },
                modifier = Modifier
                    .then(
                        if (tab == activeTab) {
                            Modifier.focusRequester(primaryContentFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                    .testTag("player_subtitle_tab_${tab.tagSuffix}")
            ) {
                Text(tab.label)
            }
        }
    }

    if (trackState.activeSubtitleError != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.CrimsonAlert.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                .border(1.dp, KeyifTvColors.CrimsonAlert.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                .padding(10.dp)
                .testTag("player_subtitle_error_banner"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Altyazı hatası",
                tint = KeyifTvColors.CrimsonAlert,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = trackState.activeSubtitleError,
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextPrimary
            )
        }
    }

    when (activeTab) {
        SubtitleMenuTab.SELECT -> {
            SubtitleSelectionSection(
                trackState = trackState,
                onSelectSubtitle = {
                    onInteraction()
                    onSelectSubtitle(it)
                },
                onDisableSubtitles = {
                    onInteraction()
                    onDisableSubtitles()
                },
                onOpenSearchTab = {
                    onInteraction()
                    activeTab = SubtitleMenuTab.SEARCH
                },
                onOpenLocalTab = {
                    onInteraction()
                    activeTab = SubtitleMenuTab.LOCAL
                }
            )
        }

        SubtitleMenuTab.AUDIO -> {
            AudioTrackSelectionSection(
                trackState = trackState,
                onSelectAudio = {
                    onInteraction()
                    onSelectAudio(it)
                },
                onSelectAutoAudio = {
                    onInteraction()
                    onSelectAutoAudio()
                },
                onOpenSources = {
                    onInteraction()
                    onOpenSources()
                }
            )
        }

        SubtitleMenuTab.SEARCH -> {
            SubtitleSearchSection(
                searchState = subtitleSearchState,
                contextLabel = subtitleSearchContextLabel,
                selectedLanguageCode = searchLangFilter,
                queryText = searchQueryText,
                isDownloading = trackState.subtitleLoadingUrl != null,
                onLanguageFilterChange = { lang ->
                    onInteraction()
                    searchLangFilter = lang
                    onSearchSubtitles(lang, searchQueryText)
                },
                onQueryTextChange = {
                    onInteraction()
                    searchQueryText = it
                },
                onRunSearch = {
                    onInteraction()
                    onSearchSubtitles(searchLangFilter, searchQueryText)
                },
                onSelectResult = { res ->
                    onInteraction()
                    onSelectSearchedSubtitle(res)
                    activeTab = SubtitleMenuTab.SELECT
                }
            )
        }

        SubtitleMenuTab.SYNC -> {
            SubtitleSyncSection(
                trackState = trackState,
                onAdjustOffset = { delta ->
                    onInteraction()
                    onAdjustSubtitleOffset(delta)
                },
                onResetOffset = {
                    onInteraction()
                    onResetSubtitleOffset()
                }
            )
        }

        SubtitleMenuTab.STYLE -> {
            SubtitleAppearanceSection(
                appearance = subtitleAppearance,
                onUpdate = { next ->
                    onInteraction()
                    onUpdateSubtitleAppearance(next)
                }
            )
        }

        SubtitleMenuTab.LOCAL -> {
            SubtitleLocalFileSection(
                localTracks = trackState.subtitleTracks.filter { it.sourceType == SubtitleSourceType.LOCAL_FILE },
                onPickFile = {
                    onInteraction()
                    onPickLocalSubtitleFile()
                },
                onSelectSubtitle = {
                    onInteraction()
                    onSelectSubtitle(it)
                }
            )
        }
    }
}

@Composable
private fun SubtitleSelectionSection(
    trackState: PlayerTrackState,
    onSelectSubtitle: (PlayerSubtitleTrack) -> Unit,
    onDisableSubtitles: () -> Unit,
    onOpenSearchTab: () -> Unit,
    onOpenLocalTab: () -> Unit
) {
    if (trackState.subtitleTracks.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
                .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                .padding(16.dp)
                .testTag("player_subtitle_empty_state"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Bu kaynakta altyazı bulunamadı",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = "Sağlayıcıdan harici altyazı gelmedi ve akış içinde gömülü altyazı parçası algılanmadı.",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyifTvOutlinedButton(
                    onClick = onOpenSearchTab,
                    borderColor = KeyifTvColors.PrimaryAmber,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Altyazı Ara")
                }
                KeyifTvOutlinedButton(
                    onClick = onOpenLocalTab,
                    borderColor = KeyifTvColors.HairlineBorder,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Dosyadan Yükle")
                }
            }
        }
        return
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "subtitle_off") {
            val isOff = trackState.subtitlesDisabled || trackState.selectedSubtitleTrack == null
            KeyifTvButton(
                onClick = onDisableSubtitles,
                containerColor = if (isOff) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                contentColor = if (isOff) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("player_subtitle_off_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Altyazı Kapalı", style = MaterialTheme.typography.titleMedium)
                    if (isOff) {
                        Text("Aktif", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        itemsIndexed(trackState.subtitleTracks, key = { idx, item -> "sub_${idx}_${item.id}" }) { idx, track ->
            if (track.isSupported) {
                val selected = !trackState.subtitlesDisabled && track.isSelected
                KeyifTvButton(
                    onClick = { if (!track.isLoading) onSelectSubtitle(track) },
                    enabled = !track.isLoading,
                    containerColor = if (selected) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                    contentColor = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                    focusedContainerColor = Color(0xFFFBBF24),
                    focusedContentColor = Color(0xFF0B0E14),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_subtitle_track_$idx")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = track.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val formatBadge = if (track.formatPendingVerification) {
                                "Seçilince doğrulanır"
                            } else {
                                shortSubtitleMimeLabel(track.mimeType)
                            }
                            Text(
                                text = "${track.sourceType.badgeLabel} · $formatBadge",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (track.errorMessage != null && track.canRetryOnError) {
                                Text(
                                    text = "${track.errorMessage} · Tekrar dene",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) Color(0xFF7F1D1D) else KeyifTvColors.CrimsonAlert,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        val statusBadge = when {
                            track.isLoading -> "İndiriliyor..."
                            selected -> "Aktif"
                            track.canRetryOnError -> "Tekrar Dene"
                            else -> null
                        }
                        if (statusBadge != null) {
                            Text(
                                text = statusBadge,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.Surface.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                        .border(1.dp, KeyifTvColors.CrimsonAlert.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("player_subtitle_unsupported_$idx"),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = track.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Uyumsuz altyazı",
                            tint = KeyifTvColors.CrimsonAlert,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "${track.sourceType.badgeLabel} · ${track.unsupportedReason ?: "Desteklenmeyen format"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.CrimsonAlert,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleSearchSection(
    searchState: SubtitleSearchUiState,
    contextLabel: String,
    selectedLanguageCode: String,
    queryText: String,
    isDownloading: Boolean,
    onLanguageFilterChange: (String) -> Unit,
    onQueryTextChange: (String) -> Unit,
    onRunSearch: () -> Unit,
    onSelectResult: (SubtitleSearchResult) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_subtitle_search_panel"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (contextLabel.isNotBlank()) {
            Text(
                text = contextLabel,
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(KeyifTvColors.Surface, RoundedCornerShape(10.dp))
                    .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (queryText.isEmpty()) {
                    Text(
                        text = "Dil veya sürüm ara (isteğe bağlı)...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.TextMuted,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = queryText,
                    onValueChange = onQueryTextChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = KeyifTvColors.TextPrimary),
                    cursorBrush = SolidColor(KeyifTvColors.PrimaryAmber),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onRunSearch() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_subtitle_search_input")
                )
            }

            KeyifTvButton(
                onClick = onRunSearch,
                containerColor = KeyifTvColors.PrimaryAmber,
                contentColor = Color(0xFF0B0E14),
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier.testTag("player_subtitle_search_button")
            ) {
                Icon(Icons.Filled.Search, contentDescription = "Ara", modifier = Modifier.size(16.dp))
                Text("Ara", modifier = Modifier.padding(start = 4.dp))
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("" to "Tümü", "tr" to "Türkçe", "en" to "İngilizce").forEach { (code, label) ->
                KeyifTvFilterChip(
                    selected = selectedLanguageCode == code,
                    onClick = { onLanguageFilterChange(code) },
                    modifier = Modifier.testTag("player_subtitle_lang_filter_${code.ifBlank { "all" }}")
                ) {
                    Text(label)
                }
            }
        }

        when (searchState) {
            SubtitleSearchUiState.Idle,
            SubtitleSearchUiState.Loading -> {
                Text(
                    text = "Altyazı kaynakları taranıyor...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .testTag("player_subtitle_search_loading")
                )
            }

            is SubtitleSearchUiState.Error -> {
                Text(
                    text = searchState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.CrimsonAlert,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.Surface, RoundedCornerShape(10.dp))
                        .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(12.dp)
                        .testTag("player_subtitle_search_error")
                )
            }

            is SubtitleSearchUiState.Results -> {
                if (searchState.items.isEmpty()) {
                    Text(
                        text = "Eşleşen altyazı bulunamadı. Farklı bir dil filtresi veya sorgu deneyin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.TextSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(10.dp))
                            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(10.dp))
                            .padding(12.dp)
                            .testTag("player_subtitle_search_empty")
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(searchState.items, key = { idx, item -> "sr_${idx}_${item.id}" }) { idx, item ->
                            KeyifTvButton(
                                onClick = { if (!isDownloading) onSelectResult(item) },
                                enabled = !isDownloading,
                                containerColor = KeyifTvColors.Surface,
                                contentColor = KeyifTvColors.TextPrimary,
                                focusedContainerColor = KeyifTvColors.PrimaryAmber,
                                focusedContentColor = Color(0xFF0B0E14),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("player_subtitle_search_result_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = "${item.languageLabel} · ${item.title}",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val meta = listOfNotNull(
                                            item.providerLabel,
                                            item.formatHint.takeIf { it.isNotBlank() }
                                        ).joinToString(" · ")
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = KeyifTvColors.TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                    Text(
                                        text = if (isDownloading) "Yükleniyor..." else "Yükle",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleSyncSection(
    trackState: PlayerTrackState,
    primaryContentFocusRequester: FocusRequester = remember { FocusRequester() },
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit
) {
    val offsetMs = trackState.subtitleOffsetMs
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_subtitle_sync_panel"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
                .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = PlayerAutoHidePolicy.formatOffsetMs(offsetMs),
                style = MaterialTheme.typography.headlineMedium,
                color = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.testTag("player_sync_offset_value")
            )
            val hint = when {
                offsetMs < 0L -> "Altyazı daha erken gösteriliyor"
                offsetMs > 0L -> "Altyazı daha geç gösteriliyor"
                else -> "Varsayılan zamanlama (250 ms adımlarla ayar)"
            }
            Text(
                text = hint,
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.TextSecondary
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KeyifTvButton(
                onClick = { onAdjustOffset(-PlayerAutoHidePolicy.SUBTITLE_SYNC_STEP_MS) },
                containerColor = KeyifTvColors.Surface,
                contentColor = KeyifTvColors.TextPrimary,
                focusedContainerColor = KeyifTvColors.PrimaryAmber,
                focusedContentColor = Color(0xFF0B0E14),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(primaryContentFocusRequester)
                    .testTag("player_sync_minus_button")
            ) {
                Text("-250 ms (Erken)")
            }

            KeyifTvButton(
                onClick = { onAdjustOffset(PlayerAutoHidePolicy.SUBTITLE_SYNC_STEP_MS) },
                containerColor = KeyifTvColors.Surface,
                contentColor = KeyifTvColors.TextPrimary,
                focusedContainerColor = KeyifTvColors.PrimaryAmber,
                focusedContentColor = Color(0xFF0B0E14),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("player_sync_plus_button")
            ) {
                Text("+250 ms (Gecikmeli)")
            }
        }

        KeyifTvOutlinedButton(
            onClick = onResetOffset,
            borderColor = KeyifTvColors.PrimaryAmber,
            focusedBorderColor = KeyifTvColors.PrimaryAmber,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("player_sync_reset_button")
        ) {
            Text("Sıfırla (0 ms)")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleAppearanceSection(
    appearance: SubtitleAppearanceSettings,
    onUpdate: (SubtitleAppearanceSettings) -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_subtitle_style_panel")
    ) {
        item(key = "preview") {
            val previewFontSize = when (appearance.textSize) {
                SubtitleTextSizePreset.SMALL -> 14.sp
                SubtitleTextSizePreset.NORMAL -> 17.sp
                SubtitleTextSizePreset.LARGE -> 20.sp
                SubtitleTextSizePreset.EXTRA_LARGE -> 23.sp
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KeyifTvColors.Surface, RoundedCornerShape(10.dp))
                    .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(vertical = 8.dp, horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Örnek Altyazı Görünümü",
                    fontSize = previewFontSize,
                    color = Color(appearance.stylePreset.foregroundArgb),
                    modifier = Modifier
                        .background(
                            Color.Black.copy(alpha = appearance.backgroundOpacity.alphaFraction),
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }

        item(key = "size") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Yazı Boyutu", style = MaterialTheme.typography.labelMedium, color = KeyifTvColors.TextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SubtitleTextSizePreset.entries.forEach { size ->
                        KeyifTvFilterChip(
                            selected = appearance.textSize == size,
                            onClick = { onUpdate(appearance.copy(textSize = size)) },
                            modifier = Modifier.testTag("player_subtitle_size_${size.name.lowercase()}")
                        ) {
                            Text(size.label)
                        }
                    }
                }
            }
        }

        item(key = "style") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Renk ve Stil", style = MaterialTheme.typography.labelMedium, color = KeyifTvColors.TextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SubtitleStylePreset.entries.forEach { preset ->
                        KeyifTvFilterChip(
                            selected = appearance.stylePreset == preset,
                            onClick = { onUpdate(appearance.copy(stylePreset = preset)) },
                            modifier = Modifier.testTag("player_subtitle_color_${preset.name.lowercase()}")
                        ) {
                            Text(preset.label)
                        }
                    }
                }
            }
        }

        item(key = "bg") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Arka Plan Opaklığı", style = MaterialTheme.typography.labelMedium, color = KeyifTvColors.TextSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SubtitleBackgroundOpacity.entries.forEach { bg ->
                        KeyifTvFilterChip(
                            selected = appearance.backgroundOpacity == bg,
                            onClick = { onUpdate(appearance.copy(backgroundOpacity = bg)) },
                            modifier = Modifier.testTag("player_subtitle_bg_${bg.name.lowercase()}")
                        ) {
                            Text(bg.label)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleLocalFileSection(
    localTracks: List<PlayerSubtitleTrack>,
    onPickFile: () -> Unit,
    onSelectSubtitle: (PlayerSubtitleTrack) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_subtitle_local_panel"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
                .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Cihazdan Altyazı Yükle",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = "Desteklenen biçimler: SRT, WebVTT, ASS/SSA ve TTML. Dosya Media3 ayrıştırıcısı ile doğrulanır.",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )
            KeyifTvButton(
                onClick = onPickFile,
                containerColor = KeyifTvColors.PrimaryAmber,
                contentColor = Color(0xFF0B0E14),
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("player_subtitle_pick_file_button")
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Altyazı Dosyası Seç", modifier = Modifier.padding(start = 8.dp))
            }
        }

        if (localTracks.isNotEmpty()) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(localTracks, key = { idx, tr -> "loc_${idx}_${tr.id}" }) { idx, track ->
                    KeyifTvOutlinedButton(
                        onClick = { onSelectSubtitle(track) },
                        borderColor = if (track.isSelected) KeyifTvColors.PrimaryAmber else KeyifTvColors.HairlineBorder,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_subtitle_local_track_$idx")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${track.displayName} · ${shortSubtitleMimeLabel(track.mimeType)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (track.isSelected) {
                                Text("Aktif", color = KeyifTvColors.PrimaryAmber)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AudioFloatingCardContent(
    trackState: PlayerTrackState,
    closeFocusRequester: FocusRequester,
    primaryContentFocusRequester: FocusRequester = remember { FocusRequester() },
    onSelectAudio: (PlayerAudioTrack) -> Unit,
    onSelectAutoAudio: () -> Unit = {},
    onOpenSources: () -> Unit = {},
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Audiotrack,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Ses / Dil Seçimi",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val summaryText = when (trackState.audioTracks.size) {
                    0 -> "Parça bilgisi bulunmuyor"
                    1 -> "Tek ses parçası mevcut"
                    else -> "${trackState.audioTracks.size} ses parçası algılandı"
                }
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextSecondary,
                    maxLines = 1
                )
            }
        }

        KeyifTvOutlinedButton(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .focusRequester(closeFocusRequester)
                .testTag("player_close_menu_button")
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(16.dp))
            Text("Kapat", modifier = Modifier.padding(start = 4.dp))
        }
    }

    AudioTrackSelectionSection(
        trackState = trackState,
        primaryContentFocusRequester = primaryContentFocusRequester,
        onSelectAudio = onSelectAudio,
        onSelectAutoAudio = onSelectAutoAudio,
        onOpenSources = onOpenSources
    )
}

@Composable
private fun AudioTrackSelectionSection(
    trackState: PlayerTrackState,
    primaryContentFocusRequester: FocusRequester? = null,
    onSelectAudio: (PlayerAudioTrack) -> Unit,
    onSelectAutoAudio: () -> Unit,
    onOpenSources: () -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_audio_panel")
    ) {
        if (!trackState.activeAudioError.isNullOrBlank()) {
            item(key = "audio_selection_error") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.CrimsonAlert.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                        .border(1.dp, KeyifTvColors.CrimsonAlert, RoundedCornerShape(10.dp))
                        .padding(10.dp)
                        .testTag("player_audio_error_banner"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = KeyifTvColors.CrimsonAlert,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = trackState.activeAudioError,
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.TextPrimary
                    )
                }
            }
        }

        when {
            trackState.audioTracks.isEmpty() -> {
                item(key = "audio_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
                            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                            .padding(14.dp)
                            .testTag("player_audio_empty_state"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Parça bilgisi bulunmuyor",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextPrimary
                        )
                        Text(
                            text = "Bu medya akışı için kullanılabilir ses parçası bilgisi alınamadı.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                    }
                }
            }

            !trackState.hasSupportedAudioTracks -> {
                item(key = "audio_all_unsupported") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.CrimsonAlert.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                            .border(1.dp, KeyifTvColors.CrimsonAlert.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .padding(14.dp)
                            .testTag("player_audio_unsupported_state"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Desteklenen ses parçası bulunamadı",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextPrimary
                        )
                        Text(
                            text = "Akışta ${trackState.audioTracks.size} ses parçası algılandı ancak cihaz kodekleri tarafından desteklenmiyor.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                    }
                }

                itemsIndexed(trackState.audioTracks, key = { idx, item -> "aud_unsup_${idx}_${item.id}" }) { idx, track ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("player_audio_unsupported_track_$idx"),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = track.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = KeyifTvColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Desteklenmiyor",
                                style = MaterialTheme.typography.labelMedium,
                                color = KeyifTvColors.CrimsonAlert,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                        val detail = buildAudioTrackDetailLine(track)
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            trackState.audioTracks.size == 1 -> {
                val singleTrack = trackState.audioTracks.first()
                item(key = "audio_single_readonly") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
                            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                            .padding(14.dp)
                            .testTag("player_audio_single_track_info"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (singleTrack.hasLanguageMetadata) {
                                singleTrack.displayName
                            } else {
                                singleTrack.rawLabel.ifBlank { "Tek Ses Parçası" }
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextPrimary
                        )
                        val infoParts = buildList {
                            add("Bu akışta yalnızca tek ses parçası mevcut")
                            if (!singleTrack.hasLanguageMetadata) {
                                add("Parça dil bilgisi bulunmuyor")
                            } else if (singleTrack.languageSource == AudioLanguageSource.LABEL_INFERRED) {
                                add("Dil etiketten çıkarıldı")
                            }
                            if (singleTrack.isDefaultFlag) {
                                add("Varsayılan")
                            }
                            if (singleTrack.detailSummary.isNotBlank()) {
                                add(singleTrack.detailSummary)
                            }
                        }
                        Text(
                            text = infoParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                    }
                }
            }

            else -> {
                item(key = "audio_auto") {
                    val isAuto = trackState.isAutoAudioSelected
                    KeyifTvButton(
                        onClick = onSelectAutoAudio,
                        containerColor = if (isAuto) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                        contentColor = if (isAuto) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                        focusedContainerColor = Color(0xFFFBBF24),
                        focusedContentColor = Color(0xFF0B0E14),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (primaryContentFocusRequester != null) {
                                    Modifier.focusRequester(primaryContentFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                            .testTag("player_audio_auto_button")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Otomatik (Akış Varsayılanı)",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (trackState.preferredAudioAutoSelected) {
                                        "Tercih edilen ses diline göre otomatik seçildi"
                                    } else {
                                        "Varsayılan ses parçası seçimine izin ver"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isAuto) Color(0xFF0B0E14) else KeyifTvColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isAuto) {
                                Text(
                                    text = "Aktif",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                }

                val indexedTracks = trackState.audioTracks.mapIndexed { idx, track -> idx to track }
                val groupedByLanguage = indexedTracks.groupBy { (_, track) ->
                    if (track.hasLanguageMetadata) {
                        AudioMetadataResolver.formatLanguageName(track.languageCode)
                    } else {
                        "Dil Bilgisi Eksik"
                    }
                }
                val showGroupHeaders = groupedByLanguage.size < indexedTracks.size ||
                    groupedByLanguage.containsKey("Dil Bilgisi Eksik")

                groupedByLanguage.entries.forEachIndexed { groupOrderIdx, (groupTitle, entries) ->
                    if (showGroupHeaders) {
                        item(key = "aud_hdr_${groupOrderIdx}_$groupTitle") {
                            Text(
                                text = if (entries.size > 1) "$groupTitle (${entries.size})" else groupTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = KeyifTvColors.TextSecondary,
                                modifier = Modifier
                                    .padding(top = 4.dp, start = 4.dp)
                                    .testTag("player_audio_group_header_$groupOrderIdx")
                            )
                        }
                    }

                    items(entries, key = { (idx, item) -> "aud_${idx}_${item.id}" }) { (idx, track) ->
                        val manualSelected = !trackState.isAutoAudioSelected && track.isSelected
                        val activeViaAuto = trackState.isAutoAudioSelected && track.isSelected
                        KeyifTvButton(
                            onClick = { onSelectAudio(track) },
                            enabled = track.isSupported,
                            containerColor = if (manualSelected) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                            contentColor = if (manualSelected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                            focusedContainerColor = Color(0xFFFBBF24),
                            focusedContentColor = Color(0xFF0B0E14),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("player_audio_track_$idx")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = track.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val detail = buildAudioTrackDetailLine(track)
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (manualSelected) Color(0xFF0B0E14) else KeyifTvColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                when {
                                    manualSelected -> Text(
                                        text = "Aktif",
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                    activeViaAuto -> Text(
                                        text = if (trackState.preferredAudioAutoSelected) {
                                            "Tercih · Çalıyor"
                                        } else {
                                            "Oto · Çalıyor"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = KeyifTvColors.PrimaryAmber,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                    !track.isSupported -> Text(
                                        text = "Desteklenmiyor",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = KeyifTvColors.CrimsonAlert,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (trackState.separateDubLinks.isNotEmpty()) {
            item(key = "audio_separate_dubs") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.PrimaryAmber.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .border(1.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .testTag("player_audio_separate_dubs_card"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Ayrı Dublaj / Dil Bağlantıları Mevcut",
                        style = MaterialTheme.typography.titleMedium,
                        color = KeyifTvColors.PrimaryAmber
                    )
                    val variantsText = trackState.separateDubLinks.joinToString(", ") {
                        "${it.language} (${it.qualityLabel})"
                    }
                    Text(
                        text = "Sağlayıcı farklı dilleri ayrı video kaynağı olarak sunuyor: $variantsText",
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.TextSecondary
                    )
                    KeyifTvOutlinedButton(
                        onClick = onOpenSources,
                        borderColor = KeyifTvColors.PrimaryAmber,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (primaryContentFocusRequester != null && trackState.audioTracks.size <= 1) {
                                    Modifier.focusRequester(primaryContentFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                            .testTag("player_audio_open_sources_button")
                    ) {
                        Text("Kaynaklar Menüsünü Aç")
                    }
                }
            }
        }
    }
}

@Composable
internal fun SyncFloatingCardContent(
    trackState: PlayerTrackState,
    closeFocusRequester: FocusRequester,
    primaryContentFocusRequester: FocusRequester = remember { FocusRequester() },
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Timer,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Altyazı Senkronizasyonu",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val activeLabel = trackState.selectedSubtitleTrack?.displayName ?: "250 ms adımlarla anlık ayar"
                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        KeyifTvOutlinedButton(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .focusRequester(closeFocusRequester)
                .testTag("player_close_menu_button")
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(16.dp))
            Text("Kapat", modifier = Modifier.padding(start = 4.dp))
        }
    }

    SubtitleSyncSection(
        trackState = trackState,
        primaryContentFocusRequester = primaryContentFocusRequester,
        onAdjustOffset = onAdjustOffset,
        onResetOffset = onResetOffset
    )
}

private fun shortSubtitleMimeLabel(mimeType: String): String = when {
    mimeType.contains("subrip", ignoreCase = true) -> "SRT"
    mimeType.contains("vtt", ignoreCase = true) -> "WebVTT"
    mimeType.contains("ssa", ignoreCase = true) -> "ASS/SSA"
    mimeType.contains("ttml", ignoreCase = true) -> "TTML"
    mimeType.contains("cea-608", ignoreCase = true) -> "CEA-608"
    mimeType.contains("cea-708", ignoreCase = true) -> "CEA-708"
    else -> "Altyazı"
}

private fun buildAudioTrackDetailLine(track: PlayerAudioTrack): String = buildList {
    if (!track.hasLanguageMetadata) {
        add("Parça dil bilgisi bulunmuyor")
    } else if (track.languageCode.isNotBlank()) {
        add(track.languageCode.uppercase(Locale.ROOT))
        if (track.languageSource == AudioLanguageSource.LABEL_INFERRED) {
            add("Etiketten çıkarıldı")
        }
    }
    if (track.isDefaultFlag) {
        add("Varsayılan")
    }
    if (track.detailSummary.isNotBlank()) {
        add(track.detailSummary)
    }
}.joinToString(" · ").ifBlank { "Standart akış" }

