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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Text
import coil3.compose.SubcomposeAsyncImage
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.CalendarBucket
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.MovieCalendarEntry
import com.cinandro.tv.domain.model.TvCalendarEntry
import com.cinandro.tv.ui.components.ProvideTvPivotScroll
import com.cinandro.tv.ui.components.TvSectionHeader
import com.cinandro.tv.ui.components.tmdbImageUrl
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import kotlinx.coroutines.launch

@Composable
fun CalendarScreen(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    onOpenMedia: (Int, MediaType) -> Unit,
    onOpenSettings: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var tvEntries by remember { mutableStateOf<List<TvCalendarEntry>>(emptyList()) }
    var movieEntries by remember { mutableStateOf<List<MovieCalendarEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var activeBucket by rememberSaveable { mutableIntStateOf(0) } // 0 = Tümü, 1 = Bugün/Yaklaşan, 2 = Yayınlandı

    val hasTmdbKey = snapshot.preferences.tmdbApiKey.isNotBlank()

    LaunchedEffect(hasTmdbKey, snapshot.interactions.size, snapshot.episodeHistories.size) {
        if (!hasTmdbKey) return@LaunchedEffect
        isLoading = true
        val (tv, mv) = repository.loadCalendarEntries(snapshot)
        tvEntries = tv
        movieEntries = mv
        isLoading = false
    }

    val filteredTv = remember(tvEntries, activeBucket) {
        when (activeBucket) {
            1 -> tvEntries.filter { it.bucket == CalendarBucket.TODAY || it.bucket == CalendarBucket.UPCOMING }
            2 -> tvEntries.filter { it.bucket == CalendarBucket.AIRED_OR_RECENT }
            else -> tvEntries
        }
    }

    val filteredMovies = remember(movieEntries, activeBucket) {
        when (activeBucket) {
            1 -> movieEntries.filter { it.bucket == CalendarBucket.TODAY || it.bucket == CalendarBucket.UPCOMING }
            2 -> movieEntries.filter { it.bucket == CalendarBucket.AIRED_OR_RECENT }
            else -> movieEntries
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background),
        contentPadding = PaddingValues(top = TvOverscan.Vertical, bottom = TvOverscan.Vertical * 2),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item(key = "calendar_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Dizi & Film Takvimi",
                        style = MaterialTheme.typography.headlineMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = "Takip ettiğiniz dizilerin yeni bölüm tarihleri ve listedeki filmlerin vizyon takvimi",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary
                    )
                }

                Row(
                    modifier = Modifier.focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CalendarBucketChip("Tümü", activeBucket == 0) { activeBucket = 0 }
                    CalendarBucketChip("Bugün & Yaklaşan", activeBucket == 1) { activeBucket = 1 }
                    CalendarBucketChip("Yayınlandı", activeBucket == 2) { activeBucket = 2 }

                    if (hasTmdbKey) {
                        OutlinedButton(
                            enabled = !isLoading,
                            onClick = {
                                scope.launch {
                                    isLoading = true
                                    val (tv, mv) = repository.loadCalendarEntries(snapshot)
                                    tvEntries = tv
                                    movieEntries = mv
                                    isLoading = false
                                }
                            },
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, CinandroColors.PrimaryAmber)),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isLoading) "Yükleniyor..." else "Yenile",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        if (!hasTmdbKey) {
            item(key = "calendar_no_key") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvOverscan.Horizontal)
                        .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CalendarMonth,
                            contentDescription = null,
                            tint = CinandroColors.PrimaryAmber,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Canlı bölüm ve vizyon tarihleri için TMDB API anahtarı gerekli",
                            style = MaterialTheme.typography.titleLarge,
                            color = CinandroColors.TextPrimary
                        )
                        Button(
                            onClick = onOpenSettings,
                            colors = ButtonDefaults.colors(
                                containerColor = CinandroColors.PrimaryAmber,
                                contentColor = Color(0xFF0B0E14)
                            )
                        ) {
                            Text("Ayarlar'dan TMDB Anahtarı Ekle")
                        }
                    }
                }
            }
        } else {
            item(key = "tv_calendar_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Dizi Bölümleri (${filteredTv.size})",
                        subtitle = "İzlediğiniz ve listenizdeki dizilerin son/gelecek bölüm yayınları"
                    )
                    if (filteredTv.isEmpty()) {
                        Text(
                            text = if (isLoading) "Takvim verileri TMDB'den çekiliyor..." else "Bu filtrede görüntülenecek dizi bölümü bulunamadı.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = CinandroColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = TvOverscan.Horizontal)
                        )
                    } else {
                        ProvideTvPivotScroll {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRestorer()
                            ) {
                                items(filteredTv, key = { "${it.showId}_${it.seasonNumber}_${it.episodeNumber}_${it.airDate}" }) { entry ->
                                    TvCalendarCard(
                                        entry = entry,
                                        onClick = { onOpenMedia(entry.showId, MediaType.TV) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "movie_calendar_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Film Vizyon Takvimi (${filteredMovies.size})",
                        subtitle = "İzleme listenizdeki filmlerin vizyon tarihleri"
                    )
                    if (filteredMovies.isEmpty()) {
                        Text(
                            text = if (isLoading) "Film vizyonları kontrol ediliyor..." else "İzleme listenizde yakında vizyona girecek/listelenen film bulunamadı.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = CinandroColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = TvOverscan.Horizontal)
                        )
                    } else {
                        ProvideTvPivotScroll {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRestorer()
                            ) {
                                items(filteredMovies, key = { it.movieId }) { movie ->
                                    MovieCalendarCard(
                                        entry = movie,
                                        onClick = { onOpenMedia(movie.movieId, MediaType.MOVIE) }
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
private fun TvCalendarCard(
    entry: TvCalendarEntry,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val badgeColor = when (entry.bucket) {
        CalendarBucket.TODAY -> CinandroColors.PrimaryAmber
        CalendarBucket.UPCOMING -> Color(0xFF38BDF8)
        CalendarBucket.AIRED_OR_RECENT -> CinandroColors.EmeraldWatched
    }
    val bucketText = when (entry.bucket) {
        CalendarBucket.TODAY -> "BUGÜN"
        CalendarBucket.UPCOMING -> "YAKINDA"
        CalendarBucket.AIRED_OR_RECENT -> "YAYINLANDI"
    }

    Card(
        onClick = onClick,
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
        modifier = Modifier.width(275.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                SubcomposeAsyncImage(
                    model = tmdbImageUrl(entry.backdropPath ?: entry.posterPath, "w500"),
                    contentDescription = entry.showTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { Box(Modifier.fillMaxSize().background(CinandroColors.Background)) },
                    error = { Box(Modifier.fillMaxSize().background(CinandroColors.Background)) }
                )
            }
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "$bucketText · ${entry.airDate} · ${entry.sourceLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeColor,
                    maxLines = 1
                )
                Text(
                    text = entry.showTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = CinandroColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "S${entry.seasonNumber} B${entry.episodeNumber}: ${entry.episodeName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MovieCalendarCard(
    entry: MovieCalendarEntry,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val badgeColor = when (entry.bucket) {
        CalendarBucket.TODAY -> CinandroColors.PrimaryAmber
        CalendarBucket.UPCOMING -> Color(0xFF38BDF8)
        CalendarBucket.AIRED_OR_RECENT -> CinandroColors.EmeraldWatched
    }
    Card(
        onClick = onClick,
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
        modifier = Modifier.width(245.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                SubcomposeAsyncImage(
                    model = tmdbImageUrl(entry.backdropPath ?: entry.posterPath, "w500"),
                    contentDescription = entry.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { Box(Modifier.fillMaxSize().background(CinandroColors.Background)) },
                    error = { Box(Modifier.fillMaxSize().background(CinandroColors.Background)) }
                )
            }
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = entry.releaseDate,
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeColor
                )
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = CinandroColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (entry.genresLabel.isNotBlank()) {
                    Text(
                        text = entry.genresLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarBucketChip(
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
