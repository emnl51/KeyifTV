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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.DiscoveryMode
import com.cinandro.tv.domain.model.GenreCatalog
import com.cinandro.tv.domain.model.PreferredEra
import com.cinandro.tv.domain.model.RecommendationPreset
import com.cinandro.tv.domain.model.UserPreferences
import com.cinandro.tv.ui.components.CinandroFilterChip
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.theme.CinandroColors
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val VOTE_COUNT_STEPS = listOf(0, 50, 100, 250, 500, 1000)

fun LazyListScope.recommendationSettingsItems(
    prefs: UserPreferences,
    repository: CinandroRepository,
    scope: CoroutineScope,
    presetStatusMessage: String?,
    onSetPresetStatusMessage: (String?) -> Unit
) {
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
                        modifier = Modifier.testTag("preset_${preset.name.lowercase(Locale.ROOT)}"),
                        onClick = {
                            scope.launch {
                                repository.applyRecommendationPreset(preset)
                                onSetPresetStatusMessage("\"${preset.labelTr}\" ön ayarı uygulandı: ${preset.descriptionTr}")
                            }
                        }
                    ) {
                        Text(preset.labelTr, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (!presetStatusMessage.isNullOrBlank()) {
                Text(
                    text = presetStatusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.PrimaryAmber
                )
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
                        modifier = Modifier.testTag("discovery_mode_${mode.name.lowercase(Locale.ROOT)}"),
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
}

fun LazyListScope.filterSettingsItems(
    prefs: UserPreferences,
    allGenres: List<Pair<Int, String>>,
    repository: CinandroRepository,
    scope: CoroutineScope
) {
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
                        modifier = Modifier.testTag("show_anime_chip"),
                        onClick = {
                            scope.launch { repository.updatePreferences { it.copy(showAnime = true) } }
                        }
                    ) {
                        Text("Anime İçerikleri Göster", style = MaterialTheme.typography.bodyMedium)
                    }
                    CinandroFilterChip(
                        selected = !prefs.showAnime,
                        containerColor = CinandroColors.Background,
                        modifier = Modifier.testTag("hide_anime_chip"),
                        onClick = {
                            scope.launch { repository.updatePreferences { it.copy(showAnime = false) } }
                        }
                    ) {
                        Text("Anime İçerikleri Gizle", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Gizlenen Türler (${prefs.hiddenGenreIds.size} seçili · ${allGenres.size} TMDB türü)",
                            style = MaterialTheme.typography.titleMedium,
                            color = CinandroColors.TextPrimary
                        )
                        Text(
                            text = "Seçilen türler Ana Sayfa, Keşfet ve Künye önerilerinden hariç tutulur",
                            style = MaterialTheme.typography.bodyMedium,
                            color = CinandroColors.TextSecondary
                        )
                    }
                    if (prefs.hiddenGenreIds.isNotEmpty()) {
                        CinandroOutlinedButton(
                            onClick = {
                                scope.launch {
                                    repository.updatePreferences { it.copy(hiddenGenreIds = emptySet()) }
                                }
                            },
                            borderColor = CinandroColors.CrimsonAlert.copy(alpha = 0.65f),
                            focusedBorderColor = CinandroColors.CrimsonAlert,
                            modifier = Modifier.testTag("clear_hidden_genres_button")
                        ) {
                            Text("Tümünü Temizle", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    allGenres.chunked(4).forEach { rowGenres ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRestorer(),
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
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("hidden_genre_$genreId"),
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
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            repeat(4 - rowGenres.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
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
