@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.CloudStreamPluginManager
import com.keyif.tv.cloudstream.CloudStreamSearchCoordinator
import com.keyif.tv.cloudstream.MatchConfidence
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ProviderSearchStatus
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.EmbedPlayerSource
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.PlaybackQualityFilter
import com.keyif.tv.domain.player.PlaybackSessionStore
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvCard
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvOverscan

@Composable
fun SourceSelectionScreen(
    mediaId: Int,
    mediaType: MediaType,
    season: Int,
    episode: Int,
    repository: KeyifTvRepository,
    searchCoordinator: CloudStreamSearchCoordinator,
    linkResolver: CloudStreamLinkResolver,
    playbackSessionStore: PlaybackSessionStore,
    onBack: () -> Unit,
    onManagePlugins: () -> Unit,
    onPlayCloudStreamSession: (sessionId: String) -> Unit,
    onPlayBuiltInSource: (sourceIndex: Int) -> Unit,
    pluginManager: CloudStreamPluginManager? = null,
    onOpenPlaybackSettings: () -> Unit = {}
) {
    val vm: SourceSelectionViewModel = viewModel(
        key = "source_select_${mediaType.apiValue}_${mediaId}_${season}_${episode}",
        factory = SourceSelectionViewModel.Factory(
            mediaId = mediaId,
            mediaType = mediaType,
            season = season,
            episode = episode,
            repository = repository,
            searchCoordinator = searchCoordinator,
            linkResolver = linkResolver,
            playbackSessionStore = playbackSessionStore,
            pluginManager = pluginManager
        )
    )
    val state by vm.uiState.collectAsStateWithLifecycle()

    SourceSelectionScreenContent(
        state = state,
        onBack = onBack,
        onManagePlugins = onManagePlugins,
        onRefreshAll = { vm.startProviderSearch() },
        onRetryProvider = { vm.retryProvider(it) },
        onSelectCandidate = { vm.selectCandidate(it) },
        onDismissResolvedLinks = { vm.dismissResolvedLinks() },
        onSelectResolvedLink = { linkIndex ->
            val sessionId = vm.createPlaybackSessionForLink(linkIndex)
            if (sessionId != null) {
                onPlayCloudStreamSession(sessionId)
            }
        },
        onSelectBuiltInSource = onPlayBuiltInSource,
        onOpenPlaybackSettings = onOpenPlaybackSettings
    )
}

@Composable
fun SourceSelectionScreenContent(
    state: SourceSelectionUiState,
    onBack: () -> Unit,
    onManagePlugins: () -> Unit,
    onRefreshAll: () -> Unit,
    onRetryProvider: (String) -> Unit,
    onSelectCandidate: (ProviderSearchResult) -> Unit,
    onDismissResolvedLinks: () -> Unit,
    onSelectResolvedLink: (Int) -> Unit,
    onSelectBuiltInSource: (Int) -> Unit,
    onOpenPlaybackSettings: () -> Unit = {}
) {
    val matchedRows = state.matchedProviderRows
    val totalCount = state.totalScannedProvidersCount
    val matchedCount = state.matchedProvidersCount
    val activeQualityRange = PlaybackQualityFilter.normalizeRange(
        minQuality = state.minPlaybackQuality,
        maxQuality = state.maxPlaybackQuality
    )

    BackHandler {
        if (state.linkResolution !is LinkResolutionUiState.Idle) {
            onDismissResolvedLinks()
        } else {
            onBack()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background)
            .focusRestorer()
            .testTag("source_selection_list"),
        contentPadding = PaddingValues(
            horizontal = TvOverscan.Horizontal,
            vertical = TvOverscan.Vertical
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Header Bar
        item(key = "source_selection_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KeyifTvOutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("source_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri", modifier = Modifier.size(18.dp))
                        Text("Geri", modifier = Modifier.padding(start = 6.dp))
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val epSuffix = if (state.mediaType == MediaType.TV && state.season > 0) {
                            " · S${state.season.toString().padStart(2, '0')} B${state.episode.toString().padStart(2, '0')}"
                        } else {
                            ""
                        }
                        Text(
                            text = "${state.mediaTitle.ifBlank { "Kaynak Seçimi" }}$epSuffix",
                            style = MaterialTheme.typography.headlineMedium,
                            color = KeyifTvColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val statusText = when {
                            !state.hasActiveProviders ->
                                "Etkin CloudStream eklentisi yok · KeyifTV yerleşik kaynakları hazır"
                            state.isSearchingProviders ->
                                "$totalCount eklenti taranıyor · $matchedCount eşleşme bulundu"
                            matchedCount > 0 ->
                                "$matchedCount başarılı eşleşme bulundu"
                            else ->
                                "Bu içerik için uygun CloudStream kaynağı bulunamadı."
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.testTag("source_search_status_text")
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.hasActiveProviders) {
                        KeyifTvOutlinedButton(
                            onClick = onRefreshAll,
                            modifier = Modifier.testTag("source_refresh_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Yeniden Ara", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    KeyifTvOutlinedButton(
                        onClick = onManagePlugins,
                        borderColor = KeyifTvColors.PrimaryAmber,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.testTag("source_manage_plugins_button")
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Eklentileri Yönet", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }

        // 2. Active On-Demand Resolved Links Panel
        when (val resolution = state.linkResolution) {
            is LinkResolutionUiState.Idle -> Unit
            is LinkResolutionUiState.Resolving -> {
                item(key = "link_resolving_panel") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                            .border(1.5.dp, KeyifTvColors.PrimaryAmber, RoundedCornerShape(14.dp))
                            .padding(20.dp)
                            .testTag("link_resolving_card"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${resolution.candidate.providerName} · ${resolution.candidate.title}",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextPrimary
                        )
                        Text(
                            text = "Medya akış bağlantıları çözümleniyor (load & loadLinks)...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.PrimaryAmber
                        )
                    }
                }
            }
            is LinkResolutionUiState.Error -> {
                item(key = "link_error_panel") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                            .border(1.dp, KeyifTvColors.CrimsonAlert, RoundedCornerShape(14.dp))
                            .padding(20.dp)
                            .testTag("link_error_card"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${resolution.candidate.providerName} Bağlantı Hatası",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.CrimsonAlert
                        )
                        Text(
                            text = resolution.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KeyifTvButton(onClick = { onSelectCandidate(resolution.candidate) }) {
                                Text("Tekrar Dene")
                            }
                            KeyifTvOutlinedButton(onClick = onDismissResolvedLinks) {
                                Text("Kapat")
                            }
                        }
                    }
                }
            }
            is LinkResolutionUiState.Loaded -> {
                item(key = "link_loaded_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                            .border(1.5.dp, KeyifTvColors.EmeraldWatched, RoundedCornerShape(14.dp))
                            .padding(20.dp)
                            .testTag("resolved_links_panel"),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${resolution.result.providerName} · Oynatma Bağlantıları (${resolution.result.links.size})",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = KeyifTvColors.EmeraldWatched
                                )
                                Text(
                                    text = resolution.result.loadedTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = KeyifTvColors.TextSecondary
                                )
                            }
                            KeyifTvOutlinedButton(onClick = onDismissResolvedLinks) {
                                Text("Listeyi Kapat")
                            }
                        }

                        if (resolution.result.warnings.isNotEmpty()) {
                            Text(
                                text = resolution.result.warnings.joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = KeyifTvColors.PrimaryAmber
                            )
                        }

                        if (resolution.result.links.isEmpty()) {
                            val qualityFilteredOut = resolution.totalLinksBeforeQualityFilter > 0
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = if (qualityFilteredOut) {
                                        "Tercih ettiğiniz ${activeQualityRange.formattedRange} aralığında oynatılabilir kaynak bulunamadı."
                                    } else {
                                        "Bu sağlayıcı sonuç döndürmedi. Başka bir sağlayıcı veya KeyifTV yerleşik kaynaklarını seçebilirsiniz."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = KeyifTvColors.CrimsonAlert,
                                    modifier = Modifier.testTag("resolved_links_empty_message")
                                )
                                if (qualityFilteredOut) {
                                    KeyifTvOutlinedButton(
                                        onClick = onOpenPlaybackSettings,
                                        borderColor = KeyifTvColors.PrimaryAmber,
                                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                                        modifier = Modifier.testTag("resolved_links_quality_settings_button")
                                    ) {
                                        Text("Kalite Ayarlarını Aç (${activeQualityRange.formattedRange})")
                                    }
                                }
                            }
                        } else {
                            resolution.result.links.forEachIndexed { idx, link ->
                                ResolvedLinkRowCard(
                                    link = link,
                                    onPlay = { onSelectResolvedLink(idx) },
                                    modifier = Modifier.testTag("resolved_link_${idx}")
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. CloudStream Providers Section
        item(key = "cloudstream_providers_section_title") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Extension,
                    contentDescription = null,
                    tint = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "CloudStream Eklenti Kaynakları",
                    style = MaterialTheme.typography.titleLarge,
                    color = KeyifTvColors.TextPrimary
                )
            }
        }

        if (!state.hasActiveProviders) {
            item(key = "no_cloudstream_providers_card") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Etkin CloudStream eklentisi bulunmuyor. Ayarlar > Eklentiler üzerinden HTTPS depo ekleyip etkinleştirebilirsiniz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.TextSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 16.dp)
                    )
                    KeyifTvButton(onClick = onManagePlugins) {
                        Text("Eklentilere Git")
                    }
                }
            }
        } else {
            if (state.isSearchingProviders) {
                item(key = "cloudstream_scan_progress_banner") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                            .border(1.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .testTag("cloudstream_scan_progress_banner"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$totalCount eklenti taranıyor · $matchedCount eşleşme bulundu",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.PrimaryAmber
                        )
                        Text(
                            text = "Yalnızca eşleşen kaynaklar listelenir",
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                    }
                }
            } else if (matchedRows.isEmpty()) {
                item(key = "cloudstream_no_matches_card") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(14.dp))
                            .padding(18.dp)
                            .testTag("cloudstream_no_matches_card"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Bu içerik için uygun CloudStream kaynağı bulunamadı.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 16.dp)
                        )
                        KeyifTvOutlinedButton(
                            onClick = onRefreshAll,
                            modifier = Modifier.testTag("cloudstream_empty_retry_button")
                        ) {
                            Text("Yeniden Dene")
                        }
                    }
                }
            }

            items(matchedRows, key = { "cs_row_${it.providerId}" }) { row ->
                ProviderSearchRowCard(
                    row = row,
                    onSelectCandidate = onSelectCandidate
                )
            }
        }

        // 4. Built-in KeyifTV Sources Group
        item(key = "builtin_sources_section_title") {
            Column(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .testTag("keyif_builtin_sources_section"),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "KeyifTV Yerleşik Kaynakları (${state.builtInSources.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = "Harici eklenti gerekmeden doğrudan WebView oynatıcısında açılır",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.TextSecondary
                )
            }
        }

        itemsIndexed(state.builtInSources, key = { _, src -> "builtin_${src.id}" }) { idx, source ->
            BuiltInEmbedSourceCard(
                source = source,
                onClick = { onSelectBuiltInSource(idx) }
            )
        }
    }
}

@Composable
private fun ProviderSearchRowCard(
    row: ProviderRowUiState,
    onSelectCandidate: (ProviderSearchResult) -> Unit
) {
    val badgeText = when (row.status) {
        ProviderSearchStatus.MATCHED -> "Eşleşti (${row.latencyMs} ms)"
        ProviderSearchStatus.MULTIPLE_RESULTS ->
            if (row.isAmbiguous) "Seçim Gerekli (${row.results.size})" else "${row.results.size} Sonuç (${row.latencyMs} ms)"
        else -> "${row.results.size} Eşleşme"
    }
    val badgeColor = when (row.status) {
        ProviderSearchStatus.MATCHED -> KeyifTvColors.EmeraldWatched
        else -> KeyifTvColors.PrimaryAmber
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(14.dp))
            .padding(18.dp)
            .testTag("provider_row_${row.providerId}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = row.providerName,
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
                if (row.providerLang.isNotBlank()) {
                    Text(
                        text = row.providerLang.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.TextMuted
                    )
                }
            }
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelMedium,
                color = badgeColor
            )
        }

        if (row.results.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                row.results.forEachIndexed { idx, candidate ->
                    val confLabel = when (candidate.matchConfidence) {
                        MatchConfidence.EXACT -> "Tam Eşleşme"
                        MatchConfidence.HIGH -> "Yüksek Uyum"
                        MatchConfidence.CANDIDATE -> "Aday"
                        MatchConfidence.AMBIGUOUS -> "Belirsiz · Doğrulayın"
                    }
                    KeyifTvCard(
                        onClick = { onSelectCandidate(candidate) },
                        shape = RoundedCornerShape(10.dp),
                        focusedScale = 1.02f,
                        containerColor = KeyifTvColors.Background,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("provider_candidate_${row.providerId}_$idx")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = candidate.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = KeyifTvColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildList {
                                    add(confLabel)
                                    candidate.year?.let { add(it.toString()) }
                                    if (candidate.tvTypeName.isNotBlank()) add(candidate.tvTypeName)
                                    if (candidate.matchReason.isNotBlank()) add(candidate.matchReason)
                                }.joinToString(" · ")
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (candidate.matchConfidence == MatchConfidence.AMBIGUOUS) {
                                        KeyifTvColors.PrimaryAmber
                                    } else {
                                        KeyifTvColors.TextSecondary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Bağlantıları Bul",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KeyifTvColors.PrimaryAmber
                                )
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = KeyifTvColors.PrimaryAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResolvedLinkRowCard(
    link: ResolvedCloudStreamLink,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    KeyifTvCard(
        onClick = onPlay,
        shape = RoundedCornerShape(10.dp),
        focusedScale = 1.02f,
        containerColor = KeyifTvColors.Background,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "${link.sourceName} · ${link.label}",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    add(link.qualityLabel)
                    add(link.streamTypeName)
                    if (link.language.isNotBlank()) add(link.language)
                    if (link.subtitles.isNotEmpty()) add("${link.subtitles.size} Altyazı")
                    if (link.drmConfig != null) add("DRM (${link.drmConfig!!.scheme})")
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.PrimaryAmber
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Oynat",
                    tint = KeyifTvColors.EmeraldWatched,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Oynat",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.EmeraldWatched
                )
            }
        }
    }
}

@Composable
private fun BuiltInEmbedSourceCard(
    source: EmbedPlayerSource,
    onClick: () -> Unit
) {
    KeyifTvCard(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        focusedScale = 1.02f,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("builtin_source_${source.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = source.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
                val tags = buildList {
                    if (source.recommended) add("Önerilen")
                    if (source.fast) add("Hızlı")
                    if (source.resumable) add("Kaldığı Yerden Devam")
                    add("Yerleşik WebView Kaynağı")
                }.joinToString(" · ")
                Text(
                    text = tags,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextSecondary
                )
            }

            Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = "Oynat",
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
