@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import coil3.compose.AsyncImage
import coil3.compose.SubcomposeAsyncImage
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.AiReviewSummary
import com.cinandro.tv.domain.model.EpisodeWatchHistory
import com.cinandro.tv.domain.model.FeedbackAction
import com.cinandro.tv.domain.model.GenreCatalog
import com.cinandro.tv.domain.model.MediaComment
import com.cinandro.tv.domain.model.MediaCredit
import com.cinandro.tv.domain.model.MediaFullDetail
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.MediaVideoItem
import com.cinandro.tv.domain.model.PersonRole
import com.cinandro.tv.domain.model.RottenTomatoesScores
import com.cinandro.tv.domain.model.TvEpisodeItem
import com.cinandro.tv.ui.components.ProvideTvPivotScroll
import com.cinandro.tv.ui.components.TvHorizontalShelf
import com.cinandro.tv.ui.components.TvPersonCard
import com.cinandro.tv.ui.components.TvPosterCard
import com.cinandro.tv.ui.components.TvSectionHeader
import com.cinandro.tv.ui.components.tmdbImageUrl
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun MediaDetailScreen(
    mediaId: Int,
    mediaType: MediaType,
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    onBack: () -> Unit,
    onPlayMedia: (Int, MediaType, Int, Int, String) -> Unit,
    onOpenPerson: (Int) -> Unit,
    onOpenMedia: (Int, MediaType) -> Unit,
    onOpenAuth: () -> Unit = {}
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
                .background(CinandroColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = if (isDetailLoading) "TMDB'den yapım detayları alınıyor..." else "Yapım bilgisi bulunamadı",
                    style = MaterialTheme.typography.headlineMedium,
                    color = CinandroColors.TextPrimary
                )
                Button(onClick = onBack) {
                    Text("Geri Dön")
                }
            }
        }
        return
    }

    val episodeHistories by repository.observeEpisodeHistoriesForMedia(mediaKey)
        .collectAsState(initial = emptyList())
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
            val latestEp = episodeHistories.maxByOrNull { it.updatedAtMs }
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

    // Community Comments State
    var comments by remember(mediaKey) { mutableStateOf<List<MediaComment>>(emptyList()) }
    var commentsLoading by remember(mediaKey) { mutableStateOf(false) }
    var commentsError by remember(mediaKey) { mutableStateOf<String?>(null) }
    var commentDraft by remember(mediaKey) { mutableStateOf("") }
    var isSpoilerDraft by remember(mediaKey) { mutableStateOf(false) }
    var isPostingComment by remember(mediaKey) { mutableStateOf(false) }
    var revealedSpoilers by remember(mediaKey) { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(mediaId, mediaType, snapshot.preferences.supabaseUrl) {
        if (snapshot.preferences.supabaseUrl.isNotBlank() && snapshot.preferences.supabaseAnonKey.isNotBlank()) {
            commentsLoading = true
            repository.loadComments(mediaId, mediaType)
                .onSuccess {
                    comments = it
                    commentsError = null
                }
                .onFailure {
                    commentsError = it.message
                }
            commentsLoading = false
        }
    }

    val interaction = snapshot.interactionsByKey[mediaKey]
    val feedback = snapshot.feedbackMap[mediaKey]
    val recommendation = remember(snapshot.recommendations, mediaKey) {
        snapshot.recommendations.find { it.media.mediaKey == mediaKey }
    }
    val affinityMapByPersonId = remember(snapshot.profile) {
        snapshot.profile?.allPeopleScores?.associateBy { it.id }.orEmpty()
    }

    // Written personal review draft synced with user's rating
    var reviewNoteDraft by remember(mediaKey) { mutableStateOf(interaction?.userReview.orEmpty()) }
    var reviewSavedFeedback by remember(mediaKey) { mutableStateOf(false) }
    LaunchedEffect(interaction?.userReview) {
        if (reviewNoteDraft.isBlank() && !interaction?.userReview.isNullOrBlank()) {
            reviewNoteDraft = interaction?.userReview.orEmpty()
        }
    }

    // Rotten Tomatoes scores state
    var rtScores by remember(mediaKey) { mutableStateOf<RottenTomatoesScores?>(null) }
    LaunchedEffect(media.id, media.mediaType, snapshot.preferences.cinandroApiBaseUrl) {
        if (snapshot.preferences.cinandroApiBaseUrl.isNotBlank()) {
            repository.loadRottenTomatoes(media).onSuccess { scores ->
                if (scores.found) rtScores = scores
            }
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
            val latest = episodeHistories.maxByOrNull { it.updatedAtMs }
            if (latest != null) {
                latest.seasonNumber.coerceAtLeast(1) to latest.episodeNumber.coerceAtLeast(1)
            } else {
                selectedSeasonNumber.coerceAtLeast(1) to 1
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background)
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
                    .background(CinandroColors.Surface)
            ) {
                val backdropUrl = tmdbImageUrl(media.backdropPath ?: media.posterPath, "w1280")
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = media.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(445.dp)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(445.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    CinandroColors.Background.copy(alpha = 0.96f),
                                    CinandroColors.Background.copy(alpha = 0.82f),
                                    CinandroColors.Background.copy(alpha = 0.25f)
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(32.dp)
                        .fillMaxWidth(0.84f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onBack,
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                            )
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
                            if (recommendation != null) add("%${recommendation.affinityPercent} Kişisel Uyum")
                        }.joinToString(" · ")

                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.PrimaryAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Text(
                        text = media.title,
                        style = MaterialTheme.typography.displaySmall,
                        color = CinandroColors.TextPrimary,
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
                        color = CinandroColors.TextSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hasProgress = interaction != null &&
                            !interaction.isWatched &&
                            interaction.progressRatio > 0.02f
                        val playLabel = when {
                            mediaType == MediaType.TV && resumeTargetEpisode.first > 0 ->
                                "Oynat (S${resumeTargetEpisode.first} B${resumeTargetEpisode.second})"
                            hasProgress ->
                                "Devam Et (%${(interaction!!.progressRatio * 100).toInt()})"
                            else -> "Hemen Oynat"
                        }

                        Button(
                            onClick = {
                                onPlayMedia(
                                    media.id,
                                    media.mediaType,
                                    resumeTargetEpisode.first,
                                    resumeTargetEpisode.second,
                                    ""
                                )
                            },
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
                                text = playLabel,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        if (primaryTrailerKey.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    onPlayMedia(media.id, media.mediaType, 0, 0, primaryTrailerKey)
                                },
                                border = OutlinedButtonDefaults.border(
                                    border = Border(BorderStroke(1.dp, CinandroColors.PrimaryAmber)),
                                    focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Movie,
                                    contentDescription = null,
                                    tint = CinandroColors.PrimaryAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Fragman", modifier = Modifier.padding(start = 6.dp))
                            }
                        }

                        val isWatched = interaction?.isWatched == true
                        OutlinedButton(
                            onClick = {
                                scope.launch { repository.toggleWatched(media.id, media.mediaType) }
                            },
                            border = OutlinedButtonDefaults.border(
                                border = Border(
                                    BorderStroke(
                                        1.dp,
                                        if (isWatched) CinandroColors.EmeraldWatched else CinandroColors.HairlineBorder
                                    )
                                ),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = if (isWatched) CinandroColors.EmeraldWatched else CinandroColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isWatched) "İzlendi" else "İzledim",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        val inWatchlist = interaction?.inWatchlist == true
                        OutlinedButton(
                            onClick = {
                                scope.launch { repository.toggleWatchlist(media.id, media.mediaType) }
                            },
                            border = OutlinedButtonDefaults.border(
                                border = Border(
                                    BorderStroke(
                                        1.dp,
                                        if (inWatchlist) CinandroColors.PrimaryAmber else CinandroColors.HairlineBorder
                                    )
                                ),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                            )
                        ) {
                            Icon(
                                imageVector = if (inWatchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = null,
                                tint = if (inWatchlist) CinandroColors.PrimaryAmber else CinandroColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (inWatchlist) "Listemde" else "Listeye Ekle",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        val isBoosted = feedback == FeedbackAction.BOOST
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.setFeedback(
                                        mediaKey,
                                        if (isBoosted) null else FeedbackAction.BOOST
                                    )
                                }
                            },
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ThumbUp,
                                contentDescription = null,
                                tint = if (isBoosted) CinandroColors.PrimaryAmber else CinandroColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isBoosted) "Öne Çıkarıldı" else "Öne Çıkar",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }

                        val isDismissed = feedback == FeedbackAction.DISMISS
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.setFeedback(
                                        mediaKey,
                                        if (isDismissed) null else FeedbackAction.DISMISS
                                    )
                                }
                            },
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.CrimsonAlert))
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ThumbDown,
                                contentDescription = null,
                                tint = if (isDismissed) CinandroColors.CrimsonAlert else CinandroColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isDismissed) "Gizlendi" else "Önerme",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Puanın:",
                            style = MaterialTheme.typography.titleMedium,
                            color = CinandroColors.TextSecondary
                        )
                        val currentRating = interaction?.userRating?.toInt()
                        listOf(5, 6, 7, 8, 9, 10).forEach { score ->
                            val selected = currentRating == score
                            Button(
                                onClick = {
                                    scope.launch {
                                        repository.setRating(
                                            mediaId = media.id,
                                            mediaType = media.mediaType,
                                            rating = score.toFloat(),
                                            review = reviewNoteDraft.takeIf { it.isNotBlank() }
                                        )
                                    }
                                },
                                colors = ButtonDefaults.colors(
                                    containerColor = if (selected) CinandroColors.PrimaryAmber else CinandroColors.SurfaceFocused,
                                    contentColor = if (selected) Color(0xFF0B0E14) else CinandroColors.TextPrimary,
                                    focusedContainerColor = Color(0xFFFBBF24),
                                    focusedContentColor = Color(0xFF0B0E14)
                                ),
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
                                    color = CinandroColors.EmeraldWatched
                                )
                            }
                        }
                    }

                    // Written Review Note Bar
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(CinandroColors.Background.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                                .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            if (reviewNoteDraft.isEmpty()) {
                                Text(
                                    text = "Kişisel inceleme notu ekle (isteğe bağlı)...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = CinandroColors.TextMuted
                                )
                            }
                            BasicTextField(
                                value = reviewNoteDraft,
                                onValueChange = {
                                    reviewNoteDraft = it
                                    reviewSavedFeedback = false
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = CinandroColors.TextPrimary),
                                cursorBrush = SolidColor(CinandroColors.PrimaryAmber),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val ratingToSave = interaction?.userRating ?: 8f
                                    repository.setRating(media.id, media.mediaType, ratingToSave, reviewNoteDraft)
                                    reviewSavedFeedback = true
                                }
                            },
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, CinandroColors.PrimaryAmber)),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                            )
                        ) {
                            Text(if (reviewSavedFeedback) "Not Kaydedildi ✓" else "Notu Kaydet")
                        }
                    }

                    if (!rtScores?.consensus.isNullOrBlank()) {
                        Text(
                            text = "Rotten Tomatoes Özeti: ${rtScores?.consensus}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextSecondary,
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.focusRestorer()
                        ) {
                            items(availableSeasons, key = { it.id }) { season ->
                                val selected = season.seasonNumber == selectedSeasonNumber
                                FilterChip(
                                    selected = selected,
                                    onClick = { selectedSeasonNumber = season.seasonNumber },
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
                            color = CinandroColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = TvOverscan.Horizontal)
                        )
                    } else if (episodes.isEmpty()) {
                        Text(
                            text = "Bölüm listesi için Ayarlar ekranından TMDB API anahtarınızı ekleyin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextMuted,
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
                                items(episodes, key = { "${it.seasonNumber}_${it.episodeNumber}" }) { ep ->
                                    val epHistory = episodeHistoryMap["${ep.seasonNumber}_${ep.episodeNumber}"]
                                    TvEpisodeCard(
                                        episode = ep,
                                        history = epHistory,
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
        }

        // 3. Official Trailers & Clips
        if (trailers.isNotEmpty()) {
            item(key = "official_trailers") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Resmi Fragmanlar & Klipler",
                        subtitle = "TMDB üzerinden gelen resmi YouTube video kaynakları"
                    )
                    ProvideTvPivotScroll {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRestorer()
                        ) {
                            items(trailers.take(10), key = { it.id }) { vid ->
                                TvVideoCard(
                                    video = vid,
                                    onClick = {
                                        onPlayMedia(media.id, media.mediaType, 0, 0, vid.key)
                                    }
                                )
                            }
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
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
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
                            color = CinandroColors.TextPrimary
                        )
                        Text(
                            text = "Cinandro sunucusu üzerinden TMDB incelemelerinin Türkçe özeti",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextSecondary
                        )
                    }

                    Button(
                        enabled = !aiLoading,
                        onClick = {
                            scope.launch {
                                aiLoading = true
                                aiError = null
                                repository.loadAiReviewSummary(media)
                                    .onSuccess { aiSummary = it }
                                    .onFailure { aiError = it.message ?: "AI özeti alınamadı." }
                                aiLoading = false
                            }
                        },
                        colors = ButtonDefaults.colors(
                            containerColor = CinandroColors.PrimaryAmber,
                            contentColor = Color(0xFF0B0E14),
                            focusedContainerColor = Color(0xFFFBBF24),
                            focusedContentColor = Color(0xFF0B0E14)
                        )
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
                        color = CinandroColors.CrimsonAlert
                    )
                }

                aiSummary?.let { summary ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Genel Değerlendirme · ${summary.sentimentLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.PrimaryAmber
                        )
                        Text(
                            text = summary.overallSummary,
                            style = MaterialTheme.typography.bodyLarge,
                            color = CinandroColors.TextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            if (summary.pros.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Öne Çıkan Artılar",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = CinandroColors.EmeraldWatched
                                    )
                                    summary.pros.forEach { pro ->
                                        Text(
                                            text = "• $pro",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = CinandroColors.TextSecondary
                                        )
                                    }
                                }
                            }
                            if (summary.cons.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Eleştirilen Yönler",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = CinandroColors.CrimsonAlert
                                    )
                                    summary.cons.forEach { con ->
                                        Text(
                                            text = "• $con",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = CinandroColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                        if (summary.audienceFit.isNotBlank()) {
                            Text(
                                text = "Kimler İzlemeli: ${summary.audienceFit}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinandroColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // 6. Community Comments (Supabase)
        item(key = "community_comments") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal)
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Topluluk Yorumları (${comments.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )

                val supabaseConfigured = snapshot.preferences.supabaseUrl.isNotBlank() &&
                    snapshot.preferences.supabaseAnonKey.isNotBlank()

                if (!supabaseConfigured) {
                    Text(
                        text = "Topluluk yorumlarını görmek ve paylaşmak için Ayarlar'dan Supabase URL ve Anon Key bilgilerinizi girin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary
                    )
                } else {
                    if (snapshot.session == null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Yorum yazmak için hesabınıza giriş yapın.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinandroColors.TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = onOpenAuth,
                                colors = ButtonDefaults.colors(
                                    containerColor = CinandroColors.PrimaryAmber,
                                    contentColor = Color(0xFF0B0E14)
                                )
                            ) {
                                Text("Giriş Yap")
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(CinandroColors.Background, RoundedCornerShape(10.dp))
                                    .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                if (commentDraft.isEmpty()) {
                                    Text(
                                        text = "${snapshot.session.username} olarak yorum yazın...",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = CinandroColors.TextMuted
                                    )
                                }
                                BasicTextField(
                                    value = commentDraft,
                                    onValueChange = { commentDraft = it },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = CinandroColors.TextPrimary
                                    ),
                                    cursorBrush = SolidColor(CinandroColors.PrimaryAmber),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Row(
                                modifier = Modifier.focusRestorer(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = isSpoilerDraft,
                                    onClick = { isSpoilerDraft = !isSpoilerDraft },
                                    border = FilterChipDefaults.border(
                                        border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                                        focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber)),
                                        selectedBorder = Border(BorderStroke(1.5.dp, CinandroColors.CrimsonAlert))
                                    )
                                ) {
                                    Text(if (isSpoilerDraft) "Spoiler İşaretli" else "Spoiler İçeriyor")
                                }

                                Button(
                                    enabled = !isPostingComment && commentDraft.isNotBlank(),
                                    onClick = {
                                        scope.launch {
                                            isPostingComment = true
                                            repository.postComment(
                                                mediaId = media.id,
                                                mediaType = media.mediaType,
                                                body = commentDraft,
                                                isSpoiler = isSpoilerDraft
                                            ).onSuccess { posted ->
                                                comments = listOf(posted) + comments
                                                commentDraft = ""
                                                isSpoilerDraft = false
                                                commentsError = null
                                            }.onFailure {
                                                commentsError = it.message
                                            }
                                            isPostingComment = false
                                        }
                                    },
                                    colors = ButtonDefaults.colors(
                                        containerColor = CinandroColors.PrimaryAmber,
                                        contentColor = Color(0xFF0B0E14)
                                    )
                                ) {
                                    Text(if (isPostingComment) "Gönderiliyor..." else "Yorumu Paylaş")
                                }
                            }
                        }
                    }

                    if (!commentsError.isNullOrBlank()) {
                        Text(
                            text = commentsError!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.CrimsonAlert
                        )
                    }

                    if (commentsLoading) {
                        Text(
                            text = "Yorumlar yükleniyor...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextSecondary
                        )
                    } else if (comments.isEmpty()) {
                        Text(
                            text = "Bu yapım için henüz yorum yapılmamış.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextMuted
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            comments.forEach { comment ->
                                val isOwn = snapshot.session?.userId == comment.userId
                                val isSpoilerRevealed = comment.id in revealedSpoilers
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${comment.authorName} · ${comment.createdAtIso.take(10)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = CinandroColors.PrimaryAmber
                                        )
                                        if (isOwn) {
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        repository.deleteComment(comment.id).onSuccess {
                                                            comments = comments.filterNot { it.id == comment.id }
                                                        }
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Delete,
                                                    contentDescription = "Sil",
                                                    tint = CinandroColors.CrimsonAlert,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text("Sil", modifier = Modifier.padding(start = 4.dp))
                                            }
                                        }
                                    }

                                    if (comment.isSpoiler && !isSpoilerRevealed) {
                                        OutlinedButton(
                                            onClick = { revealedSpoilers = revealedSpoilers + comment.id }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Visibility,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Spoiler İçerir — Görmek İçin Seçin",
                                                modifier = Modifier.padding(start = 6.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = comment.body,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = CinandroColors.TextPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. Photos & Backdrops Gallery
        if (galleryImages.isNotEmpty()) {
            item(key = "photos_gallery") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSectionHeader(
                        title = "Görseller & Sahneler (${galleryImages.size})",
                        subtitle = "Tam ekran incelemek ve yön tuşlarıyla gezinmek için bir kare seçin"
                    )
                    ProvideTvPivotScroll {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRestorer()
                        ) {
                            itemsIndexed(galleryImages, key = { idx, path -> "${idx}_$path" }) { idx, path ->
                                val shape = RoundedCornerShape(12.dp)
                                Card(
                                    onClick = { lightboxIndex = idx },
                                    shape = CardDefaults.shape(shape = shape),
                                    scale = CardDefaults.scale(focusedScale = 1.05f),
                                    border = CardDefaults.border(
                                        border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder), shape = shape),
                                        focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber), shape = shape)
                                    ),
                                    colors = CardDefaults.colors(
                                        containerColor = CinandroColors.Surface,
                                        focusedContainerColor = CinandroColors.SurfaceFocused
                                    ),
                                    modifier = Modifier
                                        .width(260.dp)
                                        .aspectRatio(16f / 9f)
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        AsyncImage(
                                            model = tmdbImageUrl(path, "w780"),
                                            contentDescription = "Sahne ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Icon(
                                            imageVector = Icons.Filled.PhotoLibrary,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(10.dp)
                                                .size(18.dp)
                                        )
                                    }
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
            AsyncImage(
                model = tmdbImageUrl(galleryImages[safeIdx], "original"),
                contentDescription = "${media.title} Görsel ${safeIdx + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 48.dp)
            )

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
                    color = CinandroColors.TextPrimary
                )
                OutlinedButton(onClick = { lightboxIndex = null }) {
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
                OutlinedButton(
                    onClick = {
                        lightboxIndex = if (safeIdx > 0) safeIdx - 1 else galleryImages.lastIndex
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Önceki")
                    Text("Önceki")
                }
                OutlinedButton(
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
    onToggleWatched: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    val isCompleted = history?.completed == true
    val progressRatio = history?.progressRatio ?: 0f

    Column(
        modifier = Modifier.width(268.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Card(
            onClick = onPlay,
            shape = CardDefaults.shape(shape = shape),
            scale = CardDefaults.scale(focusedScale = 1.04f),
            border = CardDefaults.border(
                border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder), shape = shape),
                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber), shape = shape)
            ),
            colors = CardDefaults.colors(
                containerColor = CinandroColors.Surface,
                focusedContainerColor = CinandroColors.SurfaceFocused
            ),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                SubcomposeAsyncImage(
                    model = tmdbImageUrl(episode.stillPath, "w500"),
                    contentDescription = episode.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(CinandroColors.Surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = CinandroColors.TextMuted,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    },
                    error = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(CinandroColors.Surface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = CinandroColors.TextMuted,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, CinandroColors.ScrimBottom)
                            )
                        )
                )

                if (isCompleted) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "İzlendi",
                        tint = CinandroColors.EmeraldWatched,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(20.dp)
                    )
                }

                Text(
                    text = "S${episode.seasonNumber} · B${episode.episodeNumber}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.PrimaryAmber,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                )

                if (progressRatio > 0.02f && !isCompleted) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressRatio.coerceIn(0f, 1f))
                                .height(4.dp)
                                .background(CinandroColors.PrimaryAmber)
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = episode.name,
                style = MaterialTheme.typography.titleMedium,
                color = CinandroColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildList {
                if (!episode.airDate.isNullOrBlank()) add(episode.airDate)
                if (episode.runtimeMinutes > 0) add("${episode.runtimeMinutes} dk")
                if (episode.voteAverage > 0.0) add("★ ${String.format(Locale.US, "%.1f", episode.voteAverage)}")
            }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (episode.overview.isNotBlank()) {
                Text(
                    text = episode.overview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onToggleWatched,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                border = OutlinedButtonDefaults.border(
                    border = Border(
                        BorderStroke(
                            1.dp,
                            if (isCompleted) CinandroColors.EmeraldWatched else CinandroColors.HairlineBorder
                        )
                    ),
                    focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                ),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text(
                    text = if (isCompleted) "Bölüm İzlendi ✓" else "İzlendi İşaretle",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isCompleted) CinandroColors.EmeraldWatched else CinandroColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun TvVideoCard(
    video: MediaVideoItem,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(shape = shape),
        scale = CardDefaults.scale(focusedScale = 1.05f),
        border = CardDefaults.border(
            border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder), shape = shape),
            focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber), shape = shape)
        ),
        colors = CardDefaults.colors(
            containerColor = CinandroColors.Surface,
            focusedContainerColor = CinandroColors.SurfaceFocused
        ),
        modifier = Modifier.width(240.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                AsyncImage(
                    model = "https://img.youtube.com/vi/${video.key}/hqdefault.jpg",
                    contentDescription = video.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CinandroColors.ScrimBottom.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = CinandroColors.PrimaryAmber,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = video.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = CinandroColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (video.official) "Resmi ${video.type}" else video.type,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.PrimaryAmber,
                    maxLines = 1
                )
            }
        }
    }
}
