@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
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
    controlsLocked: Boolean = false,
    playPauseFocusRequester: FocusRequester = remember { FocusRequester() },
    seekBarFocusRequester: FocusRequester = remember { FocusRequester() },
    subtitlesButtonFocus: FocusRequester,
    nativeMedia3ButtonFocus: FocusRequester = remember { FocusRequester() },
    bottomSourcesButtonFocus: FocusRequester,
    lockControlsButtonFocus: FocusRequester = remember { FocusRequester() },
    onInteraction: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekToPosition: (Long) -> Unit = {},
    onOpenSubtitles: () -> Unit,
    onOpenNativeMedia3Controls: () -> Unit = {},
    onOpenSources: () -> Unit,
    onToggleControlsLock: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val canFocusControls = activeMenu == PlayerTopRightMenu.NONE
    val progressRatio = if (durationMs > 0L) {
        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    var seekBarFocused by remember { mutableStateOf(false) }
    var seekBarWidthPx by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Background.copy(alpha = 0.82f), RoundedCornerShape(16.dp))
            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .focusProperties { canFocus = canFocusControls }
            .focusGroup()
            .focusRestorer()
            .testTag("player_bottom_control_bar"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active track summary, lock status & error row
        if (isMedia3Active || controlsLocked) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val selectedAudio = trackState.selectedAudioTrack
                val selectedSub = trackState.selectedSubtitleTrack
                val statusParts = buildList {
                    if (isMedia3Active) {
                        when {
                            selectedAudio != null -> add("Ses: ${selectedAudio.displayName}")
                            !trackState.hasAudioTracks -> add("Ses: Parça bilgisi yok")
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
                    } else {
                        add(if (isTrailerMode) "Web Fragman Oynatıcı" else "Web Oynatıcı · $activeSourceTitle")
                    }
                    if (controlsLocked) {
                        add("Kontroller sabitlendi")
                    }
                }
                Text(
                    text = statusParts.joinToString("  ·  ").ifBlank { activeSourceTitle },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (controlsLocked) KeyifTvColors.PrimaryAmber else KeyifTvColors.TextSecondary,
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

        // Interactive Timeline (current time, D-pad/touch progress bar, total time)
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
                    .height(26.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .focusRequester(seekBarFocusRequester)
                    .onFocusChanged { seekBarFocused = it.isFocused }
                    .focusProperties { canFocus = canFocusControls && isMedia3Active }
                    .focusable(enabled = canFocusControls && isMedia3Active)
                    .onSizeChanged { seekBarWidthPx = it.width }
                    .onPreviewKeyEvent { event ->
                        if (!isMedia3Active || event.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        when (event.key) {
                            Key.DirectionLeft -> {
                                onInteraction()
                                onSeekBackward()
                                true
                            }
                            Key.DirectionRight -> {
                                onInteraction()
                                onSeekForward()
                                true
                            }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                onInteraction()
                                onTogglePlayPause()
                                true
                            }
                            else -> false
                        }
                    }
                    .pointerInput(isMedia3Active, durationMs) {
                        detectTapGestures { offset ->
                            if (isMedia3Active && durationMs > 0L && seekBarWidthPx > 0) {
                                onInteraction()
                                val ratio = (offset.x / seekBarWidthPx.toFloat()).coerceIn(0f, 1f)
                                onSeekToPosition((durationMs * ratio).toLong())
                            }
                        }
                    }
                    .then(
                        if (seekBarFocused) {
                            Modifier
                                .background(KeyifTvColors.PrimaryAmber.copy(alpha = 0.16f), RoundedCornerShape(13.dp))
                                .border(1.5.dp, KeyifTvColors.PrimaryAmber, RoundedCornerShape(13.dp))
                                .padding(horizontal = 6.dp)
                        } else {
                            Modifier.padding(horizontal = 4.dp)
                        }
                    )
                    .testTag("player_seek_bar"),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (seekBarFocused) 8.dp else 6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.24f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressRatio)
                            .height(if (seekBarFocused) 8.dp else 6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(KeyifTvColors.PrimaryAmber)
                    )
                }
                if (seekBarFocused && durationMs > 0L) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        if (progressRatio > 0f) {
                            Box(modifier = Modifier.weight(progressRatio.coerceAtLeast(0.001f)))
                        }
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(2.dp, KeyifTvColors.PrimaryAmber, CircleShape)
                        )
                        if (progressRatio < 1f) {
                            Box(modifier = Modifier.weight((1f - progressRatio).coerceAtLeast(0.001f)))
                        }
                    }
                }
            }

            Text(
                text = if (durationMs > 0L) formatPlaybackTimestamp(durationMs) else "--:--",
                style = MaterialTheme.typography.labelMedium,
                color = KeyifTvColors.TextSecondary,
                modifier = Modifier.testTag("player_duration_label")
            )
        }

        // Single linear horizontal row: Playback controls (left) + Menus & Lock (right)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusRestorer(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMedia3Active) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                        Text("-10 sn", modifier = Modifier.padding(start = 5.dp), maxLines = 1)
                    }

                    KeyifTvButton(
                        onClick = {
                            onInteraction()
                            onTogglePlayPause()
                        },
                        containerColor = KeyifTvColors.PrimaryAmber,
                        contentColor = Color(0xFF0B0E14),
                        focusedContainerColor = Color(0xFFFBBF24),
                        focusedContentColor = Color(0xFF0B0E14),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        modifier = Modifier
                            .focusRequester(playPauseFocusRequester)
                            .testTag("player_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (trackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (trackState.isPlaying) "Duraklat" else "Oynat",
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (trackState.isPlaying) "Duraklat" else "Oynat",
                            modifier = Modifier.padding(start = 6.dp),
                            maxLines = 1
                        )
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
                        Text("+10 sn", modifier = Modifier.padding(start = 5.dp), maxLines = 1)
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                        borderColor = if (trackState.selectedSubtitleTrack != null || trackState.subtitleOffsetMs != 0L) {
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
                        Text("Altyazı", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
                    }

                    KeyifTvOutlinedButton(
                        onClick = {
                            onInteraction()
                            onOpenNativeMedia3Controls()
                        },
                        borderColor = KeyifTvColors.HairlineBorder,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .focusRequester(nativeMedia3ButtonFocus)
                            .testTag("player_native_media3_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Audiotrack,
                            contentDescription = "Media3 Ses ve Parça Menüsü",
                            tint = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Ses / Parça", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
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
                        Text("Kaynak", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
                    }
                }

                KeyifTvOutlinedButton(
                    onClick = {
                        onInteraction()
                        onToggleControlsLock()
                    },
                    containerColor = if (controlsLocked) KeyifTvColors.PrimaryAmber else Color.Transparent,
                    contentColor = if (controlsLocked) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                    borderColor = if (controlsLocked) KeyifTvColors.PrimaryAmber else KeyifTvColors.HairlineBorder,
                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .focusRequester(lockControlsButtonFocus)
                        .testTag("player_lock_controls_button")
                ) {
                    Icon(
                        imageVector = if (controlsLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = if (controlsLocked) "Kontrol kilidini aç" else "Kontrolleri ekrana sabitle",
                        tint = if (controlsLocked) Color(0xFF0B0E14) else KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (controlsLocked) "Sabit" else "Sabitle",
                        modifier = Modifier.padding(start = 6.dp),
                        maxLines = 1
                    )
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
