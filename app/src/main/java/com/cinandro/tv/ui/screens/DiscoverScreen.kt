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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.DiscoverEraOption
import com.cinandro.tv.domain.model.DiscoverFilterState
import com.cinandro.tv.domain.model.DiscoverSortOption
import com.cinandro.tv.domain.model.GenreCatalog
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.PeopleFilterMode
import com.cinandro.tv.domain.model.PersonItem
import com.cinandro.tv.ui.components.TvPosterCard
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DiscoverScreen(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    initialPersonId: Int? = null,
    onOpenMedia: (Int, MediaType) -> Unit,
    onOpenSettings: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedType by rememberSaveable { mutableStateOf<MediaType?>(null) }
    var selectedGenreId by rememberSaveable { mutableStateOf<Int?>(null) }
    var selectedPeople by remember(initialPersonId) {
        mutableStateOf(if (initialPersonId != null && initialPersonId > 0) setOf(initialPersonId) else emptySet())
    }
    var customSelectedPeople by remember { mutableStateOf<Map<Int, PersonItem>>(emptyMap()) }
    var peopleMode by rememberSaveable { mutableStateOf(PeopleFilterMode.OR) }
    var sortOption by rememberSaveable { mutableStateOf(DiscoverSortOption.TASTE_DESC) }
    var eraOption by rememberSaveable { mutableStateOf(DiscoverEraOption.ALL) }
    var minRating by rememberSaveable { mutableStateOf(0f) }
    var minVotes by rememberSaveable { mutableIntStateOf(0) }
    var languageCode by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyUnwatched by rememberSaveable { mutableStateOf(true) }

    var showExtendedFilters by remember { mutableStateOf(false) }
    var showPersonPickerModal by remember { mutableStateOf(false) }
    var personQuery by remember { mutableStateOf("") }
    var personResults by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var isSearchingPeople by remember { mutableStateOf(false) }

    var currentPage by rememberSaveable { mutableIntStateOf(1) }
    var isFetchingLive by remember { mutableStateOf(false) }

    val filterState = remember(
        selectedType,
        selectedGenreId,
        selectedPeople,
        customSelectedPeople,
        peopleMode,
        eraOption,
        minRating,
        minVotes,
        languageCode,
        sortOption,
        onlyUnwatched
    ) {
        DiscoverFilterState(
            mediaTypeFilter = selectedType,
            selectedGenreId = selectedGenreId,
            selectedPeopleIds = selectedPeople,
            extraSelectedPeople = customSelectedPeople,
            peopleFilterMode = peopleMode,
            eraOption = eraOption,
            minRating = minRating,
            minVotes = minVotes,
            languageCode = languageCode,
            sortOption = sortOption,
            onlyUnwatched = onlyUnwatched
        )
    }

    val hasTmdbKey = snapshot.preferences.tmdbApiKey.isNotBlank()

    LaunchedEffect(
        hasTmdbKey,
        selectedType,
        selectedGenreId,
        selectedPeople,
        sortOption,
        eraOption,
        minRating,
        minVotes,
        languageCode
    ) {
        if (!hasTmdbKey) return@LaunchedEffect
        currentPage = 1
        isFetchingLive = true
        repository.fetchLiveDiscover(filter = filterState, page = 1)
        isFetchingLive = false
    }

    LaunchedEffect(showPersonPickerModal, personQuery) {
        if (!showPersonPickerModal) return@LaunchedEffect
        val q = personQuery.trim()
        if (q.length < 2) {
            personResults = emptyList()
            return@LaunchedEffect
        }
        delay(320L)
        isSearchingPeople = true
        personResults = repository.searchPeopleLive(q)
        isSearchingPeople = false
    }

    val evaluation = remember(snapshot, filterState) {
        repository.evaluateDiscover(snapshot = snapshot, filter = filterState)
    }

    val selectablePeople = remember(snapshot.profile, snapshot.allPeople, customSelectedPeople, selectedPeople) {
        val seedIds = snapshot.profile?.discoverySeedPeople?.map { it.id }.orEmpty()
        val seeded = snapshot.allPeople.filter { it.id in seedIds }
        val extras = customSelectedPeople.values.toList()
        (extras + seeded + snapshot.allPeople).distinctBy { it.id }.take(18)
    }

    val minAffinity = snapshot.preferences.minDiscoverAffinityPercent
    val activeExtraFilterCount = listOfNotNull(
        eraOption.takeIf { it != DiscoverEraOption.ALL },
        minRating.takeIf { it > 0f },
        minVotes.takeIf { it > 0 },
        languageCode,
        onlyUnwatched.takeIf { !it }
    ).size

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = TvOverscan.Vertical),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Gelişmiş Keşfet",
                        style = MaterialTheme.typography.headlineMedium,
                        color = CinandroColors.TextPrimary
                    )
                    val liveSuffix = if (isFetchingLive) " · TMDB taranıyor..." else ""
                    val thresholdLabel = if (minAffinity > 0) {
                        "%$minAffinity+ Uyum Eşiği · ${evaluation.items.size} yapım listeleniyor$liveSuffix"
                    } else {
                        "Uyum Eşiği Kapalı · ${evaluation.items.size} yapım listeleniyor$liveSuffix"
                    }
                    Text(
                        text = thresholdLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = CinandroColors.PrimaryAmber
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { showExtendedFilters = !showExtendedFilters },
                        border = OutlinedButtonDefaults.border(
                            border = Border(
                                BorderStroke(
                                    1.dp,
                                    if (showExtendedFilters || activeExtraFilterCount > 0) CinandroColors.PrimaryAmber else CinandroColors.HairlineBorder
                                )
                            ),
                            focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            tint = if (activeExtraFilterCount > 0) CinandroColors.PrimaryAmber else CinandroColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (activeExtraFilterCount > 0) "Ek Filtreler ($activeExtraFilterCount)" else "Yıl / Puan / Dil",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    if (hasTmdbKey) {
                        OutlinedButton(
                            enabled = !isFetchingLive,
                            onClick = {
                                scope.launch {
                                    val nextPage = currentPage + 1
                                    isFetchingLive = true
                                    repository.fetchLiveDiscover(filter = filterState, page = nextPage)
                                    currentPage = nextPage
                                    isFetchingLive = false
                                }
                            },
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, CinandroColors.PrimaryAmber)),
                                focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                            )
                        ) {
                            Text(
                                if (isFetchingLive) "Yükleniyor..." else "Daha Fazla (S.${currentPage + 1})"
                            )
                        }
                    }

                    Button(
                        onClick = onOpenSettings,
                        colors = ButtonDefaults.colors(
                            containerColor = CinandroColors.Surface,
                            contentColor = CinandroColors.TextPrimary,
                            focusedContainerColor = CinandroColors.PrimaryAmber,
                            focusedContentColor = Color(0xFF0B0E14)
                        )
                    ) {
                        Text("Eşik (%$minAffinity)")
                    }
                }
            }

            // Row 1: Media Type + Sort Options + Unwatched toggle
            LazyRow(
                contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.focusRestorer()
            ) {
                item {
                    TvFilterChipButton(
                        label = "Tümü",
                        selected = selectedType == null,
                        onClick = { selectedType = null }
                    )
                }
                item {
                    TvFilterChipButton(
                        label = "Filmler",
                        selected = selectedType == MediaType.MOVIE,
                        onClick = { selectedType = MediaType.MOVIE }
                    )
                }
                item {
                    TvFilterChipButton(
                        label = "Diziler",
                        selected = selectedType == MediaType.TV,
                        onClick = { selectedType = MediaType.TV }
                    )
                }
                items(DiscoverSortOption.entries) { option ->
                    TvFilterChipButton(
                        label = option.labelTr,
                        selected = sortOption == option,
                        onClick = { sortOption = option }
                    )
                }
                item {
                    TvFilterChipButton(
                        label = if (onlyUnwatched) "İzlenenler Gizli" else "İzlenenler Dahil",
                        selected = !onlyUnwatched,
                        onClick = { onlyUnwatched = !onlyUnwatched }
                    )
                }
            }

            // Row 2: Genre Filters
            LazyRow(
                contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.focusRestorer()
            ) {
                if (selectedGenreId != null) {
                    item {
                        TvFilterChipButton(
                            label = "Türü Temizle",
                            selected = false,
                            onClick = { selectedGenreId = null }
                        )
                    }
                }
                items(GenreCatalog.filterableGenres) { (gid, gName) ->
                    TvFilterChipButton(
                        label = gName,
                        selected = selectedGenreId == gid,
                        onClick = {
                            selectedGenreId = if (selectedGenreId == gid) null else gid
                        }
                    )
                }
            }

            // Collapsible Row 2.5: Extended Year/Rating/Votes/Language Filters
            if (showExtendedFilters) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvOverscan.Horizontal)
                        .background(CinandroColors.Surface, RoundedCornerShape(14.dp))
                        .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(14.dp))
                        .padding(vertical = 12.dp, horizontal = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Era filter row
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.focusRestorer()
                    ) {
                        item {
                            Text(
                                text = "Dönem:",
                                style = MaterialTheme.typography.labelMedium,
                                color = CinandroColors.TextSecondary,
                                modifier = Modifier.padding(top = 8.dp, end = 4.dp)
                            )
                        }
                        items(DiscoverEraOption.entries) { era ->
                            TvFilterChipButton(
                                label = era.labelTr,
                                selected = eraOption == era,
                                onClick = { eraOption = era }
                            )
                        }
                    }

                    // Rating, Votes & Language filter row
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.focusRestorer()
                    ) {
                        item {
                            Text(
                                text = "Min Puan:",
                                style = MaterialTheme.typography.labelMedium,
                                color = CinandroColors.TextSecondary,
                                modifier = Modifier.padding(top = 8.dp, end = 4.dp)
                            )
                        }
                        items(listOf(0f to "Tümü", 6f to "6.0+", 7f to "7.0+", 8f to "8.0+")) { (score, label) ->
                            TvFilterChipButton(
                                label = label,
                                selected = minRating == score,
                                onClick = { minRating = score }
                            )
                        }
                        item {
                            Text(
                                text = "Oy:",
                                style = MaterialTheme.typography.labelMedium,
                                color = CinandroColors.TextSecondary,
                                modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 4.dp)
                            )
                        }
                        items(listOf(0 to "Tümü", 100 to "100+", 500 to "500+", 1000 to "1000+")) { (votes, label) ->
                            TvFilterChipButton(
                                label = label,
                                selected = minVotes == votes,
                                onClick = { minVotes = votes }
                            )
                        }
                        item {
                            Text(
                                text = "Dil:",
                                style = MaterialTheme.typography.labelMedium,
                                color = CinandroColors.TextSecondary,
                                modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 4.dp)
                            )
                        }
                        item {
                            TvFilterChipButton(
                                label = "Tümü",
                                selected = languageCode == null,
                                onClick = { languageCode = null }
                            )
                        }
                        items(
                            listOf("en" to "EN", "tr" to "TR", "ko" to "KO", "ja" to "JA", "fr" to "FR", "de" to "DE", "es" to "ES", "it" to "IT")
                        ) { (code, shortLabel) ->
                            TvFilterChipButton(
                                label = shortLabel,
                                selected = languageCode == code,
                                onClick = { languageCode = if (languageCode == code) null else code }
                            )
                        }
                    }
                }
            }

            // Row 3: Multi-Person Filter + Live Person Picker Button + VE/VEYA toggle
            LazyRow(
                contentPadding = PaddingValues(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.focusRestorer()
            ) {
                item {
                    OutlinedButton(
                        onClick = { showPersonPickerModal = true },
                        border = OutlinedButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, CinandroColors.PrimaryAmber)),
                            focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PersonSearch,
                            contentDescription = null,
                            tint = CinandroColors.PrimaryAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Kişi Ara & Ekle", modifier = Modifier.padding(start = 6.dp))
                    }
                }
                if (selectedPeople.size > 1) {
                    item {
                        TvFilterChipButton(
                            label = PeopleFilterMode.AND.labelTr,
                            selected = peopleMode == PeopleFilterMode.AND,
                            onClick = { peopleMode = PeopleFilterMode.AND }
                        )
                    }
                    item {
                        TvFilterChipButton(
                            label = PeopleFilterMode.OR.labelTr,
                            selected = peopleMode == PeopleFilterMode.OR,
                            onClick = { peopleMode = PeopleFilterMode.OR }
                        )
                    }
                }
                if (selectedPeople.isNotEmpty()) {
                    item {
                        TvFilterChipButton(
                            label = "Kişileri Sıfırla (${selectedPeople.size})",
                            selected = false,
                            onClick = {
                                selectedPeople = emptySet()
                                customSelectedPeople = emptyMap()
                            }
                        )
                    }
                }
                items(selectablePeople, key = { it.id }) { person ->
                    TvFilterChipButton(
                        label = person.name,
                        selected = person.id in selectedPeople,
                        onClick = {
                            selectedPeople = if (person.id in selectedPeople) {
                                selectedPeople - person.id
                            } else if (selectedPeople.size >= 4) {
                                (selectedPeople.drop(1) + person.id).toSet()
                            } else {
                                selectedPeople + person.id
                            }
                        }
                    )
                }
            }

            // Results Grid or Empty State
            if (evaluation.items.isEmpty()) {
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
                            text = if (minAffinity > 0) {
                                "%$minAffinity+ uyum eşiğine uygun yapım bulunamadı"
                            } else {
                                "Seçili filtrelere uygun yapım bulunamadı"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = CinandroColors.TextPrimary
                        )
                        val detailText = when {
                            evaluation.belowThresholdCount > 0 ->
                                "${evaluation.belowThresholdCount} aday yapım %$minAffinity eşiğinin altında kaldığı için gizlendi (en yüksek uyum: %${evaluation.peakBelowThresholdPercent})."
                            selectedPeople.size > 1 && peopleMode == PeopleFilterMode.AND ->
                                "Seçili kişilerin tümünün birlikte çalıştığı yapım bulunamadı. Herhangi Biri (VEYA) moduna geçebilirsiniz."
                            else ->
                                "Tür, dönem, puan veya kişi filtrelerini esneterek sonuçları genişletebilirsiniz."
                        }
                        Text(
                            text = detailText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = CinandroColors.TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (selectedPeople.size > 1 && peopleMode == PeopleFilterMode.AND) {
                                Button(
                                    onClick = { peopleMode = PeopleFilterMode.OR },
                                    colors = ButtonDefaults.colors(
                                        containerColor = CinandroColors.PrimaryAmber,
                                        contentColor = Color(0xFF0B0E14)
                                    )
                                ) {
                                    Text("Herhangi Biri (VEYA) Moduna Geç")
                                }
                            }
                            Button(
                                onClick = {
                                    selectedType = null
                                    selectedGenreId = null
                                    selectedPeople = emptySet()
                                    customSelectedPeople = emptyMap()
                                    eraOption = DiscoverEraOption.ALL
                                    minRating = 0f
                                    minVotes = 0
                                    languageCode = null
                                }
                            ) {
                                Text("Tüm Filtreleri Sıfırla")
                            }
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 165.dp),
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
                    items(evaluation.items, key = { it.media.mediaKey }) { ranked ->
                        val creditHint = ranked.matchedCredits
                            .takeIf { it.isNotEmpty() }
                            ?.joinToString(", ") { "${it.name} (${it.roleLabel})" }
                        TvPosterCard(
                            media = ranked.media,
                            affinityPercent = ranked.tasteMatchPercent,
                            subtitleOverride = creditHint,
                            onClick = { onOpenMedia(ranked.media.id, ranked.media.mediaType) },
                            cardWidth = 178.dp
                        )
                    }
                }
            }
        }

        // Live TMDB Person Search Picker Modal Overlay
        if (showPersonPickerModal) {
            BackHandler { showPersonPickerModal = false }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.82f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .width(640.dp)
                        .height(520.dp)
                        .background(CinandroColors.Surface, RoundedCornerShape(18.dp))
                        .border(1.dp, CinandroColors.PrimaryAmber, RoundedCornerShape(18.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Kişi Ara & Keşfet'e Ekle",
                                style = MaterialTheme.typography.titleLarge,
                                color = CinandroColors.TextPrimary
                            )
                            Text(
                                text = "Yönetmen, senarist veya oyuncu adıyla canlı TMDB araması yapın",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CinandroColors.TextSecondary
                            )
                        }
                        OutlinedButton(onClick = { showPersonPickerModal = false }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Kapat",
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Kapat", modifier = Modifier.padding(start = 4.dp))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                            .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        if (personQuery.isEmpty()) {
                            Text(
                                text = "Örn: Denis Villeneuve, Nuri Bilge Ceylan, Cillian Murphy...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = CinandroColors.TextMuted
                            )
                        }
                        BasicTextField(
                            value = personQuery,
                            onValueChange = { personQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = CinandroColors.TextPrimary),
                            cursorBrush = SolidColor(CinandroColors.PrimaryAmber),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (isSearchingPeople) {
                        Text(
                            text = "TMDB üzerinde kişi aranıyor...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.PrimaryAmber
                        )
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusRestorer()
                    ) {
                        val listToShow = if (personQuery.trim().length < 2) selectablePeople else personResults
                        items(listToShow, key = { it.id }) { person ->
                            val isSelected = person.id in selectedPeople
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(CinandroColors.Background, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = person.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = CinandroColors.TextPrimary
                                    )
                                    Text(
                                        text = person.knownForDepartment,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CinandroColors.TextSecondary
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (isSelected) {
                                            selectedPeople = selectedPeople - person.id
                                            customSelectedPeople = customSelectedPeople - person.id
                                        } else {
                                            customSelectedPeople = customSelectedPeople + (person.id to person)
                                            selectedPeople = (selectedPeople + person.id).take(4).toSet()
                                        }
                                    },
                                    colors = ButtonDefaults.colors(
                                        containerColor = if (isSelected) CinandroColors.PrimaryAmber else CinandroColors.SurfaceFocused,
                                        contentColor = if (isSelected) Color(0xFF0B0E14) else CinandroColors.TextPrimary
                                    )
                                ) {
                                    Text(if (isSelected) "Seçili ✓" else "Filtreye Ekle")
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
private fun TvFilterChipButton(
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
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
