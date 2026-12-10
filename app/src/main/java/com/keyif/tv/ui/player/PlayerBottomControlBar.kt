@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.ui.theme.KeyifTvColors
import java.util.Locale

@Composable
fun PlayerMedia3TrackSummaryLine(
    trackState: PlayerTrackState,
    activeSourceTitle: String,
    modifier: Modifier = Modifier
) {
    val selectedAudio = trackState.selectedAudioTrack
    val selectedSub = trackState.selectedSubtitleTrack
    val statusParts = buildList {
        if (trackState.videoQualityLabel.isNotBlank()) {
            val qualityPrefix = if (trackState.isAutoVideoQualitySelected) {
                "Oto · ${trackState.videoQualityLabel}"
            } else {
                trackState.videoQualityLabel
            }
            add(qualityPrefix)
        }
        when {
            selectedAudio != null -> add("Ses: ${selectedAudio.displayName}")
            trackState.activeAudioError != null -> add("Ses: Hata")
            trackState.hasAudioTracks && !trackState.hasSupportedAudioTracks -> add("Ses: Desteklenmiyor")
            !trackState.hasAudioTracks -> add("Ses: Varsayılan")
        }
        when {
            trackState.subtitleLoadingUrl != null -> add("Altyazı: İndiriliyor...")
            trackState.subtitlesDisabled -> add("Altyazı: Kapalı")
            selectedSub != null -> add("Altyazı: ${selectedSub.displayName}")
            trackState.subtitleTracks.isEmpty() -> add("Altyazı yok")
        }
        if (trackState.subtitleOffsetMs != 0L) {
            add("Senk: ${PlayerAutoHidePolicy.formatOffsetMs(trackState.subtitleOffsetMs)}")
        }
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = statusParts.joinToString("  ·  ").ifBlank { activeSourceTitle },
            style = MaterialTheme.typography.labelMedium,
            color = KeyifTvColors.PrimaryAmber.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .testTag("player_media3_hint_label")
        )

        if (trackState.activeSubtitleError != null) {
            Text(
                text = trackState.activeSubtitleError,
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.CrimsonAlert,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("player_media3_subtitle_error_label")
            )
        }
    }
}

@Composable
fun PlayerBottomControlBar(
    isMedia3Active: Boolean,
    isTrailerMode: Boolean,
    activeSourceTitle: String,
    trackState: PlayerTrackState,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Background.copy(alpha = 0.88f), RoundedCornerShape(16.dp))
            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("player_bottom_control_bar"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isMedia3Active) {
            PlayerMedia3TrackSummaryLine(
                trackState = trackState,
                activeSourceTitle = activeSourceTitle,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text(
                text = if (isTrailerMode) {
                    "Web Fragman Oynatıcı"
                } else {
                    "Web Oynatıcı · $activeSourceTitle"
                },
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("player_webview_mode_label")
            )
        }
    }
}

internal fun formatPlaybackTimestamp(positionMs: Long): String {
    val totalSec = (positionMs.coerceAtLeast(0L)) / 1_000L
    val hours = totalSec / 3_600L
    val mins = (totalSec % 3_600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
