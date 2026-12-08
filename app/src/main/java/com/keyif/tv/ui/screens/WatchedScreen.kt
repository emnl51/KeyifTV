@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.UserMediaInteraction
import com.keyif.tv.ui.components.KeyifTvCard
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.TvHoverScrollableRow
import com.keyif.tv.ui.components.TvPosterCard
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvCardSizing
import com.keyif.tv.ui.theme.TvOverscan

private data class WatchedDisplayItem(
    val media: MediaItem,
    val interaction: UserMediaInteraction
)

@Composable
fun WatchedScreen(
    snapshot: KeyifTvEngineSnapshot,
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

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = TvCardSizing.PosterGridMinSize),
        contentPadding = PaddingValues(
            start = TvOverscan.Horizontal,
            end = TvOverscan.Horizontal,
            top = TvOverscan.Vertical,
            bottom = TvOverscan.Vertical * 2
        ),
        horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background)
    ) {
        item(key = "watched_header", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "İzlediklerim (${watchedItems.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = KeyifTvColors.TextPrimary
                )

                Row(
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
            item(key = "recent_episodes_strip", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Son İzlenen Dizi Bölümleri",
                        style = MaterialTheme.typography.titleMedium,
                        color = KeyifTvColors.TextPrimary
                    )
                    TvHoverScrollableRow(
                        contentPadding = PaddingValues(0.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            recentEpisodes,
                            key = { "${it.mediaKey}_${it.seasonNumber}_${it.episodeNumber}" }
                        ) { ep ->
                            val shape = RoundedCornerShape(10.dp)
                            KeyifTvCard(
                                onClick = {
                                    onPlayMedia(
                                        ep.mediaId,
                                        MediaType.TV,
                                        ep.seasonNumber,
                                        ep.episodeNumber,
                                        ""
                                    )
                                },
                                shape = shape,
                                focusedScale = 1.04f,
                                focusRestoreKey = "watched_ep_${ep.mediaKey}_${ep.seasonNumber}_${ep.episodeNumber}",
                                modifier = Modifier.width(TvCardSizing.EpisodeWidth)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = ep.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 13.5.sp,
                                            lineHeight = 17.sp,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = KeyifTvColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "S${ep.seasonNumber} · B${ep.episodeNumber} · ${if (ep.completed) "Tamamlandı" else "%${(ep.progressRatio * 100).toInt()}"}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp
                                        ),
                                        color = if (ep.completed) KeyifTvColors.EmeraldWatched else KeyifTvColors.PrimaryAmber,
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

        if (watchedItems.isEmpty()) {
            item(key = "watched_empty", span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Bu filtrede henüz izlediğiniz yapım yok.",
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextSecondary
                    )
                }
            }
        } else {
            items(
                watchedItems,
                key = { it.media.mediaKey }
            ) { item ->
                val ratingSub = item.interaction.userRating?.let {
                    "Puanın: ${it.toInt()}/10"
                } ?: "İzlendi"
                TvPosterCard(
                    media = item.media,
                    isWatched = true,
                    subtitleOverride = ratingSub,
                    focusRestoreKey = "watched_media_${item.media.mediaKey}",
                    onClick = { onOpenMedia(item.media.id, item.media.mediaType) },
                    cardWidth = TvCardSizing.PosterWidth
                )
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
    KeyifTvFilterChip(
        selected = selected,
        onClick = onClick
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
