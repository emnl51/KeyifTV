@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.domain.player.PlayerAudioTrack
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerSubtitleTrack
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.theme.KeyifTvColors

@Composable
internal fun SubtitlesFloatingCardContent(
    trackState: PlayerTrackState,
    closeFocusRequester: FocusRequester,
    onSelectSubtitle: (PlayerSubtitleTrack) -> Unit,
    onDisableSubtitles: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Subtitles,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Altyazı Yönetimi",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val supportedCount = trackState.subtitleTracks.count { it.isSupported }
                val summary = if (trackState.subtitleTracks.isEmpty()) {
                    "Altyazı algılanmadı"
                } else {
                    "$supportedCount desteklenen · ${trackState.subtitleTracks.size} toplam"
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextSecondary,
                    maxLines = 1
                )
            }
        }

        KeyifTvOutlinedButton(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .focusRequester(closeFocusRequester)
                .testTag("player_close_menu_button")
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(16.dp))
            Text("Kapat", modifier = Modifier.padding(start = 4.dp))
        }
    }

    if (trackState.activeSubtitleError != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.CrimsonAlert.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                .border(1.dp, KeyifTvColors.CrimsonAlert.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                .padding(10.dp)
                .testTag("player_subtitle_error_banner"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Altyazı hatası",
                tint = KeyifTvColors.CrimsonAlert,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = trackState.activeSubtitleError,
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextPrimary
            )
        }
    }

    if (trackState.subtitleTracks.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
                .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
                .padding(16.dp)
                .testTag("player_subtitle_empty_state"),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Bu kaynakta altyazı bulunamadı",
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = "Sağlayıcıdan harici altyazı gelmedi ve akış içinde gömülü altyazı parçası algılanmadı.",
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )
        }
        return
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        item(key = "subtitle_off") {
            val isOff = trackState.subtitlesDisabled || trackState.selectedSubtitleTrack == null
            KeyifTvButton(
                onClick = onDisableSubtitles,
                containerColor = if (isOff) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                contentColor = if (isOff) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("player_subtitle_off_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Altyazı Kapalı", style = MaterialTheme.typography.titleMedium)
                    if (isOff) {
                        Text("Aktif", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        itemsIndexed(trackState.subtitleTracks, key = { idx, item -> "sub_${idx}_${item.id}" }) { idx, track ->
            if (track.isSupported) {
                val selected = !trackState.subtitlesDisabled && track.isSelected
                KeyifTvButton(
                    onClick = { onSelectSubtitle(track) },
                    containerColor = if (selected) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                    contentColor = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                    focusedContainerColor = Color(0xFFFBBF24),
                    focusedContentColor = Color(0xFF0B0E14),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_subtitle_track_$idx")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = track.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${track.sourceType.badgeLabel} · ${shortSubtitleMimeLabel(track.mimeType)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selected) {
                            Text(
                                text = "Aktif",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
            } else {
                // Non-selectable incompatibility/load-error notice — never faked as working
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(KeyifTvColors.Surface.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                        .border(1.dp, KeyifTvColors.CrimsonAlert.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("player_subtitle_unsupported_$idx"),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = track.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Uyumsuz altyazı",
                            tint = KeyifTvColors.CrimsonAlert,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = "${track.sourceType.badgeLabel} · ${track.unsupportedReason ?: "Desteklenmeyen format"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.CrimsonAlert,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun AudioFloatingCardContent(
    trackState: PlayerTrackState,
    closeFocusRequester: FocusRequester,
    onSelectAudio: (PlayerAudioTrack) -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Audiotrack,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Ses / Dil Seçimi",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${trackState.audioTracks.size} ses parçası algılandı",
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextSecondary,
                    maxLines = 1
                )
            }
        }

        KeyifTvOutlinedButton(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .focusRequester(closeFocusRequester)
                .testTag("player_close_menu_button")
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(16.dp))
            Text("Kapat", modifier = Modifier.padding(start = 4.dp))
        }
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(trackState.audioTracks, key = { idx, item -> "aud_${idx}_${item.id}" }) { idx, track ->
            val selected = track.isSelected
            KeyifTvButton(
                onClick = { onSelectAudio(track) },
                enabled = track.isSupported,
                containerColor = if (selected) KeyifTvColors.PrimaryAmber else KeyifTvColors.Surface,
                contentColor = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                focusedContainerColor = Color(0xFFFBBF24),
                focusedContentColor = Color(0xFF0B0E14),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("player_audio_track_$idx")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = track.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val detail = track.detailSummary.ifBlank {
                            if (track.languageCode.isNotBlank()) track.languageCode.uppercase() else "Standart akış"
                        }
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Color(0xFF0B0E14) else KeyifTvColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    when {
                        selected -> Text(
                            text = "Aktif",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                        !track.isSupported -> Text(
                            text = "Desteklenmiyor",
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.CrimsonAlert,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SyncFloatingCardContent(
    trackState: PlayerTrackState,
    closeFocusRequester: FocusRequester,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Timer,
                contentDescription = null,
                tint = KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Altyazı Senkronizasyonu",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val activeLabel = trackState.selectedSubtitleTrack?.displayName ?: "250 ms adımlarla anlık ayar"
                Text(
                    text = activeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        KeyifTvOutlinedButton(
            onClick = onDismiss,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .focusRequester(closeFocusRequester)
                .testTag("player_close_menu_button")
        ) {
            Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(16.dp))
            Text("Kapat", modifier = Modifier.padding(start = 4.dp))
        }
    }

    val offsetMs = trackState.subtitleOffsetMs
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface, RoundedCornerShape(12.dp))
            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = PlayerAutoHidePolicy.formatOffsetMs(offsetMs),
            style = MaterialTheme.typography.headlineMedium,
            color = KeyifTvColors.PrimaryAmber,
            modifier = Modifier.testTag("player_sync_offset_value")
        )
        val hint = when {
            offsetMs < 0L -> "Altyazı daha erken gösteriliyor"
            offsetMs > 0L -> "Altyazı daha geç gösteriliyor"
            else -> "Varsayılan zamanlama (kaynak değişiminde 0 ms olur)"
        }
        Text(
            text = hint,
            style = MaterialTheme.typography.labelMedium,
            color = KeyifTvColors.TextSecondary
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        KeyifTvButton(
            onClick = { onAdjustOffset(-PlayerAutoHidePolicy.SUBTITLE_SYNC_STEP_MS) },
            containerColor = KeyifTvColors.Surface,
            contentColor = KeyifTvColors.TextPrimary,
            focusedContainerColor = KeyifTvColors.PrimaryAmber,
            focusedContentColor = Color(0xFF0B0E14),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            modifier = Modifier
                .weight(1f)
                .testTag("player_sync_minus_button")
        ) {
            Text("-250 ms (Erken)")
        }

        KeyifTvButton(
            onClick = { onAdjustOffset(PlayerAutoHidePolicy.SUBTITLE_SYNC_STEP_MS) },
            containerColor = KeyifTvColors.Surface,
            contentColor = KeyifTvColors.TextPrimary,
            focusedContainerColor = KeyifTvColors.PrimaryAmber,
            focusedContentColor = Color(0xFF0B0E14),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            modifier = Modifier
                .weight(1f)
                .testTag("player_sync_plus_button")
        ) {
            Text("+250 ms (Gecikmeli)")
        }
    }

    KeyifTvOutlinedButton(
        onClick = onResetOffset,
        borderColor = KeyifTvColors.PrimaryAmber,
        focusedBorderColor = KeyifTvColors.PrimaryAmber,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("player_sync_reset_button")
    ) {
        Text("Sıfırla (0 ms)")
    }
}

private fun shortSubtitleMimeLabel(mimeType: String): String = when {
    mimeType.contains("subrip", ignoreCase = true) -> "SRT"
    mimeType.contains("vtt", ignoreCase = true) -> "WebVTT"
    mimeType.contains("ssa", ignoreCase = true) -> "ASS/SSA"
    mimeType.contains("ttml", ignoreCase = true) -> "TTML"
    mimeType.contains("cea-608", ignoreCase = true) -> "CEA-608"
    mimeType.contains("cea-708", ignoreCase = true) -> "CEA-708"
    else -> "Altyazı"
}
