@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.SubcomposeAsyncImage
import com.cinandro.tv.domain.model.EmbedPlayerSource
import com.cinandro.tv.domain.model.EpisodeWatchHistory
import com.cinandro.tv.domain.model.TvEpisodeItem
import com.cinandro.tv.domain.model.TvSeasonSummary
import com.cinandro.tv.domain.model.formatWatchMinuteLabel
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroCard
import com.cinandro.tv.ui.components.CinandroFilterChip
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.components.tmdbImageUrl
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan

enum class PlayerTopRightMenu {
    NONE,
    SOURCES,
    EPISODES
}

@Composable
fun PlayerTopRightMenuHost(
    activeMenu: PlayerTopRightMenu,
    sources: List<EmbedPlayerSource>,
    selectedSourceIndex: Int,
    onSelectSource: (Int) -> Unit,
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

    val closeFocusRequester = remember(activeMenu) { FocusRequester() }
    LaunchedEffect(activeMenu) {
        runCatching { closeFocusRequester.requestFocus() }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Click/tap outside scrim to dismiss the floating top-right menu
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        val cardShape = RoundedCornerShape(16.dp)
        val maxCardWidth = if (activeMenu == PlayerTopRightMenu.SOURCES) 390.dp else 520.dp
        val maxCardHeight = if (activeMenu == PlayerTopRightMenu.SOURCES) 460.dp else 560.dp

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(
                    top = TvOverscan.Vertical + 66.dp,
                    end = TvOverscan.Horizontal,
                    bottom = TvOverscan.Vertical
                )
                .widthIn(min = 320.dp, max = maxCardWidth)
                .heightIn(max = maxCardHeight)
                .clip(cardShape)
                .background(CinandroColors.Background.copy(alpha = 0.96f), cardShape)
                .border(1.5.dp, CinandroColors.PrimaryAmber.copy(alpha = 0.85f), cardShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeMenu) {
                PlayerTopRightMenu.SOURCES -> {
                    SourcesFloatingCardContent(
                        sources = sources,
                        selectedSourceIndex = selectedSourceIndex,
                        closeFocusRequester = closeFocusRequester,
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
                        onSelectEpisode = onSelectEpisode,
                        onPreviousEpisode = onPreviousEpisode,
                        onNextEpisode = onNextEpisode,
                        onDismiss = onDismiss
                    )
                }
                PlayerTopRightMenu.NONE -> Unit
            }
        }
    }
}

@Composable
private fun SourcesFloatingCardContent(
    sources: List<EmbedPlayerSource>,
    selectedSourceIndex: Int,
    closeFocusRequester: FocusRequester,
    onSelectSource: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val repoCount = sources.count { it.isFromRepo }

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
                tint = CinandroColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Oynatıcı Kaynakları",
                    style = MaterialTheme.typography.titleMedium,
                    color = CinandroColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (repoCount > 0) {
                        "$repoCount Repo + ${sources.size - repoCount} Yerleşik"
                    } else {
                        "${sources.size} Kaynak"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.TextSecondary,
                    maxLines = 1
                )
            }
        }

        CinandroOutlinedButton(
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
            .fillMaxWidth()
            .focusRestorer()
    ) {
        itemsIndexed(sources, key = { _, src -> src.id }) { idx, src ->
            val selected = idx == selectedSourceIndex
            val tag = buildString {
                if (src.pluginId.isNotBlank()) append(" [Eklenti]")
                else if (src.isFromRepo) append(" [Repo]")
                if (src.isDirectStream) append(" · Akış")
                if (src.subtitles.isNotEmpty()) append(" · Altyazı(${src.subtitles.size})")
                if (src.drmConfig != null) append(" · DRM")
                if (src.recommended) append(" ★")
                else if (src.fast) append(" ⚡")
            }
            CinandroButton(
                onClick = { onSelectSource(idx) },
                containerColor = if (selected) CinandroColors.PrimaryAmber else CinandroColors.Surface,
                contentColor = if (selected) Color(0xFF0B0E14) else CinandroColors.TextPrimary,
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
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
                color = CinandroColors.TextPrimary
            )
            Text(
                text = "Şu an: S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}",
                style = MaterialTheme.typography.labelMedium,
                color = CinandroColors.PrimaryAmber
            )
        }
        CinandroOutlinedButton(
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
                CinandroOutlinedButton(
                    onClick = onPreviousEpisode,
                    borderColor = CinandroColors.HairlineBorder,
                    focusedBorderColor = CinandroColors.PrimaryAmber,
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

            CinandroButton(
                onClick = onNextEpisode,
                containerColor = CinandroColors.PrimaryAmber,
                contentColor = Color(0xFF0B0E14),
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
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
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.focusRestorer()
        ) {
            items(seasons, key = { it.id }) { s ->
                val selected = s.seasonNumber == drawerSeasonNumber
                CinandroFilterChip(
                    selected = selected,
                    onClick = { onSelectSeason(s.seasonNumber) },
                    modifier = Modifier.testTag("player_season_${s.seasonNumber}")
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
            color = CinandroColors.TextSecondary
        )
    } else if (episodes.isEmpty()) {
        Text(
            text = "Bölüm listesi bulunamadı. TMDB API anahtarını kontrol edin veya yukarıdaki sonraki bölüm butonunu kullanın.",
            style = MaterialTheme.typography.bodyMedium,
            color = CinandroColors.TextMuted
        )
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer()
        ) {
            items(episodes, key = { "${it.seasonNumber}_${it.episodeNumber}" }) { ep ->
                val isCurrent = ep.seasonNumber == activeSeason && ep.episodeNumber == activeEpisode
                val epHist = episodeHistoryMap["${ep.seasonNumber}_${ep.episodeNumber}"]
                val isCompleted = epHist?.completed == true
                val progressRatio = epHist?.progressRatio ?: 0f
                val imagePath = ep.stillPath?.takeIf { it.isNotBlank() }
                    ?: fallbackShowPosterPath?.takeIf { it.isNotBlank() }

                CinandroCard(
                    onClick = { onSelectEpisode(ep.seasonNumber, ep.episodeNumber) },
                    shape = RoundedCornerShape(12.dp),
                    focusedScale = 1.02f,
                    containerColor = if (isCurrent) {
                        CinandroColors.PrimaryAmber.copy(alpha = 0.16f)
                    } else {
                        CinandroColors.Surface
                    },
                    focusedContainerColor = CinandroColors.SurfaceFocused,
                    borderColor = if (isCurrent) {
                        CinandroColors.PrimaryAmber
                    } else {
                        CinandroColors.HairlineBorder
                    },
                    focusedBorderColor = CinandroColors.PrimaryAmber,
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
                                .background(CinandroColors.Background)
                        ) {
                            SubcomposeAsyncImage(
                                model = tmdbImageUrl(imagePath, "w300"),
                                contentDescription = ep.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                loading = { EpisodeThumbnailPlaceholder() },
                                error = { EpisodeThumbnailPlaceholder() }
                            )

                            if (isCompleted) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "İzlendi",
                                    tint = CinandroColors.EmeraldWatched,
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
                                            .background(CinandroColors.PrimaryAmber)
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
                                        CinandroColors.PrimaryAmber
                                    } else {
                                        CinandroColors.TextPrimary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isCurrent) {
                                    Text(
                                        text = "Oynatılıyor",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CinandroColors.PrimaryAmber,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
                                } else if (isCompleted) {
                                    Text(
                                        text = "✓",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CinandroColors.EmeraldWatched,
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
                                    color = CinandroColors.TextSecondary,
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
                                    color = CinandroColors.TextMuted,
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
            .background(CinandroColors.Background),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = CinandroColors.TextMuted,
            modifier = Modifier.size(24.dp)
        )
    }
}
