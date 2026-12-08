@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.theme.KeyifTvColors
import java.util.Locale

@Composable
fun PlayerBottomControlBar(
    isMedia3Active: Boolean,
    isTrailerMode: Boolean,
    activeSourceTitle: String,
    currentPositionMs: Long,
    durationMs: Long,
    trackState: PlayerTrackState,
    activeMenu: PlayerTopRightMenu,
    playPauseFocusRequester: FocusRequester,
    subtitlesButtonFocus: FocusRequester,
    audioButtonFocus: FocusRequester,
    syncButtonFocus: FocusRequester,
    bottomSourcesButtonFocus: FocusRequester,
    onInteraction: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onOpenAudio: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenSources: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canFocusControls = activeMenu == PlayerTopRightMenu.NONE
    val progressRatio = if (durationMs > 0L) {
        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .focusProperties { canFocus = canFocusControls }
            .focusGroup()
            .focusRestorer()
            .testTag("player_bottom_control_bar"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active track summary & offset pill row
        if (isMedia3Active) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val selectedAudio = trackState.selectedAudioTrack
                val selectedSub = trackState.selectedSubtitleTrack
                val statusParts = buildList {
                    selectedAudio?.let { add("Ses: ${it.displayName}") }
                    when {
                        trackState.subtitlesDisabled -> add("Altyazı: Kapalı")
                        selectedSub != null -> add("Altyazı: ${selectedSub.displayName}")
                        trackState.subtitleTracks.isEmpty() -> add("Altyazı yok")
                    }
                    if (trackState.subtitleOffsetMs != 0L) {
                        add("Senk: ${PlayerAutoHidePolicy.formatOffsetMs(trackState.subtitleOffsetMs)}")
                    }
                }
                Text(
                    text = statusParts.joinToString("  ·  ").ifBlank { activeSourceTitle },
                    style = MaterialTheme.typography.labelMedium,
                    color = KeyifTvColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (trackState.activeSubtitleError != null) {
                    Text(
                        text = trackState.activeSubtitleError,
                        style = MaterialTheme.typography.labelMedium,
                        color = KeyifTvColors.CrimsonAlert,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                }
            }
        }

        // Timeline bar + timestamps
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatPlaybackTimestamp(currentPositionMs),
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.TextPrimary,
                modifier = Modifier.testTag("player_position_label")
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.22f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressRatio)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(KeyifTvColors.PrimaryAmber)
                )
            }

            Text(
                text = if (durationMs > 0L) formatPlaybackTimestamp(durationMs) else "--:--",
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.TextSecondary,
                modifier = Modifier.testTag("player_duration_label")
            )
        }

        // Unified Action Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMedia3Active) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KeyifTvButton(
                        onClick = {
                            onInteraction()
                            onTogglePlayPause()
                        },
                        containerColor = KeyifTvColors.PrimaryAmber,
                        contentColor = Color(0xFF0B0E14),
                        focusedContainerColor = Color(0xFFFBBF24),
                        focusedContentColor = Color(0xFF0B0E14),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .focusRequester(playPauseFocusRequester)
                            .testTag("player_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (trackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (trackState.isPlaying) "Duraklat" else "Oynat",
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (trackState.isPlaying) "Duraklat" else "Oynat",
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    KeyifTvOutlinedButton(
                        onClick = {
                            onInteraction()
                            onSeekBackward()
                        },
                        borderColor = KeyifTvColors.HairlineBorder,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("player_seek_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay10,
                            contentDescription = "10 saniye geri",
                            modifier = Modifier.size(18.dp)
                        )
                        Text("-10 sn", modifier = Modifier.padding(start = 4.dp))
                    }

                    KeyifTvOutlinedButton(
                        onClick = {
                            onInteraction()
                            onSeekForward()
                        },
                        borderColor = KeyifTvColors.HairlineBorder,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("player_seek_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forward10,
                            contentDescription = "10 saniye ileri",
                            modifier = Modifier.size(18.dp)
                        )
                        Text("+10 sn", modifier = Modifier.padding(start = 4.dp))
                    }
                }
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
                        .weight(1f, fill = false)
                        .padding(end = 12.dp)
                        .testTag("player_webview_mode_label")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isMedia3Active) {
                    val subtitlesOpen = activeMenu == PlayerTopRightMenu.SUBTITLES
                    KeyifTvOutlinedButton(
                        onClick = {
                            onInteraction()
                            onOpenSubtitles()
                        },
                        containerColor = if (subtitlesOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                        contentColor = if (subtitlesOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                        borderColor = if (trackState.selectedSubtitleTrack != null) {
                            KeyifTvColors.PrimaryAmber
                        } else {
                            KeyifTvColors.HairlineBorder
                        },
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .focusRequester(subtitlesButtonFocus)
                            .testTag("player_subtitles_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Subtitles,
                            contentDescription = null,
                            tint = if (subtitlesOpen) Color(0xFF0B0E14) else KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Altyazı", modifier = Modifier.padding(start = 6.dp))
                    }

                    if (trackState.hasMultipleAudioTracks) {
                        val audioOpen = activeMenu == PlayerTopRightMenu.AUDIO
                        KeyifTvOutlinedButton(
                            onClick = {
                                onInteraction()
                                onOpenAudio()
                            },
                            containerColor = if (audioOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                            contentColor = if (audioOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                            borderColor = KeyifTvColors.PrimaryAmber,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .focusRequester(audioButtonFocus)
                                .testTag("player_audio_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Audiotrack,
                                contentDescription = null,
                                tint = if (audioOpen) Color(0xFF0B0E14) else KeyifTvColors.PrimaryAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Ses / Dil", modifier = Modifier.padding(start = 6.dp))
                        }
                    }

                    if (trackState.hasSupportedSubtitles) {
                        val syncOpen = activeMenu == PlayerTopRightMenu.SYNC
                        val syncLabel = if (trackState.subtitleOffsetMs == 0L) {
                            "Senkronizasyon"
                        } else {
                            "Senk (${PlayerAutoHidePolicy.formatOffsetMs(trackState.subtitleOffsetMs)})"
                        }
                        KeyifTvOutlinedButton(
                            onClick = {
                                onInteraction()
                                onOpenSync()
                            },
                            containerColor = if (syncOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                            contentColor = if (syncOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                            borderColor = if (trackState.subtitleOffsetMs != 0L) {
                                KeyifTvColors.PrimaryAmber
                            } else {
                                KeyifTvColors.HairlineBorder
                            },
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .focusRequester(syncButtonFocus)
                                .testTag("player_sync_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Timer,
                                contentDescription = null,
                                tint = if (syncOpen) Color(0xFF0B0E14) else KeyifTvColors.PrimaryAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(syncLabel, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }

                if (!isTrailerMode) {
                    val sourcesOpen = activeMenu == PlayerTopRightMenu.SOURCES
                    KeyifTvOutlinedButton(
                        onClick = {
                            onInteraction()
                            onOpenSources()
                        },
                        containerColor = if (sourcesOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                        contentColor = if (sourcesOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                        borderColor = KeyifTvColors.PrimaryAmber,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .focusRequester(bottomSourcesButtonFocus)
                            .testTag("player_bottom_sources_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            tint = if (sourcesOpen) Color(0xFF0B0E14) else KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Kaynak", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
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
