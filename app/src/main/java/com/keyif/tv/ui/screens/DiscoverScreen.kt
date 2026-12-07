@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.DiscoverEraOption
import com.keyif.tv.domain.model.DiscoverFilterState
import com.keyif.tv.domain.model.DiscoverPagedResult
import com.keyif.tv.domain.model.DiscoverSortOption
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.PeopleFilterMode
import com.keyif.tv.domain.model.PersonItem
import com.keyif.tv.domain.recommendation.DiscoverRanker
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.TvPosterCard
import com.keyif.tv.ui.components.TvTextInputBox
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvCardSizing
import com.keyif.tv.ui.theme.TvOverscan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun DiscoverScreen(
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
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

    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showPersonPickerModal by remember { mutableStateOf(false) }
    var personQuery by remember { mutableStateOf("") }
    var personResults by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var isSearchingPeople by remember { mutableStateOf(false) }

    var currentPage by rememberSaveable { mutableIntStateOf(1) }
    var tmdbFetchedPage by rememberSaveable { mutableIntStateOf(1) }
    var isFetchingLive by remember { mutableStateOf(false) }
    var endOfTmdbNotice by remember { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()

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
    var allGenres by remember { mutableStateOf(GenreCatalog.allTmdbGenres) }

    LaunchedEffect(hasTmdbKey) {
        allGenres = GenreCatalog.sortGenresTr(repository.loadAllTmdbGenres())
    }

    LaunchedEffect(
        hasTmdbKey,
        selectedType,
        selectedGenreId,
        selectedPeople,
        peopleMode,
        sortOption,
        eraOption,
        minRating,
        minVotes,
        languageCode,
        onlyUnwatched
    ) {
        currentPage = 1
        tmdbFetchedPage = 1
        endOfTmdbNotice = null
        if (!hasTmdbKey) return@LaunchedEffect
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

    var evaluation by remember {
        mutableStateOf(
            DiscoverPagedResult(
                pageItems = emptyList(),
                page = 1,
                pageSize = DiscoverRanker.DEFAULT_PAGE_SIZE,
                totalMatchedCount = 0,
                totalLocalPages = 1,
                hasNextLocalPage = false,
                belowThresholdCount = 0,
                peakBelowThresholdPercent = 0
            )
        )
    }
    var isEvaluating by remember { mutableStateOf(false) }

    LaunchedEffect(
        snapshot.catalog,
        snapshot.interactions,
        snapshot.preferences,
        snapshot.profile,
        snapshot.personMediaIndex,
        filterState,
        currentPage
    ) {
        isEvaluating = true
        val computed = withContext(Dispatchers.Default) {
            repository.evaluateDiscoverPage(
                snapshot = snapshot,
                filter = filterState,
                page = currentPage,
                pageSize = DiscoverRanker.DEFAULT_PAGE_SIZE
            )
        }
        evaluation = computed
        if (computed.page != currentPage) {
            currentPage = computed.page
        }
        isEvaluating = false
    }

    val selectablePeople = remember(snapshot.profile, snapshot.allPeople, customSelectedPeople) {
        val seedIds = snapshot.profile?.discoverySeedPeople?.map { it.id }.orEmpty().toSet()
        val seeded = snapshot.allPeople.filter { it.id in seedIds }
        val extras = customSelectedPeople.values.toList()
        (extras + seeded + snapshot.allPeople).distinctBy { it.id }.take(16)
    }

    val minAffinity = snapshot.preferences.minDiscoverAffinityPercent
    val activeFilterCount = remember(
        selectedGenreId,
        selectedPeople,
        eraOption,
        minRating,
        minVotes,
        languageCode,
        onlyUnwatched
    ) {
        listOfNotNull(
            selectedGenreId,
            selectedPeople.takeIf { it.isNotEmpty() },
            eraOption.takeIf { it != DiscoverEraOption.ALL },
            minRating.takeIf { it > 0f },
            minVotes.takeIf { it > 0 },
            languageCode,
            onlyUnwatched.takeIf { !it }
        ).size
    }

    val selectedGenreName = remember(selectedGenreId, allGenres) {
        selectedGenreId?.let { gid -> allGenres.find { it.first == gid }?.second }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background)
    ) {
        LazyVerticalGrid(
            state = gridState,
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
                .focusRestorer()
        ) {
            // 1. Compact Scrollable Single-Line Header
            item(key = "discover_compact_header", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Keşfet",
                            style = MaterialTheme.typography.titleLarge,
                            color = KeyifTvColors.TextPrimary
                        )
                        val statusText = buildString {
                            append("Sayfa $currentPage · ${evaluation.pageItems.size} yapım")
                            if (minAffinity > 0) append(" · %$minAffinity+ Uyum")
                            if (!selectedGenreName.isNullOrBlank()) append(" · $selectedGenreName")
                            if (isFetchingLive || isEvaluating) append(" · yükleniyor")
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.PrimaryAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        KeyifTvOutlinedButton(
                            onClick = { showFilters = !showFilters },
                            borderColor = if (showFilters || activeFilterCount > 0) {
                                KeyifTvColors.PrimaryAmber
                            } else {
                                KeyifTvColors.HairlineBorder
                            },
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("discover_toggle_filters")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = null,
                                tint = if (activeFilterCount > 0 || showFilters) {
                                    KeyifTvColors.PrimaryAmber
                                } else {
                                    KeyifTvColors.TextPrimary
                                },
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (activeFilterCount > 0) "Filtreler ($activeFilterCount)" else "Filtreler",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            Icon(
                                imageVector = if (showFilters) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (showFilters) "Filtreleri gizle" else "Filtreleri aç",
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        KeyifTvButton(
                            onClick = onOpenSettings,
                            containerColor = KeyifTvColors.Surface,
                            contentColor = KeyifTvColors.TextPrimary,
                            focusedContainerColor = KeyifTvColors.PrimaryAmber,
                            focusedContentColor = Color(0xFF0B0E14),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("discover_open_settings")
                        ) {
                            Text(
                                text = "Eşik (%$minAffinity)",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // 2. Single Compact Quick-Filter Strip (Always Accessible, Scrollable)
            item(key = "discover_quick_bar", span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRestorer()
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
                    if (activeFilterCount > 0) {
                        item {
                            TvFilterChipButton(
                                label = "Filtreleri Sıfırla",
                                selected = false,
                                onClick = {
                                    selectedType = null
                                    selectedGenreId = null
                                    selectedPeople = emptySet()
                                    customSelectedPeople = emptyMap()
                                    eraOption = DiscoverEraOption.ALL
                                    minRating = 0f
                                    minVotes = 0
                                    languageCode = null
                                    onlyUnwatched = true
                                }
                            )
                        }
                    }
                }
            }

            // 3. Collapsible Extended Filter Drawer (Scrolls off-screen cleanly)
            if (showFilters) {
                item(key = "discover_expanded_filters", span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
                            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Genre Filters
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.focusRestorer()
                        ) {
                            item {
                                Text(
                                    text = "Tür:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KeyifTvColors.TextSecondary,
                                    modifier = Modifier.padding(top = 12.dp, end = 4.dp)
                                )
                            }
                            if (selectedGenreId != null) {
                                item {
                                    TvFilterChipButton(
                                        label = "Temizle",
                                        selected = false,
                                        onClick = { selectedGenreId = null }
                                    )
                                }
                            }
                            items(allGenres, key = { it.first }) { (gid, gName) ->
                                TvFilterChipButton(
                                    label = gName,
                                    selected = selectedGenreId == gid,
                                    onClick = {
                                        selectedGenreId = if (selectedGenreId == gid) null else gid
                                    }
                                )
                            }
                        }

                        // Era, Rating, Votes & Language
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.focusRestorer()
                        ) {
                            item {
                                Text(
                                    text = "Dönem:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KeyifTvColors.TextSecondary,
                                    modifier = Modifier.padding(top = 12.dp, end = 4.dp)
                                )
                            }
                            items(DiscoverEraOption.entries) { era ->
                                TvFilterChipButton(
                                    label = era.labelTr,
                                    selected = eraOption == era,
                                    onClick = { eraOption = era }
                                )
                            }
                            item {
                                Text(
                                    text = "Puan:",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KeyifTvColors.TextSecondary,
                                    modifier = Modifier.padding(start = 6.dp, top = 12.dp, end = 4.dp)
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
                                    color = KeyifTvColors.TextSecondary,
                                    modifier = Modifier.padding(start = 6.dp, top = 12.dp, end = 4.dp)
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
                                    color = KeyifTvColors.TextSecondary,
                                    modifier = Modifier.padding(start = 6.dp, top = 12.dp, end = 4.dp)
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

                        // Multi-Person Filter + Search Modal Trigger
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.focusRestorer()
                        ) {
                            item {
                                KeyifTvOutlinedButton(
                                    onClick = { showPersonPickerModal = true },
                                    borderColor = KeyifTvColors.PrimaryAmber,
                                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PersonSearch,
                                        contentDescription = null,
                                        tint = KeyifTvColors.PrimaryAmber,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Kişi Ara",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(start = 6.dp)
                                    )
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
                    }
                }
            }

            // 4. Results Grid (Strictly capped at <= 25 items per page) or Empty State
            if (evaluation.pageItems.isEmpty() && !isEvaluating) {
                item(key = "discover_empty_state", span = { GridItemSpan(maxLineSpan) }) {
                    val isColdEmpty = !hasTmdbKey && snapshot.catalog.isEmpty()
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
                            text = when {
                                isColdEmpty -> "Yerel katalog boş · TMDB bağlantısı bekleniyor"
                                minAffinity > 0 -> "%$minAffinity+ uyum eşiğine uygun yapım bulunamadı"
                                else -> "Seçili filtrelere uygun yapım bulunamadı"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = KeyifTvColors.TextPrimary
                        )
                        val detailText = when {
                            isColdEmpty ->
                                "Canlı film, dizi ve kişi keşfi için Ayarlar ekranından TMDB API anahtarınızı ekleyin."
                            evaluation.belowThresholdCount > 0 ->
                                "${evaluation.belowThresholdCount} aday yapım %$minAffinity eşiğinin altında kaldığı için gizlendi (en yüksek uyum: %${evaluation.peakBelowThresholdPercent})."
                            selectedPeople.size > 1 && peopleMode == PeopleFilterMode.AND ->
                                "Seçili kişilerin tümünün birlikte çalıştığı yapım bulunamadı. Herhangi Biri (VEYA) moduna geçebilirsiniz."
                            else ->
                                "Tür, dönem, puan veya kişi filtrelerini esneterek sonuçları genişletebilirsiniz."
                        }
                        Text(
                            text = detailText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (isColdEmpty) {
                                KeyifTvButton(
                                    onClick = onOpenSettings,
                                    containerColor = KeyifTvColors.PrimaryAmber,
                                    contentColor = Color(0xFF0B0E14)
                                ) {
                                    Text("Ayarlar'a Git")
                                }
                            } else {
                                if (selectedPeople.size > 1 && peopleMode == PeopleFilterMode.AND) {
                                    KeyifTvButton(
                                        onClick = { peopleMode = PeopleFilterMode.OR },
                                        containerColor = KeyifTvColors.PrimaryAmber,
                                        contentColor = Color(0xFF0B0E14)
                                    ) {
                                        Text("Herhangi Biri (VEYA) Moduna Geç")
                                    }
                                }
                                KeyifTvButton(
                                    onClick = {
                                        selectedType = null
                                        selectedGenreId = null
                                        selectedPeople = emptySet()
                                        customSelectedPeople = emptyMap()
                                        eraOption = DiscoverEraOption.ALL
                                        minRating = 0f
                                        minVotes = 0
                                        languageCode = null
                                        onlyUnwatched = true
                                    }
                                ) {
                                    Text("Tüm Filtreleri Sıfırla")
                                }
                            }
                        }
                    }
                }
            } else {
                items(
                    items = evaluation.pageItems,
                    key = { it.media.mediaKey },
                    contentType = { "discover_poster_card" }
                ) { ranked ->
                    val creditHint = remember(ranked.media.mediaKey, ranked.matchedCredits) {
                        ranked.matchedCredits
                            .takeIf { it.isNotEmpty() }
                            ?.joinToString(", ") { "${it.name} (${it.roleLabel})" }
                    }
                    TvPosterCard(
                        media = ranked.media,
                        affinityPercent = ranked.tasteMatchPercent,
                        subtitleOverride = creditHint,
                        onClick = { onOpenMedia(ranked.media.id, ranked.media.mediaType) },
                        cardWidth = TvCardSizing.PosterWidth
                    )
                }

                // 5. Bottom Pagination Bar ("Sonraki 25 İçeriği Aç" + Auto TMDB Fetch)
                if (evaluation.pageItems.isNotEmpty() && (currentPage > 1 || evaluation.hasNextLocalPage || hasTmdbKey)) {
                    item(key = "discover_pagination_bar", span = { GridItemSpan(maxLineSpan) }) {
                        val pageStartNum = (currentPage - 1) * DiscoverRanker.DEFAULT_PAGE_SIZE + 1
                        val pageEndNum = pageStartNum + evaluation.pageItems.size - 1
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
                                .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (currentPage > 1) {
                                        KeyifTvOutlinedButton(
                                            enabled = !isFetchingLive,
                                            onClick = {
                                                endOfTmdbNotice = null
                                                currentPage = (currentPage - 1).coerceAtLeast(1)
                                                scope.launch { gridState.scrollToItem(0) }
                                            },
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                            modifier = Modifier.testTag("discover_prev_page")
                                        ) {
                                            Text(
                                                text = "Önceki 25",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "Sayfa $currentPage · $pageStartNum–$pageEndNum arası gösteriliyor",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = KeyifTvColors.TextPrimary
                                        )
                                        val subInfo = buildString {
                                            append("Sayfa başı maks. ${DiscoverRanker.DEFAULT_PAGE_SIZE} içerik")
                                            if (evaluation.totalMatchedCount > evaluation.pageItems.size) {
                                                append(" · Yerel eşleşen: ${evaluation.totalMatchedCount}")
                                            }
                                        }
                                        Text(
                                            text = subInfo,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = KeyifTvColors.TextSecondary
                                        )
                                    }
                                }

                                if (evaluation.hasNextLocalPage || hasTmdbKey) {
                                    val nextPage = currentPage + 1
                                    KeyifTvButton(
                                        enabled = !isFetchingLive,
                                        onClick = {
                                            scope.launch {
                                                endOfTmdbNotice = null
                                                val neededFullCount = nextPage * DiscoverRanker.DEFAULT_PAGE_SIZE
                                                if (!hasTmdbKey || evaluation.totalMatchedCount >= neededFullCount) {
                                                    if (evaluation.hasNextLocalPage) {
                                                        currentPage = nextPage
                                                        gridState.scrollToItem(0)
                                                    }
                                                    return@launch
                                                }

                                                isFetchingLive = true
                                                var latestSnapshot = snapshot
                                                var latestMatchedCount = evaluation.totalMatchedCount
                                                var attempts = 0

                                                while (attempts < 2 && latestMatchedCount < neededFullCount) {
                                                    attempts++
                                                    val apiPageToFetch = tmdbFetchedPage + 1
                                                    val prevCatalog = latestSnapshot.catalog
                                                    val fetchResult = repository.fetchLiveDiscover(
                                                        filter = filterState,
                                                        page = apiPageToFetch
                                                    )
                                                    tmdbFetchedPage = apiPageToFetch
                                                    val fetchedCount = fetchResult.getOrDefault(0)
                                                    if (fetchedCount <= 0) break

                                                    latestSnapshot = withTimeoutOrNull(1_500L) {
                                                        repository.engineSnapshot.first { it.catalog !== prevCatalog }
                                                    } ?: repository.engineSnapshot.value

                                                    val reEvaluated = withContext(Dispatchers.Default) {
                                                        repository.evaluateDiscover(
                                                            snapshot = latestSnapshot,
                                                            filter = filterState
                                                        )
                                                    }
                                                    latestMatchedCount = reEvaluated.items.size
                                                }

                                                isFetchingLive = false
                                                if (latestMatchedCount > (nextPage - 1) * DiscoverRanker.DEFAULT_PAGE_SIZE) {
                                                    currentPage = nextPage
                                                    gridState.scrollToItem(0)
                                                } else {
                                                    endOfTmdbNotice = "Seçili filtrelerle yeni TMDB yapımı bulunamadı. Filtreleri veya %$minAffinity uyum eşiğini esnetebilirsiniz."
                                                }
                                            }
                                        },
                                        modifier = Modifier.testTag("discover_next_page")
                                    ) {
                                        Text(
                                            text = if (isFetchingLive) {
                                                "TMDB'den Yükleniyor..."
                                            } else {
                                                "Sonraki 25 İçeriği Aç (Sayfa $nextPage)"
                                            },
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                }
                            }

                            if (!endOfTmdbNotice.isNullOrBlank()) {
                                Text(
                                    text = endOfTmdbNotice.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = KeyifTvColors.PrimaryAmber
                                )
                            }
                        }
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
                        .height(500.dp)
                        .background(KeyifTvColors.Surface, RoundedCornerShape(18.dp))
                        .border(1.dp, KeyifTvColors.PrimaryAmber, RoundedCornerShape(18.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                color = KeyifTvColors.TextPrimary
                            )
                            Text(
                                text = "Yönetmen, senarist veya oyuncu adıyla canlı TMDB araması yapın",
                                style = MaterialTheme.typography.bodyMedium,
                                color = KeyifTvColors.TextSecondary
                            )
                        }
                        KeyifTvOutlinedButton(onClick = { showPersonPickerModal = false }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Kapat",
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Kapat", modifier = Modifier.padding(start = 4.dp))
                        }
                    }

                    TvTextInputBox(
                        value = personQuery,
                        onValueChange = { personQuery = it },
                        placeholder = "Örn: Denis Villeneuve, Nuri Bilge Ceylan, Cillian Murphy...",
                        imeAction = ImeAction.Search,
                        onSubmit = {
                            val q = personQuery.trim()
                            if (q.length >= 2) {
                                scope.launch {
                                    isSearchingPeople = true
                                    personResults = repository.searchPeopleLive(q)
                                    isSearchingPeople = false
                                }
                            }
                        }
                    )

                    if (isSearchingPeople) {
                        Text(
                            text = "TMDB üzerinde kişi aranıyor...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.PrimaryAmber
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
                                    .background(KeyifTvColors.Background, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = person.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = KeyifTvColors.TextPrimary
                                    )
                                    Text(
                                        text = person.knownForDepartment,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = KeyifTvColors.TextSecondary
                                    )
                                }
                                KeyifTvButton(
                                    onClick = {
                                        if (isSelected) {
                                            selectedPeople = selectedPeople - person.id
                                            customSelectedPeople = customSelectedPeople - person.id
                                        } else {
                                            customSelectedPeople = customSelectedPeople + (person.id to person)
                                            selectedPeople = (selectedPeople + person.id).take(4).toSet()
                                        }
                                    },
                                    containerColor = if (isSelected) KeyifTvColors.PrimaryAmber else KeyifTvColors.SurfaceFocused,
                                    contentColor = if (isSelected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary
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
    KeyifTvFilterChip(
        selected = selected,
        onClick = onClick
    ) {
        Text(
            text = label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
