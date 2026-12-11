@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.domain.model.EmbedPlayerSource
import com.keyif.tv.domain.model.EpisodeWatchHistory
import com.keyif.tv.domain.model.TvEpisodeItem
import com.keyif.tv.domain.model.TvSeasonSummary
import com.keyif.tv.domain.model.formatWatchMinuteLabel
import com.keyif.tv.domain.player.PlaybackSpeedPreset
import com.keyif.tv.domain.player.PlayerAudioTrack
import com.keyif.tv.domain.player.PlayerResizeMode
import com.keyif.tv.domain.player.PlayerSubtitleTrack
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.domain.player.PlayerVideoQualityTrack
import com.keyif.tv.domain.player.SubtitleAppearanceSettings
import com.keyif.tv.domain.player.SubtitleSearchResult
import com.keyif.tv.domain.player.SubtitleSearchUiState
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvCard
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.tmdbImageUrl
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvOverscan
import kotlin.math.abs

enum class PlayerTopRightMenu {
    NONE,
    SOURCES,
    EPISODES,
    SUBTITLES,
    AUDIO,
    SPEED,
    RESIZE,
    SYNC
}

@Composable
fun PlayerTopRightMenuHost(
    activeMenu: PlayerTopRightMenu,
    sources: List<EmbedPlayerSource>,
    selectedSourceIndex: Int,
    onSelectSource: (Int) -> Unit,
    cloudStreamProviderName: String = "",
    cloudStreamLinks: List<ResolvedCloudStreamLink> = emptyList(),
    selectedCloudStreamIndex: Int = -1,
    usingCloudStreamSource: Boolean = false,
    onSelectCloudStreamLink: (Int) -> Unit = {},
    providerCandidates: List<ProviderSearchResult> = emptyList(),
    resolvingCandidateKey: String? = null,
    candidateResolutionError: String? = null,
    onSelectProviderCandidate: (ProviderSearchResult) -> Unit = {},
    trackState: PlayerTrackState = PlayerTrackState(),
    onSelectVideoQualityTrack: (PlayerVideoQualityTrack) -> Unit = {},
    onSelectAutoVideoQuality: () -> Unit = {},
    onSelectAudioTrack: (PlayerAudioTrack) -> Unit = {},
    onSelectAutoAudioTrack: () -> Unit = {},
    onOpenSourcesFromAudio: () -> Unit = {},
    onSelectPlaybackSpeed: (Float) -> Unit = {},
    onSaveDefaultPlaybackSpeed: (Float) -> Unit = {},
    onSelectResizeMode: (PlayerResizeMode) -> Unit = {},
    onSaveDefaultResizeMode: (PlayerResizeMode) -> Unit = {},
    canOpenExternalPlayer: Boolean = false,
    externalPlayerUnavailableReason: String? = null,
    onOpenExternalPlayer: () -> Unit = {},
    onSelectSubtitleTrack: (PlayerSubtitleTrack) -> Unit = {},
    onDisableSubtitles: () -> Unit = {},
    onAdjustSubtitleOffset: (Long) -> Unit = {},
    onResetSubtitleOffset: () -> Unit = {},
    subtitleSearchState: SubtitleSearchUiState = SubtitleSearchUiState.Idle,
    subtitleSearchContextLabel: String = "",
    subtitleAppearance: SubtitleAppearanceSettings = SubtitleAppearanceSettings(),
    onMenuInteraction: () -> Unit = {},
    onSearchSubtitles: (languageCode: String, query: String) -> Unit = { _, _ -> },
    onSelectSearchedSubtitle: (SubtitleSearchResult) -> Unit = {},
    onUpdateSubtitleAppearance: (SubtitleAppearanceSettings) -> Unit = {},
    onPickLocalSubtitleFile: () -> Unit = {},
    seasons: List<TvSeasonSummary>,
    drawerSeasonNumber: Int,
    onSelectSeason: (Int) -> Unit,
    episodes: List<TvEpisodeItem>,
    episodesLoading: Boolean,
    fallbackShowPosterPath: String? = null,
    activeSeason: Int,
    activeEpisode: Int,
    episodeHistoryMap: Map<String, EpisodeWatchHistory>,
    onSelectEpisode: (season: Int, episode: Int) -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onDismiss: () -> Unit
) {
    if (activeMenu == PlayerTopRightMenu.NONE) return

    BackHandler(onBack = onDismiss)

    val closeFocusRequester = remember(activeMenu) { FocusRequester() }
    val contentFocusRequester = remember(activeMenu) { FocusRequester() }
    LaunchedEffect(activeMenu) {
        val contentFocused = runCatching { contentFocusRequester.requestFocus() }.isSuccess
        if (!contentFocused) {
            runCatching { closeFocusRequester.requestFocus() }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Touch/mouse tap outside scrim to dismiss without creating a D-pad focus node
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .pointerInput(Unit) {
                    detectTapGestures { onDismiss() }
                }
        )

        val drawerShape = RoundedCornerShape(18.dp)
        val maxDrawerWidth = when (activeMenu) {
            PlayerTopRightMenu.EPISODES -> 460.dp
            PlayerTopRightMenu.SUBTITLES -> 460.dp
            PlayerTopRightMenu.SOURCES -> 420.dp
            else -> 390.dp
        }

        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(
                    top = TvOverscan.Vertical,
                    end = TvOverscan.Horizontal,
                    bottom = TvOverscan.Vertical
                )
                .fillMaxHeight()
                .widthIn(min = 340.dp, max = maxDrawerWidth)
                .clip(drawerShape)
                .background(KeyifTvColors.Background.copy(alpha = 0.96f), drawerShape)
                .border(1.5.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.80f), drawerShape)
                .pointerInput(Unit) {
                    detectTapGestures { }
                }
                .focusGroup()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeMenu) {
                PlayerTopRightMenu.SOURCES -> {
                    SourcesFloatingCardContent(
                        sources = sources,
                        selectedSourceIndex = selectedSourceIndex,
                        cloudStreamProviderName = cloudStreamProviderName,
                        cloudStreamLinks = cloudStreamLinks,
                        selectedCloudStreamIndex = selectedCloudStreamIndex,
                        usingCloudStreamSource = usingCloudStreamSource,
                        onSelectCloudStreamLink = onSelectCloudStreamLink,
                        providerCandidates = providerCandidates,
                        resolvingCandidateKey = resolvingCandidateKey,
                        candidateResolutionError = candidateResolutionError,
                        onSelectProviderCandidate = onSelectProviderCandidate,
                        trackState = trackState,
                        onSelectVideoQualityTrack = onSelectVideoQualityTrack,
                        onSelectAutoVideoQuality = onSelectAutoVideoQuality,
                        canOpenExternalPlayer = canOpenExternalPlayer,
                        externalPlayerUnavailableReason = externalPlayerUnavailableReason,
                        onOpenExternalPlayer = onOpenExternalPlayer,
                        closeFocusRequester = closeFocusRequester,
                        primaryContentFocusRequester = contentFocusRequester,
                        onSelectSource = onSelectSource,
                        onDismiss = onDismiss
                    )
                }
                PlayerTopRightMenu.EPISODES -> {
                    EpisodesFloatingCardContent(
                        seasons = seasons,
                        drawerSeasonNumber = drawerSeasonNumber,
                        onSelectSeason = onSelectSeason,
                        episodes = episodes,
                        episodesLoading = episodesLoading,
                        fallbackShowPosterPath = fallbackShowPosterPath,
                        activeSeason = activeSeason,
                        activeEpisode = activeEpisode,
                        episodeHistoryMap = episodeHistoryMap,
                        closeFocusRequester = closeFocusRequester,
                        primaryContentFocusRequester = contentFocusRequester,
                        onSelectEpisode = onSelectEpisode,
                        onPreviousEpisode = onPreviousEpisode,
                        onNextEpisode = onNextEpisode,
                        onDismiss = onDismiss
                    )
                }
                PlayerTopRightMenu.SUBTITLES -> {
                    SubtitlesFloatingCardContent(
                        trackState = trackState,
                        closeFocusRequester = closeFocusRequester,
                        primaryContentFocusRequester = contentFocusRequester,
                        initialTab = SubtitleMenuTab.SELECT,
                        subtitleSearchState = subtitleSearchState,
                        subtitleSearchContextLabel = subtitleSearchContextLabel,
                        subtitleAppearance = subtitleAppearance,
                        onInteraction = onMenuInteraction,
                        onSelectAudio = onSelectAudioTrack,
                        onSelectAutoAudio = onSelectAutoAudioTrack,
                        onOpenSources = onOpenSourcesFromAudio,
                        onSelectSubtitle = onSelectSubtitleTrack,
                        onDisableSubtitles = onDisableSubtitles,
                        onAdjustSubtitleOffset = onAdjustSubtitleOffset,
                        onResetSubtitleOffset = onResetSubtitleOffset,
                        onSearchSubtitles = onSearchSubtitles,
                        onSelectSearchedSubtitle = onSelectSearchedSubtitle,
                        onUpdateSubtitleAppearance = onUpdateSubtitleAppearance,
                        onPickLocalSubtitleFile = onPickLocalSubtitleFile,
                        onDismiss = onDismiss
                    )
                }
                PlayerTopRightMenu.AUDIO -> {
                    AudioFloatingCardContent(
                        trackState = trackState,
                        closeFocusRequester = closeFocusRequester,
                        primaryContentFocusRequester = contentFocusRequester,
                        onSelectAudio = onSelectAudioTrack,
                        onSelectAutoAudio = onSelectAutoAudioTrack,
                        onOpenSources = onOpenSourcesFromAudio,
                        onDismiss = onDismiss
                    )
                }
                PlayerTopRightMenu.SPEED -> {
                    SpeedFloatingCardContent(
                        currentSpeed = trackState.playbackSpeed,
                        closeFocusRequester = closeFocusRequester,
                        primaryContentFocusRequester = contentFocusRequester,
                        onSelectSpeed = { speed ->
                            onMenuInteraction()
                            onSelectPlaybackSpeed(speed)
                        },
                        onSaveDefaultSpeed = { speed ->
                            onMenuInteraction()
                            onSaveDefaultPlaybackSpeed(speed)
                        },
                        onDismiss = onDismiss
                    )
                }
                PlayerTopRightMenu.RESIZE -> {
                    ResizeFloatingCardContent(
                        currentResizeMode = trackState.resizeMode,
                        closeFocusRequester = closeFocusRequester,
                        primaryContentFocusRequester = contentFocusRequester,
                        onSelectResizeMode = { mode ->
                            onMenuInteraction()
                            onSelectResizeMode(mode)
                        },
                        onSaveDefaultResizeMode = { mode ->
                            onMenuInteraction()
                            onSaveDefaultResizeMode(mode)
                        },
                        onDismiss = onDismiss
                    )
                }
                PlayerTopRightMenu.SYNC -> {
                    SyncFloatingCardContent(
                        trackState = trackState,
                        closeFocusRequester = closeFocusRequester,
                        primaryContentFocusRequester = contentFocusRequester,
                        onAdjustOffset = onAdjustSubtitleOffset,
                        onResetOffset = onResetSubtitleOffset,
                        onDismiss = onDismiss
                    )
                }
                PlayerTopRightMenu.NONE -> Unit
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourcesFloatingCardContent(
    sources: List<EmbedPlayerSource>,
    selectedSourceIndex: Int,
    cloudStreamProviderName: String,
    cloudStreamLinks: List<ResolvedCloudStreamLink>,
    selectedCloudStreamIndex: Int,
    usingCloudStreamSource: Boolean,
    onSelectCloudStreamLink: (Int) -> Unit,
    providerCandidates: List<ProviderSearchResult>,
    resolvingCandidateKey: String?,
    candidateResolutionError: String?,
    onSelectProviderCandidate: (ProviderSearchResult) -> Unit,
    trackState: PlayerTrackState,
    onSelectVideoQualityTrack: (PlayerVideoQualityTrack) -> Unit,
    onSelectAutoVideoQuality: () -> Unit,
    canOpenExternalPlayer: Boolean,
    externalPlayerUnavailableReason: String?,
    onOpenExternalPlayer: () -> Unit,
    closeFocusRequester: FocusRequester,
    primaryContentFocusRequester: FocusRequester,
    onSelectSource: (Int) -> Unit,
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
                imageVector = Icons.Filled.Tune,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = if (trackState.hasMultipleVideoQualities) "Kaynaklar & Kalite" else "Oynatıcı Kaynakları",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val summaryText = buildList {
                    if (trackState.videoQualityLabel.isNotBlank()) {
                        add(trackState.videoQualityLabel)
                    }
                    if (cloudStreamLinks.isNotEmpty()) {
                        add("${cloudStreamLinks.size} Eklenti")
                    }
                    add("${sources.size} Yerleşik")
                }.joinToString(" · ")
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

    if (candidateResolutionError != null) {
        Text(
            text = candidateResolutionError,
            style = MaterialTheme.typography.labelMedium,
            color = KeyifTvColors.CrimsonAlert,
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.CrimsonAlert.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                .border(1.dp, KeyifTvColors.CrimsonAlert.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("player_candidate_resolution_error")
        )
    }

    val activeProviderIds = cloudStreamLinks.map { it.providerId }.toSet()
    val otherCandidates = providerCandidates.filter { it.providerId !in activeProviderIds }
    val hasQualityFocusFirst = trackState.hasMultipleVideoQualities
    val focusFirstCloudLink = !hasQualityFocusFirst && cloudStreamLinks.isNotEmpty()
    val focusFirstCandidate = !hasQualityFocusFirst && cloudStreamLinks.isEmpty() && otherCandidates.isNotEmpty()
    val focusFirstBuiltin = !hasQualityFocusFirst && cloudStreamLinks.isEmpty() && otherCandidates.isEmpty()

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (canOpenExternalPlayer || !externalPlayerUnavailableReason.isNullOrBlank()) {
            item(key = "external_player_bridge_action") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.Surface.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                        .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KeyifTvOutlinedButton(
                        onClick = onOpenExternalPlayer,
                        enabled = canOpenExternalPlayer,
                        borderColor = if (canOpenExternalPlayer) KeyifTvColors.PrimaryAmber else KeyifTvColors.HairlineBorder,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_open_external_from_sources")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Harici Oynatıcıda Aç",
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                    if (!canOpenExternalPlayer && !externalPlayerUnavailableReason.isNullOrBlank()) {
                        Text(
                            text = externalPlayerUnavailableReason,
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.TextSecondary,
                            modifier = Modifier.testTag("player_external_unavailable_reason")
                        )
                    }
                }
            }
        }

        if (trackState.hasMultipleVideoQualities) {
            item(key = "video_quality_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.Surface.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                        .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .testTag("player_video_quality_section"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Akış Kalitesi",
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.PrimaryAmber
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KeyifTvFilterChip(
                            selected = trackState.isAutoVideoQualitySelected,
                            onClick = onSelectAutoVideoQuality,
                            modifier = Modifier
                                .focusRequester(primaryContentFocusRequester)
                                .testTag("player_video_quality_auto")
                        ) {
                            Text("Otomatik")
                        }
                        trackState.videoQualityTracks.forEachIndexed { idx, quality ->
                            val selected = !trackState.isAutoVideoQualitySelected && quality.isSelected
                            KeyifTvFilterChip(
                                selected = selected,
                                onClick = { onSelectVideoQualityTrack(quality) },
                                modifier = Modifier.testTag("player_video_quality_$idx")
                            ) {
                                Text(quality.label)
                            }
                        }
                    }
                }
            }
        }

        if (cloudStreamLinks.isNotEmpty()) {
            item(key = "cs_header") {
                Text(
                    text = cloudStreamProviderName.ifBlank { "CloudStream Bağlantıları" },
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                )
            }
            itemsIndexed(cloudStreamLinks, key = { idx, link -> "cs_${idx}_${link.id}" }) { idx, link ->
                val selected = usingCloudStreamSource && idx == selectedCloudStreamIndex
                KeyifTvButton(
                    onClick = { onSelectCloudStreamLink(idx) },
                    containerColor = if (selected) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                    contentColor = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                    focusedContainerColor = Color(0xFFFBBF24),
                    focusedContentColor = Color(0xFF0B0E14),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (focusFirstCloudLink && idx == 0) {
                                Modifier.focusRequester(primaryContentFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .testTag("player_cs_link_$idx")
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
                                text = "${link.sourceName} · ${link.qualityLabel}",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val dubBadge = com.keyif.tv.domain.player.PlayerAutoHidePolicy.resolveCloudLinkDubLabel(
                                language = link.language,
                                label = link.label,
                                sourceName = link.sourceName
                            )
                            Text(
                                text = listOfNotNull(
                                    link.providerName.takeIf { it.isNotBlank() && !it.equals(link.sourceName, ignoreCase = true) },
                                    link.streamTypeName,
                                    link.language.takeIf { it.isNotBlank() },
                                    dubBadge,
                                    link.subtitles.takeIf { it.isNotEmpty() }?.let { "${it.size} altyazı" },
                                    link.drmConfig?.let { "DRM" }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selected) {
                            Text(
                                text = "Aktif",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        if (otherCandidates.isNotEmpty()) {
            item(key = "cs_candidates_header") {
                Text(
                    text = "Diğer CloudStream Sağlayıcı Adayları",
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
            }
            itemsIndexed(otherCandidates, key = { idx, cand -> "cand_${idx}_${cand.stableKey}" }) { idx, cand ->
                val isResolving = resolvingCandidateKey == cand.stableKey
                KeyifTvOutlinedButton(
                    onClick = { if (resolvingCandidateKey == null) onSelectProviderCandidate(cand) },
                    enabled = resolvingCandidateKey == null || isResolving,
                    borderColor = KeyifTvColors.HairlineBorder,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (focusFirstCandidate && idx == 0) {
                                Modifier.focusRequester(primaryContentFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .testTag("player_cs_candidate_$idx")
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
                                text = "${cand.providerName} · ${cand.title}",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    cand.providerLang.takeIf { it.isNotBlank() }?.uppercase(),
                                    cand.year?.toString(),
                                    cand.matchReason.takeIf { it.isNotBlank() }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = KeyifTvColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = if (isResolving) "Çözümleniyor..." else "Yükle",
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }

        if (cloudStreamLinks.isNotEmpty() || otherCandidates.isNotEmpty()) {
            item(key = "builtin_header") {
                Text(
                    text = "KeyifTV Yerleşik Kaynakları",
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextSecondary,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
            }
        }

        itemsIndexed(sources, key = { _, src -> src.id }) { idx, src ->
            val selected = !usingCloudStreamSource && idx == selectedSourceIndex
            val tag = buildString {
                if (src.recommended) append(" ★")
                else if (src.fast) append(" ⚡")
            }
            KeyifTvButton(
                onClick = { onSelectSource(idx) },
                containerColor = if (selected) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                contentColor = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (focusFirstBuiltin && idx == 0) {
                            Modifier.focusRequester(primaryContentFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                    .testTag("player_source_${src.id}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${src.title}$tag",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Text(
                            text = "Aktif",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodesFloatingCardContent(
    seasons: List<TvSeasonSummary>,
    drawerSeasonNumber: Int,
    onSelectSeason: (Int) -> Unit,
    episodes: List<TvEpisodeItem>,
    episodesLoading: Boolean,
    fallbackShowPosterPath: String?,
    activeSeason: Int,
    activeEpisode: Int,
    episodeHistoryMap: Map<String, EpisodeWatchHistory>,
    closeFocusRequester: FocusRequester,
    primaryContentFocusRequester: FocusRequester = remember { FocusRequester() },
    onSelectEpisode: (season: Int, episode: Int) -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "Sezon & Bölümler",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = "Şu an: S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}",
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.PrimaryAmber
            )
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

    if (activeSeason > 0) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (activeEpisode > 1) {
                KeyifTvOutlinedButton(
                    onClick = onPreviousEpisode,
                    borderColor = KeyifTvColors.HairlineBorder,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("player_prev_episode_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Önceki (B${activeEpisode - 1})",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
            }

            KeyifTvButton(
                onClick = onNextEpisode,
                containerColor = KeyifTvColors.PrimaryAmber,
                contentColor = Color(0xFF0B0E14),
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(primaryContentFocusRequester)
                    .testTag("player_next_episode_button")
            ) {
                Text(
                    text = "Sonraki (B${activeEpisode + 1})",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(18.dp)
                )
            }
        }
    }

    if (seasons.isNotEmpty()) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(seasons, key = { _, s -> s.id }) { idx, s ->
                val selected = s.seasonNumber == drawerSeasonNumber
                KeyifTvFilterChip(
                    selected = selected,
                    onClick = { onSelectSeason(s.seasonNumber) },
                    modifier = Modifier
                        .then(
                            if (activeSeason <= 0 && idx == 0) {
                                Modifier.focusRequester(primaryContentFocusRequester)
                            } else {
                                Modifier
                            }
                        )
                        .testTag("player_season_${s.seasonNumber}")
                ) {
                    Text(if (s.seasonNumber == 0) "Özel" else "${s.seasonNumber}. Sezon")
                }
            }
        }
    }

    if (episodesLoading) {
        Text(
            text = "Bölümler yükleniyor...",
            style = MaterialTheme.typography.bodyMedium,
            color = KeyifTvColors.TextSecondary
        )
    } else if (episodes.isEmpty()) {
        Text(
            text = "Bölüm listesi bulunamadı. TMDB API anahtarını kontrol edin veya yukarıdaki sonraki bölüm butonunu kullanın.",
            style = MaterialTheme.typography.bodyMedium,
            color = KeyifTvColors.TextMuted
        )
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
        ) {
            items(episodes, key = { "${it.seasonNumber}_${it.episodeNumber}" }) { ep ->
                val isCurrent = ep.seasonNumber == activeSeason && ep.episodeNumber == activeEpisode
                val epHist = episodeHistoryMap["${ep.seasonNumber}_${ep.episodeNumber}"]
                val isCompleted = epHist?.completed == true
                val progressRatio = epHist?.progressRatio ?: 0f
                val imagePath = ep.stillPath?.takeIf { it.isNotBlank() }
                    ?: fallbackShowPosterPath?.takeIf { it.isNotBlank() }

                KeyifTvCard(
                    onClick = { onSelectEpisode(ep.seasonNumber, ep.episodeNumber) },
                    shape = RoundedCornerShape(12.dp),
                    focusedScale = 1.02f,
                    containerColor = if (isCurrent) {
                        KeyifTvColors.PrimaryAmber.copy(alpha = 0.16f)
                    } else {
                        KeyifTvColors.Surface
                    },
                    focusedContainerColor = KeyifTvColors.SurfaceFocused,
                    borderColor = if (isCurrent) {
                        KeyifTvColors.PrimaryAmber
                    } else {
                        KeyifTvColors.HairlineBorder
                    },
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_episode_${ep.seasonNumber}_${ep.episodeNumber}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(112.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(KeyifTvColors.Background)
                        ) {
                            EpisodeThumbnailPlaceholder()
                            val epThumbUrl = remember(imagePath) {
                                imagePath?.takeIf { it.isNotBlank() }?.let { tmdbImageUrl(it, "w300") }
                            }
                            val epThumbRequest = com.keyif.tv.ui.components.rememberSizedImageRequest(epThumbUrl, 300, 169)
                            if (epThumbRequest != null) {
                                AsyncImage(
                                    model = epThumbRequest,
                                    contentDescription = ep.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            if (isCompleted) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "İzlendi",
                                    tint = KeyifTvColors.EmeraldWatched,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(16.dp)
                                )
                            }

                            if (progressRatio > 0.02f && !isCompleted) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .background(Color.White.copy(alpha = 0.25f))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progressRatio.coerceIn(0f, 1f))
                                            .height(3.dp)
                                            .background(KeyifTvColors.PrimaryAmber)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "B${ep.episodeNumber.toString().padStart(2, '0')} · ${ep.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isCurrent) {
                                        KeyifTvColors.PrimaryAmber
                                    } else {
                                        KeyifTvColors.TextPrimary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Text(
                                        text = "Oynatılıyor",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = KeyifTvColors.PrimaryAmber,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                } else if (isCompleted) {
                                    Text(
                                        text = "✓",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = KeyifTvColors.EmeraldWatched,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                }
                            }

                            val meta = listOfNotNull(
                                if (epHist != null && !isCompleted && epHist.positionMs >= 15_000L) {
                                    "${formatWatchMinuteLabel(epHist.positionMs)}'da kaldı"
                                } else {
                                    null
                                },
                                ep.airDate?.takeIf { it.isNotBlank() },
                                ep.runtimeMinutes.takeIf { it > 0 }?.let { "$it dk" }
                            ).joinToString(" · ")
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KeyifTvColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val cleanOverview = ep.overview.trim()
                            if (cleanOverview.isNotEmpty()) {
                                Text(
                                    text = cleanOverview,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp
                                    ),
                                    color = KeyifTvColors.TextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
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
private fun EpisodeThumbnailPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = KeyifTvColors.TextMuted,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun ColumnScope.SpeedFloatingCardContent(
    currentSpeed: Float,
    closeFocusRequester: FocusRequester,
    primaryContentFocusRequester: FocusRequester,
    onSelectSpeed: (Float) -> Unit,
    onSaveDefaultSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val normCurrent = PlaybackSpeedPreset.normalizeSpeed(currentSpeed)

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
                imageVector = Icons.Filled.Speed,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Oynatma Hızı",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = "Aktif: ${PlaybackSpeedPreset.formatLabel(normCurrent)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.PrimaryAmber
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

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .testTag("player_speed_menu_list")
    ) {
        itemsIndexed(PlaybackSpeedPreset.SUPPORTED_SPEEDS, key = { _, s -> "speed_$s" }) { idx, speed ->
            val selected = abs(normCurrent - speed) < 0.02f
            val label = buildString {
                append(PlaybackSpeedPreset.formatLabel(speed))
                if (abs(speed - 1.0f) < 0.01f) append(" (Normal)")
            }
            KeyifTvButton(
                onClick = { onSelectSpeed(speed) },
                containerColor = if (selected) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                contentColor = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if ((selected) || (idx == 0 && PlaybackSpeedPreset.SUPPORTED_SPEEDS.none { abs(normCurrent - it) < 0.02f })) {
                            Modifier.focusRequester(primaryContentFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                    .testTag("player_speed_option_${PlaybackSpeedPreset.formatLabel(speed)}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (selected) {
                        Text(
                            text = "Aktif",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }

    KeyifTvOutlinedButton(
        onClick = { onSaveDefaultSpeed(normCurrent) },
        borderColor = KeyifTvColors.PrimaryAmber,
        focusedBorderColor = KeyifTvColors.PrimaryAmber,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_speed_save_default_button")
    ) {
        Text("Varsayılan Hız Olarak Kaydet (${PlaybackSpeedPreset.formatLabel(normCurrent)})")
    }
}

@Composable
private fun ColumnScope.ResizeFloatingCardContent(
    currentResizeMode: PlayerResizeMode,
    closeFocusRequester: FocusRequester,
    primaryContentFocusRequester: FocusRequester,
    onSelectResizeMode: (PlayerResizeMode) -> Unit,
    onSaveDefaultResizeMode: (PlayerResizeMode) -> Unit,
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
                imageVector = Icons.Filled.AspectRatio,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Ekran Boyutu / Oran",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = "Aktif: ${currentResizeMode.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.PrimaryAmber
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

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .testTag("player_resize_menu_list")
    ) {
        itemsIndexed(PlayerResizeMode.entries, key = { _, m -> m.name }) { _, mode ->
            val selected = mode == currentResizeMode
            val description = when (mode) {
                PlayerResizeMode.FIT -> "Video oranını koruyarak ekrana sığdırır"
                PlayerResizeMode.FILL -> "Görüntüyü ekran sınırlarına doldurur"
                PlayerResizeMode.ZOOM -> "Kenar boşluklarını ortadan kaldırmak için yakınlaştırır"
                PlayerResizeMode.ORIGINAL -> "Akışın doğal en-boy oranını korur"
                PlayerResizeMode.RATIO_16_9 -> "Görüntüyü sabit 16:9 çerçeveye hizalar"
            }
            KeyifTvButton(
                onClick = { onSelectResizeMode(mode) },
                containerColor = if (selected) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                contentColor = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (selected) {
                            Modifier.focusRequester(primaryContentFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                    .testTag("player_resize_option_${mode.name.lowercase()}")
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
                            text = mode.label,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Color(0xFF0B0E14).copy(alpha = 0.78f) else KeyifTvColors.TextSecondary,
                            maxLines = 2
                        )
                    }
                    if (selected) {
                        Text(
                            text = "Aktif",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }
    }

    KeyifTvOutlinedButton(
        onClick = { onSaveDefaultResizeMode(currentResizeMode) },
        borderColor = KeyifTvColors.PrimaryAmber,
        focusedBorderColor = KeyifTvColors.PrimaryAmber,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_resize_save_default_button")
    ) {
        Text("Varsayılan Boyut Olarak Kaydet (${currentResizeMode.shortLabel})")
    }
}

