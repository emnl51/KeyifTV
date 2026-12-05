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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.ui.components.TvPosterCard
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background)
            .padding(top = TvOverscan.Vertical),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvOverscan.Horizontal),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Kütüphanem & İzleme Listem",
                    style = MaterialTheme.typography.headlineMedium,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = "${watchlistEntries.size} yapım izlenmeyi bekliyor · Kişisel zevk profilinden izole tutulur",
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.PrimaryAmber
                )
            }

            Row(
                modifier = Modifier.focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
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

        if (watchlistEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = TvOverscan.Horizontal, vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "İzleme listenizde henüz yapım bulunmuyor",
                        style = MaterialTheme.typography.titleLarge,
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = "Keşfet veya Arama ekranından beğendiğiniz film ve dizileri listenize ekleyebilirsiniz.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = CinandroColors.TextSecondary
                    )
                    Button(
                        onClick = onOpenDiscover,
                        colors = ButtonDefaults.colors(
                            containerColor = CinandroColors.PrimaryAmber,
                            contentColor = Color(0xFF0B0E14)
                        )
                    ) {
                        Text("Keşfet'e Git")
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 180.dp),
                contentPadding = PaddingValues(
                    start = TvOverscan.Horizontal,
                    end = TvOverscan.Horizontal,
                    top = 8.dp,
                    bottom = TvOverscan.Vertical * 2
                ),
                horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .focusRestorer()
            ) {
                items(watchlistEntries, key = { it.mediaKey }) { media ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvPosterCard(
                            media = media,
                            inWatchlist = true,
                            onClick = { onOpenMedia(media.id, media.mediaType) },
                            cardWidth = 185.dp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        repository.toggleWatched(media.id, media.mediaType)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                border = OutlinedButtonDefaults.border(
                                    border = Border(BorderStroke(1.dp, CinandroColors.EmeraldWatched)),
                                    focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                                )
                            ) {
                                Text("İzledim", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        repository.toggleWatchlist(media.id, media.mediaType)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                border = OutlinedButtonDefaults.border(
                                    border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                                    focusedBorder = Border(BorderStroke(2.dp, CinandroColors.CrimsonAlert))
                                )
                            ) {
                                Text("Çıkar", style = MaterialTheme.typography.labelMedium)
                            }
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
