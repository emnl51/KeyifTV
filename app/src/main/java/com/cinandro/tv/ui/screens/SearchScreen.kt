@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.PersonItem
import com.cinandro.tv.domain.model.PersonRole
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroCard
import com.cinandro.tv.ui.components.TvPersonCard
import com.cinandro.tv.ui.components.TvPosterCard
import com.cinandro.tv.ui.components.TvTextInputBox
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import kotlinx.coroutines.delay

private val TV_KEYBOARD_ROWS = listOf(
    listOf("A", "B", "C", "Ç", "D", "E", "F"),
    listOf("G", "Ğ", "H", "I", "İ", "J", "K"),
    listOf("L", "M", "N", "O", "Ö", "P", "R"),
    listOf("S", "Ş", "T", "U", "Ü", "V", "Y"),
    listOf("Z", "0", "1", "2", "3", "4", "5"),
    listOf("6", "7", "8", "9", " ", "SİL", "TEMİZLE")
)

@Composable
fun SearchScreen(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    onOpenMedia: (Int, MediaType) -> Unit,
    onOpenPerson: (Int) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var activeTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Yapımlar, 1 = Kişiler
    var mediaResults by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var personResults by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }

    val enabledPluginCount = remember(snapshot.installedPlugins, snapshot.pluginSettings.safeModeEnabled) {
        snapshot.installedPlugins.count {
            it.isEnabled && (it.isBundled || !snapshot.pluginSettings.safeModeEnabled)
        }
    }

    LaunchedEffect(
        query,
        snapshot.catalog.size,
        snapshot.allPeople.size,
        snapshot.preferences.tmdbApiKey,
        enabledPluginCount
    ) {
        if (query.isBlank()) {
            isSearching = false
            mediaResults = snapshot.catalog.map { it.media }.take(18)
            personResults = snapshot.allPeople.take(18)
        } else {
            delay(280)
            isSearching = true
            val (m, p) = repository.searchUnified(query)
            mediaResults = m
            personResults = p
            isSearching = false
        }
    }

    val affinityByPersonId = remember(snapshot.profile) {
        snapshot.profile?.allPeopleScores?.associateBy { it.id }.orEmpty()
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background)
            .padding(
                horizontal = TvOverscan.Horizontal,
                vertical = TvOverscan.Vertical
            ),
        horizontalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        // Left Column: Integrated D-Pad On-Screen Keyboard
        Column(
            modifier = Modifier
                .weight(0.36f)
                .fillMaxHeight()
                .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "TMDB & Eklenti Arama",
                style = MaterialTheme.typography.titleLarge,
                color = CinandroColors.TextPrimary
            )
            Text(
                text = if (enabledPluginCount > 0) {
                    "$enabledPluginCount etkin eklenti paralel aramaya dahil"
                } else {
                    "Etkin eklenti yok · Yalnızca TMDB ve yerel katalog"
                },
                style = MaterialTheme.typography.labelMedium,
                color = CinandroColors.TextSecondary
            )

            TvTextInputBox(
                value = query,
                onValueChange = { query = it },
                placeholder = "Film, dizi veya sanatçı adı...",
                imeAction = ImeAction.Search
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Nolan", "Dune", "Severance").forEach { preset ->
                    CinandroButton(
                        onClick = { query = preset },
                        containerColor = CinandroColors.Background,
                        contentColor = CinandroColors.TextSecondary,
                        focusedContainerColor = CinandroColors.PrimaryAmber,
                        focusedContentColor = Color(0xFF0B0E14),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(preset, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TV_KEYBOARD_ROWS.forEach { rowKeys ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowKeys.forEach { keyLabel ->
                            val isAction = keyLabel == "SİL" || keyLabel == "TEMİZLE" || keyLabel == " "
                            val display = if (keyLabel == " ") "BOŞLUK" else keyLabel
                            CinandroCard(
                                onClick = {
                                    query = when (keyLabel) {
                                        "SİL" -> query.dropLast(1)
                                        "TEMİZLE" -> ""
                                        else -> query + keyLabel.lowercase()
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                focusedScale = 1.07f,
                                containerColor = if (isAction) Color(0xFF1E2636) else CinandroColors.Background,
                                focusedContainerColor = CinandroColors.PrimaryAmber,
                                contentColor = CinandroColors.TextPrimary,
                                focusedContentColor = Color(0xFF0B0E14),
                                modifier = Modifier
                                    .weight(if (keyLabel == "TEMİZLE") 1.5f else 1f)
                                    .height(42.dp)
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = display,
                                        style = MaterialTheme.typography.labelMedium,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right Column: Live Results Split Into Yapımlar & Kişiler
        Column(
            modifier = Modifier
                .weight(0.64f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CinandroButton(
                    onClick = { activeTab = 0 },
                    containerColor = if (activeTab == 0) CinandroColors.PrimaryAmber else CinandroColors.Surface,
                    contentColor = if (activeTab == 0) Color(0xFF0B0E14) else CinandroColors.TextSecondary,
                    focusedContainerColor = Color(0xFFFBBF24),
                    focusedContentColor = Color(0xFF0B0E14)
                ) {
                    Text("Yapımlar (${mediaResults.size})")
                }
                CinandroButton(
                    onClick = { activeTab = 1 },
                    containerColor = if (activeTab == 1) CinandroColors.PrimaryAmber else CinandroColors.Surface,
                    contentColor = if (activeTab == 1) Color(0xFF0B0E14) else CinandroColors.TextSecondary,
                    focusedContainerColor = Color(0xFFFBBF24),
                    focusedContentColor = Color(0xFF0B0E14)
                ) {
                    Text("Kişiler & Künye (${personResults.size})")
                }
                if (isSearching) {
                    Text(
                        text = "TMDB & eklentiler aranıyor...",
                        style = MaterialTheme.typography.labelMedium,
                        color = CinandroColors.PrimaryAmber
                    )
                }
            }

            if (activeTab == 0) {
                if (mediaResults.isEmpty() && !isSearching) {
                    SearchEmptyState(query = query, onClear = { query = "" })
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 155.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRestorer()
                    ) {
                        items(mediaResults, key = { it.mediaKey }) { item ->
                            val inter = snapshot.interactionsByKey[item.mediaKey]
                            TvPosterCard(
                                media = item,
                                isWatched = inter?.isWatched == true,
                                inWatchlist = inter?.inWatchlist == true,
                                onClick = { onOpenMedia(item.id, item.mediaType) },
                                cardWidth = 165.dp
                            )
                        }
                    }
                }
            } else {
                if (personResults.isEmpty() && !isSearching) {
                    SearchEmptyState(query = query, onClear = { query = "" })
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 210.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRestorer()
                    ) {
                        items(personResults, key = { it.id }) { person ->
                            val aff = affinityByPersonId[person.id]
                            val role = aff?.primaryRole ?: PersonRole.fromJobOrDepartment(
                                person.knownForDepartment,
                                person.knownForDepartment,
                                isCast = person.knownForDepartment.equals("Acting", ignoreCase = true)
                            )
                            TvPersonCard(
                                id = person.id,
                                name = person.name,
                                role = role,
                                profilePath = person.profilePath,
                                affinityPercent = aff?.affinityPercent,
                                isFavorite = person.id in snapshot.favoritePersonIds,
                                watchedCount = aff?.watchedCount ?: 0,
                                onClick = { onOpenPerson(person.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchEmptyState(
    query: String,
    onClear: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "\"$query\" için eşleşen kayıt bulunamadı",
                style = MaterialTheme.typography.titleLarge,
                color = CinandroColors.TextPrimary
            )
            CinandroButton(onClick = onClear) {
                Text("Aramayı Temizle")
            }
        }
    }
}
