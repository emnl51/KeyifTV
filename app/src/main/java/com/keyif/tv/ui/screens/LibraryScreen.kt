@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.TvPosterCard
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvCardSizing
import com.keyif.tv.ui.theme.TvOverscan
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
    onOpenMedia: (Int, MediaType) -> Unit,
    onOpenDiscover: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var filterType by rememberSaveable { mutableStateOf<MediaType?>(null) }

    val watchlistEntries = remember(snapshot.catalog, snapshot.interactionsByKey, filterType) {
        snapshot.catalog
            .asSequence()
            .map { it.media }
            .filter { media ->
                val inter = snapshot.interactionsByKey[media.mediaKey]
                val inList = inter?.inWatchlist == true
                val matchesType = filterType == null || media.mediaType == filterType
                inList && matchesType
            }
            .sortedByDescending { snapshot.interactionsByKey[it.mediaKey]?.updatedAtMs ?: 0L }
            .toList()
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
        item(key = "library_compact_header", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Kütüphanem",
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextPrimary
                    )
                    Text(
                        text = "${watchlistEntries.size} yapım · İzleme Listem",
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.PrimaryAmber
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LibraryFilterChip(
                        label = "Tümü",
                        selected = filterType == null,
                        onClick = { filterType = null }
                    )
                    LibraryFilterChip(
                        label = "Filmler",
                        selected = filterType == MediaType.MOVIE,
                        onClick = { filterType = MediaType.MOVIE }
                    )
                    LibraryFilterChip(
                        label = "Diziler",
                        selected = filterType == MediaType.TV,
                        onClick = { filterType = MediaType.TV }
                    )
                }
            }
        }

        if (watchlistEntries.isEmpty()) {
            item(key = "library_empty_state", span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "İzleme listenizde henüz yapım bulunmuyor",
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextPrimary
                    )
                    Text(
                        text = "Keşfet veya Arama ekranından beğendiğiniz film ve dizileri listenize ekleyebilirsiniz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.TextSecondary
                    )
                    KeyifTvButton(
                        onClick = onOpenDiscover,
                        focusRestoreKey = "library_open_discover"
                    ) {
                        Text("Keşfet'e Git")
                    }
                }
            }
        } else {
            items(watchlistEntries, key = { it.mediaKey }) { media ->
                Column(
                    modifier = Modifier.width(TvCardSizing.PosterWidth),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TvPosterCard(
                        media = media,
                        inWatchlist = true,
                        focusRestoreKey = "library_${media.mediaKey}",
                        onClick = { onOpenMedia(media.id, media.mediaType) },
                        cardWidth = TvCardSizing.PosterWidth
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        KeyifTvOutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.toggleWatched(media.id, media.mediaType)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            borderColor = KeyifTvColors.EmeraldWatched,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "İzlendi olarak işaretle",
                                tint = KeyifTvColors.EmeraldWatched,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        KeyifTvOutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.toggleWatchlist(media.id, media.mediaType)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            focusedBorderColor = KeyifTvColors.CrimsonAlert,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Listeden çıkar",
                                tint = KeyifTvColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryFilterChip(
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
