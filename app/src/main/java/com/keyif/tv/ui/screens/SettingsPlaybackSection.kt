@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)

package com.keyif.tv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.UserPreferences
import com.keyif.tv.domain.player.AudioMetadataResolver
import com.keyif.tv.domain.player.ExternalPlayerDescriptor
import com.keyif.tv.domain.player.ExternalPlayerManager
import com.keyif.tv.domain.player.PlaybackQualityFilter
import com.keyif.tv.domain.player.PlaybackSpeedPreset
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerMode
import com.keyif.tv.domain.player.PlayerResizeMode
import com.keyif.tv.ui.components.KeyifTvFilterChip
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.theme.KeyifTvColors
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

fun LazyListScope.playbackQualitySettingsItems(
    prefs: UserPreferences,
    repository: KeyifTvRepository,
    scope: CoroutineScope,
    statusMessage: String?,
    onSetStatusMessage: (String?) -> Unit
) {
    val activeRange = PlaybackQualityFilter.normalizeRange(
        minQuality = prefs.minPlaybackQuality,
        maxQuality = prefs.maxPlaybackQuality
    )

    item(key = "player_routing_preferences") {
        val context = LocalContext.current
        val discoveredExternalPlayers = remember(context) {
            ExternalPlayerManager(context).discoverKnownAndInstalledPlayers()
        }
        PlayerRoutingSettingsCard(
            playerMode = PlayerMode.fromName(prefs.playerMode),
            preferredExternalPackage = prefs.preferredExternalPlayerPackage,
            discoveredPlayers = discoveredExternalPlayers,
            onSelectPlayerMode = { chosenMode ->
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(playerMode = chosenMode.name)
                    }
                }
                onSetStatusMessage("Oynatıcı modu güncellendi: ${chosenMode.label}")
            },
            onSelectExternalPlayer = { pkg, displayName ->
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(preferredExternalPlayerPackage = pkg)
                    }
                }
                onSetStatusMessage("Tercih edilen harici oynatıcı: $displayName")
            }
        )
    }

    item(key = "playback_defaults_preferences") {
        PlaybackDefaultsSettingsCard(
            preferredSubtitleLanguage = prefs.preferredSubtitleLanguage,
            defaultSpeed = prefs.defaultPlaybackSpeed,
            defaultResizeMode = PlayerResizeMode.fromName(prefs.defaultResizeMode),
            defaultSubtitleOffsetMs = prefs.defaultSubtitleOffsetMs,
            onSelectSubtitleLanguage = { code, label ->
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(preferredSubtitleLanguage = code)
                    }
                }
                onSetStatusMessage("Tercih edilen altyazı dili güncellendi: $label")
            },
            onSelectDefaultSpeed = { speed ->
                val norm = PlaybackSpeedPreset.normalizeSpeed(speed)
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(defaultPlaybackSpeed = norm)
                    }
                }
                onSetStatusMessage("Varsayılan oynatma hızı: ${PlaybackSpeedPreset.formatLabel(norm)}")
            },
            onSelectDefaultResizeMode = { mode ->
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(defaultResizeMode = mode.name)
                    }
                }
                onSetStatusMessage("Varsayılan ekran boyutu: ${mode.label}")
            },
            onAdjustDefaultSubtitleOffset = { nextOffset ->
                val clamped = nextOffset.coerceIn(-10_000L, 10_000L)
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(defaultSubtitleOffsetMs = clamped)
                    }
                }
                onSetStatusMessage("Varsayılan altyazı senkronu: ${PlayerAutoHidePolicy.formatOffsetMs(clamped)}")
            }
        )
    }

    item(key = "playback_quality_preferences") {
        PlaybackQualitySettingsCard(
            minQuality = activeRange.minQuality,
            maxQuality = activeRange.maxQuality,
            statusMessage = statusMessage,
            onSelectMaxQuality = { chosenMax ->
                val adjusted = PlaybackQualityFilter.adjustForMaxChange(
                    currentMinQuality = activeRange.minQuality,
                    newMaxQuality = chosenMax
                )
                val wasAdjusted = adjusted.minQuality != activeRange.minQuality
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(
                            minPlaybackQuality = adjusted.minQuality,
                            maxPlaybackQuality = adjusted.maxQuality
                        )
                    }
                }
                onSetStatusMessage(
                    if (wasAdjusted) {
                        "En düşük kalite üst sınırı aşmaması için ${PlaybackQualityFilter.formatShortQualityLabel(adjusted.minQuality)} olarak dengelendi."
                    } else {
                        "Görüntü kalitesi aralığı güncellendi: ${adjusted.formattedRange}"
                    }
                )
            },
            onSelectMinQuality = { chosenMin ->
                val adjusted = PlaybackQualityFilter.adjustForMinChange(
                    currentMaxQuality = activeRange.maxQuality,
                    newMinQuality = chosenMin
                )
                val wasAdjusted = adjusted.maxQuality != activeRange.maxQuality
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(
                            minPlaybackQuality = adjusted.minQuality,
                            maxPlaybackQuality = adjusted.maxQuality
                        )
                    }
                }
                onSetStatusMessage(
                    if (wasAdjusted) {
                        "En yüksek kalite alt sınırın altına düşmemesi için ${PlaybackQualityFilter.formatShortQualityLabel(adjusted.maxQuality)} olarak dengelendi."
                    } else {
                        "Görüntü kalitesi aralığı güncellendi: ${adjusted.formattedRange}"
                    }
                )
            },
            onResetDefaults = {
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(
                            minPlaybackQuality = PlaybackQualityFilter.DEFAULT_MIN_QUALITY,
                            maxPlaybackQuality = PlaybackQualityFilter.DEFAULT_MAX_QUALITY
                        )
                    }
                }
                onSetStatusMessage("Kalite tercihleri varsayılana (360p – 4K) döndürüldü.")
            }
        )
    }

    item(key = "preferred_audio_language_preferences") {
        PreferredAudioLanguageSettingsCard(
            preferredAudioLanguage = prefs.preferredAudioLanguage,
            onSelectAudioLanguage = { chosenCode ->
                val normalized = AudioMetadataResolver.normalizeLanguageCode(chosenCode)
                scope.launch {
                    repository.updatePreferences { current ->
                        current.copy(preferredAudioLanguage = normalized)
                    }
                }
                val label = if (normalized.isBlank()) {
                    "Otomatik (Akış Varsayılanı)"
                } else {
                    AudioMetadataResolver.formatLanguageName(normalized)
                }
                onSetStatusMessage("Tercih edilen ses dili güncellendi: $label")
            }
        )
    }
}

@Composable
fun PlayerRoutingSettingsCard(
    playerMode: PlayerMode,
    preferredExternalPackage: String,
    discoveredPlayers: List<ExternalPlayerDescriptor>,
    onSelectPlayerMode: (PlayerMode) -> Unit,
    onSelectExternalPlayer: (packageName: String, displayName: String) -> Unit
) {
    val installedPlayers = discoveredPlayers.filter { it.isInstalled }
    val showExternalChoices = playerMode != PlayerMode.INTERNAL || discoveredPlayers.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
            .padding(24.dp)
            .testTag("player_routing_settings_card"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Oynatıcı Seçimi (Dahili / Harici)",
                style = MaterialTheme.typography.titleLarge,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = "İçeriklerin gömülü CloudStream tarzı oynatıcıda mı yoksa VLC, MPV, Just Player veya Kodi gibi harici uygulamalarda mı açılacağını belirleyin.",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Tercih Edilen Oynatıcı Modu",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PlayerMode.entries.forEach { mode ->
                    val selected = mode == playerMode
                    KeyifTvFilterChip(
                        selected = selected,
                        containerColor = KeyifTvColors.Background,
                        modifier = Modifier.testTag("player_mode_chip_${mode.name.lowercase()}"),
                        onClick = { onSelectPlayerMode(mode) }
                    ) {
                        Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(
                text = playerMode.description,
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.PrimaryAmber
            )
        }

        if (showExternalChoices) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Tercih Edilen Harici Oynatıcı",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = if (installedPlayers.isEmpty()) {
                        "Cihazda şu an yüklü harici medya oynatıcısı algılanmadı. DRM korumalı ve WebView bağlantıları her zaman dahili oynatıcıda açılır."
                    } else {
                        "Yüklü harici oynatıcılardan birini varsayılan yapabilirsiniz (${installedPlayers.size} uygulama algılandı)."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.TextSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KeyifTvFilterChip(
                        selected = preferredExternalPackage.isBlank(),
                        containerColor = KeyifTvColors.Background,
                        modifier = Modifier.testTag("preferred_external_chip_auto"),
                        onClick = { onSelectExternalPlayer("", "İlk Uyumlu Oynatıcı") }
                    ) {
                        Text("Otomatik (İlk Yüklü)", style = MaterialTheme.typography.bodyMedium)
                    }

                    discoveredPlayers.forEach { player ->
                        val selected = preferredExternalPackage.equals(player.packageName, ignoreCase = true)
                        val label = if (player.isInstalled) {
                            "${player.displayName} (Yüklü)"
                        } else {
                            "${player.displayName} (Yüklü Değil)"
                        }
                        KeyifTvFilterChip(
                            selected = selected,
                            containerColor = KeyifTvColors.Background,
                            modifier = Modifier.testTag("preferred_external_chip_${player.packageName}"),
                            onClick = { onSelectExternalPlayer(player.packageName, player.displayName) }
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

private val PREFERRED_SUBTITLE_LANGUAGE_OPTIONS = listOf(
    "" to "Otomatik",
    "off" to "Kapalı",
    "tr" to "Türkçe",
    "en" to "İngilizce",
    "de" to "Almanca",
    "ja" to "Japonca",
    "ko" to "Korece",
    "fr" to "Fransızca",
    "es" to "İspanyolca"
)

@Composable
fun PlaybackDefaultsSettingsCard(
    preferredSubtitleLanguage: String,
    defaultSpeed: Float,
    defaultResizeMode: PlayerResizeMode,
    defaultSubtitleOffsetMs: Long,
    onSelectSubtitleLanguage: (code: String, label: String) -> Unit,
    onSelectDefaultSpeed: (Float) -> Unit,
    onSelectDefaultResizeMode: (PlayerResizeMode) -> Unit,
    onAdjustDefaultSubtitleOffset: (Long) -> Unit
) {
    val normSub = if (preferredSubtitleLanguage.equals("off", ignoreCase = true)) {
        "off"
    } else {
        AudioMetadataResolver.normalizeLanguageCode(preferredSubtitleLanguage)
    }
    val normSpeed = PlaybackSpeedPreset.normalizeSpeed(defaultSpeed)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
            .padding(24.dp)
            .testTag("playback_defaults_settings_card"),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = "Oynatma & Altyazı Varsayılanları",
            style = MaterialTheme.typography.titleLarge,
            color = KeyifTvColors.TextPrimary
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Tercih Edilen Altyazı Dili",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PREFERRED_SUBTITLE_LANGUAGE_OPTIONS.forEach { (code, label) ->
                    val selected = normSub.equals(code, ignoreCase = true)
                    val suffix = code.ifBlank { "auto" }
                    KeyifTvFilterChip(
                        selected = selected,
                        containerColor = KeyifTvColors.Background,
                        modifier = Modifier.testTag("preferred_sub_lang_chip_$suffix"),
                        onClick = { onSelectSubtitleLanguage(code, label) }
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Varsayılan Oynatma Hızı",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PlaybackSpeedPreset.SUPPORTED_SPEEDS.forEach { speed ->
                    val selected = abs(normSpeed - speed) < 0.02f
                    val label = PlaybackSpeedPreset.formatLabel(speed)
                    KeyifTvFilterChip(
                        selected = selected,
                        containerColor = KeyifTvColors.Background,
                        modifier = Modifier.testTag("default_speed_chip_$label"),
                        onClick = { onSelectDefaultSpeed(speed) }
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Varsayılan Ekran Boyutu / Oran",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PlayerResizeMode.entries.forEach { mode ->
                    val selected = mode == defaultResizeMode
                    KeyifTvFilterChip(
                        selected = selected,
                        containerColor = KeyifTvColors.Background,
                        modifier = Modifier.testTag("default_resize_chip_${mode.name.lowercase()}"),
                        onClick = { onSelectDefaultResizeMode(mode) }
                    ) {
                        Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Varsayılan Altyazı Senkronu",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = PlayerAutoHidePolicy.formatOffsetMs(defaultSubtitleOffsetMs),
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.testTag("default_subtitle_offset_value")
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KeyifTvOutlinedButton(
                    onClick = { onAdjustDefaultSubtitleOffset(defaultSubtitleOffsetMs - 250L) },
                    modifier = Modifier.testTag("default_sub_offset_minus_button")
                ) {
                    Text("-250 ms (Erken)")
                }
                KeyifTvOutlinedButton(
                    onClick = { onAdjustDefaultSubtitleOffset(0L) },
                    modifier = Modifier.testTag("default_sub_offset_reset_button")
                ) {
                    Text("Sıfırla (0 ms)")
                }
                KeyifTvOutlinedButton(
                    onClick = { onAdjustDefaultSubtitleOffset(defaultSubtitleOffsetMs + 250L) },
                    modifier = Modifier.testTag("default_sub_offset_plus_button")
                ) {
                    Text("+250 ms (Gecikmeli)")
                }
            }
        }
    }
}

@Composable
fun PlaybackQualitySettingsCard(
    minQuality: Int,
    maxQuality: Int,
    statusMessage: String? = null,
    onSelectMaxQuality: (Int) -> Unit,
    onSelectMinQuality: (Int) -> Unit,
    onResetDefaults: () -> Unit
) {
    val activeRange = PlaybackQualityFilter.normalizeRange(minQuality, maxQuality)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
            .padding(24.dp)
            .testTag("playback_quality_settings_card"),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "CloudStream Görüntü Kalitesi Tercihleri",
                    style = MaterialTheme.typography.titleLarge,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = "Otomatik oynatmada ve kaynak listelerinde yalnızca seçtiğiniz kalite aralığındaki akışlar kabul edilir.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.TextSecondary
                )
            }

            KeyifTvOutlinedButton(
                onClick = onResetDefaults,
                borderColor = KeyifTvColors.HairlineBorder,
                focusedBorderColor = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.testTag("playback_quality_reset_button")
            ) {
                Text("Varsayılana Dön", style = MaterialTheme.typography.bodyMedium)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.Background, RoundedCornerShape(12.dp))
                .border(1.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Geçerli Kalite Aralığı",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = activeRange.formattedRange,
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.testTag("playback_quality_range_summary")
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "En yüksek görüntü kalitesi",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = "Otomatik kaynak seçiminde bu çözünürlüğün üzerindeki bağlantılar elenir (varsayılan: 2160p).",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PlaybackQualityFilter.SUPPORTED_QUALITY_LEVELS_DESC.forEach { level ->
                    val selected = activeRange.maxQuality == level
                    KeyifTvFilterChip(
                        selected = selected,
                        containerColor = KeyifTvColors.Background,
                        modifier = Modifier.testTag("max_quality_chip_$level"),
                        onClick = { onSelectMaxQuality(level) }
                    ) {
                        Text(
                            text = PlaybackQualityFilter.formatQualityLabel(level),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "En düşük görüntü kalitesi",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = "Bu çözünürlüğün altındaki ve kalitesi belirsiz bağlantılar otomatik seçime alınmaz (varsayılan: 360p).",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PlaybackQualityFilter.SUPPORTED_QUALITY_LEVELS_DESC.forEach { level ->
                    val selected = activeRange.minQuality == level
                    KeyifTvFilterChip(
                        selected = selected,
                        containerColor = KeyifTvColors.Background,
                        modifier = Modifier.testTag("min_quality_chip_$level"),
                        onClick = { onSelectMinQuality(level) }
                    ) {
                        Text(
                            text = PlaybackQualityFilter.formatQualityLabel(level),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.testTag("playback_quality_status_message")
            )
        }
    }
}

private val PREFERRED_AUDIO_LANGUAGE_OPTIONS = listOf(
    "" to "Otomatik (Akış Varsayılanı)",
    "tr" to "Türkçe",
    "en" to "İngilizce",
    "de" to "Almanca",
    "ja" to "Japonca",
    "ko" to "Korece",
    "fr" to "Fransızca",
    "es" to "İspanyolca"
)

@Composable
fun PreferredAudioLanguageSettingsCard(
    preferredAudioLanguage: String,
    onSelectAudioLanguage: (String) -> Unit
) {
    val activeNormalized = AudioMetadataResolver.normalizeLanguageCode(preferredAudioLanguage)
    val options = buildList {
        addAll(PREFERRED_AUDIO_LANGUAGE_OPTIONS)
        if (activeNormalized.isNotBlank() && none { it.first.equals(activeNormalized, ignoreCase = true) }) {
            add(activeNormalized to AudioMetadataResolver.formatLanguageName(activeNormalized))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(16.dp))
            .padding(24.dp)
            .testTag("preferred_audio_language_settings_card"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Tercih Edilen Ses Dili",
            style = MaterialTheme.typography.titleLarge,
            color = KeyifTvColors.TextPrimary
        )
        Text(
            text = "Çoklu ses parçalı akışlarda seçtiğiniz dil mevcut ve destekleniyorsa otomatik tercih edilir; yoksa akış varsayılanı korunur.",
            style = MaterialTheme.typography.bodyMedium,
            color = KeyifTvColors.TextSecondary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            options.forEach { (code, label) ->
                val selected = activeNormalized.equals(code, ignoreCase = true)
                val tagSuffix = code.ifBlank { "auto" }
                KeyifTvFilterChip(
                    selected = selected,
                    containerColor = KeyifTvColors.Background,
                    modifier = Modifier.testTag("preferred_audio_lang_chip_$tagSuffix"),
                    onClick = { onSelectAudioLanguage(code) }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
