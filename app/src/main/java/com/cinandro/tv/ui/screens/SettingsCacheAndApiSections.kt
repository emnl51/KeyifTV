@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.config.ProjectApiConfig
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.AppCacheStats
import com.cinandro.tv.domain.model.LocalDatabaseStats
import com.cinandro.tv.domain.model.UserPreferences
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.components.TvTextInputBox
import com.cinandro.tv.ui.theme.CinandroColors
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

fun LazyListScope.apiConnectionSettingsItems(
    context: Context,
    prefs: UserPreferences,
    repository: CinandroRepository,
    scope: CoroutineScope,
    apiKeyDraft: String,
    onApiKeyDraftChange: (String) -> Unit,
    isSyncing: Boolean,
    onSetSyncing: (Boolean) -> Unit,
    statusMessage: String?,
    onSetStatusMessage: (String?) -> Unit,
    tmdbAccountState: TmdbAccountSettingsState,
    onRefreshStats: suspend () -> Unit
) {
    item(key = "tmdb_ai_connection_settings") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "TMDB Bağlantı & API Ayarları",
                style = MaterialTheme.typography.titleLarge,
                color = CinandroColors.TextPrimary
            )
            Text(
                text = "TMDB API anahtarı proje yapılandırmasından (.env / BuildConfig) otomatik yüklenir; dilerseniz aşağıdan farklı bir anahtar tanımlayabilirsiniz.",
                style = MaterialTheme.typography.bodyMedium,
                color = CinandroColors.TextSecondary
            )

            val sourceSummaryText = when {
                prefs.tmdbApiKey.isBlank() ->
                    "Etkin Kaynak: Tanımlı TMDB anahtarı bulunamadı (.env dosyasına veya aşağıya ekleyin)"
                prefs.isUsingCustomApiKeyOverride ->
                    "Etkin Kaynak: Ayarlar Özel Anahtarı (Proje dosyasındaki varsayılan yerine kullanılıyor)"
                else ->
                    "Etkin Kaynak: Proje Yapılandırması (.env / BuildConfig) — Otomatik Yüklendi"
            }
            val sourceBadgeColor = when {
                prefs.tmdbApiKey.isBlank() -> CinandroColors.CrimsonAlert
                prefs.isUsingCustomApiKeyOverride -> CinandroColors.PrimaryAmber
                else -> CinandroColors.EmeraldWatched
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CinandroColors.Background, RoundedCornerShape(10.dp))
                    .border(1.dp, sourceBadgeColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = sourceSummaryText,
                    style = MaterialTheme.typography.labelMedium,
                    color = sourceBadgeColor
                )
            }

            val saveAndSyncConnections: () -> Unit = {
                if (!isSyncing) {
                    scope.launch {
                        val entered = apiKeyDraft.trim()
                        repository.updatePreferences {
                            it.copy(tmdbApiKey = entered)
                        }
                        val effectiveKey = ProjectApiConfig.resolveActiveTmdbApiKey(entered)
                        if (entered.isBlank() && effectiveKey.isNotBlank()) {
                            onApiKeyDraftChange(effectiveKey)
                        }
                        if (effectiveKey.isNotBlank()) {
                            onSetSyncing(true)
                            val res = repository.syncWithTmdbIfConfigured()
                            val accountSummary = repository.syncTmdbAccountData().getOrNull()
                            if (accountSummary != null) {
                                tmdbAccountState.lastSyncSummary = accountSummary
                            }
                            onSetSyncing(false)
                            onRefreshStats()
                            onSetStatusMessage(
                                res.fold(
                                    onSuccess = { count ->
                                        if (accountSummary != null) {
                                            "Ayarlar kaydedildi, $count yapım önbelleğe alındı ve TMDB hesabınız eşitlendi."
                                        } else {
                                            "Ayarlar kaydedildi ve $count yapım TMDB'den önbelleğe alındı."
                                        }
                                    },
                                    onFailure = { err -> "Ayarlar kaydedildi; TMDB uyarısı: ${err.message}" }
                                )
                            )
                        } else {
                            onSetStatusMessage("Bağlantı ayarları kaydedildi.")
                        }
                    }
                }
            }

            SettingsInputField(
                label = "TMDB v3 API Anahtarı",
                value = apiKeyDraft,
                onValueChange = onApiKeyDraftChange,
                placeholder = "TMDB v3 API Key...",
                imeAction = ImeAction.Done,
                onSubmit = saveAndSyncConnections,
                modifier = Modifier.testTag("tmdb_api_key_input")
            )

            Row(
                modifier = Modifier.focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CinandroButton(
                    enabled = !isSyncing,
                    onClick = saveAndSyncConnections,
                    modifier = Modifier.testTag("save_api_connections_button")
                ) {
                    Text(if (isSyncing) "Senkronize Ediliyor..." else "Ayarları Kaydet ve Senkronize Et")
                }

                if (ProjectApiConfig.hasProjectDefaultTmdbKey && prefs.isUsingCustomApiKeyOverride) {
                    CinandroOutlinedButton(
                        enabled = !isSyncing,
                        onClick = {
                            scope.launch {
                                repository.updatePreferences { it.copy(tmdbApiKey = "") }
                                onApiKeyDraftChange(ProjectApiConfig.defaultTmdbApiKey)
                                onSetSyncing(true)
                                repository.syncWithTmdbIfConfigured()
                                onSetSyncing(false)
                                onRefreshStats()
                                onSetStatusMessage("Proje yapılandırmasındaki (.env) varsayılan TMDB anahtarına dönüldü.")
                            }
                        },
                        modifier = Modifier.testTag("revert_project_api_key_button")
                    ) {
                        Text("Proje Varsayılanına Dön")
                    }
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
                            onSetStatusMessage("Ağırlıklar, kalite eşikleri ve içerik filtreleri varsayılana döndürüldü.")
                        }
                    },
                    modifier = Modifier.testTag("reset_default_preferences_button")
                ) {
                    Text("Varsayılan Ayarlar")
                }

                CinandroOutlinedButton(
                    onClick = {
                        scope.launch {
                            repository.resetLocalDatabase()
                            onRefreshStats()
                            onSetStatusMessage("Yerel izleme geçmişi, favoriler ve etkileşimler temizlendi.")
                        }
                    },
                    borderColor = CinandroColors.CrimsonAlert.copy(alpha = 0.6f),
                    focusedBorderColor = CinandroColors.CrimsonAlert,
                    modifier = Modifier.testTag("reset_local_database_button")
                ) {
                    Text("Yerel Verileri Sıfırla")
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.PrimaryAmber
                )
            }
        }
    }

    item(key = "central_project_endpoints_summary") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Merkezi Harici Servis Adresleri",
                style = MaterialTheme.typography.titleLarge,
                color = CinandroColors.TextPrimary
            )
            Text(
                text = "Tüm harici veri, görsel, fragman ve oynatıcı uç noktaları proje içi tek yapılandırmadan (ProjectApiConfig) okunur.",
                style = MaterialTheme.typography.bodyMedium,
                color = CinandroColors.TextSecondary
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProjectApiConfig.coreEndpointsSummary.forEach { (serviceName, endpointUrl) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CinandroColors.Background, RoundedCornerShape(10.dp))
                            .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = serviceName,
                            style = MaterialTheme.typography.titleMedium,
                            color = CinandroColors.TextPrimary
                        )
                        Text(
                            text = endpointUrl,
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

fun LazyListScope.cacheManagementSettingsItems(
    context: Context,
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    scope: CoroutineScope,
    dbStats: LocalDatabaseStats?,
    appCacheStats: AppCacheStats?,
    onSetAppCacheStats: (AppCacheStats) -> Unit,
    isClearingImageCache: Boolean,
    onSetClearingImageCache: (Boolean) -> Unit,
    isClearingDataCache: Boolean,
    onSetClearingDataCache: (Boolean) -> Unit,
    cacheStatusMessage: String?,
    onSetCacheStatusMessage: (String?) -> Unit
) {
    item(key = "local_database_summary") {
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
                "Katalog Yapımları" to (dbStats?.mediaCount ?: snapshot.catalog.size),
                "Kayıtlı Kişiler" to (dbStats?.peopleCount ?: 0),
                "Bölüm Geçmişi" to (dbStats?.episodeHistoryCount ?: snapshot.episodeHistories.size),
                "Favori Kişiler" to (dbStats?.favoritePeopleCount ?: snapshot.favorites.size),
                "İzlenen Yapımlar" to (dbStats?.watchedCount ?: snapshot.interactions.count { it.isWatched }),
                "İzleme Listesi" to (dbStats?.watchlistCount ?: snapshot.interactions.count { it.inWatchlist })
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

    item(key = "app_cache_management") {
        val cache = appCacheStats ?: AppCacheStats()
        val imgStats = cache.imageCache
        val dataStats = cache.tmdbDataCache
        val usedMb = imgStats.usedBytes / (1024.0 * 1024.0)
        val maxMb = (imgStats.maxBytes / (1024L * 1024L)).coerceAtLeast(1L)
        val usageRatio = (imgStats.usedBytes.toFloat() / imgStats.maxBytes.coerceAtLeast(1L).toFloat())
            .coerceIn(0f, 1f)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CinandroColors.Surface, RoundedCornerShape(16.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Uygulama Önbellek Alanı",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = "Afiş görselleri 512 MB disk kotasında, TMDB yanıtları ise akıllı geçerlilik süresiyle (TTL) yerel önbellekte saklanır. Temizleme işlemleri izleme geçmişinizi ve puanlarınızı etkilemez.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                        .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Afiş & Görsel Önbelleği",
                        style = MaterialTheme.typography.titleMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f MB / %d MB", usedMb, maxMb),
                            style = MaterialTheme.typography.headlineSmall,
                            color = CinandroColors.PrimaryAmber
                        )
                        Text(
                            text = "${imgStats.fileCount} görsel dosyası",
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.TextSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CinandroColors.Surface)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (usageRatio > 0f) usageRatio.coerceAtLeast(0.02f) else 0f)
                                .fillMaxHeight()
                                .background(CinandroColors.PrimaryAmber)
                        )
                    }
                    Text(
                        text = "512 MB disk kotası · %25 RAM bellek önbelleği",
                        style = MaterialTheme.typography.bodySmall,
                        color = CinandroColors.TextSecondary
                    )
                    CinandroOutlinedButton(
                        enabled = !isClearingImageCache && !isClearingDataCache,
                        onClick = {
                            scope.launch {
                                onSetClearingImageCache(true)
                                onSetCacheStatusMessage(null)
                                onSetAppCacheStats(repository.clearImageCache(context))
                                onSetClearingImageCache(false)
                                onSetCacheStatusMessage("Afiş ve görsel önbelleği temizlendi.")
                            }
                        },
                        borderColor = CinandroColors.PrimaryAmber,
                        focusedBorderColor = CinandroColors.PrimaryAmber,
                        modifier = Modifier.testTag("clear_image_cache_button")
                    ) {
                        Text(
                            text = if (isClearingImageCache) "Temizleniyor..." else "Görsel Önbelleğini Temizle",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .background(CinandroColors.Background, RoundedCornerShape(12.dp))
                        .border(1.dp, CinandroColors.HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "TMDB Veri & İçerik Önbelleği",
                        style = MaterialTheme.typography.titleMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "${dataStats.totalRecords} kayıt",
                            style = MaterialTheme.typography.headlineSmall,
                            color = CinandroColors.PrimaryAmber
                        )
                        Text(
                            text = formatCacheBytes(dataStats.totalBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.TextSecondary
                        )
                    }
                    Text(
                        text = "${dataStats.detailCount} detay · ${dataStats.personCount} kişi · ${dataStats.seasonCount} sezon · ${dataStats.homeAndCalendarCount} vitrin/takvim · ${dataStats.queryCount} sorgu",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextPrimary
                    )
                    Text(
                        text = "Geçerlilik: 24 sa detay/kişi/sezon · 6 sa vitrin/takvim · 2 sa arama/keşfet",
                        style = MaterialTheme.typography.bodySmall,
                        color = CinandroColors.TextSecondary
                    )
                    CinandroOutlinedButton(
                        enabled = !isClearingDataCache && !isClearingImageCache,
                        onClick = {
                            scope.launch {
                                onSetClearingDataCache(true)
                                onSetCacheStatusMessage(null)
                                onSetAppCacheStats(repository.clearTmdbDataCache(context))
                                onSetClearingDataCache(false)
                                onSetCacheStatusMessage("TMDB veri önbelleği temizlendi; kişisel izleme geçmişiniz, puanlarınız ve listeniz korundu.")
                            }
                        },
                        borderColor = CinandroColors.PrimaryAmber,
                        focusedBorderColor = CinandroColors.PrimaryAmber,
                        modifier = Modifier.testTag("clear_tmdb_data_cache_button")
                    ) {
                        Text(
                            text = if (isClearingDataCache) "Temizleniyor..." else "TMDB Veri Önbelleğini Temizle",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            if (!cacheStatusMessage.isNullOrBlank()) {
                Text(
                    text = cacheStatusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = CinandroColors.PrimaryAmber
                )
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
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
    onSubmit: (() -> Unit)? = null
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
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

private fun formatCacheBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
