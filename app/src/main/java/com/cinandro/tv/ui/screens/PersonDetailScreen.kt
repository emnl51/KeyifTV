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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Text
import coil3.compose.SubcomposeAsyncImage
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.PersonFullDetail
import com.cinandro.tv.domain.model.PersonRole
import com.cinandro.tv.ui.components.TvHorizontalShelf
import com.cinandro.tv.ui.components.TvPosterCard
import com.cinandro.tv.ui.components.tmdbImageUrl
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import java.util.Locale
import kotlinx.coroutines.launch

private data class PersonFilmographyEntry(
    val media: MediaItem,
    val rolesLabel: String,
    val isWatched: Boolean,
    val inWatchlist: Boolean,
    val userRating: Float?
)

@Composable
fun PersonDetailScreen(
    personId: Int,
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    onBack: () -> Unit,
    onOpenMedia: (Int, MediaType) -> Unit,
    onFilterInDiscover: (Int) -> Unit
) {
    val localPerson = remember(snapshot.allPeople, personId) {
        snapshot.allPeople.find { it.id == personId }
    }
    var remoteDetail by remember(personId) { mutableStateOf<PersonFullDetail?>(null) }
    var isLoading by remember(personId) { mutableStateOf(true) }

    LaunchedEffect(personId) {
        isLoading = true
        remoteDetail = repository.loadPersonFullDetail(personId)
        isLoading = false
    }

    val person = remoteDetail?.person ?: localPerson
    val personScore = remember(snapshot.profile, personId) {
        snapshot.profile?.allPeopleScores?.find { it.id == personId }
    }
    val isFavorite = personId in snapshot.favoritePersonIds

    if (person == null) {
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
                    text = if (isLoading) "TMDB'den sanatçı filmografisi alınıyor..." else "Kişi profili bulunamadı",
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

    val scope = rememberCoroutineScope()
    val primaryRole = personScore?.primaryRole ?: PersonRole.fromJobOrDepartment(
        person.knownForDepartment,
        person.knownForDepartment,
        isCast = person.knownForDepartment.equals("Acting", ignoreCase = true)
    )

    val filmography = remember(remoteDetail, snapshot.catalog, snapshot.interactionsByKey, personId) {
        val byKey = linkedMapOf<String, PersonFilmographyEntry>()

        remoteDetail?.works.orEmpty().forEach { work ->
            val inter = snapshot.interactionsByKey[work.media.mediaKey]
            val roleSub = if (work.characterOrJob.isNotBlank() && work.characterOrJob != work.rolesLabel) {
                "${work.rolesLabel} (${work.characterOrJob})"
            } else {
                work.rolesLabel
            }
            byKey[work.media.mediaKey] = PersonFilmographyEntry(
                media = work.media,
                rolesLabel = roleSub,
                isWatched = inter?.isWatched == true,
                inWatchlist = inter?.inWatchlist == true,
                userRating = inter?.userRating
            )
        }

        snapshot.catalog.forEach { entry ->
            val matchingCredits = entry.credits.filter { it.personId == personId }
            if (matchingCredits.isNotEmpty() && !byKey.containsKey(entry.media.mediaKey)) {
                val rolesLabel = matchingCredits
                    .map { it.role.labelTr }
                    .distinct()
                    .joinToString(" & ")
                val inter = snapshot.interactionsByKey[entry.media.mediaKey]
                byKey[entry.media.mediaKey] = PersonFilmographyEntry(
                    media = entry.media,
                    rolesLabel = rolesLabel,
                    isWatched = inter?.isWatched == true,
                    inWatchlist = inter?.inWatchlist == true,
                    userRating = inter?.userRating
                )
            }
        }

        byKey.values.sortedByDescending { it.media.releaseYear }
    }

    val watchedFilmography = remember(filmography) { filmography.filter { it.isWatched } }
    val unwatchedFilmography = remember(filmography) { filmography.filter { !it.isWatched } }
    val avgRating = remember(watchedFilmography) {
        val rated = watchedFilmography.mapNotNull { it.userRating }
        if (rated.isEmpty()) null else rated.average()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background),
        contentPadding = PaddingValues(bottom = TvOverscan.Vertical * 2),
        verticalArrangement = Arrangement.spacedBy(TvOverscan.SectionGap)
    ) {
        item(key = "person_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = TvOverscan.Horizontal,
                        end = TvOverscan.Horizontal,
                        top = TvOverscan.Vertical
                    )
                    .background(CinandroColors.Surface, RoundedCornerShape(18.dp))
                    .padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .clip(CircleShape)
                            .background(CinandroColors.Background),
                        contentAlignment = Alignment.Center
                    ) {
                        SubcomposeAsyncImage(
                            model = tmdbImageUrl(person.profilePath, "w300"),
                            contentDescription = person.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            loading = {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = CinandroColors.TextMuted,
                                    modifier = Modifier.size(48.dp)
                                )
                            },
                            error = {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = null,
                                    tint = CinandroColors.TextMuted,
                                    modifier = Modifier.size(48.dp)
                                )
                            }
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val subMeta = buildList {
                            add(primaryRole.labelTr)
                            if (personScore != null) add("%${personScore.affinityPercent} Uyum")
                            if (!person.placeOfBirth.isNullOrBlank()) add(person.placeOfBirth)
                            if (!person.birthDate.isNullOrBlank()) add(person.birthDate)
                        }.joinToString(" · ")

                        Text(
                            text = subMeta,
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.PrimaryAmber
                        )

                        Text(
                            text = person.name,
                            style = MaterialTheme.typography.displaySmall,
                            color = CinandroColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (person.biography.isNotBlank()) {
                            Text(
                                text = person.biography,
                                style = MaterialTheme.typography.bodyLarge,
                                color = CinandroColors.TextSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    PersonMetricItem(label = "Filmografi", value = "${filmography.size}")
                    PersonMetricItem(label = "İzlediğin", value = "${watchedFilmography.size}")
                    PersonMetricItem(label = "İzlenmemiş", value = "${unwatchedFilmography.size}")
                    PersonMetricItem(
                        label = "Kişisel Uyum",
                        value = personScore?.let { "%${it.affinityPercent}" } ?: "—"
                    )
                    PersonMetricItem(
                        label = "Ortalama Puanın",
                        value = avgRating?.let { String.format(Locale.US, "%.1f/10", it) } ?: "—"
                    )
                }

                Row(
                    modifier = Modifier.focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Geri", modifier = Modifier.padding(start = 6.dp))
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                repository.toggleFavoritePerson(person, primaryRole.labelTr)
                            }
                        },
                        colors = ButtonDefaults.colors(
                            containerColor = if (isFavorite) CinandroColors.CrimsonAlert else CinandroColors.PrimaryAmber,
                            contentColor = if (isFavorite) Color.White else Color(0xFF0B0E14),
                            focusedContainerColor = if (isFavorite) Color(0xFFF87171) else Color(0xFFFBBF24),
                            focusedContentColor = Color(0xFF0B0E14)
                        )
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isFavorite) "Favorilerden Çıkar" else "Favori Kişiye Ekle",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = { onFilterInDiscover(person.id) },
                        border = OutlinedButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                            focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Explore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Keşfet'te Bu Kişiyle Filtrele",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
        }

        if (unwatchedFilmography.isNotEmpty()) {
            item(key = "person_unwatched") {
                TvHorizontalShelf(
                    title = "İzlemediğin ${person.name} Yapımları (${unwatchedFilmography.size})",
                    subtitle = "Sanatçının filmografisindeki sıradaki potansiyel keşifler"
                ) {
                    items(unwatchedFilmography, key = { it.media.mediaKey }) { entry ->
                        TvPosterCard(
                            media = entry.media,
                            subtitleOverride = entry.rolesLabel,
                            inWatchlist = entry.inWatchlist,
                            onClick = { onOpenMedia(entry.media.id, entry.media.mediaType) }
                        )
                    }
                }
            }
        }

        if (watchedFilmography.isNotEmpty()) {
            item(key = "person_watched") {
                TvHorizontalShelf(
                    title = "İzlediğin Yapımlar (${watchedFilmography.size})",
                    subtitle = "Kişisel puan ve izleme geçmişin bu künyeyi şekillendiriyor"
                ) {
                    items(watchedFilmography, key = { it.media.mediaKey }) { entry ->
                        val ratingText = entry.userRating?.let { "Puanın: ${it.toInt()}/10 · ${entry.rolesLabel}" }
                            ?: entry.rolesLabel
                        TvPosterCard(
                            media = entry.media,
                            subtitleOverride = ratingText,
                            isWatched = true,
                            onClick = { onOpenMedia(entry.media.id, entry.media.mediaType) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonMetricItem(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = CinandroColors.TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = CinandroColors.TextPrimary
        )
    }
}
