@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.DiscoveryMode
import com.cinandro.tv.domain.model.GenreCatalog
import com.cinandro.tv.domain.model.LocalDatabaseStats
import com.cinandro.tv.domain.model.PreferredEra
import com.cinandro.tv.domain.model.RecommendationPreset
import com.cinandro.tv.domain.model.UserPreferences
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroFilterChip
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.components.TvTextInputBox
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import kotlinx.coroutines.launch
import java.util.Locale

private val VOTE_COUNT_STEPS = listOf(0, 50, 100, 250, 500, 1000)

@Composable
fun SettingsScreen(
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository
) {
    val prefs = snapshot.preferences
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val tmdbAccountState = rememberTmdbAccountSettingsState()
    var apiKeyDraft by remember(prefs.tmdbApiKey) { mutableStateOf(prefs.tmdbApiKey) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isSyncing by remember { mutableStateOf(false) }
    var dbStats by remember { mutableStateOf<LocalDatabaseStats?>(null) }
    var repoInputDraft by remember { mutableStateOf("") }
    var isAddingRepo by remember { mutableStateOf(false) }
    var refreshingRepoId by remember { mutableStateOf<String?>(null) }
    var selectedRepoFilterId by remember { mutableStateOf<String?>(null) }
    var sourceSearchQuery by remember { mutableStateOf("") }
    var editingTemplateSourceId by remember { mutableStateOf<String?>(null) }
    var repoStatusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(
        snapshot.catalog.size,
        snapshot.interactions.size,
        snapshot.favorites.size,
        snapshot.episodeHistories.size
    ) {
        dbStats = repository.getLocalDatabaseStats()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(CinandroColors.Background),
        contentPadding = PaddingValues(
            horizontal = TvOverscan.Horizontal,
            vertical = TvOverscan.Vertical
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item(key = "settings_header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Ayarlar",
                    style = MaterialTheme.typography.headlineMedium,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = "TMDB hesap senkronizasyonu, öneri ön ayarları, kalite filtreleri, CloudStream kaynak repoları ve yerel veritabanı yönetimini düzenleyin",
                    style = MaterialTheme.typography.bodyLarge,
                    color = CinandroColors.TextSecondary
                )
            }
        }

        tmdbAccountSettingsItems(
            snapshot = snapshot,
            repository = repository,
            scope = scope,
            state = tmdbAccountState,
            onOpenConnectionSettings = {
                scope.launch {
                    val lastIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                    listState.animateScrollToItem(lastIndex)
                }
            }
        )

        // Recommendation Presets
        item(key = "recommendation_presets") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Öneri Motoru Ön Ayarları",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = "Tek tıkla öneri ağırlıklarını ve kalite eşiklerini kürasyon tarzınıza göre güncelleyin",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    RecommendationPreset.entries.forEach { preset ->
                        val isMatching = when (preset) {
                            RecommendationPreset.BALANCED -> prefs.directorWeight == 85 && prefs.discoveryMode == DiscoveryMode.BALANCED
                            RecommendationPreset.AUTEUR -> prefs.directorWeight == 100 && prefs.discoveryMode == DiscoveryMode.FOCUSED
                            RecommendationPreset.HIDDEN_GEMS -> prefs.discoveryMode == DiscoveryMode.ADVENTUROUS && prefs.minVoteCount <= 50
                            RecommendationPreset.ACCLAIMED -> prefs.minVoteAverage >= 7.4f && prefs.minVoteCount >= 400
                        }
                        CinandroFilterChip(
                            selected = isMatching,
                            containerColor = CinandroColors.Background,
                            onClick = {
                                scope.launch {
                                    repository.applyRecommendationPreset(preset)
                                    statusMessage = "\"${preset.labelTr}\" ön ayarı uygulandı: ${preset.descriptionTr}"
                                }
                            }
                        ) {
                            Text(preset.labelTr, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        item(key = "weights_and_threshold") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Künye Ağırlıkları & Keşfet Eşiği",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )

                TvStepperSettingRow(
                    title = "Yönetmen Ağırlığı",
                    subtitle = "Yönetmen bazlı künye puanlamasının önerilere etkisi",
                    valueText = "${prefs.directorWeight}",
                    onDecrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(directorWeight = (it.directorWeight - 5).coerceIn(20, 100))
                            }
                        }
                    },
                    onIncrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(directorWeight = (it.directorWeight + 5).coerceIn(20, 100))
                            }
                        }
                    }
                )

                TvStepperSettingRow(
                    title = "Senarist & Yaratıcı Ağırlığı",
                    subtitle = "Dizi showrunner ve senarist eşleşmelerinin gücü",
                    valueText = "${prefs.writerWeight}",
                    onDecrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(writerWeight = (it.writerWeight - 5).coerceIn(20, 100))
                            }
                        }
                    },
                    onIncrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(writerWeight = (it.writerWeight + 5).coerceIn(20, 100))
                            }
                        }
                    }
                )

                TvStepperSettingRow(
                    title = "Oyuncu Ağırlığı",
                    subtitle = "Başrol ve yan rol performans yakınlığı çarpanı",
                    valueText = "${prefs.actorWeight}",
                    onDecrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(actorWeight = (it.actorWeight - 5).coerceIn(20, 100))
                            }
                        }
                    },
                    onIncrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(actorWeight = (it.actorWeight + 5).coerceIn(20, 100))
                            }
                        }
                    }
                )

                TvStepperSettingRow(
                    title = "Tür & Atmosfer Ağırlığı",
                    subtitle = "Beğenilen film/dizi türlerinin ikincil ağırlığı",
                    valueText = "${prefs.genreWeight}",
                    onDecrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(genreWeight = (it.genreWeight - 5).coerceIn(20, 100))
                            }
                        }
                    },
                    onIncrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(genreWeight = (it.genreWeight + 5).coerceIn(20, 100))
                            }
                        }
                    }
                )

                TvStepperSettingRow(
                    title = "Negatif Ceza Katsayısı",
                    subtitle = "Düşük puan verilen yapımlardaki kişi/türlerin baskılanması",
                    valueText = "${prefs.negativePenaltyWeight}",
                    onDecrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(negativePenaltyWeight = (it.negativePenaltyWeight - 5).coerceIn(20, 100))
                            }
                        }
                    },
                    onIncrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(negativePenaltyWeight = (it.negativePenaltyWeight + 5).coerceIn(20, 100))
                            }
                        }
                    }
                )

                TvStepperSettingRow(
                    title = "Keşfet Minimum Uyum Eşiği",
                    subtitle = "Varsayılan %80 eşiği — Keşfet ekranında yalnızca bu oranın üstü listelenir",
                    valueText = "%${prefs.minDiscoverAffinityPercent}",
                    onDecrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(
                                    minDiscoverAffinityPercent = (it.minDiscoverAffinityPercent - 5).coerceIn(0, 95)
                                )
                            }
                        }
                    },
                    onIncrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(
                                    minDiscoverAffinityPercent = (it.minDiscoverAffinityPercent + 5).coerceIn(0, 95)
                                )
                            }
                        }
                    }
                )
            }
        }

        // Content & Quality Filters Section
        item(key = "content_and_quality_filters") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "İçerik & Kalite Filtreleri",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )

                TvStepperSettingRow(
                    title = "Minimum TMDB Puanı",
                    subtitle = "Kişisel önerilerde yalnızca bu TMDB puanı ve üzerindeki yapımlar yer alır",
                    valueText = String.format(Locale.US, "%.1f", prefs.minVoteAverage),
                    decrementLabel = "-0.5",
                    incrementLabel = "+0.5",
                    onDecrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(minVoteAverage = ((it.minVoteAverage - 0.5f).coerceIn(5.0f, 8.5f)))
                            }
                        }
                    },
                    onIncrement = {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(minVoteAverage = ((it.minVoteAverage + 0.5f).coerceIn(5.0f, 8.5f)))
                            }
                        }
                    }
                )

                TvStepperSettingRow(
                    title = "Minimum Oy Sayısı",
                    subtitle = "Çok az oylanmış yapımları öneri motorunun dışında tutar",
                    valueText = "${prefs.minVoteCount}+",
                    decrementLabel = "Azalt",
                    incrementLabel = "Artır",
                    onDecrement = {
                        val prev = VOTE_COUNT_STEPS.lastOrNull { it < prefs.minVoteCount } ?: VOTE_COUNT_STEPS.first()
                        scope.launch {
                            repository.updatePreferences { it.copy(minVoteCount = prev) }
                        }
                    },
                    onIncrement = {
                        val next = VOTE_COUNT_STEPS.firstOrNull { it > prefs.minVoteCount } ?: VOTE_COUNT_STEPS.last()
                        scope.launch {
                            repository.updatePreferences { it.copy(minVoteCount = next) }
                        }
                    }
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tercih Edilen Dönem Odağı",
                        style = MaterialTheme.typography.titleMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Row(
                        modifier = Modifier.focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PreferredEra.entries.forEach { era ->
                            CinandroFilterChip(
                                selected = prefs.preferredEra == era,
                                containerColor = CinandroColors.Background,
                                onClick = {
                                    scope.launch {
                                        repository.updatePreferences { it.copy(preferredEra = era) }
                                    }
                                }
                            ) {
                                Text(era.labelTr, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Anime İçerik Görünürlüğü",
                        style = MaterialTheme.typography.titleMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Row(
                        modifier = Modifier.focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CinandroFilterChip(
                            selected = prefs.showAnime,
                            containerColor = CinandroColors.Background,
                            onClick = {
                                scope.launch { repository.updatePreferences { it.copy(showAnime = true) } }
                            }
                        ) {
                            Text("Anime İçerikleri Göster", style = MaterialTheme.typography.bodyMedium)
                        }
                        CinandroFilterChip(
                            selected = !prefs.showAnime,
                            containerColor = CinandroColors.Background,
                            onClick = {
                                scope.launch { repository.updatePreferences { it.copy(showAnime = false) } }
                            }
                        ) {
                            Text("Anime İçerikleri Gizle", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Gizlenen Türler (${prefs.hiddenGenreIds.size} seçili)",
                        style = MaterialTheme.typography.titleMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = "Seçilen türler Ana Sayfa, Keşfet ve Künye önerilerinden hariç tutulur",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GenreCatalog.filterableGenres.chunked(4).forEach { rowGenres ->
                            Row(
                                modifier = Modifier.focusRestorer(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowGenres.forEach { (genreId, genreLabel) ->
                                    val isHidden = genreId in prefs.hiddenGenreIds
                                    CinandroFilterChip(
                                        selected = isHidden,
                                        containerColor = CinandroColors.Background,
                                        selectedContainerColor = CinandroColors.CrimsonAlert.copy(alpha = 0.25f),
                                        selectedContentColor = CinandroColors.CrimsonAlert,
                                        focusedSelectedContainerColor = CinandroColors.CrimsonAlert,
                                        focusedSelectedContentColor = Color.White,
                                        selectedBorderColor = CinandroColors.CrimsonAlert,
                                        onClick = {
                                            scope.launch {
                                                repository.updatePreferences { current ->
                                                    val next = if (genreId in current.hiddenGenreIds) {
                                                        current.hiddenGenreIds - genreId
                                                    } else {
                                                        current.hiddenGenreIds + genreId
                                                    }
                                                    current.copy(hiddenGenreIds = next)
                                                }
                                            }
                                        }
                                    ) {
                                        Text(
                                            text = if (isHidden) "Gizli: $genreLabel" else genreLabel,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "discovery_mode_section") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Keşif Çeşitliliği Modu (MMR)",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                Row(
                    modifier = Modifier.focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DiscoveryMode.entries.forEach { mode ->
                        val selected = prefs.discoveryMode == mode
                        CinandroFilterChip(
                            selected = selected,
                            containerColor = CinandroColors.Background,
                            onClick = {
                                scope.launch {
                                    repository.updatePreferences { it.copy(discoveryMode = mode) }
                                }
                            }
                        ) {
                            Text(mode.labelTr, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        // Local Database Summary Section
        item(key = "local_database_summary") {
            val stats = dbStats
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Yerel Veritabanı & Önbellek Özeti",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = "Cihaz üzerindeki Room önbelleği ve kişisel izleme verilerinizin güncel dökümü",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )

                val statItems = listOf(
                    "Katalog Yapımları" to (stats?.mediaCount ?: snapshot.catalog.size),
                    "Kayıtlı Kişiler" to (stats?.peopleCount ?: 0),
                    "Bölüm Geçmişi" to (stats?.episodeHistoryCount ?: snapshot.episodeHistories.size),
                    "Favori Kişiler" to (stats?.favoritePeopleCount ?: snapshot.favorites.size),
                    "İzlenen Yapımlar" to (stats?.watchedCount ?: snapshot.interactions.count { it.isWatched }),
                    "İzleme Listesi" to (stats?.watchlistCount ?: snapshot.interactions.count { it.inWatchlist })
                )

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    statItems.chunked(3).forEach { rowStats ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            rowStats.forEach { (label, count) ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CinandroColors.TextSecondary
                                    )
                                    Text(
                                        text = "$count",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = CinandroColors.PrimaryAmber
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        cloudStreamRepoSettingsItems(
            snapshot = snapshot,
            repository = repository,
            scope = scope,
            repoInputDraft = repoInputDraft,
            onRepoInputChange = { repoInputDraft = it },
            isAddingRepo = isAddingRepo,
            onSetAddingRepo = { isAddingRepo = it },
            refreshingRepoId = refreshingRepoId,
            onSetRefreshingRepoId = { refreshingRepoId = it },
            selectedRepoFilterId = selectedRepoFilterId,
            onSelectRepoFilterId = { selectedRepoFilterId = it },
            sourceSearchQuery = sourceSearchQuery,
            onSourceSearchQueryChange = { sourceSearchQuery = it },
            editingTemplateSourceId = editingTemplateSourceId,
            onSetEditingTemplateSourceId = { editingTemplateSourceId = it },
            repoStatusMessage = repoStatusMessage,
            onSetRepoStatusMessage = { repoStatusMessage = it }
        )

        item(key = "tmdb_ai_connection_settings") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "TMDB Bağlantı Ayarları",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = "Gerçek TMDB verileri (arama, keşfet, sezon/bölümler, takvim, kişi filmografisi ve inceleme kaynakları) için TMDB API anahtarınızı kaydedin.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )

                val saveAndSyncConnections: () -> Unit = {
                    if (!isSyncing) {
                        scope.launch {
                            repository.updatePreferences {
                                it.copy(
                                    tmdbApiKey = apiKeyDraft.trim()
                                )
                            }
                            if (apiKeyDraft.isNotBlank()) {
                                isSyncing = true
                                val res = repository.syncWithTmdbIfConfigured()
                                val accountSummary = repository.syncTmdbAccountData().getOrNull()
                                if (accountSummary != null) {
                                    tmdbAccountState.lastSyncSummary = accountSummary
                                }
                                isSyncing = false
                                dbStats = repository.getLocalDatabaseStats()
                                statusMessage = res.fold(
                                    onSuccess = { count ->
                                        if (accountSummary != null) {
                                            "Ayarlar kaydedildi, $count yapım önbelleğe alındı ve TMDB hesabınız eşitlendi."
                                        } else {
                                            "Ayarlar kaydedildi ve $count yapım TMDB'den önbelleğe alındı."
                                        }
                                    },
                                    onFailure = { err -> "Ayarlar kaydedildi; TMDB uyarısı: ${err.message}" }
                                )
                            } else {
                                statusMessage = "Bağlantı ayarları kaydedildi."
                            }
                        }
                    }
                }

                SettingsInputField(
                    label = "TMDB v3 API Anahtarı",
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    placeholder = "TMDB v3 API Key...",
                    imeAction = ImeAction.Done,
                    onSubmit = saveAndSyncConnections
                )

                Row(
                    modifier = Modifier.focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CinandroButton(
                        enabled = !isSyncing,
                        onClick = saveAndSyncConnections
                    ) {
                        Text(if (isSyncing) "Senkronize Ediliyor..." else "Ayarları Kaydet ve Senkronize Et")
                    }

                    CinandroOutlinedButton(
                        onClick = {
                            scope.launch {
                                repository.updatePreferences { current ->
                                    UserPreferences(
                                        tmdbApiKey = apiKeyDraft.trim(),
                                        tmdbSessionId = current.tmdbSessionId,
                                        tmdbAccountId = current.tmdbAccountId,
                                        tmdbUsername = current.tmdbUsername,
                                        tmdbAvatarPath = current.tmdbAvatarPath
                                    )
                                }
                                statusMessage = "Ağırlıklar, kalite eşikleri ve içerik filtreleri varsayılana döndürüldü."
                            }
                        }
                    ) {
                        Text("Varsayılan Ayarlar")
                    }

                    CinandroOutlinedButton(
                        onClick = {
                            scope.launch {
                                repository.resetLocalDatabase()
                                dbStats = repository.getLocalDatabaseStats()
                                statusMessage = "Yerel izleme geçmişi, favoriler ve etkileşimler temizlendi."
                            }
                        },
                        borderColor = CinandroColors.CrimsonAlert.copy(alpha = 0.6f),
                        focusedBorderColor = CinandroColors.CrimsonAlert
                    ) {
                        Text("Yerel Verileri Sıfırla")
                    }
                }

                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = CinandroColors.PrimaryAmber
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    imeAction: ImeAction = ImeAction.Next,
    onSubmit: (() -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = CinandroColors.TextSecondary
        )
        TvTextInputBox(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            imeAction = imeAction,
            onSubmit = onSubmit
        )
    }
}

@Composable
private fun TvStepperSettingRow(
    title: String,
    subtitle: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decrementLabel: String = "-5",
    incrementLabel: String = "+5"
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CinandroColors.Background, RoundedCornerShape(12.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = CinandroColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = CinandroColors.TextSecondary
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CinandroOutlinedButton(
                onClick = onDecrement,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(decrementLabel, style = MaterialTheme.typography.titleMedium)
            }

            Text(
                text = valueText,
                style = MaterialTheme.typography.titleLarge,
                color = CinandroColors.PrimaryAmber
            )

            CinandroOutlinedButton(
                onClick = onIncrement,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(incrementLabel, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
