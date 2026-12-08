@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.keyif.tv.ui.player

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.data.remote.NetworkClientProvider
import kotlinx.coroutines.delay

@Composable
fun Media3DirectPlayerHost(
    link: ResolvedCloudStreamLink,
    resumePositionMs: Long,
    reloadNonce: Int,
    onBufferingChanged: (Boolean) -> Unit,
    onPlaybackReady: () -> Unit,
    onProgressSample: (positionMs: Long, durationMs: Long) -> Unit,
    onPlaybackError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnBuffering by rememberUpdatedState(onBufferingChanged)
    val currentOnReady by rememberUpdatedState(onPlaybackReady)
    val currentOnProgress by rememberUpdatedState(onProgressSample)
    val currentOnError by rememberUpdatedState(onPlaybackError)

    val httpHeaders = remember(link) {
        buildMap {
            putAll(link.headers)
            if (link.referer.isNotBlank() && keys.none { it.equals("Referer", ignoreCase = true) }) {
                put("Referer", link.referer)
            }
            if (!link.cookies.isNullOrBlank() && keys.none { it.equals("Cookie", ignoreCase = true) }) {
                put("Cookie", link.cookies!!)
            }
            if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                put(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
            }
        }
    }

    val exoPlayer = remember(context, link.url, reloadNonce) {
        val dataSourceFactory = OkHttpDataSource.Factory(NetworkClientProvider.sharedOkHttp)
            .setDefaultRequestProperties(httpHeaders)

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
    }

    var seekApplied by remember(link.url, reloadNonce) { mutableStateOf(false) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> currentOnBuffering(true)
                    Player.STATE_READY -> {
                        currentOnBuffering(false)
                        if (!seekApplied && resumePositionMs >= 15_000L) {
                            seekApplied = true
                            val target = resumePositionMs.coerceAtMost((exoPlayer.duration - 5_000L).coerceAtLeast(0L))
                            if (target > 0L) exoPlayer.seekTo(target)
                        }
                        currentOnReady()
                    }
                    Player.STATE_ENDED -> {
                        currentOnBuffering(false)
                        val dur = exoPlayer.duration.takeIf { it > 0L } ?: return
                        currentOnProgress(dur, dur)
                    }
                    Player.STATE_IDLE -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                currentOnBuffering(false)
                val detail = error.errorCodeName
                currentOnError("Doğrudan oynatıcı hatası ($detail): ${error.localizedMessage ?: "Akış açılamadı"}")
            }
        }

        exoPlayer.addListener(listener)

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(link.url))

        when {
            link.url.contains(".m3u8", ignoreCase = true) || link.streamTypeName.contains("HLS", true) ->
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            link.url.contains(".mpd", ignoreCase = true) || link.streamTypeName.contains("DASH", true) ->
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }

        if (link.subtitles.isNotEmpty()) {
            val subtitleConfigs = link.subtitles.map { sub ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(sub.mimeType)
                    .setLanguage(sub.language)
                    .setLabel(sub.label)
                    .build()
            }
            mediaItemBuilder.setSubtitleConfigurations(subtitleConfigs)
        }

        link.drmConfig?.let { drm ->
            val drmUuid = when {
                drm.scheme.contains("playready", true) -> C.PLAYREADY_UUID
                drm.scheme.contains("clearkey", true) -> C.CLEARKEY_UUID
                else -> C.WIDEVINE_UUID
            }
            mediaItemBuilder.setDrmConfiguration(
                MediaItem.DrmConfiguration.Builder(drmUuid)
                    .setLicenseUri(drm.licenseUrl)
                    .setLicenseRequestHeaders(drm.headers)
                    .build()
            )
        }

        currentOnBuffering(true)
        exoPlayer.setMediaItem(mediaItemBuilder.build())
        exoPlayer.playWhenReady = true
        exoPlayer.prepare()

        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> exoPlayer.pause()
                Lifecycle.Event.ON_RESUME -> exoPlayer.play()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            delay(1_000L)
            val dur = exoPlayer.duration
            val pos = exoPlayer.currentPosition
            if (dur > 0L && pos >= 0L) {
                currentOnProgress(pos, dur)
            }
        }
    }

    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                useController = true
                controllerAutoShow = false
                player = exoPlayer
            }
        },
        update = { playerView ->
            if (playerView.player !== exoPlayer) {
                playerView.player = exoPlayer
            }
        },
        onRelease = { playerView ->
            playerView.player = null
        },
        modifier = modifier
            .fillMaxSize()
            .testTag("media3_player_view")
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.key) {
                    Key.MediaPlayPause, Key.Spacebar -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        true
                    }
                    Key.MediaFastForward, Key.DirectionRight -> {
                        exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(exoPlayer.duration.coerceAtLeast(0L)))
                        true
                    }
                    Key.MediaRewind, Key.DirectionLeft -> {
                        exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                        true
                    }
                    else -> false
                }
            }
    )
}
