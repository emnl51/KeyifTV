@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.UserMediaInteraction
import com.cinandro.tv.ui.components.ProvideTvPivotScroll
import com.cinandro.tv.ui.components.TvPosterCard
import com.cinandro.tv.ui.components.TvSectionHeader
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan

private data class WatchedDisplayItem(
    val media: MediaItem,
    val interaction: UserMediaInteraction
)

@Composable
fun WatchedScreen(
    snapshot: CinandroEngineSnapshot,
    onOpenMedia: (Int, MediaType) -> Unit,
    onPlayMedia: (Int, MediaType, Int, Int, String) -> Unit
) {
    var filterType by rememberSaveable { mutableStateOf<MediaType?>(null) }
    var sortMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Son İzlenen, 1 = Puanım

    val watchedItems = remember(snapshot.catalog, snapshot.interactionsByKey, filterType, sortMode) {
        val list = snapshot.catalog
            .mapNotNull { entry ->
                val inter = snapshot.interactionsByKey[entry.media.mediaKey] ?: return@mapNotNull null
                if (!inter.isWatched) return@mapNotNull null
                if (filterType != null && entry.media.mediaType != filterType) return@mapNotNull null
                WatchedDisplayItem(entry.media, inter)
            }
        if (sortMode == 1) {
            list.sortedWith(
                compareByDescending<WatchedDisplayItem> { it.interaction.userRating ?: -1f }
                    .thenByDescending { it.interaction.updatedAtMs }
            )
        } else {
            list.sortedByDescending { it.interaction.updatedAtMs }
        }
    }

    val recentEpisodes = remember(snapshot.episodeHistories) {
        snapshot.episodeHistories
            .sortedByDescending { it.updatedAtMs }
            .take(16)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background),
        contentPadding = PaddingValues(top = TvOverscan.Vertical, bottom = TvOverscan.Vertical * 2),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(key = "watched_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "İzlediklerim (${watchedItems.size})",
                        style = MaterialTheme.typography.headlineMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = "Tamamladığınız filmler, diziler ve bölüm izleme geçmişiniz",
                        style = MaterialTheme.typography.labelMedium,
                        color = CinandroColors.PrimaryAmber
                    )
                }

                Row(
                    modifier = Modifier.focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WatchedFilterChip(
                        label = "Tümü",
                        selected = filterType == null,
                        onClick = { filterType = null }
                    )
                    WatchedFilterChip(
                        label = "Filmler",
                        selected = filterType == MediaType.MOVIE,
                        onClick = { filterType = MediaType.MOVIE }
                    )
                    WatchedFilterChip(
                        label = "Diziler",
                        selected = filterType == MediaType.TV,
                        onClick = { filterType = MediaType.TV }
                    )
                    WatchedFilterChip(
                        label = "Son İzlenen",
                        selected = sortMode == 0,
                        onClick = { sortMode = 0 }
                    )
                    WatchedFilterChip(
                        label = "Puanım",
                        selected = sortMode == 1,
                        onClick = { sortMode = 1 }
                    )
                }
            }
        }

        if (recentEpisodes.isNotEmpty()) {
            item(key = "recent_episodes_strip") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Son İzlenen Dizi Bölümleri",
                        subtitle = "Bölüme devam etmek veya tekrar oynatmak için seçin"
                    )
                    ProvideTvPivotScroll {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRestorer()
                        ) {
                            items(
                                recentEpisodes,
                                key = { "${it.mediaKey}_${it.seasonNumber}_${it.episodeNumber}" }
                            ) { ep ->
                                val shape = RoundedCornerShape(12.dp)
                                Card(
                                    onClick = {
                                        onPlayMedia(
                                            ep.mediaId,
                                            MediaType.TV,
                                            ep.seasonNumber,
                                            ep.episodeNumber,
                                            ""
                                        )
                                    },
                                    shape = CardDefaults.shape(shape = shape),
                                    scale = CardDefaults.scale(focusedScale = 1.04f),
                                    border = CardDefaults.border(
                                        border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder), shape),
                                        focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber), shape)
                                    ),
                                    colors = CardDefaults.colors(
                                        containerColor = CinandroColors.Surface,
                                        focusedContainerColor = CinandroColors.SurfaceFocused
                                    ),
                                    modifier = Modifier.width(235.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "S${ep.seasonNumber} · B${ep.episodeNumber} · ${if (ep.completed) "Tamamlandı" else "%${(ep.progressRatio * 100).toInt()}"}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (ep.completed) CinandroColors.EmeraldWatched else CinandroColors.PrimaryAmber
                                        )
                                        Text(
                                            text = ep.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = CinandroColors.TextPrimary,
                                            maxLines = 1,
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

        if (watchedItems.isEmpty()) {
            item(key = "watched_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvOverscan.Horizontal, vertical = 24.dp)
                        .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Bu filtrede henüz izlediğiniz yapım yok.",
                        style = MaterialTheme.typography.titleLarge,
                        color = CinandroColors.TextSecondary
                    )
                }
            }
        } else {
            item(key = "watched_grid_container") {
                // Chunk rows inside LazyColumn so nested scrolling isn't needed
                val rows = remember(watchedItems) { watchedItems.chunked(5) }
                Column(
                    modifier = Modifier.padding(horizontal = TvOverscan.Horizontal),
                    verticalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRestorer()
                        ) {
                            rowItems.forEach { item ->
                                val ratingSub = item.interaction.userRating?.let {
                                    "Puanın: ${it.toInt()}/10"
                                } ?: "İzlendi"
                                TvPosterCard(
                                    media = item.media,
                                    isWatched = true,
                                    subtitleOverride = ratingSub,
                                    onClick = { onOpenMedia(item.media.id, item.media.mediaType) },
                                    cardWidth = 178.dp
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
private fun WatchedFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        border = FilterChipDefaults.border(
            border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
            focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber)),
            selectedBorder = Border(BorderStroke(1.5.dp, CinandroColors.PrimaryAmber))
        ),
        colors = FilterChipDefaults.colors(
            containerColor = CinandroColors.Surface,
            contentColor = CinandroColors.TextSecondary,
            focusedContainerColor = CinandroColors.SurfaceFocused,
            focusedContentColor = CinandroColors.TextPrimary,
            selectedContainerColor = CinandroColors.PrimaryAmber,
            selectedContentColor = Color(0xFF0B0E14),
            focusedSelectedContainerColor = Color(0xFFFBBF24),
            focusedSelectedContentColor = Color(0xFF0B0E14)
        )
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
