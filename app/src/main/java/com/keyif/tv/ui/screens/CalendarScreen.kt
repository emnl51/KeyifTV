@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.CalendarBucket
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MovieCalendarEntry
import com.keyif.tv.domain.model.TvCalendarEntry
import com.keyif.tv.domain.model.targetPlayableEpisode
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvCard
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.TvHoverScrollableRow
import com.keyif.tv.ui.components.TvSectionHeader
import com.keyif.tv.ui.components.rememberSizedImageRequest
import com.keyif.tv.ui.components.tmdbImageUrl
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvCardSizing
import com.keyif.tv.ui.theme.TvOverscan
import kotlinx.coroutines.launch

fun LazyListScope.homeCalendarItems(
    hasTmdbKey: Boolean,
    isLoading: Boolean,
    activeBucket: Int,
    onSelectBucket: (Int) -> Unit,
    filteredTv: List<TvCalendarEntry>,
    filteredMovies: List<MovieCalendarEntry>,
    totalTvCount: Int,
    totalMovieCount: Int,
    onRefresh: () -> Unit,
    onOpenMedia: (Int, MediaType) -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTvCalendarEntry: ((showId: Int, season: Int, episode: Int) -> Unit)? = null,
    focusKeyPrefix: String = "home_cal"
) {
    item(key = "home_calendar_header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = TvOverscan.Horizontal,
                    end = TvOverscan.Horizontal,
                    top = TvOverscan.Vertical
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Dizi & Film Takvimi",
                style = MaterialTheme.typography.titleLarge,
                color = KeyifTvColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CalendarBucketChip(
                    label = "Tümü",
                    selected = activeBucket == 0,
                    modifier = Modifier.testTag("home_calendar_filter_all"),
                    onClick = { onSelectBucket(0) }
                )
                CalendarBucketChip(
                    label = "Bugün & Yaklaşan",
                    selected = activeBucket == 1,
                    modifier = Modifier.testTag("home_calendar_filter_upcoming"),
                    onClick = { onSelectBucket(1) }
                )
                CalendarBucketChip(
                    label = "Yayınlandı",
                    selected = activeBucket == 2,
                    modifier = Modifier.testTag("home_calendar_filter_aired"),
                    onClick = { onSelectBucket(2) }
                )

                if (hasTmdbKey) {
                    KeyifTvOutlinedButton(
                        enabled = !isLoading,
                        onClick = onRefresh,
                        borderColor = KeyifTvColors.PrimaryAmber,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.testTag("home_calendar_refresh")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Takvimi yenile",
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
        item(key = "home_calendar_no_key") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal)
                    .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                    .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Canlı Takvim ve TMDB Katalog Verileri İçin API Anahtarı Ekleyin",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextPrimary
                        )
                        Text(
                            text = "İzlediğiniz ve listenizdeki yapımların yayın/vizyon tarihlerini görmek için Ayarlar'dan TMDB anahtarınızı girin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                    }
                }
                KeyifTvOutlinedButton(
                    onClick = onOpenSettings,
                    borderColor = KeyifTvColors.PrimaryAmber,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    focusRestoreKey = "${focusKeyPrefix}_settings",
                    modifier = Modifier.testTag("home_calendar_open_settings")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null,
                        tint = KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("Ayarları Aç", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    } else if (isLoading && totalTvCount == 0 && totalMovieCount == 0) {
        item(key = "home_calendar_loading") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal)
                    .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                    .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "İzlediğiniz ve listenizdeki dizi/filmlerin takvimi TMDB'den çekiliyor...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = KeyifTvColors.TextSecondary
                )
            }
        }
    } else if (filteredTv.isEmpty() && filteredMovies.isEmpty()) {
        item(key = "home_calendar_empty") {
            val emptyMessage = if (totalTvCount == 0 && totalMovieCount == 0) {
                "İzlediğiniz veya izleme listenizdeki dizi ve filmlerin güncel yayın/vizyon tarihleri burada görünecektir."
            } else {
                "Seçili takvim filtresinde görüntülenecek dizi bölümü veya film vizyonu bulunamadı."
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal)
                    .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                    .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.CalendarMonth,
                    contentDescription = null,
                    tint = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = emptyMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = KeyifTvColors.TextSecondary
                )
            }
        }
    } else {
        if (filteredTv.isNotEmpty()) {
            item(key = "home_tv_calendar_shelf") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Dizi Bölümleri (${filteredTv.size})",
                        subtitle = "İzlediğiniz ve listenizdeki dizilerin son/gelecek bölüm yayınları"
                    )
                    TvHoverScrollableRow(
                        contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                        horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap)
                    ) {
                        items(
                            items = filteredTv,
                            key = { "home_tv_${it.showId}_${it.seasonNumber}_${it.episodeNumber}_${it.airDate}" }
                        ) { entry ->
                            TvCalendarCard(
                                entry = entry,
                                onClick = {
                                    if (onPlayTvCalendarEntry != null) {
                                        val (targetSeason, targetEpisode) = entry.targetPlayableEpisode()
                                        onPlayTvCalendarEntry(entry.showId, targetSeason, targetEpisode)
                                    } else {
                                        onOpenMedia(entry.showId, MediaType.TV)
                                    }
                                },
                                focusRestoreKey = "${focusKeyPrefix}_tv_${entry.showId}_${entry.seasonNumber}_${entry.episodeNumber}",
                                modifier = Modifier.testTag("calendar_tv_card_${entry.showId}")
                            )
                        }
                    }
                }
            }
        }

        if (filteredMovies.isNotEmpty()) {
            item(key = "home_movie_calendar_shelf") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Film Vizyon Takvimi (${filteredMovies.size})",
                        subtitle = "İzlediğiniz ve listenizdeki filmlerin vizyon tarihleri"
                    )
                    TvHoverScrollableRow(
                        contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                        horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap)
                    ) {
                        items(
                            items = filteredMovies,
                            key = { "home_movie_${it.movieId}" }
                        ) { movie ->
                            MovieCalendarCard(
                                entry = movie,
                                onClick = { onOpenMedia(movie.movieId, MediaType.MOVIE) },
                                focusRestoreKey = "${focusKeyPrefix}_movie_${movie.movieId}",
                                modifier = Modifier.testTag("calendar_movie_card_${movie.movieId}")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CalendarScreen(
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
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
            .background(KeyifTvColors.Background),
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
                        color = KeyifTvColors.TextPrimary
                    )
                    Text(
                        text = "Takip ettiğiniz dizilerin yeni bölüm tarihleri ve listedeki filmlerin vizyon takvimi",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.TextSecondary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CalendarBucketChip("Tümü", activeBucket == 0) { activeBucket = 0 }
                    CalendarBucketChip("Bugün & Yaklaşan", activeBucket == 1) { activeBucket = 1 }
                    CalendarBucketChip("Yayınlandı", activeBucket == 2) { activeBucket = 2 }

                    if (hasTmdbKey) {
                        KeyifTvOutlinedButton(
                            enabled = !isLoading,
                            onClick = {
                                scope.launch {
                                    isLoading = true
                                    val (tv, mv) = repository.loadCalendarEntries(snapshot, forceRefresh = true)
                                    tvEntries = tv
                                    movieEntries = mv
                                    isLoading = false
                                }
                            },
                            borderColor = KeyifTvColors.PrimaryAmber,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.testTag("calendar_refresh_button")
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
                        .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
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
                            tint = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "Canlı bölüm ve vizyon tarihleri için TMDB API anahtarı gerekli",
                            style = MaterialTheme.typography.titleLarge,
                            color = KeyifTvColors.TextPrimary
                        )
                        KeyifTvButton(
                            onClick = onOpenSettings,
                            containerColor = KeyifTvColors.PrimaryAmber,
                            contentColor = Color(0xFF0B0E14),
                            focusRestoreKey = "cal_open_settings"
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
                            color = KeyifTvColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = TvOverscan.Horizontal)
                        )
                    } else {
                        TvHoverScrollableRow(
                            contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                            horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap)
                        ) {
                            items(filteredTv, key = { "${it.showId}_${it.seasonNumber}_${it.episodeNumber}_${it.airDate}" }) { entry ->
                                TvCalendarCard(
                                    entry = entry,
                                    focusRestoreKey = "cal_tv_${entry.showId}_${entry.seasonNumber}_${entry.episodeNumber}",
                                    onClick = { onOpenMedia(entry.showId, MediaType.TV) }
                                )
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
                            color = KeyifTvColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = TvOverscan.Horizontal)
                        )
                    } else {
                        TvHoverScrollableRow(
                            contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                            horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap)
                        ) {
                            items(filteredMovies, key = { it.movieId }) { movie ->
                                MovieCalendarCard(
                                    entry = movie,
                                    focusRestoreKey = "cal_movie_${movie.movieId}",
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

@Composable
internal fun TvCalendarCard(
    entry: TvCalendarEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRestoreKey: String? = null
) {
    val shape = RoundedCornerShape(10.dp)
    val badgeColor = when (entry.bucket) {
        CalendarBucket.TODAY -> KeyifTvColors.PrimaryAmber
        CalendarBucket.UPCOMING -> Color(0xFF38BDF8)
        CalendarBucket.AIRED_OR_RECENT -> KeyifTvColors.EmeraldWatched
    }
    val bucketText = when (entry.bucket) {
        CalendarBucket.TODAY -> "BUGÜN"
        CalendarBucket.UPCOMING -> "YAKINDA"
        CalendarBucket.AIRED_OR_RECENT -> "YAYINLANDI"
    }

    KeyifTvCard(
        onClick = onClick,
        shape = shape,
        focusedScale = 1.04f,
        focusRestoreKey = focusRestoreKey,
        modifier = modifier.width(TvCardSizing.CalendarTvWidth)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(KeyifTvColors.Background)
            ) {
                val imageUrl = remember(entry.backdropPath, entry.posterPath) {
                    tmdbImageUrl(entry.backdropPath ?: entry.posterPath, "w342")
                }
                val imageRequest = rememberSizedImageRequest(imageUrl, 342, 192)
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = entry.showTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.showTitle,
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
                    text = "$bucketText · S${entry.seasonNumber} B${entry.episodeNumber} · ${entry.airDate}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = badgeColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun MovieCalendarCard(
    entry: MovieCalendarEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRestoreKey: String? = null
) {
    val shape = RoundedCornerShape(10.dp)
    val badgeColor = when (entry.bucket) {
        CalendarBucket.TODAY -> KeyifTvColors.PrimaryAmber
        CalendarBucket.UPCOMING -> Color(0xFF38BDF8)
        CalendarBucket.AIRED_OR_RECENT -> KeyifTvColors.EmeraldWatched
    }
    KeyifTvCard(
        onClick = onClick,
        shape = shape,
        focusedScale = 1.04f,
        focusRestoreKey = focusRestoreKey,
        modifier = modifier.width(TvCardSizing.CalendarMovieWidth)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(KeyifTvColors.Background)
            ) {
                val imageUrl = remember(entry.backdropPath, entry.posterPath) {
                    tmdbImageUrl(entry.backdropPath ?: entry.posterPath, "w342")
                }
                val imageRequest = rememberSizedImageRequest(imageUrl, 342, 192)
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val infoLine = if (entry.genresLabel.isNotBlank()) {
                    "${entry.releaseDate} · ${entry.genresLabel}"
                } else {
                    entry.releaseDate
                }
                Text(
                    text = infoLine,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = badgeColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun CalendarBucketChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    KeyifTvFilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
