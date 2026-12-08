@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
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
import com.keyif.tv.domain.model.AiReviewSummary
import com.keyif.tv.domain.model.EpisodeWatchHistory
import com.keyif.tv.domain.model.FeedbackAction
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.MediaCredit
import com.keyif.tv.domain.model.MediaFullDetail
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MediaVideoItem
import com.keyif.tv.domain.model.PersonRole
import com.keyif.tv.domain.model.RottenTomatoesScores
import com.keyif.tv.domain.model.TvEpisodeItem
import com.keyif.tv.domain.model.formatWatchMinuteLabel
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvCard
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.TvHorizontalShelf
import com.keyif.tv.ui.components.TvHoverScrollableRow
import com.keyif.tv.ui.components.TvPersonCard
import com.keyif.tv.ui.components.TvPosterCard
import com.keyif.tv.ui.components.TvSectionHeader
import com.keyif.tv.ui.components.rememberSizedImageRequest
import com.keyif.tv.ui.components.tmdbImageUrl
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvCardSizing
import com.keyif.tv.ui.theme.TvOverscan
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun MediaDetailScreen(
    mediaId: Int,
    mediaType: MediaType,
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
    onBack: () -> Unit,
    onPlayMedia: (Int, MediaType, Int, Int, String) -> Unit,
    onOpenPerson: (Int) -> Unit,
    onOpenMedia: (Int, MediaType) -> Unit
) {
    val scope = rememberCoroutineScope()
    val mediaKey = "${mediaType.apiValue}_$mediaId"
    val localEntry = remember(snapshot.catalog, mediaKey) {
        snapshot.catalog.find { it.media.mediaKey == mediaKey }
    }

    var fullDetail by remember(mediaKey) { mutableStateOf<MediaFullDetail?>(null) }
    var isDetailLoading by remember(mediaKey) { mutableStateOf(true) }

    LaunchedEffect(mediaId, mediaType) {
        isDetailLoading = true
        fullDetail = repository.loadMediaFullDetail(mediaId, mediaType)
        isDetailLoading = false
    }

    val media = fullDetail?.media ?: localEntry?.media
    if (media == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KeyifTvColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = if (isDetailLoading) "TMDB'den yapım detayları alınıyor..." else "Yapım bilgisi bulunamadı",
                    style = MaterialTheme.typography.headlineMedium,
                    color = KeyifTvColors.TextPrimary
                )
                KeyifTvButton(onClick = onBack) {
                    Text("Geri Dön")
                }
            }
        }
        return
    }

    val episodeHistories by repository.observeEpisodeHistoriesForMedia(mediaKey)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val episodeHistoryMap = remember(episodeHistories) {
        episodeHistories.associateBy { "${it.seasonNumber}_${it.episodeNumber}" }
    }

    // TV Season & Episode state
    val availableSeasons = remember(fullDetail?.seasons) {
        val raw = fullDetail?.seasons.orEmpty()
        val main = raw.filter { it.seasonNumber > 0 }.sortedBy { it.seasonNumber }
        val specials = raw.filter { it.seasonNumber == 0 }
        main + specials
    }
    var selectedSeasonNumber by remember(mediaKey) { mutableIntStateOf(1) }
    var episodes by remember(mediaKey) { mutableStateOf<List<TvEpisodeItem>>(emptyList()) }
    var isEpisodesLoading by remember(mediaKey) { mutableStateOf(false) }

    LaunchedEffect(availableSeasons, episodeHistories) {
        if (mediaType == MediaType.TV && availableSeasons.isNotEmpty()) {
            val latestEp = episodeHistories
                .filter { !it.completed && it.positionMs >= 15_000L }
                .maxByOrNull { it.updatedAtMs }
                ?: episodeHistories.maxByOrNull { it.updatedAtMs }
            if (latestEp != null && availableSeasons.any { it.seasonNumber == latestEp.seasonNumber }) {
                selectedSeasonNumber = latestEp.seasonNumber
            } else if (availableSeasons.none { it.seasonNumber == selectedSeasonNumber }) {
                selectedSeasonNumber = availableSeasons.first().seasonNumber
            }
        }
    }

    LaunchedEffect(mediaId, mediaType, selectedSeasonNumber, availableSeasons.size) {
        if (mediaType == MediaType.TV) {
            isEpisodesLoading = true
            episodes = repository.loadTvSeasonEpisodes(mediaId, selectedSeasonNumber)
            isEpisodesLoading = false
        }
    }

    // AI Review Summary State
    var aiSummary by remember(mediaKey) { mutableStateOf<AiReviewSummary?>(null) }
    var aiLoading by remember(mediaKey) { mutableStateOf(false) }
    var aiError by remember(mediaKey) { mutableStateOf<String?>(null) }

    val interaction = snapshot.interactionsByKey[mediaKey]
    val feedback = snapshot.feedbackMap[mediaKey]
    val recommendation = remember(snapshot.recommendations, mediaKey) {
        snapshot.recommendations.find { it.media.mediaKey == mediaKey }
    }
    val affinityMapByPersonId = remember(snapshot.profile) {
        snapshot.profile?.allPeopleScores?.associateBy { it.id }.orEmpty()
    }

    // Rotten Tomatoes scores state (fetched directly without external server)
    var rtScores by remember(mediaKey) { mutableStateOf<RottenTomatoesScores?>(null) }
    LaunchedEffect(media.id, media.mediaType) {
        repository.loadRottenTomatoes(media).onSuccess { scores ->
            if (scores.found) rtScores = scores
        }
    }

    // Lightbox gallery state
    val galleryImages = remember(fullDetail?.backdropImages, media.backdropPath) {
        val list = fullDetail?.backdropImages.orEmpty().toMutableList()
        val mainBg = media.backdropPath
        if (!mainBg.isNullOrBlank() && mainBg !in list) {
            list.add(0, mainBg)
        }
        list.distinct()
    }
    var lightboxIndex by remember(mediaKey) { mutableStateOf<Int?>(null) }

    val mergedCredits = remember(fullDetail?.credits, localEntry?.credits) {
        val list = fullDetail?.credits?.ifEmpty { localEntry?.credits.orEmpty() }
            ?: localEntry?.credits.orEmpty()
        list.sortedWith(
            compareBy<MediaCredit> {
                when (it.role) {
                    PersonRole.DIRECTOR -> 0
                    PersonRole.CREATOR -> 1
                    PersonRole.WRITER -> 2
                    PersonRole.ACTOR -> 3
                }
            }.thenBy { it.billingOrder }
        ).distinctBy { "${it.personId}_${it.role.name}" }
    }

    // Crew-seeded recommendations
    var crewSeededRecs by remember(mediaKey) { mutableStateOf<List<MediaItem>>(emptyList()) }
    LaunchedEffect(media.id, media.mediaType, mergedCredits.size) {
        if (mergedCredits.isNotEmpty()) {
            crewSeededRecs = repository.loadDetailCreditRecommendations(
                mediaId = media.id,
                mediaType = media.mediaType,
                credits = mergedCredits,
                snapshot = snapshot
            )
        }
    }

    val relatedMedia = remember(fullDetail?.relatedMedia, snapshot.catalog, localEntry) {
        val remoteRel = fullDetail?.relatedMedia.orEmpty()
        if (remoteRel.isNotEmpty()) {
            remoteRel
        } else {
            val creditPersonIds = mergedCredits.map { it.personId }.toSet()
            val genreSet = media.genreIds.toSet()
            snapshot.catalog
                .asSequence()
                .filter { it.media.mediaKey != mediaKey }
                .map { cand ->
                    val sharedPeople = cand.credits.count { it.personId in creditPersonIds }
                    val sharedGenres = cand.media.genreIds.count { it in genreSet }
                    cand.media to (sharedPeople * 5 + sharedGenres)
                }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
                .map { it.first }
                .take(10)
                .toList()
        }
    }

    val trailers = remember(fullDetail?.videos) {
        fullDetail?.videos.orEmpty()
            .filter { it.site.equals("YouTube", ignoreCase = true) && it.key.isNotBlank() }
    }

    val primaryTrailerKey = trailers.firstOrNull {
        it.type.equals("Trailer", ignoreCase = true)
    }?.key ?: trailers.firstOrNull()?.key.orEmpty()

    val resumeTargetEpisode = remember(mediaType, episodeHistories, selectedSeasonNumber) {
        if (mediaType != MediaType.TV) {
            0 to 0
        } else {
            val inProgress = episodeHistories
                .filter { !it.completed && it.positionMs >= 15_000L }
                .maxByOrNull { it.updatedAtMs }
            val latest = inProgress ?: episodeHistories.maxByOrNull { it.updatedAtMs }
            if (latest != null) {
                latest.seasonNumber.coerceAtLeast(1) to latest.episodeNumber.coerceAtLeast(1)
            } else {
                selectedSeasonNumber.coerceAtLeast(1) to 1
            }
        }
    }
    val resumeHistoryForTarget = remember(episodeHistoryMap, resumeTargetEpisode) {
        episodeHistoryMap["${resumeTargetEpisode.first}_${resumeTargetEpisode.second}"]
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background)
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = TvOverscan.Vertical * 2),
        verticalArrangement = Arrangement.spacedBy(TvOverscan.SectionGap)
    ) {
        // 1. Hero Header + Actions
        item(key = "media_hero_header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = TvOverscan.Horizontal,
                        end = TvOverscan.Horizontal,
                        top = TvOverscan.Vertical
                    )
                    .clip(RoundedCornerShape(18.dp))
                    .background(KeyifTvColors.Surface)
            ) {
                val backdropUrl = remember(media.backdropPath, media.posterPath) {
                    tmdbImageUrl(media.backdropPath ?: media.posterPath, "w780")
                }
                val backdropRequest = rememberSizedImageRequest(backdropUrl, 780, 439)
                if (backdropRequest != null) {
                    AsyncImage(
                        model = backdropRequest,
                        contentDescription = media.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(316.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(316.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    KeyifTvColors.Background.copy(alpha = 0.96f),
                                    KeyifTvColors.Background.copy(alpha = 0.82f),
                                    KeyifTvColors.Background.copy(alpha = 0.25f)
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(22.dp)
                        .fillMaxWidth(0.86f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        KeyifTvOutlinedButton(
                            onClick = onBack,
                            borderColor = KeyifTvColors.HairlineBorder,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Geri",
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Geri",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        val genres = media.genreIds.take(3).joinToString(" / ") { GenreCatalog.genreName(it) }
                        val meta = buildList {
                            add(media.mediaType.turkishLabel)
                            if (media.releaseYear > 0) add(media.releaseYear.toString())
                            if (media.runtimeMinutes > 0) add("${media.runtimeMinutes} dk")
                            if (genres.isNotEmpty()) add(genres)
                            add("★ ${String.format(Locale.US, "%.1f", media.voteAverage)}")
                            if (media.streamSources.isNotEmpty()) add("${media.streamSources.size} Akış")
                            if (recommendation != null) add("%${recommendation.affinityPercent} Kişisel Uyum")
                        }.joinToString(" · ")

                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.PrimaryAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.displaySmall,
                        color = KeyifTvColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    val reasonOrOverview = buildString {
                        if (recommendation != null) {
                            append(recommendation.reasonText)
                            if (media.overview.isNotBlank()) append(" — ")
                        }
                        append(media.overview)
                    }
                    Text(
                        text = reasonOrOverview,
                        style = MaterialTheme.typography.bodyLarge,
                        color = KeyifTvColors.TextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hasProgress = interaction != null &&
                            !interaction.isWatched &&
                            (interaction.progressRatio > 0.01f || interaction.progressPositionMs >= 15_000L)
                        val playLabel = when {
                            mediaType == MediaType.TV && resumeTargetEpisode.first > 0 -> {
                                val epHist = resumeHistoryForTarget
                                if (epHist != null && !epHist.completed && epHist.positionMs >= 15_000L) {
                                    "Devam Et (S${resumeTargetEpisode.first} B${resumeTargetEpisode.second} · ${formatWatchMinuteLabel(epHist.positionMs)})"
                                } else {
                                    "Oynat (S${resumeTargetEpisode.first} B${resumeTargetEpisode.second})"
                                }
                            }
                            hasProgress ->
                                "Devam Et (${formatWatchMinuteLabel(interaction!!.progressPositionMs)} · %${(interaction.progressRatio * 100).toInt()})"
                            else -> "Hemen Oynat"
                        }

                        KeyifTvButton(
                            onClick = {
                                onPlayMedia(
                                    media.id,
                                    media.mediaType,
                                    resumeTargetEpisode.first,
                                    resumeTargetEpisode.second,
                                    ""
                                )
                            },
                            containerColor = KeyifTvColors.PrimaryAmber,
                            contentColor = Color(0xFF0B0E14),
                            focusedContainerColor = Color(0xFFFBBF24),
                            focusedContentColor = Color(0xFF0B0E14),
                            focusRestoreKey = "detail_play_btn"
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = playLabel,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        if (primaryTrailerKey.isNotBlank()) {
                            KeyifTvOutlinedButton(
                                onClick = {
                                    onPlayMedia(media.id, media.mediaType, 0, 0, primaryTrailerKey)
                                },
                                borderColor = KeyifTvColors.PrimaryAmber,
                                focusedBorderColor = KeyifTvColors.PrimaryAmber,
                                focusRestoreKey = "detail_trailer_btn"
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Movie,
                                    contentDescription = null,
                                    tint = KeyifTvColors.PrimaryAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Fragman", modifier = Modifier.padding(start = 6.dp))
                            }
                        }

                        val isWatched = interaction?.isWatched == true
                        KeyifTvOutlinedButton(
                            onClick = {
                                scope.launch { repository.toggleWatched(media.id, media.mediaType) }
                            },
                            borderColor = if (isWatched) KeyifTvColors.EmeraldWatched else KeyifTvColors.HairlineBorder,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = if (isWatched) KeyifTvColors.EmeraldWatched else KeyifTvColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isWatched) "İzlendi" else "İzledim",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        val inWatchlist = interaction?.inWatchlist == true
                        KeyifTvOutlinedButton(
                            onClick = {
                                scope.launch { repository.toggleWatchlist(media.id, media.mediaType) }
                            },
                            borderColor = if (inWatchlist) KeyifTvColors.PrimaryAmber else KeyifTvColors.HairlineBorder,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber
                        ) {
                            Icon(
                                imageVector = if (inWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = null,
                                tint = if (inWatchlist) KeyifTvColors.PrimaryAmber else KeyifTvColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (inWatchlist) "Listemde" else "Listeye Ekle",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        val isBoosted = feedback == FeedbackAction.BOOST
                        KeyifTvOutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.setFeedback(
                                        mediaKey,
                                        if (isBoosted) null else FeedbackAction.BOOST
                                    )
                                }
                            },
                            borderColor = KeyifTvColors.HairlineBorder,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ThumbUp,
                                contentDescription = null,
                                tint = if (isBoosted) KeyifTvColors.PrimaryAmber else KeyifTvColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isBoosted) "Öne Çıkarıldı" else "Öne Çıkar",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        val isDismissed = feedback == FeedbackAction.DISMISS
                        KeyifTvOutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.setFeedback(
                                        mediaKey,
                                        if (isDismissed) null else FeedbackAction.DISMISS
                                    )
                                }
                            },
                            borderColor = KeyifTvColors.HairlineBorder,
                            focusedBorderColor = KeyifTvColors.CrimsonAlert
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ThumbDown,
                                contentDescription = null,
                                tint = if (isDismissed) KeyifTvColors.CrimsonAlert else KeyifTvColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isDismissed) "Gizlendi" else "Önerme",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Puanın:",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                        val currentRating = interaction?.userRating?.toInt()
                        listOf(5, 6, 7, 8, 9, 10).forEach { score ->
                            val selected = currentRating == score
                            KeyifTvButton(
                                onClick = {
                                    scope.launch {
                                        repository.setRating(
                                            mediaId = media.id,
                                            mediaType = media.mediaType,
                                            rating = score.toFloat()
                                        )
                                    }
                                },
                                containerColor = if (selected) KeyifTvColors.PrimaryAmber else KeyifTvColors.SurfaceFocused,
                                contentColor = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                                focusedContainerColor = Color(0xFFFBBF24),
                                focusedContentColor = Color(0xFF0B0E14),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "$score/10",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        rtScores?.let { rt ->
                            val rtText = buildList {
                                rt.criticsScore?.let { add("RT Eleştirmen %$it") }
                                rt.audienceScore?.let { add("Seyirci %$it") }
                            }.joinToString(" · ")
                            if (rtText.isNotEmpty()) {
                                Text(
                                    text = "  |  $rtText",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KeyifTvColors.EmeraldWatched
                                )
                            }
                        }
                    }

                    if (!rtScores?.consensus.isNullOrBlank()) {
                        Text(
                            text = "Rotten Tomatoes Özeti: ${rtScores?.consensus}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 2. TV Seasons & Episodes Section
        if (mediaType == MediaType.TV && (availableSeasons.isNotEmpty() || episodes.isNotEmpty())) {
            item(key = "tv_seasons_and_episodes") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    TvSectionHeader(
                        title = "Sezonlar ve Bölümler",
                        subtitle = "Bölüm seçerek doğrudan oynatın veya izlendi olarak işaretleyin"
                    )

                    if (availableSeasons.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(availableSeasons, key = { it.id }) { season ->
                                val selected = season.seasonNumber == selectedSeasonNumber
                                KeyifTvFilterChip(
                                    selected = selected,
                                    onClick = { selectedSeasonNumber = season.seasonNumber }
                                ) {
                                    val label = if (season.seasonNumber == 0) {
                                        "Özel Bölümler (${season.episodeCount})"
                                    } else {
                                        "${season.seasonNumber}. Sezon (${season.episodeCount})"
                                    }
                                    Text(label, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }

                    if (isEpisodesLoading) {
                        Text(
                            text = "$selectedSeasonNumber. Sezon bölümleri TMDB'den yükleniyor...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = KeyifTvColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = TvOverscan.Horizontal)
                        )
                    } else if (episodes.isEmpty()) {
                        Text(
                            text = "Bölüm listesi için Ayarlar ekranından TMDB API anahtarınızı ekleyin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextMuted,
                            modifier = Modifier.padding(horizontal = TvOverscan.Horizontal)
                        )
                    } else {
                        TvHoverScrollableRow(
                            contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                            horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap)
                        ) {
                            items(episodes, key = { "${it.seasonNumber}_${it.episodeNumber}" }) { ep ->
                                val epHistory = episodeHistoryMap["${ep.seasonNumber}_${ep.episodeNumber}"]
                                TvEpisodeCard(
                                    episode = ep,
                                    history = epHistory,
                                    focusRestoreKey = "detail_ep_${ep.seasonNumber}_${ep.episodeNumber}",
                                    onPlay = {
                                        onPlayMedia(
                                            media.id,
                                            MediaType.TV,
                                            ep.seasonNumber,
                                            ep.episodeNumber,
                                            ""
                                        )
                                    },
                                    onToggleWatched = {
                                        scope.launch {
                                            repository.markEpisodeCompleted(
                                                mediaId = media.id,
                                                seasonNumber = ep.seasonNumber,
                                                episodeNumber = ep.episodeNumber,
                                                completed = !(epHistory?.completed == true)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Official Trailers & Clips
        if (trailers.isNotEmpty()) {
            item(key = "official_trailers") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Resmi Fragmanlar & Klipler",
                        subtitle = "TMDB üzerinden gelen resmi YouTube video kaynakları"
                    )
                    TvHoverScrollableRow(
                        contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                        horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap)
                    ) {
                        items(trailers.take(10), key = { it.id }) { vid ->
                            TvVideoCard(
                                video = vid,
                                focusRestoreKey = "detail_vid_${vid.id}",
                                onClick = {
                                    onPlayMedia(media.id, media.mediaType, 0, 0, vid.key)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 4. Cast & Crew
        if (mergedCredits.isNotEmpty()) {
            item(key = "cast_and_crew") {
                TvHorizontalShelf(
                    title = "Yaratıcılar, Yönetmenler & Oyuncu Kadrosu",
                    subtitle = "Kişisel künye profilini açmak ve ortak yapımları görmek için bir kişi seçin"
                ) {
                    items(
                        mergedCredits,
                        key = { "${it.personId}_${it.role.name}" }
                    ) { credit ->
                        val aff = affinityMapByPersonId[credit.personId]
                        TvPersonCard(
                            id = credit.personId,
                            name = credit.personName,
                            role = credit.role,
                            profilePath = credit.profilePath,
                            affinityPercent = aff?.affinityPercent,
                            isFavorite = credit.personId in snapshot.favoritePersonIds,
                            watchedCount = aff?.watchedCount ?: 0,
                            focusRestoreKey = "detail_cast_${credit.personId}_${credit.role.name}",
                            onClick = { onOpenPerson(credit.personId) }
                        )
                    }
                }
            }
        }

        // 5. AI Review Summary Panel
        item(key = "ai_review_summary") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal)
                    .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Yapay Zeka Eleştiri & Seyirci Özeti",
                            style = MaterialTheme.typography.titleLarge,
                            color = KeyifTvColors.TextPrimary
                        )
                        Text(
                            text = "Firebase Gemini AI ile TMDB incelemelerinin Türkçe özeti",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                    }

                    KeyifTvButton(
                        enabled = !aiLoading,
                        onClick = {
                            scope.launch {
                                aiLoading = true
                                aiError = null
                                repository.loadAiReviewSummary(
                                    media = media,
                                    credits = mergedCredits,
                                    forceRefresh = aiSummary != null
                                )
                                    .onSuccess { aiSummary = it }
                                    .onFailure { aiError = it.message ?: "AI özeti alınamadı." }
                                aiLoading = false
                            }
                        },
                        containerColor = KeyifTvColors.PrimaryAmber,
                        contentColor = Color(0xFF0B0E14),
                        focusedContainerColor = Color(0xFFFBBF24),
                        focusedContentColor = Color(0xFF0B0E14)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = when {
                                aiLoading -> "Özetleniyor..."
                                aiSummary != null -> "Özeti Yenile"
                                else -> "AI Özeti Oluştur"
                            },
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }

                if (!aiError.isNullOrBlank()) {
                    Text(
                        text = aiError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.CrimsonAlert
                    )
                }

                aiSummary?.let { summary ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Genel Değerlendirme · ${summary.sentimentLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.PrimaryAmber
                        )
                        Text(
                            text = summary.overallSummary,
                            style = MaterialTheme.typography.bodyLarge,
                            color = KeyifTvColors.TextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            if (summary.pros.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(KeyifTvColors.Background, RoundedCornerShape(12.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Öne Çıkan Artılar",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = KeyifTvColors.EmeraldWatched
                                    )
                                    summary.pros.forEach { pro ->
                                        Text(
                                            text = "• $pro",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = KeyifTvColors.TextSecondary
                                        )
                                    }
                                }
                            }
                            if (summary.cons.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(KeyifTvColors.Background, RoundedCornerShape(12.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Eleştirilen Yönler",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = KeyifTvColors.CrimsonAlert
                                    )
                                    summary.cons.forEach { con ->
                                        Text(
                                            text = "• $con",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = KeyifTvColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                        if (summary.audienceFit.isNotBlank()) {
                            Text(
                                text = "Kimler İzlemeli: ${summary.audienceFit}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = KeyifTvColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // 6. Photos & Backdrops Gallery
        if (galleryImages.isNotEmpty()) {
            item(key = "photos_gallery") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Görseller & Sahneler (${galleryImages.size})",
                        subtitle = "Tam ekran incelemek ve yön tuşlarıyla gezinmek için bir kare seçin"
                    )
                    TvHoverScrollableRow(
                        contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                        horizontalArrangement = Arrangement.spacedBy(TvOverscan.CardGap)
                    ) {
                        itemsIndexed(galleryImages, key = { idx, path -> "${idx}_$path" }) { idx, path ->
                            val shape = RoundedCornerShape(10.dp)
                            KeyifTvCard(
                                onClick = { lightboxIndex = idx },
                                shape = shape,
                                focusedScale = 1.05f,
                                modifier = Modifier
                                    .width(TvCardSizing.GalleryWidth)
                                    .aspectRatio(16f / 9f)
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    val thumbUrl = remember(path) { tmdbImageUrl(path, "w500") }
                                    val thumbRequest = rememberSizedImageRequest(thumbUrl, 384, 216)
                                    if (thumbRequest != null) {
                                        AsyncImage(
                                            model = thumbRequest,
                                            contentDescription = "Sahne ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Filled.PhotoLibrary,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(8.dp)
                                            .size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 8. Crew-Seeded Recommendations
        if (crewSeededRecs.isNotEmpty()) {
            item(key = "crew_seeded_recommendations") {
                TvHorizontalShelf(
                    title = "Bu Yapımın Künyesinden Öneriler",
                    subtitle = "Yönetmen, senarist ve başrol oyuncularının diğer seçkin eserleri"
                ) {
                    items(crewSeededRecs, key = { "crew_${it.mediaKey}" }) { rec ->
                        val recInter = snapshot.interactionsByKey[rec.mediaKey]
                        TvPosterCard(
                            media = rec,
                            isWatched = recInter?.isWatched == true,
                            inWatchlist = recInter?.inWatchlist == true,
                            focusRestoreKey = "detail_crew_${rec.mediaKey}",
                            onClick = { onOpenMedia(rec.id, rec.mediaType) }
                        )
                    }
                }
            }
        }

        // 9. Related Media
        if (relatedMedia.isNotEmpty()) {
            item(key = "related_media") {
                TvHorizontalShelf(
                    title = "İlişkili Yapımlar & Benzer Eserler",
                    subtitle = "Ortak yaratıcılar ve benzer sinematik dokuya sahip eserler"
                ) {
                    items(relatedMedia, key = { it.mediaKey }) { rel ->
                        val relInter = snapshot.interactionsByKey[rel.mediaKey]
                        TvPosterCard(
                            media = rel,
                            isWatched = relInter?.isWatched == true,
                            inWatchlist = relInter?.inWatchlist == true,
                            focusRestoreKey = "detail_related_${rel.mediaKey}",
                            onClick = { onOpenMedia(rel.id, rel.mediaType) }
                        )
                    }
                }
            }
        }
    }

    // Fullscreen D-Pad Gallery Lightbox Overlay
    val activeIdx = lightboxIndex
    if (activeIdx != null && galleryImages.isNotEmpty()) {
        val safeIdx = activeIdx.coerceIn(0, galleryImages.lastIndex)
        BackHandler { lightboxIndex = null }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            lightboxIndex = if (safeIdx > 0) safeIdx - 1 else galleryImages.lastIndex
                            true
                        }
                        Key.DirectionRight -> {
                            lightboxIndex = (safeIdx + 1) % galleryImages.size
                            true
                        }
                        else -> false
                    }
                }
                .padding(TvOverscan.Horizontal)
        ) {
            val lightboxUrl = remember(galleryImages, safeIdx) {
                tmdbImageUrl(galleryImages[safeIdx], "w1280")
            }
            val lightboxRequest = rememberSizedImageRequest(lightboxUrl, 1280, 720)
            if (lightboxRequest != null) {
                AsyncImage(
                    model = lightboxRequest,
                    contentDescription = "${media.title} Görsel ${safeIdx + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 48.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${media.title} · Görsel ${safeIdx + 1} / ${galleryImages.size}",
                    style = MaterialTheme.typography.titleLarge,
                    color = KeyifTvColors.TextPrimary
                )
                KeyifTvOutlinedButton(onClick = { lightboxIndex = null }) {
                    Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(18.dp))
                    Text("Kapat", modifier = Modifier.padding(start = 6.dp))
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                KeyifTvOutlinedButton(
                    onClick = {
                        lightboxIndex = if (safeIdx > 0) safeIdx - 1 else galleryImages.lastIndex
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Önceki")
                    Text("Önceki")
                }
                KeyifTvOutlinedButton(
                    onClick = {
                        lightboxIndex = (safeIdx + 1) % galleryImages.size
                    }
                ) {
                    Text("Sonraki")
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Sonraki")
                }
            }
        }
    }
    }
}

@Composable
private fun TvEpisodeCard(
    episode: TvEpisodeItem,
    history: EpisodeWatchHistory?,
    onPlay: () -> Unit,
    onToggleWatched: () -> Unit,
    focusRestoreKey: String? = null
) {
    val shape = RoundedCornerShape(10.dp)
    val isCompleted = history?.completed == true
    val progressRatio = history?.progressRatio ?: 0f

    Column(
        modifier = Modifier.width(TvCardSizing.EpisodeWidth),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        KeyifTvCard(
            onClick = onPlay,
            shape = shape,
            focusedScale = 1.04f,
            focusRestoreKey = focusRestoreKey,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(KeyifTvColors.Surface)
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = KeyifTvColors.TextMuted,
                    modifier = Modifier
                        .size(22.dp)
                        .align(Alignment.Center)
                )
                val stillUrl = remember(episode.stillPath) {
                    tmdbImageUrl(episode.stillPath, "w300")
                }
                val stillRequest = rememberSizedImageRequest(stillUrl, 300, 169)
                if (stillRequest != null) {
                    AsyncImage(
                        model = stillRequest,
                        contentDescription = episode.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, KeyifTvColors.ScrimBottom)
                            )
                        )
                )

                if (isCompleted) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "İzlendi",
                        tint = KeyifTvColors.EmeraldWatched,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(16.dp)
                    )
                }

                Text(
                    text = "S${episode.seasonNumber} · B${episode.episodeNumber}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                )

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
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = episode.name,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = KeyifTvColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildList {
                if (history != null && !isCompleted && history.positionMs >= 15_000L) {
                    add("${formatWatchMinuteLabel(history.positionMs)}'da kaldı")
                }
                if (!episode.airDate.isNullOrBlank()) add(episode.airDate)
                if (episode.runtimeMinutes > 0) add("${episode.runtimeMinutes} dk")
                if (episode.voteAverage > 0.0) add("★ ${String.format(Locale.US, "%.1f", episode.voteAverage)}")
            }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = KeyifTvColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            KeyifTvOutlinedButton(
                onClick = onToggleWatched,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                borderColor = if (isCompleted) KeyifTvColors.EmeraldWatched else KeyifTvColors.HairlineBorder,
                focusedBorderColor = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Text(
                    text = if (isCompleted) "İzlendi ✓" else "İzlendi İşaretle",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = if (isCompleted) KeyifTvColors.EmeraldWatched else KeyifTvColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun TvVideoCard(
    video: MediaVideoItem,
    onClick: () -> Unit,
    focusRestoreKey: String? = null
) {
    val shape = RoundedCornerShape(10.dp)
    KeyifTvCard(
        onClick = onClick,
        shape = shape,
        focusedScale = 1.05f,
        focusRestoreKey = focusRestoreKey,
        modifier = Modifier.width(TvCardSizing.VideoWidth)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                val ytThumbUrl = remember(video.key) {
                    com.keyif.tv.config.ProjectApiConfig.youtubeThumbnailUrl(video.key)
                }
                val ytThumbRequest = rememberSizedImageRequest(ytThumbUrl, 320, 180)
                if (ytThumbRequest != null) {
                    AsyncImage(
                        model = ytThumbRequest,
                        contentDescription = video.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(KeyifTvColors.ScrimBottom.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = video.name,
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
                    text = if (video.official) "Resmi ${video.type}" else video.type,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = KeyifTvColors.PrimaryAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
