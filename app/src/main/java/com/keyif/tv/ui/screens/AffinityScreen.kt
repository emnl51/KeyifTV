@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.CinephilePersona
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.TvHorizontalShelf
import com.keyif.tv.ui.components.TvPersonCard
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvOverscan
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun AffinityScreen(
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
    onOpenPerson: (Int) -> Unit
) {
    val profile = snapshot.profile
    val analytics = profile?.analytics
    val scope = rememberCoroutineScope()

    if (profile == null || analytics == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KeyifTvColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Künye ve zevk profili hesaplanıyor...",
                style = MaterialTheme.typography.titleLarge,
                color = KeyifTvColors.TextSecondary
            )
        }
        return
    }

    var persona by remember { mutableStateOf<CinephilePersona?>(null) }
    var personaError by remember { mutableStateOf<String?>(null) }
    var isPersonaLoading by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(
        analytics.totalWatchedCount,
        analytics.ratedCount,
        profile.personalAffinityPeople.size,
        refreshNonce
    ) {
        isPersonaLoading = true
        personaError = null
        repository.loadCinephilePersona(
            snapshot = snapshot,
            forceRefresh = refreshNonce > 0
        )
            .onSuccess { generated ->
                persona = generated
                personaError = null
            }
            .onFailure { err ->
                personaError = err.message ?: "Sinefil DNA analizi alınamadı."
            }
        isPersonaLoading = false
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(KeyifTvColors.Background),
        contentPadding = PaddingValues(bottom = TvOverscan.Vertical * 2),
        verticalArrangement = Arrangement.spacedBy(TvOverscan.SectionGap)
    ) {
        item(key = "affinity_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = TvOverscan.Horizontal,
                        end = TvOverscan.Horizontal,
                        top = TvOverscan.Vertical
                    ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Künye & Zevk Profilim",
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextPrimary
                    )
                    Text(
                        text = "${analytics.roleInfluence.dominantAxisLabel} · İzleme listesi kişisel istatistiklerden ayrıdır",
                        style = MaterialTheme.typography.bodyMedium,
                        color = KeyifTvColors.TextSecondary,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }

                // 4 Primary Telemetry-Free Personal Stats Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    AffinityStatCard(
                        title = "İzlenen Yapım",
                        value = "${analytics.totalWatchedCount}",
                        subtitle = "${analytics.ratedCount} puanlı yapım",
                        modifier = Modifier.weight(1f)
                    )
                    AffinityStatCard(
                        title = "Ortalama Puanın",
                        value = analytics.averageRating?.let {
                            String.format(Locale.US, "%.1f / 10", it)
                        } ?: "—",
                        subtitle = "Derecelendirme ortalaması",
                        modifier = Modifier.weight(1f)
                    )
                    AffinityStatCard(
                        title = "Toplam İzleme",
                        value = "${analytics.totalWatchHours} sa",
                        subtitle = "Tahmini sinema süresi",
                        modifier = Modifier.weight(1f)
                    )
                    AffinityStatCard(
                        title = "İzleme Listesi",
                        value = "${analytics.watchlistCount}",
                        subtitle = "Tat profilinden izole",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "ai_cinephile_dna_card") {
            AiCinephileDnaCard(
                persona = persona,
                errorMessage = personaError,
                isLoading = isPersonaLoading,
                onRefresh = {
                    scope.launch {
                        refreshNonce++
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal)
            )
        }

        item(key = "role_and_genre_breakdown") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvOverscan.Horizontal),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Role Influence Panel
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Künye Etkisi Dağılımı",
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextPrimary
                    )
                    Text(
                        text = analytics.roleInfluence.dominantAxisLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.PrimaryAmber
                    )
                    AffinityProgressRow(
                        label = "Yönetmen Etkisi",
                        percent = analytics.roleInfluence.directorPercent,
                        barColor = KeyifTvColors.PrimaryAmber
                    )
                    AffinityProgressRow(
                        label = "Senarist & Yaratıcı",
                        percent = analytics.roleInfluence.writerPercent,
                        barColor = Color(0xFF38BDF8)
                    )
                    AffinityProgressRow(
                        label = "Oyuncu & Performans",
                        percent = analytics.roleInfluence.actorPercent,
                        barColor = KeyifTvColors.EmeraldWatched
                    )
                }

                // Genre Affinity Panel
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Baskın Tür Yakınlıkları",
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextPrimary
                    )
                    val topGenres = analytics.genreBreakdown.filter { !it.isPenalized }.take(4)
                    if (topGenres.isEmpty()) {
                        Text(
                            text = "Henüz yeterli izleme verisi yok",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary
                        )
                    } else {
                        topGenres.forEach { genre ->
                            val avgStr = genre.avgRating?.let {
                                " · ★ ${String.format(Locale.US, "%.1f", it)}"
                            } ?: ""
                            AffinityProgressRow(
                                label = "${genre.name} (${genre.count}$avgStr)",
                                percent = genre.affinityPercent,
                                barColor = KeyifTvColors.PrimaryAmber
                            )
                        }
                    }
                    if (analytics.penalizedGenres.isNotEmpty()) {
                        Text(
                            text = "Cezalı Türler: ${analytics.penalizedGenres.joinToString(", ")}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.CrimsonAlert
                        )
                    }
                }
            }
        }

        if (analytics.decadeBreakdown.isNotEmpty() || analytics.languageBreakdown.isNotEmpty()) {
            item(key = "decade_and_language") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvOverscan.Horizontal),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Dönem Dağılımı",
                            style = MaterialTheme.typography.titleLarge,
                            color = KeyifTvColors.TextPrimary
                        )
                        analytics.decadeBreakdown.take(4).forEach { dec ->
                            AffinityProgressRow(
                                label = "${dec.decade} (${dec.count} yapım)",
                                percent = dec.percent,
                                barColor = KeyifTvColors.PrimaryAmber
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Dil Dağılımı",
                            style = MaterialTheme.typography.titleLarge,
                            color = KeyifTvColors.TextPrimary
                        )
                        analytics.languageBreakdown.take(4).forEach { lang ->
                            AffinityProgressRow(
                                label = "${lang.label} (${lang.count} yapım)",
                                percent = lang.percent,
                                barColor = KeyifTvColors.EmeraldWatched
                            )
                        }
                    }
                }
            }
        }

        if (analytics.topDirectors.isNotEmpty()) {
            item(key = "top_directors") {
                TvHorizontalShelf(
                    title = "En Yüksek Uyumlu Yönetmenlerin",
                    subtitle = "İzlediğin ve puanladığın yapımlara göre kişisel yönetmen sıralaması"
                ) {
                    items(analytics.topDirectors, key = { it.id }) { person ->
                        TvPersonCard(
                            id = person.id,
                            name = person.name,
                            role = person.primaryRole,
                            profilePath = person.profilePath,
                            affinityPercent = person.affinityPercent,
                            isFavorite = person.isFavorite,
                            watchedCount = person.watchedCount,
                            focusRestoreKey = "affinity_dir_${person.id}",
                            onClick = { onOpenPerson(person.id) }
                        )
                    }
                }
            }
        }

        if (analytics.topWriters.isNotEmpty()) {
            item(key = "top_writers") {
                TvHorizontalShelf(
                    title = "Senaristler & Dizi Yaratıcıları",
                    subtitle = "Hikaye evreni ve anlatım dili sana en yakın isimler"
                ) {
                    items(analytics.topWriters, key = { it.id }) { person ->
                        TvPersonCard(
                            id = person.id,
                            name = person.name,
                            role = person.primaryRole,
                            profilePath = person.profilePath,
                            affinityPercent = person.affinityPercent,
                            isFavorite = person.isFavorite,
                            watchedCount = person.watchedCount,
                            focusRestoreKey = "affinity_writer_${person.id}",
                            onClick = { onOpenPerson(person.id) }
                        )
                    }
                }
            }
        }

        if (analytics.topActors.isNotEmpty()) {
            item(key = "top_actors") {
                TvHorizontalShelf(
                    title = "En Çok Eşleşen Oyuncular",
                    subtitle = "Başrol ve kilit performans tercihlerin"
                ) {
                    items(analytics.topActors, key = { it.id }) { person ->
                        TvPersonCard(
                            id = person.id,
                            name = person.name,
                            role = person.primaryRole,
                            profilePath = person.profilePath,
                            affinityPercent = person.affinityPercent,
                            isFavorite = person.isFavorite,
                            watchedCount = person.watchedCount,
                            focusRestoreKey = "affinity_actor_${person.id}",
                            onClick = { onOpenPerson(person.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiCinephileDnaCard(
    persona: CinephilePersona?,
    errorMessage: String?,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
            .border(1.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(22.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "AI Sinefil DNA",
                        style = MaterialTheme.typography.titleLarge,
                        color = KeyifTvColors.TextPrimary
                    )
                    val sourceLabel = when {
                        isLoading -> "Gemini AI analiz ediyor..."
                        !errorMessage.isNullOrBlank() -> "Gemini AI Hatası"
                        persona?.source.equals("gemini", ignoreCase = true) -> "Gemini AI Profili"
                        else -> "Başlangıç DNA Özeti"
                    }
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (!errorMessage.isNullOrBlank() && !isLoading) {
                            KeyifTvColors.CrimsonAlert
                        } else {
                            KeyifTvColors.TextSecondary
                        }
                    )
                }
            }

            KeyifTvOutlinedButton(
                enabled = !isLoading,
                onClick = onRefresh,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                    tint = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (isLoading) "Yenileniyor..." else "Analizi Yenile",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.CrimsonAlert
            )
        }

        if (persona == null) {
            if (isLoading) {
                Text(
                    text = "İzleme geçmişinizden ve künye etkileşimlerinizden Gemini AI Sinefil DNA profiliniz oluşturuluyor...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = KeyifTvColors.TextSecondary
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = persona.archetypeTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    color = KeyifTvColors.PrimaryAmber
                )
                Text(
                    text = persona.summary,
                    style = MaterialTheme.typography.bodyLarge,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = "İmza Tarzın: ${persona.signatureStyle}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.TextSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(KeyifTvColors.Background, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Güçlü Yönlerin",
                        style = MaterialTheme.typography.titleMedium,
                        color = KeyifTvColors.EmeraldWatched
                    )
                    persona.strengths.take(3).forEach { strength ->
                        Text(
                            text = "• $strength",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextPrimary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(KeyifTvColors.Background, RoundedCornerShape(12.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Kör Noktalar & Keşif Alanları",
                        style = MaterialTheme.typography.titleMedium,
                        color = KeyifTvColors.PrimaryAmber
                    )
                    persona.blindSpots.take(2).forEach { blindSpot ->
                        Text(
                            text = "• $blindSpot",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AffinityStatCard(
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(KeyifTvColors.Surface, RoundedCornerShape(14.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = KeyifTvColors.TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.displaySmall,
            color = KeyifTvColors.TextPrimary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = KeyifTvColors.PrimaryAmber
        )
    }
}

@Composable
private fun AffinityProgressRow(
    label: String,
    percent: Int,
    barColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = "%${percent.coerceIn(0, 100)}",
                style = MaterialTheme.typography.labelMedium,
                color = barColor
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(KeyifTvColors.Background)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((percent / 100f).coerceIn(0.03f, 1f))
                    .fillMaxHeight()
                    .background(barColor)
            )
        }
    }
}
