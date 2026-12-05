@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.animation.ExperimentalAnimationApi::class
)

package com.cinandro.tv.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Carousel
import androidx.tv.material3.CarouselDefaults
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Text
import androidx.tv.material3.rememberCarouselState
import coil3.compose.AsyncImage
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.AffinityRecommendation
import com.cinandro.tv.domain.model.GenreCatalog
import com.cinandro.tv.domain.model.HomeRailsBundle
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.ui.components.TvHorizontalShelf
import com.cinandro.tv.ui.components.TvPersonCard
import com.cinandro.tv.ui.components.TvPosterCard
import com.cinandro.tv.ui.components.tmdbImageUrl
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import java.util.Locale

@Composable
fun HomeScreen(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    onOpenMedia: (Int, MediaType) -> Unit,
    onOpenPerson: (Int) -> Unit,
    onPlayMedia: (Int, MediaType, Int, Int, String) -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    val profile = snapshot.profile
    val recommendations = snapshot.recommendations
    val continueWatching = snapshot.continueWatching

    var selectedHomeType by rememberSaveable { mutableStateOf(MediaType.MOVIE) }
    var homeRails by remember { mutableStateOf<HomeRailsBundle?>(null) }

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
                .background(CinandroColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Kişisel öneri motoru hazırlanıyor...",
                style = MaterialTheme.typography.titleLarge,
                color = CinandroColors.TextSecondary
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background),
        contentPadding = PaddingValues(bottom = TvOverscan.Vertical * 2),
        verticalArrangement = Arrangement.spacedBy(TvOverscan.SectionGap)
    ) {
        if (heroItems.isNotEmpty()) {
            item(key = "hero_carousel") {
                TvHeroCarousel(
                    items = heroItems,
                    onPlayMedia = { id, type -> onPlayMedia(id, type, 0, 0, "") },
                    onOpenMedia = onOpenMedia
                )
            }
        }

        if (snapshot.preferences.tmdbApiKey.isBlank()) {
            item(key = "tmdb_setup_hint") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvOverscan.Horizontal)
                        .background(CinandroColors.Surface, RoundedCornerShape(14.dp))
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Canlı TMDB Kataloğu & Bölüm Verileri İçin Anahtar Ekleyin",
                            style = MaterialTheme.typography.titleMedium,
                            color = CinandroColors.TextPrimary
                        )
                        Text(
                            text = "Şu an yerel örnek kataloğu görüntülüyorsunuz. Gerçek TMDB arama, sezon/bölüm, fragman ve takvim verileri için Ayarlar'dan API anahtarı girin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        border = OutlinedButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, CinandroColors.PrimaryAmber)),
                            focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            tint = CinandroColors.PrimaryAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Ayarları Aç", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }

        if (continueWatching.isNotEmpty()) {
            item(key = "continue_watching") {
                TvHorizontalShelf(
                    title = "Kaldığın Yerden Devam Et",
                    subtitle = "İzleme geçmişin yerel ve bulut hesabınla senkronize edilir"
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
                        TvPosterCard(
                            media = entry.media,
                            progressRatio = entry.progressRatio,
                            subtitleOverride = "$epPrefix%${(entry.progressRatio * 100).toInt()} tamamlandı",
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
                    .padding(horizontal = TvOverscan.Horizontal)
                    .focusRestorer(),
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
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = if (homeRails?.isLive == true) {
                            "Canlı TMDB trend, popüler ve en çok oy alan listeleri"
                        } else {
                            "Yerel katalogdan derlenen öne çıkan seçkiler"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(
                        MediaType.MOVIE to "Filmler",
                        MediaType.TV to "Diziler"
                    ).forEach { (type, label) ->
                        val selected = selectedHomeType == type
                        FilterChip(
                            selected = selected,
                            onClick = { selectedHomeType = type },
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
                                    onClick = { onOpenMedia(item.id, item.mediaType) }
                                )
                            }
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

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = TvOverscan.Horizontal,
                end = TvOverscan.Horizontal,
                top = TvOverscan.Vertical
            )
    ) {
        Carousel(
            itemCount = items.size,
            carouselState = carouselState,
            autoScrollDurationMillis = 7_500L,
            contentTransformStartToEnd = fadeIn(tween(500)) togetherWith fadeOut(tween(500)),
            contentTransformEndToStart = fadeIn(tween(500)) togetherWith fadeOut(tween(500)),
            carouselIndicator = {
                CarouselDefaults.IndicatorRow(
                    itemCount = items.size,
                    activeItemIndex = carouselState.activeItemIndex,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(24.dp)
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .clip(heroShape)
        ) { index ->
            val rec = items[index]
            val media: MediaItem = rec.media
            val backdropUrl = tmdbImageUrl(media.backdropPath ?: media.posterPath, "w1280")

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CinandroColors.Surface)
            ) {
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = media.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    CinandroColors.Background.copy(alpha = 0.94f),
                                    CinandroColors.Background.copy(alpha = 0.72f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(36.dp)
                        .fillMaxWidth(0.62f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        color = CinandroColors.PrimaryAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.displaySmall,
                        color = CinandroColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = rec.reasonText + if (media.overview.isNotBlank()) " — ${media.overview}" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        color = CinandroColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onPlayMedia(media.id, media.mediaType) },
                            colors = ButtonDefaults.colors(
                                containerColor = CinandroColors.PrimaryAmber,
                                contentColor = Color(0xFF0B0E14),
                                focusedContainerColor = Color(0xFFFBBF24),
                                focusedContentColor = Color(0xFF0B0E14)
                            )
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

                        OutlinedButton(
                            onClick = { onOpenMedia(media.id, media.mediaType) },
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                            )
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
