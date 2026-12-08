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
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.ui.PlayerView
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import com.keyif.tv.data.remote.NetworkClientProvider
import com.keyif.tv.domain.player.Media3TrackInspector
import com.keyif.tv.domain.player.PlayerAudioTrack
import com.keyif.tv.domain.player.PlayerSubtitleTrack
import com.keyif.tv.domain.player.PlayerTrackState
import java.io.IOException
import kotlinx.coroutines.delay

private const val DEFAULT_MEDIA_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

class Media3PlayerController internal constructor(
    private val exoPlayer: ExoPlayer,
    private val supportedExternalSubtitles: List<ResolvedSubtitleTrack>,
    private val allExternalSubtitles: List<ResolvedSubtitleTrack>,
    private val onTrackStateChanged: (PlayerTrackState) -> Unit
) {
    private var textRenderer: SyncAwareTextRenderer? = null
    private var subtitlesDisabledByUser: Boolean = false
    private val subtitleErrorsByUrl = linkedMapOf<String, String>()
    private var subtitleDecodeError: String? = null
    private var subtitleOffsetMs: Long = 0L

    internal fun attachTextRenderer(renderer: SyncAwareTextRenderer) {
        textRenderer = renderer
        if (subtitleOffsetMs != 0L) {
            sendOffsetToRenderer(subtitleOffsetMs)
        }
    }

    internal fun markSubtitleLoadError(url: String, errorMessage: String) {
        subtitleErrorsByUrl[url] = errorMessage
        publishTrackState()
    }

    internal fun clearSubtitleLoadError(url: String) {
        if (subtitleErrorsByUrl.remove(url) != null) {
            publishTrackState()
        }
    }

    internal fun markSubtitleDecodeError(message: String) {
        subtitleDecodeError = message
        publishTrackState()
    }

    internal fun publishTrackState(tracks: Tracks = exoPlayer.currentTracks) {
        val state = Media3TrackInspector.buildTrackState(
            tracks = tracks,
            subtitlesDisabledByUser = subtitlesDisabledByUser,
            supportedExternalSubtitles = supportedExternalSubtitles,
            allExternalSubtitles = allExternalSubtitles,
            subtitleErrorsByUrl = subtitleErrorsByUrl.toMap(),
            subtitleDecodeError = subtitleDecodeError,
            isPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady,
            subtitleOffsetMs = subtitleOffsetMs
        )
        onTrackStateChanged(state)
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
        publishTrackState()
    }

    fun setPlaying(play: Boolean) {
        if (play) exoPlayer.play() else exoPlayer.pause()
        publishTrackState()
    }

    fun seekBy(deltaMs: Long) {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, dur)
        exoPlayer.seekTo(target)
    }

    fun seekTo(positionMs: Long) {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        exoPlayer.seekTo(positionMs.coerceIn(0L, dur))
    }

    fun currentPositionMs(): Long = exoPlayer.currentPosition.coerceAtLeast(0L)

    fun durationMs(): Long = exoPlayer.duration.takeIf { it > 0L } ?: 0L

    fun selectAudioTrack(track: PlayerAudioTrack) {
        val group = exoPlayer.currentTracks.groups.getOrNull(track.groupIndex) ?: return
        if (group.type != C.TRACK_TYPE_AUDIO || track.trackIndex !in 0 until group.length) return
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
            .build()
        publishTrackState()
    }

    fun selectSubtitleTrack(track: PlayerSubtitleTrack) {
        if (!track.isSupported) return
        val group = exoPlayer.currentTracks.groups.getOrNull(track.groupIndex) ?: return
        if (group.type != C.TRACK_TYPE_TEXT || track.trackIndex !in 0 until group.length) return
        subtitlesDisabledByUser = false
        subtitleDecodeError = null
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
            .build()
        publishTrackState()
    }

    fun disableSubtitles() {
        subtitlesDisabledByUser = true
        subtitleDecodeError = null
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        publishTrackState()
    }

    fun setSubtitleOffsetMs(offsetMs: Long) {
        subtitleOffsetMs = offsetMs
        sendOffsetToRenderer(offsetMs)
        publishTrackState()
    }

    private fun sendOffsetToRenderer(offsetMs: Long) {
        val renderer = textRenderer ?: return
        exoPlayer.createMessage(renderer)
            .setType(SyncAwareTextRenderer.MSG_SET_SUBTITLE_OFFSET_MS)
            .setPayload(offsetMs)
            .send()
    }
}

@Composable
fun Media3DirectPlayerHost(
    link: ResolvedCloudStreamLink,
    resumePositionMs: Long,
    minimumSeekPositionMs: Long = 15_000L,
    reloadNonce: Int,
    onBufferingChanged: (Boolean) -> Unit,
    onPlaybackReady: () -> Unit,
    onProgressSample: (positionMs: Long, durationMs: Long) -> Unit,
    onTrackStateChanged: (PlayerTrackState) -> Unit,
    onControllerReady: (Media3PlayerController?) -> Unit,
    onPlaybackError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentOnBuffering by rememberUpdatedState(onBufferingChanged)
    val currentOnReady by rememberUpdatedState(onPlaybackReady)
    val currentOnProgress by rememberUpdatedState(onProgressSample)
    val currentOnTrackState by rememberUpdatedState(onTrackStateChanged)
    val currentOnControllerReady by rememberUpdatedState(onControllerReady)
    val currentOnError by rememberUpdatedState(onPlaybackError)

    val supportedExternalSubtitles = remember(link) {
        link.subtitles.filter { it.isSupported }
    }

    val videoHeaders = remember(link) {
        buildRequestHeadersMap(
            headers = link.headers,
            referer = link.referer,
            cookies = link.cookies
        )
    }

    val subtitleHeadersByUrl = remember(supportedExternalSubtitles) {
        supportedExternalSubtitles.associate { sub ->
            sub.url to buildRequestHeadersMap(
                headers = sub.headers,
                referer = sub.referer,
                cookies = sub.cookies
            )
        }
    }

    var controllerRef by remember(link.id, link.url, reloadNonce) {
        mutableStateOf<Media3PlayerController?>(null)
    }

    val exoPlayer = remember(context, link.url, reloadNonce) {
        val okHttpFactory = OkHttpDataSource.Factory(NetworkClientProvider.sharedOkHttp)
        val resolvingFactory = ResolvingDataSource.Factory(okHttpFactory) { dataSpec ->
            val targetHeaders = subtitleHeadersByUrl[dataSpec.uri.toString()] ?: videoHeaders
            dataSpec.withAdditionalHeaders(targetHeaders)
        }

        val renderersFactory = SyncAwareRenderersFactory(
            context = context,
            initialOffsetMsProvider = { 0L },
            onTextRendererCreated = { renderer ->
                controllerRef?.attachTextRenderer(renderer)
            },
            onSubtitleError = { errMsg ->
                controllerRef?.markSubtitleDecodeError(errMsg)
            }
        )

        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .build()
    }

    val controller = remember(exoPlayer, supportedExternalSubtitles, link.subtitles) {
        Media3PlayerController(
            exoPlayer = exoPlayer,
            supportedExternalSubtitles = supportedExternalSubtitles,
            allExternalSubtitles = link.subtitles,
            onTrackStateChanged = { state -> currentOnTrackState(state) }
        ).also {
            controllerRef = it
        }
    }

    var seekApplied by remember(link.url, reloadNonce) { mutableStateOf(false) }

    DisposableEffect(exoPlayer, controller) {
        currentOnControllerReady(controller)
        controller.publishTrackState()

        val supportedSubUrls = supportedExternalSubtitles.map { it.url }.toSet()

        val playerListener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> currentOnBuffering(true)
                    Player.STATE_READY -> {
                        currentOnBuffering(false)
                        if (!seekApplied && resumePositionMs >= minimumSeekPositionMs) {
                            seekApplied = true
                            val rawDur = exoPlayer.duration
                            val target = if (rawDur > 5_000L) {
                                resumePositionMs.coerceAtMost(rawDur - 2_000L).coerceAtLeast(0L)
                            } else {
                                resumePositionMs
                            }
                            if (target > 0L) exoPlayer.seekTo(target)
                        }
                        val dur = exoPlayer.duration.takeIf { it > 0L } ?: 0L
                        if (dur > 0L) {
                            currentOnProgress(exoPlayer.currentPosition.coerceAtLeast(0L), dur)
                        }
                        controller.publishTrackState()
                        currentOnReady()
                    }
                    Player.STATE_ENDED -> {
                        currentOnBuffering(false)
                        controller.publishTrackState()
                        val dur = exoPlayer.duration.takeIf { it > 0L } ?: return
                        currentOnProgress(dur, dur)
                    }
                    Player.STATE_IDLE -> Unit
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                controller.publishTrackState(tracks)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                controller.publishTrackState()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                controller.publishTrackState()
            }

            override fun onPlayerError(error: PlaybackException) {
                currentOnBuffering(false)
                val detail = error.errorCodeName
                currentOnError("Doğrudan oynatıcı hatası ($detail): ${error.localizedMessage ?: "Akış açılamadı"}")
            }
        }

        val analyticsListener = object : AnalyticsListener {
            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: IOException,
                wasCanceled: Boolean
            ) {
                val requestUri = loadEventInfo.dataSpec.uri.toString()
                if (requestUri in supportedSubUrls || mediaLoadData.trackType == C.TRACK_TYPE_TEXT) {
                    if (requestUri in supportedSubUrls) {
                        controller.markSubtitleLoadError(
                            url = requestUri,
                            errorMessage = "Altyazı yüklenemedi (${error.javaClass.simpleName})"
                        )
                    }
                }
            }

            override fun onLoadCompleted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData
            ) {
                val requestUri = loadEventInfo.dataSpec.uri.toString()
                if (requestUri in supportedSubUrls) {
                    controller.clearSubtitleLoadError(requestUri)
                }
            }
        }

        exoPlayer.addListener(playerListener)
        exoPlayer.addAnalyticsListener(analyticsListener)

        val mediaItemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(link.url))

        when {
            link.url.contains(".m3u8", ignoreCase = true) || link.streamTypeName.contains("HLS", true) ->
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            link.url.contains(".mpd", ignoreCase = true) || link.streamTypeName.contains("DASH", true) ->
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
        }

        if (supportedExternalSubtitles.isNotEmpty()) {
            val subtitleConfigs = supportedExternalSubtitles.mapIndexed { idx, sub ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setId("${Media3TrackInspector.EXTERNAL_SUBTITLE_ID_PREFIX}$idx")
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
            currentOnControllerReady(null)
            exoPlayer.removeListener(playerListener)
            exoPlayer.removeAnalyticsListener(analyticsListener)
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
            delay(500L)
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
                useController = false
                controllerAutoShow = false
                keepScreenOn = true
                isFocusable = false
                isFocusableInTouchMode = false
                player = exoPlayer
            }
        },
        update = { playerView ->
            playerView.useController = false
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
    )
}

internal fun buildRequestHeadersMap(
    headers: Map<String, String>,
    referer: String,
    cookies: String?
): Map<String, String> = buildMap {
    putAll(headers)
    if (referer.isNotBlank() && keys.none { it.equals("Referer", ignoreCase = true) }) {
        put("Referer", referer)
    }
    if (!cookies.isNullOrBlank() && keys.none { it.equals("Cookie", ignoreCase = true) }) {
        put("Cookie", cookies)
    }
    if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
        put("User-Agent", DEFAULT_MEDIA_USER_AGENT)
    }
}
