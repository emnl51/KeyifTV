@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.animation.ExperimentalAnimationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.Carousel
import androidx.tv.material3.CarouselDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.rememberCarouselState
import coil3.compose.AsyncImage
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.AffinityRecommendation
import com.keyif.tv.domain.model.CalendarBucket
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.HomeRailsBundle
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MovieCalendarEntry
import com.keyif.tv.domain.model.TvCalendarEntry
import com.keyif.tv.domain.model.formatWatchMinuteLabel
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.TvHorizontalShelf
import com.keyif.tv.ui.components.TvPersonCard
import com.keyif.tv.ui.components.TvPosterCard
import com.keyif.tv.ui.components.rememberSizedImageRequest
import com.keyif.tv.ui.components.tmdbImageUrl
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvOverscan
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
    onOpenMedia: (Int, MediaType) -> Unit,
    onOpenPerson: (Int) -> Unit,
    onPlayMedia: (Int, MediaType, Int, Int, String) -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    val profile = snapshot.profile
    val recommendations = snapshot.recommendations
    val continueWatching = snapshot.continueWatching

    val scope = rememberCoroutineScope()
    var selectedHomeType by rememberSaveable { mutableStateOf(MediaType.MOVIE) }
    var homeRails by remember { mutableStateOf<HomeRailsBundle?>(null) }

    var tvCalendarEntries by remember { mutableStateOf<List<TvCalendarEntry>>(emptyList()) }
    var movieCalendarEntries by remember { mutableStateOf<List<MovieCalendarEntry>>(emptyList()) }
    var isCalendarLoading by remember { mutableStateOf(false) }
    var activeCalendarBucket by rememberSaveable { mutableIntStateOf(0) }
    val hasTmdbKey = snapshot.preferences.tmdbApiKey.isNotBlank()

    val calendarTrackingSignature = remember(snapshot.interactions, snapshot.episodeHistories) {
        val trackedInteractions = snapshot.interactions
            .asSequence()
            .filter { it.isWatched || it.inWatchlist }
            .map { "${it.mediaKey}:${it.isWatched}:${it.inWatchlist}" }
            .sorted()
            .joinToString("|")
        val trackedEpisodeShows = snapshot.episodeHistories
            .asSequence()
            .map { "${it.mediaKey}:${it.seasonNumber}:${it.episodeNumber}:${it.completed}" }
            .distinct()
            .sorted()
            .joinToString("|")
        "$trackedInteractions#$trackedEpisodeShows"
    }

    LaunchedEffect(
        snapshot.isReady,
        snapshot.preferences.tmdbApiKey,
        calendarTrackingSignature
    ) {
        if (!snapshot.isReady) return@LaunchedEffect
        if (!hasTmdbKey) {
            tvCalendarEntries = emptyList()
            movieCalendarEntries = emptyList()
            isCalendarLoading = false
            return@LaunchedEffect
        }
        isCalendarLoading = true
        val (tv, mv) = repository.loadCalendarEntries(snapshot)
        tvCalendarEntries = tv
        movieCalendarEntries = mv
        isCalendarLoading = false
    }

    LaunchedEffect(
        selectedHomeType,
        snapshot.isReady,
        snapshot.preferences.tmdbApiKey,
        snapshot.preferences.showAnime,
        snapshot.preferences.hiddenGenreIds
    ) {
        if (!snapshot.isReady) return@LaunchedEffect
        homeRails = repository.loadHomeRails(selectedHomeType, snapshot)
    }

    val filteredCalendarTv = remember(tvCalendarEntries, activeCalendarBucket) {
        when (activeCalendarBucket) {
            1 -> tvCalendarEntries.filter { it.bucket == CalendarBucket.TODAY || it.bucket == CalendarBucket.UPCOMING }
            2 -> tvCalendarEntries.filter { it.bucket == CalendarBucket.AIRED_OR_RECENT }
            else -> tvCalendarEntries
        }
    }

    val filteredCalendarMovies = remember(movieCalendarEntries, activeCalendarBucket) {
        when (activeCalendarBucket) {
            1 -> movieCalendarEntries.filter { it.bucket == CalendarBucket.TODAY || it.bucket == CalendarBucket.UPCOMING }
            2 -> movieCalendarEntries.filter { it.bucket == CalendarBucket.AIRED_OR_RECENT }
            else -> movieCalendarEntries
        }
    }

    val heroItems = remember(recommendations, snapshot.catalog) {
        if (recommendations.isNotEmpty()) {
            recommendations.take(4)
        } else {
            snapshot.catalog.take(4).map {
                AffinityRecommendation(
                    media = it.media,
                    affinityPercent = 85,
                    rawScore = 8.0,
                    matchedCredits = emptyList(),
                    reasonText = "Öne çıkan sinema seçkisi"
                )
            }
        }
    }

    val creatorPicks = remember(recommendations) {
        recommendations.filter { !it.isSerendipity }
    }
    val serendipityPicks = remember(recommendations) {
        recommendations.filter { it.isSerendipity }
    }
    val watchlistItems = remember(snapshot.catalog, snapshot.interactionsByKey) {
        snapshot.catalog
            .map { it.media }
            .filter { snapshot.interactionsByKey[it.mediaKey]?.inWatchlist == true }
    }
    val featuredPeople = remember(profile) {
        profile?.discoverySeedPeople.orEmpty()
    }

    if (!snapshot.isReady) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KeyifTvColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Kişisel öneri motoru hazırlanıyor...",
                style = MaterialTheme.typography.titleLarge,
                color = KeyifTvColors.TextSecondary
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background),
        contentPadding = PaddingValues(bottom = TvOverscan.Vertical * 2),
        verticalArrangement = Arrangement.spacedBy(TvOverscan.SectionGap)
    ) {
        homeCalendarItems(
            hasTmdbKey = hasTmdbKey,
            isLoading = isCalendarLoading,
            activeBucket = activeCalendarBucket,
            onSelectBucket = { activeCalendarBucket = it },
            filteredTv = filteredCalendarTv,
            filteredMovies = filteredCalendarMovies,
            totalTvCount = tvCalendarEntries.size,
            totalMovieCount = movieCalendarEntries.size,
            onRefresh = {
                scope.launch {
                    isCalendarLoading = true
                    val (tv, mv) = repository.loadCalendarEntries(snapshot, forceRefresh = true)
                    tvCalendarEntries = tv
                    movieCalendarEntries = mv
                    isCalendarLoading = false
                }
            },
            onOpenMedia = onOpenMedia,
            onOpenSettings = onOpenSettings,
            onPlayTvCalendarEntry = { showId, season, episode ->
                onPlayMedia(showId, MediaType.TV, season, episode, "")
            }
        )

        if (heroItems.isNotEmpty()) {
            item(key = "hero_carousel") {
                TvHeroCarousel(
                    items = heroItems,
                    onPlayMedia = { id, type -> onPlayMedia(id, type, 0, 0, "") },
                    onOpenMedia = onOpenMedia
                )
            }
        }

        if (continueWatching.isNotEmpty()) {
            item(key = "continue_watching") {
                TvHorizontalShelf(
                    title = "Kaldığın Yerden Devam Et",
                    subtitle = "İzleme geçmişin yerel veritabanında ve bağlı TMDB hesabında korunur"
                ) {
                    items(
                        continueWatching,
                        key = { "${it.media.mediaKey}_${it.seasonNumber}_${it.episodeNumber}" }
                    ) { entry ->
                        val epPrefix = if (entry.seasonNumber > 0 && entry.episodeNumber > 0) {
                            "S${entry.seasonNumber} B${entry.episodeNumber} · "
                        } else {
                            ""
                        }
                        val minutePart = if (entry.positionMs >= 15_000L) {
                            "${formatWatchMinuteLabel(entry.positionMs)} · "
                        } else {
                            ""
                        }
                        TvPosterCard(
                            media = entry.media,
                            progressRatio = entry.progressRatio,
                            subtitleOverride = "$epPrefix$minutePart%${(entry.progressRatio * 100).toInt()}",
                            focusRestoreKey = "home_cw_${entry.media.mediaKey}_${entry.seasonNumber}_${entry.episodeNumber}",
                            onClick = {
                                onPlayMedia(
                                    entry.media.id,
                                    entry.media.mediaType,
                                    entry.seasonNumber,
                                    entry.episodeNumber,
                                    ""
                                )
                            }
                        )
                    }
                }
            }
        }

        if (creatorPicks.isNotEmpty()) {
            item(key = "creator_recommendations") {
                TvHorizontalShelf(
                    title = "Sevdiğin Yaratıcı & Oyunculara Göre",
                    subtitle = "Birinci sınıf künye yakınlığına dayalı kişisel öneriler"
                ) {
                    items(creatorPicks, key = { it.media.mediaKey }) { rec ->
                        val interaction = snapshot.interactionsByKey[rec.media.mediaKey]
                        TvPosterCard(
                            media = rec.media,
                            affinityPercent = rec.affinityPercent,
                            subtitleOverride = rec.reasonText,
                            isWatched = interaction?.isWatched == true,
                            inWatchlist = interaction?.inWatchlist == true,
                            focusRestoreKey = "home_creator_${rec.media.mediaKey}",
                            onClick = { onOpenMedia(rec.media.id, rec.media.mediaType) }
                        )
                    }
                }
            }
        }

        if (featuredPeople.isNotEmpty()) {
            item(key = "first_class_people") {
                TvHorizontalShelf(
                    title = "Yaratıcılar, Yönetmenler & Oyuncular",
                    subtitle = "Filmografiyi ve kesişen yapımları açmak için bir kişi seçin"
                ) {
                    items(featuredPeople, key = { it.id }) { person ->
                        TvPersonCard(
                            id = person.id,
                            name = person.name,
                            role = person.primaryRole,
                            profilePath = person.profilePath,
                            affinityPercent = person.affinityPercent,
                            isFavorite = person.isFavorite,
                            watchedCount = person.watchedCount,
                            focusRestoreKey = "home_person_${person.id}",
                            onClick = { onOpenPerson(person.id) }
                        )
                    }
                }
            }
        }

        // Live TMDB Editorial Category Switcher (Filmler / Diziler)
        item(key = "home_tmdb_switcher") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (selectedHomeType == MediaType.MOVIE) {
                            "TMDB Sinema Akışı"
                        } else {
                            "TMDB Dizi Akışı"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextPrimary
                    )
                    Text(
                        text = if (homeRails?.isLive == true) {
                            "Canlı TMDB trend, popüler ve en çok oy alan listeleri"
                        } else {
                            "Yerel katalogdan derlenen öne çıkan seçkiler"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.TextSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(
                        MediaType.MOVIE to "Filmler",
                        MediaType.TV to "Diziler"
                    ).forEach { (type, label) ->
                        val selected = selectedHomeType == type
                        KeyifTvFilterChip(
                            selected = selected,
                            onClick = { selectedHomeType = type }
                        ) {
                            Text(label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }

        val rails = homeRails
        if (rails != null) {
            val isMovie = rails.mediaType == MediaType.MOVIE
            val railSpecs = listOf(
                Triple(
                    "tmdb_trending_day",
                    if (isMovie) "Günün Trend Filmleri" else "Günün Trend Dizileri",
                    rails.trendingDay
                ),
                Triple(
                    "tmdb_trending_week",
                    if (isMovie) "Haftanın Trend Filmleri" else "Haftanın Trend Dizileri",
                    rails.trendingWeek
                ),
                Triple(
                    "tmdb_popular",
                    if (isMovie) "Popüler Filmler" else "Popüler Diziler",
                    rails.popular
                ),
                Triple(
                    "tmdb_on_air",
                    if (isMovie) "Vizyondaki Filmler" else "Yayındaki Diziler",
                    rails.onAirOrNowPlaying
                ),
                Triple(
                    "tmdb_top_rated",
                    if (isMovie) "En Çok Oy Alan Filmler" else "En Çok Oy Alan Diziler",
                    rails.topRated
                ),
                Triple(
                    "tmdb_upcoming",
                    "Yakında Gelecek Filmler",
                    rails.upcomingMovies
                )
            )
            railSpecs.forEach { (shelfKey, title, list) ->
                if (list.isNotEmpty()) {
                    item(key = "${shelfKey}_${rails.mediaType.apiValue}") {
                        TvHorizontalShelf(title = title) {
                            items(list, key = { "${shelfKey}_${it.mediaKey}" }) { item ->
                                val interaction = snapshot.interactionsByKey[item.mediaKey]
                                TvPosterCard(
                                    media = item,
                                    isWatched = interaction?.isWatched == true,
                                    inWatchlist = interaction?.inWatchlist == true,
                                    focusRestoreKey = "home_${shelfKey}_${item.mediaKey}",
                                    onClick = { onOpenMedia(item.id, item.mediaType) }
                                )
                            }
                        }
                    }
                }
            }
        } else if (snapshot.catalog.isEmpty() && recommendations.isEmpty()) {
            item(key = "home_empty_catalog") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvOverscan.Horizontal)
                        .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                        .padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (hasTmdbKey) {
                            "TMDB kataloğu yükleniyor..."
                        } else {
                            "Yerel kütüphane temiz durumda"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextPrimary
                    )
                    Text(
                        text = if (hasTmdbKey) {
                            "Canlı TMDB akışı ve bağlı TMDB hesabınızdaki veriler getiriliyor."
                        } else {
                            "Örnek başlangıç verisi yüklü değildir. Canlı film/dizi akışını görmek ve izledikleriniz ile puanlarınızı otomatik eşitlemek için Ayarlar ekranından TMDB API anahtarınızı ve TMDB hesabınızı bağlayın."
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = KeyifTvColors.TextSecondary
                    )
                    if (!hasTmdbKey) {
                        KeyifTvButton(
                            onClick = onOpenSettings,
                            containerColor = KeyifTvColors.PrimaryAmber,
                            contentColor = Color(0xFF0B0E14),
                            focusRestoreKey = "home_empty_settings"
                        ) {
                            Text("Ayarlar'a Git ve TMDB Bağla")
                        }
                    }
                }
            }
        }

        if (serendipityPicks.isNotEmpty()) {
            item(key = "serendipity_recommendations") {
                TvHorizontalShelf(
                    title = "Zevkine Göre Yeni Keşifler",
                    subtitle = "Tür, dönem ve dil profiline uygun yüksek puanlı yapımlar"
                ) {
                    items(serendipityPicks, key = { it.media.mediaKey }) { rec ->
                        val interaction = snapshot.interactionsByKey[rec.media.mediaKey]
                        TvPosterCard(
                            media = rec.media,
                            affinityPercent = rec.affinityPercent,
                            subtitleOverride = rec.reasonText,
                            isWatched = interaction?.isWatched == true,
                            inWatchlist = interaction?.inWatchlist == true,
                            focusRestoreKey = "home_serendipity_${rec.media.mediaKey}",
                            onClick = { onOpenMedia(rec.media.id, rec.media.mediaType) }
                        )
                    }
                }
            }
        }

        if (watchlistItems.isNotEmpty()) {
            item(key = "watchlist_shelf") {
                TvHorizontalShelf(
                    title = "İzleme Listen",
                    subtitle = "Tat profilinden ayrı tutulan bekleyen yapımlar"
                ) {
                    items(watchlistItems, key = { it.mediaKey }) { media ->
                        TvPosterCard(
                            media = media,
                            inWatchlist = true,
                            focusRestoreKey = "home_watchlist_${media.mediaKey}",
                            onClick = { onOpenMedia(media.id, media.mediaType) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvHeroCarousel(
    items: List<AffinityRecommendation>,
    onPlayMedia: (Int, MediaType) -> Unit,
    onOpenMedia: (Int, MediaType) -> Unit
) {
    val carouselState = rememberCarouselState()
    val heroShape = RoundedCornerShape(16.dp)
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvOverscan.Horizontal)
    ) {
        Carousel(
            itemCount = items.size,
            carouselState = carouselState,
            autoScrollDurationMillis = if (isResumed) 8_500L else Long.MAX_VALUE / 2,
            contentTransformStartToEnd = fadeIn(tween(350)) togetherWith fadeOut(tween(350)),
            contentTransformEndToStart = fadeIn(tween(350)) togetherWith fadeOut(tween(350)),
            carouselIndicator = {
                CarouselDefaults.IndicatorRow(
                    itemCount = items.size,
                    activeItemIndex = carouselState.activeItemIndex,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(18.dp)
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(268.dp)
                .clip(heroShape)
        ) { index ->
            val rec = items[index]
            val media: MediaItem = rec.media
            val backdropUrl = remember(media.backdropPath, media.posterPath) {
                tmdbImageUrl(media.backdropPath ?: media.posterPath, "w780")
            }
            val backdropRequest = rememberSizedImageRequest(backdropUrl, 780, 439)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(KeyifTvColors.Surface)
            ) {
                if (backdropRequest != null) {
                    AsyncImage(
                        model = backdropRequest,
                        contentDescription = media.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    KeyifTvColors.Background.copy(alpha = 0.94f),
                                    KeyifTvColors.Background.copy(alpha = 0.72f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(22.dp)
                        .fillMaxWidth(0.68f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val genresText = media.genreIds
                        .take(3)
                        .joinToString(" / ") { GenreCatalog.genreName(it) }
                    val metaLine = buildList {
                        add(media.mediaType.turkishLabel)
                        if (media.releaseYear > 0) add(media.releaseYear.toString())
                        if (genresText.isNotEmpty()) add(genresText)
                        add("★ ${String.format(Locale.US, "%.1f", media.voteAverage)}")
                        add("%${rec.affinityPercent} Kişisel Uyum")
                    }.joinToString(" · ")

                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.PrimaryAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.displaySmall,
                        color = KeyifTvColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = rec.reasonText + if (media.overview.isNotBlank()) " — ${media.overview}" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        color = KeyifTvColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        KeyifTvButton(
                            onClick = { onPlayMedia(media.id, media.mediaType) },
                            focusRestoreKey = "home_hero_play_${media.mediaKey}"
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Hemen Oynat",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        KeyifTvOutlinedButton(
                            onClick = { onOpenMedia(media.id, media.mediaType) },
                            focusRestoreKey = "home_hero_detail_${media.mediaKey}"
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Detay ve Künye",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
