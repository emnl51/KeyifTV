@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.ExternalPlayerDescriptor
import com.keyif.tv.domain.player.PlaybackSpeedPreset
import com.keyif.tv.domain.player.PlayerResizeMode
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvOverscan
import kotlin.math.roundToInt

enum class PlayerOsdIconType {
    PLAY_PAUSE,
    SEEK,
    SPEED,
    RESIZE,
    VOLUME,
    AUDIO,
    SUBTITLE,
    LOCK,
    INFO
}

data class PlayerOsdEvent(
    val id: Long = System.nanoTime(),
    val iconType: PlayerOsdIconType,
    val title: String,
    val detail: String = ""
)

class PlayerControlFocusTargets {
    val exitButtonFocus = FocusRequester()
    val episodesButtonFocus = FocusRequester()
    val topSourcesButtonFocus = FocusRequester()
    val rewindButtonFocus = FocusRequester()
    val playPauseButtonFocus = FocusRequester()
    val forwardButtonFocus = FocusRequester()
    val seekBarFocus = FocusRequester()
    val lockButtonFocus = FocusRequester()
    val resizeButtonFocus = FocusRequester()
    val speedButtonFocus = FocusRequester()
    val subtitleButtonFocus = FocusRequester()
    val sourceButtonFocus = FocusRequester()
    val tracksButtonFocus = FocusRequester()
    val unlockButtonFocus = FocusRequester()
}

@Composable
fun CloudStreamInternalPlayerOverlay(
    mediaTitle: String,
    mediaType: MediaType,
    episodeLabel: String,
    qualityBadge: String,
    activeSourceTitle: String,
    statusSubtitleText: String,
    isTrailerMode: Boolean,
    isMedia3Active: Boolean,
    isBuffering: Boolean,
    controlsVisible: Boolean,
    isControlsLocked: Boolean,
    lockBadgeVisible: Boolean,
    controlsFocusAllowed: Boolean,
    activeMenu: PlayerTopRightMenu,
    trackState: PlayerTrackState,
    positionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long,
    isSeeking: Boolean,
    seekPreviewPositionMs: Long,
    seekDeltaAccumulatedMs: Long,
    seekPreviewBitmap: Bitmap?,
    rollbackNoticeMessage: String?,
    osdEvent: PlayerOsdEvent?,
    focusTargets: PlayerControlFocusTargets,
    onExit: () -> Unit,
    onUnlockControls: () -> Unit,
    onToggleLockControls: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onScrubStep: (Long) -> Unit,
    onScrubTo: (Long, Boolean) -> Unit,
    onOpenMenu: (PlayerTopRightMenu, FocusRequester?) -> Unit,
    onUserInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        // 1. Floating OSD Banner (visible when controls are visible OR hidden, above center/top)
        AnimatedVisibility(
            visible = osdEvent != null && activeMenu == PlayerTopRightMenu.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (controlsVisible && !isControlsLocked) TvOverscan.Vertical + 66.dp else TvOverscan.Vertical)
        ) {
            osdEvent?.let { event ->
                PlayerOsdPill(event = event)
            }
        }

        // 2. Locked Mode Compact Unlock Pill
        AnimatedVisibility(
            visible = isControlsLocked && lockBadgeVisible && activeMenu == PlayerTopRightMenu.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = TvOverscan.Vertical + 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .background(KeyifTvColors.Background.copy(alpha = 0.92f), RoundedCornerShape(999.dp))
                    .border(1.5.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.85f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("player_locked_pill"),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Kontroller kilitli",
                    tint = KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Kontroller Kilitli",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
                KeyifTvButton(
                    onClick = {
                        onUserInteraction()
                        onUnlockControls()
                    },
                    containerColor = KeyifTvColors.PrimaryAmber,
                    contentColor = Color(0xFF0B0E14),
                    focusedContainerColor = Color(0xFFFBBF24),
                    focusedContentColor = Color(0xFF0B0E14),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .focusRequester(focusTargets.unlockButtonFocus)
                        .testTag("player_unlock_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text("Kilidi Aç", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }

        // 3. Full Unified Internal Player Controls (Top Bar + Center Controls + Timeline + CloudStream Bottom Strip)
        AnimatedVisibility(
            visible = controlsVisible && !isControlsLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties {
                        canFocus = controlsFocusAllowed
                    }
            ) {
                // Top Gradient + CloudStream Top Header Bar
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0.0f to KeyifTvColors.Background.copy(alpha = 0.92f),
                                0.72f to KeyifTvColors.Background.copy(alpha = 0.58f),
                                1.0f to Color.Transparent
                            )
                        )
                        .padding(
                            start = TvOverscan.Horizontal,
                            top = TvOverscan.Vertical,
                            end = TvOverscan.Horizontal,
                            bottom = 24.dp
                        )
                        .focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KeyifTvOutlinedButton(
                                onClick = {
                                    onUserInteraction()
                                    onExit()
                                },
                                borderColor = KeyifTvColors.HairlineBorder,
                                focusedBorderColor = KeyifTvColors.PrimaryAmber,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .focusRequester(focusTargets.exitButtonFocus)
                                    .testTag("player_exit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Geri",
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Geri", modifier = Modifier.padding(start = 6.dp))
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = mediaTitle.ifBlank { "Keyif TV Oynatıcı" },
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = KeyifTvColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .testTag("player_title_label")
                                    )
                                    if (episodeLabel.isNotBlank()) {
                                        Text(
                                            text = episodeLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color(0xFF0B0E14),
                                            modifier = Modifier
                                                .background(KeyifTvColors.PrimaryAmber, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                                .testTag("player_episode_badge")
                                        )
                                    }
                                    if (qualityBadge.isNotBlank()) {
                                        Text(
                                            text = qualityBadge,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = KeyifTvColors.PrimaryAmber,
                                            modifier = Modifier
                                                .background(KeyifTvColors.Surface.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                                                .border(1.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                                .testTag("player_quality_badge")
                                        )
                                    }
                                    if (isMedia3Active && kotlin.math.abs(trackState.playbackSpeed - 1.0f) > 0.02f) {
                                        Text(
                                            text = PlaybackSpeedPreset.formatLabel(trackState.playbackSpeed),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = KeyifTvColors.TextPrimary,
                                            modifier = Modifier
                                                .background(KeyifTvColors.Surface.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
                                                .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 7.dp, vertical = 3.dp)
                                                .testTag("player_speed_badge")
                                        )
                                    }
                                }

                                Text(
                                    text = statusSubtitleText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KeyifTvColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("player_source_summary_label")
                                )

                                if (isMedia3Active) {
                                    PlayerMedia3TrackSummaryLine(
                                        trackState = trackState,
                                        activeSourceTitle = activeSourceTitle
                                    )
                                }
                            }
                        }

                        // Top-right quick actions: Episodes for TV series + Sources shortcut in WebView mode
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isTrailerMode && !isMedia3Active) {
                                val sourcesOpen = activeMenu == PlayerTopRightMenu.SOURCES
                                KeyifTvOutlinedButton(
                                    onClick = {
                                        onUserInteraction()
                                        onOpenMenu(
                                            if (sourcesOpen) PlayerTopRightMenu.NONE else PlayerTopRightMenu.SOURCES,
                                            focusTargets.topSourcesButtonFocus
                                        )
                                    },
                                    containerColor = if (sourcesOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                                    contentColor = if (sourcesOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                                    borderColor = KeyifTvColors.PrimaryAmber,
                                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .focusRequester(focusTargets.topSourcesButtonFocus)
                                        .testTag("player_sources_menu_button")
                                ) {
                                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("Kaynaklar", modifier = Modifier.padding(start = 6.dp))
                                }
                            }

                            if (mediaType == MediaType.TV && !isTrailerMode) {
                                val episodesOpen = activeMenu == PlayerTopRightMenu.EPISODES
                                KeyifTvOutlinedButton(
                                    onClick = {
                                        onUserInteraction()
                                        onOpenMenu(
                                            if (episodesOpen) PlayerTopRightMenu.NONE else PlayerTopRightMenu.EPISODES,
                                            focusTargets.episodesButtonFocus
                                        )
                                    },
                                    containerColor = if (episodesOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                                    contentColor = if (episodesOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                                    borderColor = KeyifTvColors.HairlineBorder,
                                    focusedBorderColor = KeyifTvColors.PrimaryAmber,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .focusRequester(focusTargets.episodesButtonFocus)
                                        .testTag("player_episodes_menu_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.List,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text("Bölümler", modifier = Modifier.padding(start = 6.dp))
                                }
                            }
                        }
                    }

                    rollbackNoticeMessage?.let { notice ->
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.TextPrimary,
                            modifier = Modifier
                                .background(KeyifTvColors.CrimsonAlert.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                .testTag("player_rollback_notice")
                        )
                    }
                }

                // Center Playback Controls (Rewind / Play-Pause / Forward) when Media3 Direct Stream is active
                if (isMedia3Active) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .focusGroup(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .focusRestorer { focusTargets.playPauseButtonFocus }
                                .testTag("player_center_controls"),
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CenterSeekCircleButton(
                                icon = Icons.Filled.Replay10,
                                contentDescription = "10 saniye geri sar",
                                label = "-10 sn",
                                enabled = trackState.isSeekable,
                                onClick = {
                                    onUserInteraction()
                                    onSeekBy(-10_000L)
                                },
                                modifier = Modifier
                                    .focusRequester(focusTargets.rewindButtonFocus)
                                    .testTag("player_seek_back_button")
                            )

                            CenterPlayPauseCircleButton(
                                isPlaying = trackState.isPlaying,
                                onClick = {
                                    onUserInteraction()
                                    onTogglePlayPause()
                                },
                                modifier = Modifier
                                    .focusRequester(focusTargets.playPauseButtonFocus)
                                    .testTag("player_play_pause_button")
                            )

                            CenterSeekCircleButton(
                                icon = Icons.Filled.Forward10,
                                contentDescription = "10 saniye ileri sar",
                                label = "+10 sn",
                                enabled = trackState.isSeekable,
                                onClick = {
                                    onUserInteraction()
                                    onSeekBy(10_000L)
                                },
                                modifier = Modifier
                                    .focusRequester(focusTargets.forwardButtonFocus)
                                    .testTag("player_seek_forward_button")
                            )
                        }

                        if (isBuffering) {
                            Text(
                                text = "Önbelleğe alınıyor...",
                                style = MaterialTheme.typography.labelMedium,
                                color = KeyifTvColors.PrimaryAmber,
                                modifier = Modifier
                                    .background(KeyifTvColors.Background.copy(alpha = 0.82f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .testTag("player_center_buffering_chip")
                            )
                        }
                    }

                    // Bottom Gradient + Timeline (with Seek Preview) + CloudStream 6-Button Strip
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.28f to KeyifTvColors.Background.copy(alpha = 0.72f),
                                    1.0f to KeyifTvColors.Background.copy(alpha = 0.95f)
                                )
                            )
                            .padding(
                                start = TvOverscan.Horizontal,
                                end = TvOverscan.Horizontal,
                                top = 28.dp,
                                bottom = TvOverscan.Vertical
                            ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val effectivePos = if (isSeeking) seekPreviewPositionMs else positionMs
                        CloudStreamTimelineSection(
                            positionMs = effectivePos,
                            durationMs = durationMs,
                            bufferedPositionMs = bufferedPositionMs,
                            isSeekable = trackState.isSeekable,
                            isSeeking = isSeeking,
                            seekDeltaAccumulatedMs = seekDeltaAccumulatedMs,
                            canPreviewFrames = trackState.canPreviewSeekFrames,
                            previewBitmap = seekPreviewBitmap,
                            seekBarFocus = focusTargets.seekBarFocus,
                            onScrubStep = { delta ->
                                onUserInteraction()
                                onScrubStep(delta)
                            },
                            onScrubTo = { target, commit ->
                                onUserInteraction()
                                onScrubTo(target, commit)
                            },
                            onCenterClick = {
                                onUserInteraction()
                                onTogglePlayPause()
                            },
                            onMoveUpToPlayPause = {
                                runCatching { focusTargets.playPauseButtonFocus.requestFocus() }
                            },
                            onMoveDownToBottomBar = {
                                runCatching { focusTargets.lockButtonFocus.requestFocus() }
                            }
                        )

                        // EXACT CloudStream Order:
                        // 1. Lock -> 2. Resize -> 3. Speed -> 4. Subtitle -> 5. Source -> 6. Tracks
                        CloudStreamBottomActionStrip(
                            trackState = trackState,
                            activeMenu = activeMenu,
                            focusTargets = focusTargets,
                            onLockClick = {
                                onUserInteraction()
                                onToggleLockControls()
                            },
                            onResizeClick = {
                                onUserInteraction()
                                onOpenMenu(
                                    if (activeMenu == PlayerTopRightMenu.RESIZE) PlayerTopRightMenu.NONE else PlayerTopRightMenu.RESIZE,
                                    focusTargets.resizeButtonFocus
                                )
                            },
                            onSpeedClick = {
                                onUserInteraction()
                                onOpenMenu(
                                    if (activeMenu == PlayerTopRightMenu.SPEED) PlayerTopRightMenu.NONE else PlayerTopRightMenu.SPEED,
                                    focusTargets.speedButtonFocus
                                )
                            },
                            onSubtitleClick = {
                                onUserInteraction()
                                onOpenMenu(
                                    if (activeMenu == PlayerTopRightMenu.SUBTITLES) PlayerTopRightMenu.NONE else PlayerTopRightMenu.SUBTITLES,
                                    focusTargets.subtitleButtonFocus
                                )
                            },
                            onSourceClick = {
                                onUserInteraction()
                                onOpenMenu(
                                    if (activeMenu == PlayerTopRightMenu.SOURCES) PlayerTopRightMenu.NONE else PlayerTopRightMenu.SOURCES,
                                    focusTargets.sourceButtonFocus
                                )
                            },
                            onTracksClick = {
                                onUserInteraction()
                                onOpenMenu(
                                    if (activeMenu == PlayerTopRightMenu.AUDIO) PlayerTopRightMenu.NONE else PlayerTopRightMenu.AUDIO,
                                    focusTargets.tracksButtonFocus
                                )
                            }
                        )
                    }
                } else {
                    // Honest WebView / Embed bottom status bar + Lock & Sources shortcuts
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(
                                start = TvOverscan.Horizontal,
                                end = TvOverscan.Horizontal,
                                bottom = TvOverscan.Vertical
                            ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerBottomControlBar(
                            isMedia3Active = false,
                            isTrailerMode = isTrailerMode,
                            activeSourceTitle = activeSourceTitle,
                            trackState = trackState,
                            modifier = Modifier.weight(1f)
                        )
                        if (!isTrailerMode) {
                            CloudStreamStripActionButton(
                                icon = Icons.Filled.Lock,
                                label = "Kilitle",
                                isActive = false,
                                onClick = {
                                    onUserInteraction()
                                    onToggleLockControls()
                                },
                                modifier = Modifier
                                    .focusRequester(focusTargets.lockButtonFocus)
                                    .testTag("player_bottom_lock_button")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudStreamTimelineSection(
    positionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long,
    isSeekable: Boolean,
    isSeeking: Boolean,
    seekDeltaAccumulatedMs: Long,
    canPreviewFrames: Boolean,
    previewBitmap: Bitmap?,
    seekBarFocus: FocusRequester,
    onScrubStep: (Long) -> Unit,
    onScrubTo: (Long, Boolean) -> Unit,
    onCenterClick: () -> Unit,
    onMoveUpToPlayPause: () -> Unit,
    onMoveDownToBottomBar: () -> Unit
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val playedFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = (bufferedPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(playedFraction, 1f)
    val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)

    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    var barWidthPx by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isSeeking) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val maxWidthPx = with(density) { maxWidth.toPx() }
                val cardWidthDp = if (canPreviewFrames && previewBitmap != null) 204.dp else 156.dp
                val cardWidthPx = with(density) { cardWidthDp.toPx() }
                val idealX = (playedFraction * maxWidthPx) - (cardWidthPx / 2f)
                val clampedX = idealX.coerceIn(0f, (maxWidthPx - cardWidthPx).coerceAtLeast(0f))

                Column(
                    modifier = Modifier
                        .offset { IntOffset(clampedX.roundToInt(), 0) }
                        .width(cardWidthDp)
                        .background(KeyifTvColors.Surface.copy(alpha = 0.96f), RoundedCornerShape(12.dp))
                        .border(1.5.dp, KeyifTvColors.PrimaryAmber, RoundedCornerShape(12.dp))
                        .padding(8.dp)
                        .testTag("player_seek_preview_card"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (canPreviewFrames && previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Sahne önizlemesi",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .testTag("player_seek_preview_frame")
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatPlaybackTimestamp(positionMs),
                            style = MaterialTheme.typography.titleMedium,
                            color = KeyifTvColors.TextPrimary,
                            modifier = Modifier.testTag("player_seek_preview_time")
                        )
                        if (seekDeltaAccumulatedMs != 0L) {
                            val secDelta = seekDeltaAccumulatedMs / 1_000L
                            val prefix = if (secDelta > 0L) "+" else ""
                            Text(
                                text = "$prefix${secDelta} sn",
                                style = MaterialTheme.typography.labelMedium,
                                color = KeyifTvColors.PrimaryAmber,
                                modifier = Modifier.testTag("player_seek_preview_delta")
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatPlaybackTimestamp(positionMs),
                style = MaterialTheme.typography.labelLarge,
                color = KeyifTvColors.TextPrimary,
                modifier = Modifier.testTag("player_elapsed_time")
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 36.dp)
                    .focusRequester(seekBarFocus)
                    .focusable(enabled = isSeekable, interactionSource = interactionSource)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> {
                                if (isSeekable) {
                                    onScrubStep(-10_000L)
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.DirectionRight -> {
                                if (isSeekable) {
                                    onScrubStep(10_000L)
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                onCenterClick()
                                true
                            }
                            Key.DirectionUp -> {
                                onMoveUpToPlayPause()
                                true
                            }
                            Key.DirectionDown -> {
                                onMoveDownToBottomBar()
                                true
                            }
                            else -> false
                        }
                    }
                    .pointerInput(isSeekable, durationMs) {
                        if (!isSeekable || durationMs <= 0L) return@pointerInput
                        detectTapGestures { offset ->
                            val frac = (offset.x / barWidthPx).coerceIn(0f, 1f)
                            onScrubTo((frac * durationMs).toLong(), true)
                        }
                    }
                    .pointerInput(isSeekable, durationMs) {
                        if (!isSeekable || durationMs <= 0L) return@pointerInput
                        var lastDragTargetMs = positionMs
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                onScrubTo(lastDragTargetMs, true)
                            }
                        ) { change, _ ->
                            val frac = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                            lastDragTargetMs = (frac * durationMs).toLong()
                            onScrubTo(lastDragTargetMs, false)
                        }
                    }
                    .testTag("player_seek_bar"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                ) {
                    val trackHeight = if (isFocused || isSeeking) 7.dp.toPx() else 5.dp.toPx()
                    val centerY = size.height / 2f
                    val topY = centerY - trackHeight / 2f
                    val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

                    // Background track
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.24f),
                        topLeft = Offset(0f, topY),
                        size = Size(size.width, trackHeight),
                        cornerRadius = radius
                    )
                    // Buffered progress
                    drawRoundRect(
                        color = KeyifTvColors.PrimaryAmber.copy(alpha = 0.35f),
                        topLeft = Offset(0f, topY),
                        size = Size(size.width * bufferedFraction, trackHeight),
                        cornerRadius = radius
                    )
                    // Played progress
                    val playedW = size.width * playedFraction
                    drawRoundRect(
                        color = KeyifTvColors.PrimaryAmber,
                        topLeft = Offset(0f, topY),
                        size = Size(playedW, trackHeight),
                        cornerRadius = radius
                    )
                    // Thumb
                    val thumbRadius = if (isFocused || isSeeking) 9.dp.toPx() else 6.dp.toPx()
                    if (isFocused) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.35f),
                            radius = thumbRadius + 5.dp.toPx(),
                            center = Offset(playedW.coerceIn(0f, size.width), centerY)
                        )
                    }
                    drawCircle(
                        color = if (isFocused) Color(0xFFFBBF24) else KeyifTvColors.PrimaryAmber,
                        radius = thumbRadius,
                        center = Offset(playedW.coerceIn(0f, size.width), centerY)
                    )
                }
            }

            Text(
                text = if (durationMs > 0L) "-${formatPlaybackTimestamp(remainingMs)}" else "00:00",
                style = MaterialTheme.typography.labelLarge,
                color = KeyifTvColors.TextSecondary,
                modifier = Modifier.testTag("player_remaining_time")
            )
        }
    }
}

/**
 * Exact CloudStream horizontal bottom strip:
 * 1. Lock -> 2. Resize -> 3. Speed -> 4. Subtitle -> 5. Source -> 6. Tracks
 */
@Composable
private fun CloudStreamBottomActionStrip(
    trackState: PlayerTrackState,
    activeMenu: PlayerTopRightMenu,
    focusTargets: PlayerControlFocusTargets,
    onLockClick: () -> Unit,
    onResizeClick: () -> Unit,
    onSpeedClick: () -> Unit,
    onSubtitleClick: () -> Unit,
    onSourceClick: () -> Unit,
    onTracksClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(KeyifTvColors.Surface.copy(alpha = 0.88f), RoundedCornerShape(16.dp))
            .border(1.dp, KeyifTvColors.HairlineBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .focusRestorer { focusTargets.lockButtonFocus }
            .testTag("player_bottom_control_bar"),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Lock
        CloudStreamStripActionButton(
            icon = Icons.Filled.Lock,
            label = "Kilitle",
            isActive = false,
            onClick = onLockClick,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusTargets.lockButtonFocus)
                .testTag("player_bottom_lock_button")
        )

        // 2. Resize
        CloudStreamStripActionButton(
            icon = Icons.Filled.AspectRatio,
            label = "Boyut · ${trackState.resizeMode.shortLabel}",
            isActive = activeMenu == PlayerTopRightMenu.RESIZE || trackState.resizeMode != PlayerResizeMode.FIT,
            onClick = onResizeClick,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusTargets.resizeButtonFocus)
                .testTag("player_bottom_resize_button")
        )

        // 3. Speed
        CloudStreamStripActionButton(
            icon = Icons.Filled.Speed,
            label = "Hız · ${PlaybackSpeedPreset.formatLabel(trackState.playbackSpeed)}",
            isActive = activeMenu == PlayerTopRightMenu.SPEED ||
                kotlin.math.abs(trackState.playbackSpeed - 1.0f) > 0.02f,
            onClick = onSpeedClick,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusTargets.speedButtonFocus)
                .testTag("player_bottom_speed_button")
        )

        // 4. Subtitle
        val subtitleBadge = when {
            trackState.subtitlesDisabled -> "Kapalı"
            trackState.selectedSubtitleTrack != null -> trackState.selectedSubtitleTrack!!.languageCode.uppercase()
                .ifBlank { "Açık" }
            else -> ""
        }
        CloudStreamStripActionButton(
            icon = Icons.Filled.Subtitles,
            label = if (subtitleBadge.isNotBlank()) "Altyazı · $subtitleBadge" else "Altyazı",
            isActive = activeMenu == PlayerTopRightMenu.SUBTITLES || trackState.selectedSubtitleTrack != null,
            onClick = onSubtitleClick,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusTargets.subtitleButtonFocus)
                .testTag("player_bottom_subtitle_button")
        )

        // 5. Source
        CloudStreamStripActionButton(
            icon = Icons.Filled.Tune,
            label = "Kaynak",
            isActive = activeMenu == PlayerTopRightMenu.SOURCES,
            onClick = onSourceClick,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusTargets.sourceButtonFocus)
                .testTag("player_bottom_source_button")
        )

        // 6. Tracks (Audio)
        val audioShort = trackState.selectedAudioTrack?.languageCode?.uppercase()?.takeIf { it.isNotBlank() }
        CloudStreamStripActionButton(
            icon = Icons.Filled.Audiotrack,
            label = if (audioShort != null) "Ses · $audioShort" else "Ses",
            isActive = activeMenu == PlayerTopRightMenu.AUDIO || trackState.hasMultipleAudioTracks,
            onClick = onTracksClick,
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusTargets.tracksButtonFocus)
                .testTag("player_bottom_tracks_button")
        )
    }
}

@Composable
private fun CloudStreamStripActionButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)

    val containerColor = when {
        isFocused -> KeyifTvColors.PrimaryAmber
        isActive -> KeyifTvColors.PrimaryAmber.copy(alpha = 0.16f)
        else -> Color.Transparent
    }
    val contentColor = when {
        isFocused -> Color(0xFF0B0E14)
        isActive -> KeyifTvColors.PrimaryAmber
        else -> KeyifTvColors.TextPrimary
    }
    val borderColor = when {
        isFocused -> Color.White.copy(alpha = 0.85f)
        isActive -> KeyifTvColors.PrimaryAmber.copy(alpha = 0.55f)
        else -> Color.Transparent
    }

    Row(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(containerColor, shape)
            .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CenterPlayPauseCircleButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val containerColor = if (isFocused) KeyifTvColors.PrimaryAmber else KeyifTvColors.Background.copy(alpha = 0.82f)
    val contentColor = if (isFocused) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary
    val borderColor = if (isFocused) Color.White else KeyifTvColors.PrimaryAmber.copy(alpha = 0.78f)

    Box(
        modifier = modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(containerColor, CircleShape)
            .border(2.dp, borderColor, CircleShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = if (isPlaying) "Duraklat" else "Oynat",
            tint = contentColor,
            modifier = Modifier.size(36.dp)
        )
    }
}

@Composable
private fun CenterSeekCircleButton(
    icon: ImageVector,
    contentDescription: String,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val containerColor = when {
        !enabled -> KeyifTvColors.Background.copy(alpha = 0.45f)
        isFocused -> KeyifTvColors.PrimaryAmber
        else -> KeyifTvColors.Background.copy(alpha = 0.76f)
    }
    val contentColor = when {
        !enabled -> KeyifTvColors.TextMuted
        isFocused -> Color(0xFF0B0E14)
        else -> KeyifTvColors.TextPrimary
    }
    val borderColor = when {
        isFocused && enabled -> Color.White
        enabled -> KeyifTvColors.HairlineBorder
        else -> Color.Transparent
    }

    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor, RoundedCornerShape(16.dp))
            .then(if (borderColor != Color.Transparent) Modifier.border(1.5.dp, borderColor, RoundedCornerShape(16.dp)) else Modifier)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(26.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor
        )
    }
}

@Composable
private fun PlayerOsdPill(event: PlayerOsdEvent) {
    val icon = when (event.iconType) {
        PlayerOsdIconType.PLAY_PAUSE -> Icons.Filled.PlayArrow
        PlayerOsdIconType.SEEK -> Icons.Filled.Forward10
        PlayerOsdIconType.SPEED -> Icons.Filled.Speed
        PlayerOsdIconType.RESIZE -> Icons.Filled.AspectRatio
        PlayerOsdIconType.VOLUME -> Icons.Filled.VolumeUp
        PlayerOsdIconType.AUDIO -> Icons.Filled.Audiotrack
        PlayerOsdIconType.SUBTITLE -> Icons.Filled.Subtitles
        PlayerOsdIconType.LOCK -> Icons.Filled.Lock
        PlayerOsdIconType.INFO -> Icons.Filled.Info
    }

    Row(
        modifier = Modifier
            .background(KeyifTvColors.Background.copy(alpha = 0.90f), RoundedCornerShape(999.dp))
            .border(1.5.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag("player_transient_osd"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = KeyifTvColors.PrimaryAmber,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = if (event.detail.isNotBlank()) "${event.title} · ${event.detail}" else event.title,
            style = MaterialTheme.typography.titleMedium,
            color = KeyifTvColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ExternalPlayerChooserOverlay(
    mediaTitle: String,
    episodeLabel: String,
    sourceTitle: String,
    installedPlayers: List<ExternalPlayerDescriptor>,
    compatibilityWarnings: Map<String, String>,
    onSelectInternalPlayer: () -> Unit,
    onSelectExternalPlayer: (ExternalPlayerDescriptor) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val internalFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { internalFocus.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 560.dp)
                .background(KeyifTvColors.Surface.copy(alpha = 0.97f), RoundedCornerShape(18.dp))
                .border(1.5.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.85f), RoundedCornerShape(18.dp))
                .padding(24.dp)
                .focusRestorer()
                .testTag("external_player_chooser_dialog"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Oynatıcı Seç",
                    style = MaterialTheme.typography.headlineMedium,
                    color = KeyifTvColors.TextPrimary
                )
                val subtitle = listOf(mediaTitle, episodeLabel, sourceTitle)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "internal_option") {
                    KeyifTvButton(
                        onClick = onSelectInternalPlayer,
                        containerColor = KeyifTvColors.PrimaryAmber,
                        contentColor = Color(0xFF0B0E14),
                        focusedContainerColor = Color(0xFFFBBF24),
                        focusedContentColor = Color(0xFF0B0E14),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(internalFocus)
                            .testTag("chooser_internal_player_button")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Dahili Oynatıcı (KeyifTV)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Tam ses, altyazı, hız, ekran boyutu ve kaynak geçiş desteği",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF0B0E14).copy(alpha = 0.82f)
                            )
                        }
                    }
                }

                if (installedPlayers.isEmpty()) {
                    item(key = "no_external_installed") {
                        Text(
                            text = "Cihazda uyumlu harici oynatıcı (VLC, MPV, Just Player, Kodi) tespit edilmedi.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeyifTvColors.TextSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(KeyifTvColors.Background, RoundedCornerShape(12.dp))
                                .padding(14.dp)
                                .testTag("chooser_no_external_text")
                        )
                    }
                } else {
                    itemsIndexed(installedPlayers, key = { _, p -> p.packageName }) { _, player ->
                        val warning = compatibilityWarnings[player.packageName]
                        val enabled = warning == null
                        KeyifTvOutlinedButton(
                            onClick = { if (enabled) onSelectExternalPlayer(player) },
                            enabled = enabled,
                            borderColor = if (enabled) KeyifTvColors.HairlineBorder else KeyifTvColors.CrimsonAlert.copy(alpha = 0.55f),
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chooser_external_${player.packageName}")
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
                                        text = player.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (enabled) KeyifTvColors.TextPrimary else KeyifTvColors.TextMuted
                                    )
                                    val detail = warning ?: buildList {
                                        if (player.capabilities.supportsCustomHeaders) add("Başlıklar")
                                        if (player.capabilities.supportsSubtitles) add("Altyazı")
                                        if (player.capabilities.supportsResumePosition) add("Kaldığı Yer")
                                        if (player.capabilities.supportsReturnResult) add("İlerleme Kaydı")
                                        if (isEmpty()) add("Temel Video Açma")
                                    }.joinToString(" · ")
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (warning != null) KeyifTvColors.CrimsonAlert else KeyifTvColors.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = if (enabled) Icons.Filled.OpenInNew else Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = if (enabled) KeyifTvColors.PrimaryAmber else KeyifTvColors.CrimsonAlert,
                                    modifier = Modifier
                                        .padding(start = 10.dp)
                                        .size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                KeyifTvOutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("chooser_cancel_button")
                ) {
                    Text("Geri Dön")
                }
            }
        }
    }
}

@Composable
fun ExternalPlayerStatusOverlay(
    title: String,
    message: String,
    isBlockedError: Boolean,
    onContinueInternal: () -> Unit,
    onChooseAnotherPlayer: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { primaryFocus.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.84f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 560.dp)
                .background(KeyifTvColors.Surface, RoundedCornerShape(18.dp))
                .border(
                    1.5.dp,
                    if (isBlockedError) KeyifTvColors.CrimsonAlert else KeyifTvColors.PrimaryAmber,
                    RoundedCornerShape(18.dp)
                )
                .padding(24.dp)
                .testTag("external_player_status_overlay"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = KeyifTvColors.TextPrimary
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = KeyifTvColors.TextSecondary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KeyifTvButton(
                    onClick = onContinueInternal,
                    containerColor = KeyifTvColors.PrimaryAmber,
                    contentColor = Color(0xFF0B0E14),
                    modifier = Modifier
                        .focusRequester(primaryFocus)
                        .testTag("external_fallback_internal_button")
                ) {
                    Text("Dahili Oynatıcıda Aç")
                }
                if (onChooseAnotherPlayer != null) {
                    KeyifTvOutlinedButton(
                        onClick = onChooseAnotherPlayer,
                        modifier = Modifier.testTag("external_choose_other_button")
                    ) {
                        Text("Oynatıcı Değiştir")
                    }
                }
                KeyifTvOutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("external_back_button")
                ) {
                    Text("Çıkış")
                }
            }
        }
    }
}
