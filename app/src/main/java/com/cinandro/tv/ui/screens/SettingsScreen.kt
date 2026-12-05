@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.FilterChip
import androidx.tv.material3.FilterChipDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.DiscoveryMode
import com.cinandro.tv.domain.model.GenreCatalog
import com.cinandro.tv.domain.model.LocalDatabaseStats
import com.cinandro.tv.domain.model.PreferredEra
import com.cinandro.tv.domain.model.RecommendationPreset
import com.cinandro.tv.domain.model.UserPreferences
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
    var apiKeyDraft by remember(prefs.tmdbApiKey) { mutableStateOf(prefs.tmdbApiKey) }
    var supabaseUrlDraft by remember(prefs.supabaseUrl) { mutableStateOf(prefs.supabaseUrl) }
    var supabaseAnonKeyDraft by remember(prefs.supabaseAnonKey) { mutableStateOf(prefs.supabaseAnonKey) }
    var cinandroApiUrlDraft by remember(prefs.cinandroApiBaseUrl) { mutableStateOf(prefs.cinandroApiBaseUrl) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isSyncing by remember { mutableStateOf(false) }
    var dbStats by remember { mutableStateOf<LocalDatabaseStats?>(null) }

    LaunchedEffect(
        snapshot.catalog.size,
        snapshot.interactions.size,
        snapshot.favorites.size,
        snapshot.episodeHistory.size
    ) {
        dbStats = repository.getLocalDatabaseStats()
    }

    val chipBorder = FilterChipDefaults.border(
        border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
        focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber)),
        selectedBorder = Border(BorderStroke(1.5.dp, CinandroColors.PrimaryAmber))
    )
    val chipColors = FilterChipDefaults.colors(
        containerColor = CinandroColors.Background,
        contentColor = CinandroColors.TextSecondary,
        focusedContainerColor = CinandroColors.SurfaceFocused,
        focusedContentColor = CinandroColors.TextPrimary,
        selectedContainerColor = CinandroColors.PrimaryAmber,
        selectedContentColor = Color(0xFF0B0E14),
        focusedSelectedContainerColor = Color(0xFFFBBF24),
        focusedSelectedContentColor = Color(0xFF0B0E14)
    )

    LazyColumn(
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
                    text = "Öneri Motoru & TV Ayarları",
                    style = MaterialTheme.typography.headlineMedium,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = "Öneri ön ayarlarını, kalite ve içerik filtrelerini, TMDB API ile Supabase/AI bağlantılarını düzenleyin",
                    style = MaterialTheme.typography.bodyLarge,
                    color = CinandroColors.TextSecondary
                )
            }
        }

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
                        FilterChip(
                            selected = isMatching,
                            onClick = {
                                scope.launch {
                                    repository.applyRecommendationPreset(preset)
                                    statusMessage = "\"${preset.labelTr}\" ön ayarı uygulandı: ${preset.descriptionTr}"
                                }
                            },
                            border = chipBorder,
                            colors = chipColors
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
                            FilterChip(
                                selected = prefs.preferredEra == era,
                                onClick = {
                                    scope.launch {
                                        repository.updatePreferences { it.copy(preferredEra = era) }
                                    }
                                },
                                border = chipBorder,
                                colors = chipColors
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
                        FilterChip(
                            selected = prefs.showAnime,
                            onClick = {
                                scope.launch { repository.updatePreferences { it.copy(showAnime = true) } }
                            },
                            border = chipBorder,
                            colors = chipColors
                        ) {
                            Text("Anime İçerikleri Göster", style = MaterialTheme.typography.bodyMedium)
                        }
                        FilterChip(
                            selected = !prefs.showAnime,
                            onClick = {
                                scope.launch { repository.updatePreferences { it.copy(showAnime = false) } }
                            },
                            border = chipBorder,
                            colors = chipColors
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
                                    FilterChip(
                                        selected = isHidden,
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
                                        },
                                        border = chipBorder,
                                        colors = FilterChipDefaults.colors(
                                            containerColor = CinandroColors.Background,
                                            contentColor = CinandroColors.TextSecondary,
                                            focusedContainerColor = CinandroColors.SurfaceFocused,
                                            focusedContentColor = CinandroColors.TextPrimary,
                                            selectedContainerColor = CinandroColors.CrimsonAlert.copy(alpha = 0.25f),
                                            selectedContentColor = CinandroColors.CrimsonAlert,
                                            focusedSelectedContainerColor = CinandroColors.CrimsonAlert,
                                            focusedSelectedContentColor = Color.White
                                        )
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
                        FilterChip(
                            selected = selected,
                            onClick = {
                                scope.launch {
                                    repository.updatePreferences { it.copy(discoveryMode = mode) }
                                }
                            },
                            border = chipBorder,
                            colors = chipColors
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
                    "Bölüm Geçmişi" to (stats?.episodeHistoryCount ?: snapshot.episodeHistory.size),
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

        item(key = "tmdb_supabase_ai_sync") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "TMDB, Supabase & AI Sunucu Bağlantıları",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = "Gerçek TMDB verileri (arama, keşfet, sezon/bölümler, takvim, kişi filmografisi), Supabase bulut senkronizasyonu, Rotten Tomatoes ve Cinandro AI özeti için bağlantı ayarlarınızı kaydedin.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )

                SettingsInputField(
                    label = "TMDB v3 API Anahtarı",
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    placeholder = "TMDB v3 API Key..."
                )

                SettingsInputField(
                    label = "Supabase Proje URL",
                    value = supabaseUrlDraft,
                    onValueChange = { supabaseUrlDraft = it },
                    placeholder = "https://xxxxx.supabase.co"
                )

                SettingsInputField(
                    label = "Supabase Anon Key",
                    value = supabaseAnonKeyDraft,
                    onValueChange = { supabaseAnonKeyDraft = it },
                    placeholder = "eyJ..."
                )

                SettingsInputField(
                    label = "Cinandro Sunucu URL (AI Özet, Sinefil DNA & Rotten Tomatoes İçin)",
                    value = cinandroApiUrlDraft,
                    onValueChange = { cinandroApiUrlDraft = it },
                    placeholder = "https://cinandro-sunucu-adresiniz.com"
                )

                Row(
                    modifier = Modifier.focusRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        enabled = !isSyncing,
                        onClick = {
                            scope.launch {
                                repository.updatePreferences {
                                    it.copy(
                                        tmdbApiKey = apiKeyDraft.trim(),
                                        supabaseUrl = supabaseUrlDraft.trim().trimEnd('/'),
                                        supabaseAnonKey = supabaseAnonKeyDraft.trim(),
                                        cinandroApiBaseUrl = cinandroApiUrlDraft.trim().trimEnd('/')
                                    )
                                }
                                if (apiKeyDraft.isNotBlank()) {
                                    isSyncing = true
                                    val res = repository.syncWithTmdbIfConfigured()
                                    isSyncing = false
                                    dbStats = repository.getLocalDatabaseStats()
                                    statusMessage = res.fold(
                                        onSuccess = { count -> "Ayarlar kaydedildi ve $count yapım TMDB'den önbelleğe alındı." },
                                        onFailure = { err -> "Ayarlar kaydedildi; TMDB uyarısı: ${err.message}" }
                                    )
                                } else {
                                    statusMessage = "Bağlantı ayarları kaydedildi."
                                }
                            }
                        },
                        colors = ButtonDefaults.colors(
                            containerColor = CinandroColors.PrimaryAmber,
                            contentColor = Color(0xFF0B0E14),
                            focusedContainerColor = Color(0xFFFBBF24),
                            focusedContentColor = Color(0xFF0B0E14)
                        )
                    ) {
                        Text(if (isSyncing) "Senkronize Ediliyor..." else "Ayarları Kaydet ve Senkronize Et")
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                repository.updatePreferences { current ->
                                    UserPreferences(
                                        tmdbApiKey = apiKeyDraft.trim(),
                                        supabaseUrl = supabaseUrlDraft.trim().trimEnd('/'),
                                        supabaseAnonKey = supabaseAnonKeyDraft.trim(),
                                        cinandroApiBaseUrl = cinandroApiUrlDraft.trim().trimEnd('/'),
                                        tmdbSessionId = current.tmdbSessionId,
                                        tmdbAccountId = current.tmdbAccountId,
                                        tmdbUsername = current.tmdbUsername,
                                        tmdbAvatarPath = current.tmdbAvatarPath
                                    )
                                }
                                statusMessage = "Ağırlıklar, kalite eşikleri ve içerik filtreleri varsayılana döndürüldü."
                            }
                        },
                        border = OutlinedButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                            focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                        )
                    ) {
                        Text("Varsayılan Ayarlar")
                    }

                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                repository.resetAndReseedDatabase()
                                dbStats = repository.getLocalDatabaseStats()
                                statusMessage = "Yerel izleme geçmişi, favoriler ve başlangıç kataloğu yenilendi."
                            }
                        },
                        border = OutlinedButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, CinandroColors.CrimsonAlert.copy(alpha = 0.6f))),
                            focusedBorder = Border(BorderStroke(2.dp, CinandroColors.CrimsonAlert))
                        )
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
    placeholder: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = CinandroColors.TextSecondary
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CinandroColors.Background, RoundedCornerShape(10.dp))
                .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = CinandroColors.TextMuted
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = CinandroColors.TextPrimary
                ),
                cursorBrush = SolidColor(CinandroColors.PrimaryAmber),
                modifier = Modifier.fillMaxWidth()
            )
        }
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
            OutlinedButton(
                onClick = onDecrement,
                border = OutlinedButtonDefaults.border(
                    border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                    focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(decrementLabel, style = MaterialTheme.typography.titleMedium)
            }

            Text(
                text = valueText,
                style = MaterialTheme.typography.titleLarge,
                color = CinandroColors.PrimaryAmber
            )

            OutlinedButton(
                onClick = onIncrement,
                border = OutlinedButtonDefaults.border(
                    border = Border(BorderStroke(1.dp, CinandroColors.HairlineBorder)),
                    focusedBorder = Border(BorderStroke(2.dp, CinandroColors.PrimaryAmber))
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(incrementLabel, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
