@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.keyif.tv.ui.player

import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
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
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.PlayerView
import androidx.media3.ui.R as Media3UiR
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import com.keyif.tv.data.remote.NetworkClientProvider
import com.keyif.tv.domain.player.AudioDiagnosticsTracker
import com.keyif.tv.domain.player.AudioMetadataResolver
import com.keyif.tv.domain.player.AudioSelectionCommandResult
import com.keyif.tv.domain.player.AudioSelectionVerification
import com.keyif.tv.domain.player.AudioTrackCatalog
import com.keyif.tv.domain.player.AudioTrackDiscovery
import com.keyif.tv.domain.player.AudioTrackSelector
import com.keyif.tv.domain.player.ExternalSubtitleProcessor
import com.keyif.tv.domain.player.InMemorySubtitleDataSource
import com.keyif.tv.domain.player.InMemorySubtitleStore
import com.keyif.tv.domain.player.Media3TrackInspector
import com.keyif.tv.domain.player.PlayerAudioTrack
import com.keyif.tv.domain.player.PlayerSubtitleTrack
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.domain.player.PlayerVideoQualityTrack
import com.keyif.tv.domain.player.RoutingMediaDataSourceFactory
import com.keyif.tv.domain.player.SeparateDubLinkInfo
import com.keyif.tv.domain.player.SubtitleAppearanceSettings
import com.keyif.tv.domain.player.SubtitleLoadOutcome
import com.keyif.tv.domain.player.SubtitleSearchResult
import com.keyif.tv.domain.player.SubtitleSourceType
import com.keyif.tv.domain.player.ValidatedSubtitlePayload
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DEFAULT_MEDIA_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

class Media3PlayerController internal constructor(
    private val exoPlayer: ExoPlayer,
    private val link: ResolvedCloudStreamLink,
    private val subtitleStore: InMemorySubtitleStore,
    private val coroutineScope: CoroutineScope,
    supportedExternalSubtitles: List<ResolvedSubtitleTrack>,
    allExternalSubtitles: List<ResolvedSubtitleTrack>,
    private val separateDubLinks: List<SeparateDubLinkInfo>,
    initialSubtitlesDisabled: Boolean = false,
    private val preferredSubtitleLanguage: String? = null,
    private val preferredAudioLanguage: String? = null,
    private val playbackSessionKey: String = link.id,
    private val onAudioLanguagePreferenceSelected: (String) -> Unit = {},
    private val audioDiagnostics: AudioDiagnosticsTracker = AudioDiagnosticsTracker(),
    private val onBeforeSubtitleReload: () -> Unit,
    private val onTrackStateChanged: (PlayerTrackState) -> Unit
) {
    private data class PendingAudioSelection(
        val groupIndex: Int,
        val trackIndex: Int,
        val languageCode: String,
        val displayName: String,
        val initialTracksRef: Tracks
    )

    private var textRenderer: SyncAwareTextRenderer? = null
    private var playerViewRef: PlayerView? = null
    private var subtitlesDisabledByUser: Boolean = initialSubtitlesDisabled
    private val dynamicSupportedSubtitles = supportedExternalSubtitles.toMutableList()
    private val dynamicAllSubtitles = allExternalSubtitles.toMutableList()
    private val subtitleErrorsByUrl = linkedMapOf<String, String>()
    private val retryableErrorUrls = linkedSetOf<String>()
    private val attachedExternalSubtitles = linkedMapOf<Int, ValidatedSubtitlePayload>()
    private var subtitleDecodeError: String? = null
    private var subtitleLoadingUrl: String? = null
    private var pendingSelectExternalIdx: Int? = null
    private var hasManualAudioOverride: Boolean = false
    private var autoAppliedPreferredAudio: Boolean = false
    private var preferredAudioAutoSelected: Boolean = false
    private var activeAudioError: String? = null
    private var pendingAudioSelection: PendingAudioSelection? = null
    private var hasVideoOverride: Boolean = false
    private var subtitleOffsetMs: Long = 0L
    private var autoAppliedPreferredExternal: Boolean = false
    private var disposed: Boolean = false

    internal fun attachPlayerView(view: PlayerView?) {
        playerViewRef = view
    }

    internal fun syncControllerVisibility(
        visible: Boolean,
        focusTimelineOnShow: Boolean = false
    ) {
        val playerView = playerViewRef ?: return
        if (visible) {
            playerView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            playerView.showController()
            if (focusTimelineOnShow) {
                focusTimelineBar()
            }
        } else {
            if (playerView.hasFocus()) {
                playerView.clearFocus()
            }
            playerView.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            playerView.hideController()
        }
    }

    internal fun focusTimelineBar(): Boolean {
        val playerView = playerViewRef ?: return false
        playerView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (!playerView.isControllerFullyVisible) {
            playerView.showController()
        }
        val immediate = requestFocusOnTimeBarOrPlayPause(playerView)
        if (!immediate) {
            playerView.post {
                if (!disposed) {
                    requestFocusOnTimeBarOrPlayPause(playerView)
                }
            }
        }
        return immediate
    }

    internal fun focusNativeControllerFromTop(): Boolean {
        val playerView = playerViewRef ?: return false
        playerView.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (!playerView.isControllerFullyVisible) {
            playerView.showController()
        }
        val playPause = playerView.findViewById<View>(Media3UiR.id.exo_play_pause)
        if (playPause != null && playPause.isShown && playPause.isFocusable && playPause.requestFocus()) {
            return true
        }
        return focusTimelineBar()
    }

    private fun requestFocusOnTimeBarOrPlayPause(playerView: PlayerView): Boolean {
        val timeBar = playerView.findViewById<View>(Media3UiR.id.exo_progress)
        if (timeBar != null && timeBar.isShown && timeBar.isFocusable && timeBar.requestFocus()) {
            return true
        }
        val playPause = playerView.findViewById<View>(Media3UiR.id.exo_play_pause)
        if (playPause != null && playPause.isShown && playPause.isFocusable && playPause.requestFocus()) {
            return true
        }
        return false
    }

    internal fun attachTextRenderer(renderer: SyncAwareTextRenderer) {
        textRenderer = renderer
        if (subtitleOffsetMs != 0L) {
            sendOffsetToRenderer(subtitleOffsetMs)
        }
    }

    internal fun markSubtitleLoadError(url: String, errorMessage: String, retryable: Boolean = false) {
        subtitleErrorsByUrl[url] = errorMessage
        if (retryable) {
            retryableErrorUrls.add(url)
        } else {
            retryableErrorUrls.remove(url)
        }
        publishTrackState()
    }

    internal fun clearSubtitleLoadError(url: String) {
        val removed = subtitleErrorsByUrl.remove(url) != null
        val removedRetry = retryableErrorUrls.remove(url)
        if (removed || removedRetry) {
            publishTrackState()
        }
    }

    internal fun markSubtitleDecodeError(message: String) {
        subtitleDecodeError = message
        publishTrackState()
    }

    internal fun resolveSourceUrlForUri(uri: Uri?): String? {
        if (uri == null) return null
        return if (uri.scheme == RoutingMediaDataSourceFactory.MEMORY_SUBTITLE_SCHEME) {
            subtitleStore.get(uri)?.sourceUrl
        } else {
            uri.toString()
        }
    }

    internal fun handleTracksChanged(tracks: Tracks) {
        val audioDiscovery = AudioTrackDiscovery.discover(tracks)
        audioDiagnostics.recordDiscovery(playbackSessionKey, audioDiscovery.diagnosticsReport)
        val catalogedAudioTracks = AudioTrackCatalog.catalog(audioDiscovery.tracks)

        pendingAudioSelection?.let { pending ->
            when (val verification = AudioTrackSelector.verifySelectedInTracks(tracks, pending.groupIndex, pending.trackIndex)) {
                AudioSelectionVerification.Verified -> {
                    pendingAudioSelection = null
                    activeAudioError = null
                    audioDiagnostics.recordSelectionOutcome(
                        sessionKey = playbackSessionKey,
                        groupIndex = pending.groupIndex,
                        trackIndex = pending.trackIndex,
                        languageCode = pending.languageCode,
                        succeeded = true
                    )
                }
                AudioSelectionVerification.TargetMissing,
                AudioSelectionVerification.UnsupportedFormat -> {
                    pendingAudioSelection = null
                    hasManualAudioOverride = false
                    preferredAudioAutoSelected = false
                    activeAudioError = "Seçilen ses parçası (${pending.displayName}) oynatıcı tarafından seçilemedi."
                    audioDiagnostics.recordSelectionOutcome(
                        sessionKey = playbackSessionKey,
                        groupIndex = pending.groupIndex,
                        trackIndex = pending.trackIndex,
                        languageCode = pending.languageCode,
                        succeeded = false,
                        reason = verification.toString()
                    )
                }
                is AudioSelectionVerification.NotSelected -> {
                    if (tracks !== pending.initialTracksRef) {
                        pendingAudioSelection = null
                        hasManualAudioOverride = false
                        preferredAudioAutoSelected = false
                        activeAudioError = "Seçilen ses parçası (${pending.displayName}) etkinleştirilemedi."
                        audioDiagnostics.recordSelectionOutcome(
                            sessionKey = playbackSessionKey,
                            groupIndex = pending.groupIndex,
                            trackIndex = pending.trackIndex,
                            languageCode = pending.languageCode,
                            succeeded = false,
                            reason = verification.selectedDescription
                        )
                    }
                }
            }
        }

        if (
            !autoAppliedPreferredAudio &&
            !hasManualAudioOverride &&
            pendingAudioSelection == null &&
            catalogedAudioTracks.isNotEmpty()
        ) {
            autoAppliedPreferredAudio = true
            val preferredTarget = AudioTrackSelector.findPreferredAudioTrack(
                tracks = catalogedAudioTracks,
                preferredLanguageCode = preferredAudioLanguage
            )
            if (preferredTarget != null) {
                if (preferredTarget.isSelected) {
                    preferredAudioAutoSelected = true
                } else {
                    when (val valid = AudioTrackSelector.validateSelectionTarget(tracks, preferredTarget)) {
                        is AudioSelectionCommandResult.ValidTarget -> {
                            preferredAudioAutoSelected = true
                            pendingAudioSelection = PendingAudioSelection(
                                groupIndex = preferredTarget.groupIndex,
                                trackIndex = preferredTarget.trackIndex,
                                languageCode = preferredTarget.languageCode,
                                displayName = preferredTarget.displayName,
                                initialTracksRef = tracks
                            )
                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .setOverrideForType(TrackSelectionOverride(valid.group.mediaTrackGroup, preferredTarget.trackIndex))
                                .build()
                        }
                        is AudioSelectionCommandResult.Rejected -> {
                            audioDiagnostics.recordSelectionOutcome(
                                sessionKey = playbackSessionKey,
                                groupIndex = preferredTarget.groupIndex,
                                trackIndex = preferredTarget.trackIndex,
                                languageCode = preferredTarget.languageCode,
                                succeeded = false,
                                reason = valid.diagnosticReason
                            )
                        }
                    }
                }
            }
        }

        val pendingIdx = pendingSelectExternalIdx
        if (pendingIdx != null) {
            val expectedPrefix = "${Media3TrackInspector.EXTERNAL_SUBTITLE_ID_PREFIX}$pendingIdx"
            var matchedGroup: Tracks.Group? = null
            var matchedTrackIdx = -1
            for (group in tracks.groups) {
                if (group.type != C.TRACK_TYPE_TEXT) continue
                for (i in 0 until group.length) {
                    val fmtId = group.getTrackFormat(i).id.orEmpty()
                    if (fmtId == expectedPrefix || fmtId.contains(expectedPrefix)) {
                        matchedGroup = group
                        matchedTrackIdx = i
                        break
                    }
                }
                if (matchedGroup != null) break
            }
            if (matchedGroup != null && matchedTrackIdx >= 0 && matchedGroup.isTrackSupported(matchedTrackIdx)) {
                pendingSelectExternalIdx = null
                subtitlesDisabledByUser = false
                subtitleDecodeError = null
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(matchedGroup.mediaTrackGroup, matchedTrackIdx))
                    .build()
            }
        } else if (!autoAppliedPreferredExternal && !subtitlesDisabledByUser && !preferredSubtitleLanguage.isNullOrBlank()) {
            val normPref = Media3TrackInspector.normalizeLanguageCode(preferredSubtitleLanguage)
            val hasSelectedText = tracks.groups.any { grp ->
                grp.type == C.TRACK_TYPE_TEXT && (0 until grp.length).any { idx -> grp.isTrackSelected(idx) }
            }
            if (!hasSelectedText && normPref.isNotEmpty()) {
                val matchingExt = dynamicAllSubtitles.firstOrNull { sub ->
                    sub.isSupported && Media3TrackInspector.normalizeLanguageCode(sub.language) == normPref
                }
                if (matchingExt != null) {
                    autoAppliedPreferredExternal = true
                    val builtState = Media3TrackInspector.buildTrackState(
                        tracks = tracks,
                        subtitlesDisabledByUser = false,
                        supportedExternalSubtitles = dynamicSupportedSubtitles.toList(),
                        allExternalSubtitles = dynamicAllSubtitles.toList(),
                        subtitleErrorsByUrl = subtitleErrorsByUrl.toMap(),
                        subtitleDecodeError = subtitleDecodeError,
                        isPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady,
                        subtitleOffsetMs = subtitleOffsetMs,
                        hasAudioOverride = hasManualAudioOverride,
                        hasVideoOverride = hasVideoOverride,
                        subtitleLoadingUrl = subtitleLoadingUrl,
                        retryableErrorUrls = retryableErrorUrls.toSet(),
                        separateDubLinks = separateDubLinks,
                        activeAudioError = activeAudioError,
                        preferredAudioAutoSelected = preferredAudioAutoSelected
                    )
                    builtState.subtitleTracks.firstOrNull { it.externalUrl == matchingExt.url }?.let { target ->
                        selectSubtitleTrack(target)
                        return
                    }
                }
            }
        }
        publishTrackState(tracks)
    }

    internal fun markDisposed() {
        disposed = true
        playerViewRef = null
        subtitleLoadingUrl = null
        pendingSelectExternalIdx = null
        pendingAudioSelection = null
        audioDiagnostics.clear()
        subtitleStore.clear()
    }

    internal fun publishTrackState(tracks: Tracks = exoPlayer.currentTracks) {
        val activeVideoOverride = hasVideoOverride ||
            exoPlayer.trackSelectionParameters.overrides.values.any { it.type == C.TRACK_TYPE_VIDEO }
        val state = Media3TrackInspector.buildTrackState(
            tracks = tracks,
            subtitlesDisabledByUser = subtitlesDisabledByUser,
            supportedExternalSubtitles = dynamicSupportedSubtitles.toList(),
            allExternalSubtitles = dynamicAllSubtitles.toList(),
            subtitleErrorsByUrl = subtitleErrorsByUrl.toMap(),
            subtitleDecodeError = subtitleDecodeError,
            isPlaying = exoPlayer.isPlaying || exoPlayer.playWhenReady,
            subtitleOffsetMs = subtitleOffsetMs,
            hasAudioOverride = hasManualAudioOverride,
            hasVideoOverride = activeVideoOverride,
            subtitleLoadingUrl = subtitleLoadingUrl,
            retryableErrorUrls = retryableErrorUrls.toSet(),
            separateDubLinks = separateDubLinks,
            activeAudioError = activeAudioError,
            preferredAudioAutoSelected = preferredAudioAutoSelected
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
        val currentTracks = exoPlayer.currentTracks
        when (val check = AudioTrackSelector.validateSelectionTarget(currentTracks, track)) {
            is AudioSelectionCommandResult.Rejected -> {
                activeAudioError = check.userMessage
                audioDiagnostics.recordSelectionOutcome(
                    sessionKey = playbackSessionKey,
                    groupIndex = track.groupIndex,
                    trackIndex = track.trackIndex,
                    languageCode = track.languageCode,
                    succeeded = false,
                    reason = check.diagnosticReason
                )
                publishTrackState(currentTracks)
            }
            is AudioSelectionCommandResult.ValidTarget -> {
                activeAudioError = null
                hasManualAudioOverride = true
                autoAppliedPreferredAudio = true
                preferredAudioAutoSelected = false
                pendingAudioSelection = PendingAudioSelection(
                    groupIndex = track.groupIndex,
                    trackIndex = track.trackIndex,
                    languageCode = track.languageCode,
                    displayName = track.displayName,
                    initialTracksRef = currentTracks
                )
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .setOverrideForType(TrackSelectionOverride(check.group.mediaTrackGroup, track.trackIndex))
                    .build()
                val normLang = AudioMetadataResolver.normalizeLanguageCode(track.languageCode)
                if (normLang.isNotEmpty()) {
                    onAudioLanguagePreferenceSelected(normLang)
                }
                publishTrackState(currentTracks)
            }
        }
    }

    fun selectAutoAudio() {
        hasManualAudioOverride = false
        autoAppliedPreferredAudio = true
        preferredAudioAutoSelected = false
        activeAudioError = null
        pendingAudioSelection = null
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .build()
        publishTrackState()
    }

    fun selectVideoQualityTrack(track: PlayerVideoQualityTrack) {
        val group = exoPlayer.currentTracks.groups.getOrNull(track.groupIndex) ?: return
        if (group.type != C.TRACK_TYPE_VIDEO || track.trackIndex !in 0 until group.length) return
        hasVideoOverride = true
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
            .build()
        publishTrackState()
    }

    fun selectAutoVideoQuality() {
        hasVideoOverride = false
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .build()
        publishTrackState()
    }

    fun selectSubtitleTrack(track: PlayerSubtitleTrack) {
        if (!track.isSupported && !track.canRetryOnError) return

        // Embedded track or already attached external track in Media3 Tracks
        val group = exoPlayer.currentTracks.groups.getOrNull(track.groupIndex)
        if (group != null && group.type == C.TRACK_TYPE_TEXT && track.trackIndex in 0 until group.length) {
            subtitlesDisabledByUser = false
            subtitleDecodeError = null
            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
                .build()
            publishTrackState()
            return
        }

        // Lazy on-demand download + format verification + Media3 attachment for CloudStream external subtitles
        if (track.sourceType == SubtitleSourceType.EMBEDDED_STREAM) return
        val externalUrl = track.externalUrl ?: return
        val extIdx = dynamicAllSubtitles.indexOfFirst { it.url == externalUrl }
        if (extIdx < 0) return
        val resolvedSub = dynamicAllSubtitles[extIdx]
        if (subtitleLoadingUrl == externalUrl) return

        // Reuse validated payload if already cached in memory for this playback session
        val cachedPayload = attachedExternalSubtitles[extIdx]
        if (cachedPayload != null) {
            subtitleStore.put(cachedPayload)
            activateAttachedSubtitle(extIdx, externalUrl)
            return
        }

        coroutineScope.launch {
            subtitleErrorsByUrl.remove(externalUrl)
            retryableErrorUrls.remove(externalUrl)
            subtitleDecodeError = null
            subtitleLoadingUrl = externalUrl
            publishTrackState()

            val outcome = ExternalSubtitleProcessor.downloadAndValidate(resolvedSub)
            if (disposed) return@launch

            subtitleLoadingUrl = null
            when (outcome) {
                is SubtitleLoadOutcome.Success -> {
                    subtitleStore.put(outcome.payload)
                    attachedExternalSubtitles[extIdx] = outcome.payload
                    subtitleErrorsByUrl.remove(externalUrl)
                    retryableErrorUrls.remove(externalUrl)
                    activateAttachedSubtitle(extIdx, externalUrl)
                }
                is SubtitleLoadOutcome.DownloadError -> {
                    Log.w("Media3Subtitle", "Subtitle download error: ${outcome.technicalDetail}")
                    subtitleErrorsByUrl[externalUrl] = outcome.message
                    retryableErrorUrls.add(externalUrl)
                    subtitleDecodeError = outcome.message
                    publishTrackState()
                }
                is SubtitleLoadOutcome.UnsupportedFormat -> {
                    Log.w("Media3Subtitle", "Subtitle unsupported format: ${outcome.technicalDetail}")
                    subtitleErrorsByUrl[externalUrl] = outcome.message
                    retryableErrorUrls.remove(externalUrl)
                    subtitleDecodeError = outcome.message
                    publishTrackState()
                }
                is SubtitleLoadOutcome.ParseError -> {
                    Log.e("Media3Subtitle", "Subtitle ParserException: ${outcome.technicalDetail}")
                    subtitleErrorsByUrl[externalUrl] = outcome.message
                    retryableErrorUrls.remove(externalUrl)
                    subtitleDecodeError = outcome.message
                    publishTrackState()
                }
            }
        }
    }

    fun attachSearchResultSubtitle(result: SubtitleSearchResult) {
        val cleanUrl = result.downloadUrl.trim()
        if (cleanUrl.isBlank()) return
        val existingIdx = dynamicAllSubtitles.indexOfFirst { it.url == cleanUrl }
        val extIdx = if (existingIdx >= 0) {
            existingIdx
        } else {
            val newTrack = ResolvedSubtitleTrack(
                url = cleanUrl,
                language = result.languageCode.ifBlank { "und" },
                label = "${result.languageLabel} (${result.providerLabel})",
                mimeType = "",
                isSupported = true,
                formatFromUrlKnown = false
            )
            dynamicAllSubtitles.add(newTrack)
            dynamicSupportedSubtitles.add(newTrack)
            dynamicAllSubtitles.lastIndex
        }
        val targetTrack = dynamicAllSubtitles[extIdx]
        selectSubtitleTrack(
            PlayerSubtitleTrack(
                id = "sub_search_$extIdx",
                groupIndex = -1,
                trackIndex = -1,
                languageCode = Media3TrackInspector.normalizeLanguageCode(targetTrack.language),
                displayName = Media3TrackInspector.formatSubtitleDisplayName(targetTrack.label, targetTrack.language),
                sourceType = SubtitleSourceType.EXTERNAL_CLOUDSTREAM,
                mimeType = targetTrack.mimeType,
                isSupported = true,
                externalUrl = targetTrack.url,
                formatPendingVerification = !targetTrack.formatFromUrlKnown
            )
        )
    }

    fun attachLocalSubtitleBytes(fileName: String, rawBytes: ByteArray): SubtitleLoadOutcome {
        val cleanName = fileName.trim().ifBlank { "Yerel Altyazı" }
        val displayTitle = cleanName.substringBeforeLast('.').ifBlank { cleanName }
        val localUrl = "local-file://${System.currentTimeMillis()}/${Uri.encode(cleanName)}"
        val ext = cleanName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val hintMime = when (ext) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "vtt", "webvtt" -> MimeTypes.TEXT_VTT
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "ttml", "dfxp" -> MimeTypes.APPLICATION_TTML
            else -> null
        }

        val outcome = ExternalSubtitleProcessor.validateAndNormalizeBytes(
            rawBytes = rawBytes,
            contentTypeHeader = "",
            sourceUrl = localUrl,
            finalUrl = localUrl,
            urlHintMimeType = hintMime,
            language = "und",
            label = displayTitle
        )
        when (outcome) {
            is SubtitleLoadOutcome.Success -> {
                subtitleDecodeError = null
                subtitleStore.put(outcome.payload)
                val resolvedTrack = ResolvedSubtitleTrack(
                    url = localUrl,
                    language = outcome.payload.language,
                    label = displayTitle,
                    mimeType = outcome.payload.mimeType,
                    isSupported = true,
                    formatFromUrlKnown = true
                )
                dynamicAllSubtitles.add(resolvedTrack)
                dynamicSupportedSubtitles.add(resolvedTrack)
                val extIdx = dynamicAllSubtitles.lastIndex
                attachedExternalSubtitles[extIdx] = outcome.payload
                activateAttachedSubtitle(extIdx, localUrl)
            }
            is SubtitleLoadOutcome.DownloadError -> {
                subtitleDecodeError = outcome.message
                publishTrackState()
            }
            is SubtitleLoadOutcome.UnsupportedFormat -> {
                subtitleDecodeError = outcome.message
                publishTrackState()
            }
            is SubtitleLoadOutcome.ParseError -> {
                subtitleDecodeError = outcome.message
                publishTrackState()
            }
        }
        return outcome
    }

    private fun activateAttachedSubtitle(extIdx: Int, externalUrl: String) {
        subtitlesDisabledByUser = false
        subtitleDecodeError = null
        subtitleErrorsByUrl.remove(externalUrl)
        pendingSelectExternalIdx = extIdx

        val currentPos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val playWhenReady = exoPlayer.playWhenReady
        val existingParams = exoPlayer.trackSelectionParameters

        onBeforeSubtitleReload()
        val updatedMediaItem = buildMediaItem(
            link = link,
            attachedSubtitles = attachedExternalSubtitles
        )
        exoPlayer.setMediaItem(updatedMediaItem, currentPos)
        exoPlayer.trackSelectionParameters = existingParams
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        exoPlayer.playWhenReady = playWhenReady
        exoPlayer.prepare()
        publishTrackState()
    }

    fun disableSubtitles() {
        subtitlesDisabledByUser = true
        pendingSelectExternalIdx = null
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
    separateDubLinks: List<SeparateDubLinkInfo> = emptyList(),
    resumePositionMs: Long,
    minimumSeekPositionMs: Long = 15_000L,
    reloadNonce: Int,
    subtitleAppearance: SubtitleAppearanceSettings = SubtitleAppearanceSettings(),
    preferredSubtitleDisabled: Boolean = false,
    preferredSubtitleLanguage: String? = null,
    preferredAudioLanguage: String? = null,
    onAudioLanguagePreferred: (String) -> Unit = {},
    controlsVisible: Boolean = true,
    controlsFocusAllowed: Boolean = true,
    playerFocusRequester: FocusRequester = remember { FocusRequester() },
    onFocusTopBar: () -> Unit = {},
    onUserInteraction: () -> Unit = {},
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
    val controllerScope = rememberCoroutineScope()

    val currentOnBuffering by rememberUpdatedState(onBufferingChanged)
    val currentOnReady by rememberUpdatedState(onPlaybackReady)
    val currentOnProgress by rememberUpdatedState(onProgressSample)
    val currentOnTrackState by rememberUpdatedState(onTrackStateChanged)
    val currentOnControllerReady by rememberUpdatedState(onControllerReady)
    val currentOnError by rememberUpdatedState(onPlaybackError)
    val currentOnFocusTopBar by rememberUpdatedState(onFocusTopBar)
    val currentOnUserInteraction by rememberUpdatedState(onUserInteraction)
    val currentOnAudioLanguagePreferred by rememberUpdatedState(onAudioLanguagePreferred)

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

    val subtitleStore = remember(link.url, reloadNonce) {
        InMemorySubtitleStore()
    }

    var controllerRef by remember(link.id, link.url, reloadNonce) {
        mutableStateOf<Media3PlayerController?>(null)
    }

    val exoPlayer = remember(context, link.url, reloadNonce) {
        val okHttpFactory = OkHttpDataSource.Factory(NetworkClientProvider.sharedOkHttp)
        val resolvingFactory = ResolvingDataSource.Factory(okHttpFactory) { dataSpec ->
            dataSpec.withAdditionalHeaders(videoHeaders)
        }
        val routingFactory = RoutingMediaDataSourceFactory(
            remoteFactory = resolvingFactory,
            memorySubtitleFactory = InMemorySubtitleDataSource.Factory(subtitleStore)
        )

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
            .setMediaSourceFactory(DefaultMediaSourceFactory(routingFactory))
            .build()
            .apply {
                volume = 1f
            }
    }

    var seekApplied by remember(link.url, reloadNonce) { mutableStateOf(false) }

    val controller = remember(exoPlayer, link, separateDubLinks, subtitleStore) {
        Media3PlayerController(
            exoPlayer = exoPlayer,
            link = link,
            subtitleStore = subtitleStore,
            coroutineScope = controllerScope,
            supportedExternalSubtitles = supportedExternalSubtitles,
            allExternalSubtitles = link.subtitles,
            separateDubLinks = separateDubLinks,
            initialSubtitlesDisabled = preferredSubtitleDisabled,
            preferredSubtitleLanguage = preferredSubtitleLanguage,
            preferredAudioLanguage = preferredAudioLanguage,
            playbackSessionKey = "${link.providerId}_${link.id}_$reloadNonce",
            onAudioLanguagePreferenceSelected = { lang -> currentOnAudioLanguagePreferred(lang) },
            onBeforeSubtitleReload = { seekApplied = true },
            onTrackStateChanged = { state -> currentOnTrackState(state) }
        ).also {
            controllerRef = it
        }
    }

    DisposableEffect(exoPlayer, controller) {
        currentOnControllerReady(controller)
        controller.publishTrackState()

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
                controller.handleTracksChanged(tracks)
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
                if (wasCanceled) return
                val requestUri = loadEventInfo.dataSpec.uri
                val isSubtitleLoad = requestUri.scheme == RoutingMediaDataSourceFactory.MEMORY_SUBTITLE_SCHEME ||
                    mediaLoadData.trackType == C.TRACK_TYPE_TEXT
                if (!isSubtitleLoad) return

                val sourceUrl = controller.resolveSourceUrlForUri(requestUri)
                val parserCause = findParserCause(error)
                if (parserCause != null) {
                    val msg = "Altyazı ayrıştırılamadı (ParserException): ${parserCause.message ?: "geçersiz sözdizimi"}"
                    if (sourceUrl != null) {
                        controller.markSubtitleLoadError(sourceUrl, msg, retryable = false)
                    }
                    controller.markSubtitleDecodeError(msg)
                } else {
                    val msg = when (error) {
                        is HttpDataSource.InvalidResponseCodeException ->
                            "Altyazı indirilemedi (HTTP ${error.responseCode})"
                        is HttpDataSource.HttpDataSourceException ->
                            "Altyazı indirilemedi (Ağ hatası)"
                        else ->
                            "Altyazı yüklenemedi (${error.javaClass.simpleName})"
                    }
                    if (sourceUrl != null) {
                        controller.markSubtitleLoadError(sourceUrl, msg, retryable = true)
                    } else {
                        controller.markSubtitleDecodeError(msg)
                    }
                }
            }

            override fun onLoadCompleted(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData
            ) {
                val sourceUrl = controller.resolveSourceUrlForUri(loadEventInfo.dataSpec.uri)
                if (sourceUrl != null) {
                    controller.clearSubtitleLoadError(sourceUrl)
                }
            }
        }

        exoPlayer.addListener(playerListener)
        exoPlayer.addAnalyticsListener(analyticsListener)

        // Attach no unverified remote subtitles initially — downloaded and validated lazily on user selection
        val initialMediaItem = buildMediaItem(
            link = link,
            attachedSubtitles = emptyMap()
        )

        val prefBuilder = exoPlayer.trackSelectionParameters.buildUpon()
        prefBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, preferredSubtitleDisabled)
        if (!preferredSubtitleDisabled && !preferredSubtitleLanguage.isNullOrBlank()) {
            prefBuilder.setPreferredTextLanguage(preferredSubtitleLanguage)
        }
        val normAudioPref = AudioMetadataResolver.normalizeLanguageCode(preferredAudioLanguage)
        if (normAudioPref.isNotEmpty()) {
            prefBuilder.setPreferredAudioLanguage(normAudioPref)
        }
        exoPlayer.trackSelectionParameters = prefBuilder.build()

        currentOnBuffering(true)
        exoPlayer.setMediaItem(initialMediaItem)
        exoPlayer.playWhenReady = true
        exoPlayer.prepare()

        onDispose {
            controller.markDisposed()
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

    val shouldShowNativeController = controlsVisible && controlsFocusAllowed
    var attachedPlayerView by remember { mutableStateOf<PlayerView?>(null) }

    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                useController = true
                controllerAutoShow = false
                controllerHideOnTouch = false
                controllerShowTimeoutMs = 0
                setShowPreviousButton(false)
                setShowNextButton(false)
                setShowSubtitleButton(false)
                setShowShuffleButton(false)
                setShowVrButton(false)
                setShowRewindButton(true)
                setShowFastForwardButton(true)
                setFullscreenButtonClickListener(null)
                keepScreenOn = true
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = if (shouldShowNativeController) {
                    ViewGroup.FOCUS_AFTER_DESCENDANTS
                } else {
                    ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
                player = exoPlayer
                configureNativeMedia3ControllerViews(
                    playerView = this,
                    exoPlayer = exoPlayer,
                    onUserInteraction = { currentOnUserInteraction() }
                )
                applySubtitleAppearance(this, subtitleAppearance)
                controller.attachPlayerView(this)
                attachedPlayerView = this
                if (shouldShowNativeController) {
                    showController()
                } else {
                    hideController()
                }
            }
        },
        update = { playerView ->
            playerView.useController = true
            playerView.controllerAutoShow = false
            playerView.controllerHideOnTouch = false
            playerView.controllerShowTimeoutMs = 0
            playerView.setShowPreviousButton(false)
            playerView.setShowNextButton(false)
            playerView.setShowSubtitleButton(false)
            playerView.setShowShuffleButton(false)
            playerView.setShowVrButton(false)
            playerView.setShowRewindButton(true)
            playerView.setShowFastForwardButton(true)
            playerView.setFullscreenButtonClickListener(null)
            playerView.isFocusable = false
            playerView.isFocusableInTouchMode = false
            playerView.descendantFocusability = if (shouldShowNativeController) {
                ViewGroup.FOCUS_AFTER_DESCENDANTS
            } else {
                ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
            if (playerView.player !== exoPlayer) {
                playerView.player = exoPlayer
            }
            configureNativeMedia3ControllerViews(
                playerView = playerView,
                exoPlayer = exoPlayer,
                onUserInteraction = { currentOnUserInteraction() }
            )
            applySubtitleAppearance(playerView, subtitleAppearance)
            controller.attachPlayerView(playerView)
            attachedPlayerView = playerView
            if (shouldShowNativeController) {
                if (!playerView.isControllerFullyVisible) {
                    playerView.showController()
                }
            } else {
                if (playerView.hasFocus()) {
                    playerView.clearFocus()
                }
                playerView.hideController()
            }
        },
        onRelease = { playerView ->
            attachedPlayerView = null
            controller.attachPlayerView(null)
            playerView.player = null
        },
        modifier = modifier
            .fillMaxSize()
            .focusRequester(playerFocusRequester)
            .focusProperties {
                canFocus = shouldShowNativeController
            }
            .onPreviewKeyEvent { event ->
                if (!shouldShowNativeController) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                    val hostView = attachedPlayerView ?: return@onPreviewKeyEvent false
                    val focused = hostView.findFocus()
                    val nextUp = focused?.focusSearch(View.FOCUS_UP)
                    val staysInsidePlayer = nextUp != null && isViewDescendantOf(nextUp, hostView)
                    if (!staysInsidePlayer) {
                        currentOnUserInteraction()
                        currentOnFocusTopBar()
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .testTag("media3_player_view")
    )
}

internal fun configureNativeMedia3ControllerViews(
    playerView: PlayerView,
    exoPlayer: ExoPlayer? = null,
    onUserInteraction: () -> Unit = {}
) {
    playerView.findViewById<View>(Media3UiR.id.exo_settings)?.visibility = View.GONE
    playerView.findViewById<View>(Media3UiR.id.exo_fullscreen)?.visibility = View.GONE
    playerView.findViewById<View>(Media3UiR.id.exo_overflow_show)?.visibility = View.GONE

    val timeBar = playerView.findViewById<DefaultTimeBar>(Media3UiR.id.exo_progress)
    if (timeBar != null) {
        timeBar.isFocusable = true
        timeBar.isFocusableInTouchMode = true
        timeBar.setPlayedColor(0xFFF59E0B.toInt())
        timeBar.setScrubberColor(0xFFFBBF24.toInt())
        timeBar.setBufferedColor(0x66F59E0B)
        timeBar.setUnplayedColor(0x40FFFFFF)
        timeBar.setKeyTimeIncrement(10_000L)
        if (exoPlayer != null) {
            timeBar.setOnKeyListener { _, keyCode, event ->
                if (event.action == AndroidKeyEvent.ACTION_DOWN) {
                    onUserInteraction()
                    if (keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
                        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                    ) {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                        } else {
                            exoPlayer.play()
                        }
                        return@setOnKeyListener true
                    }
                }
                false
            }
        }
    }
}

private fun isViewDescendantOf(candidate: View, ancestor: ViewGroup): Boolean {
    var current: View? = candidate
    while (current != null) {
        if (current === ancestor) return true
        current = current.parent as? View
    }
    return false
}

private fun applySubtitleAppearance(
    playerView: PlayerView,
    appearance: SubtitleAppearanceSettings
) {
    val subView = playerView.subtitleView ?: return
    subView.setFractionalTextSize(appearance.textSize.fractionalSize)
    subView.setApplyEmbeddedStyles(false)
    val bgAlpha = (appearance.backgroundOpacity.alphaFraction * 255f).toInt().coerceIn(0, 255)
    val bgColor = AndroidColor.argb(bgAlpha, 0, 0, 0)
    val style = CaptionStyleCompat(
        appearance.stylePreset.foregroundArgb,
        bgColor,
        AndroidColor.TRANSPARENT,
        appearance.stylePreset.edgeType,
        appearance.stylePreset.edgeColorArgb,
        null
    )
    subView.setStyle(style)
}

private fun buildMediaItem(
    link: ResolvedCloudStreamLink,
    attachedSubtitles: Map<Int, ValidatedSubtitlePayload>
): MediaItem {
    val mediaItemBuilder = MediaItem.Builder()
        .setUri(Uri.parse(link.url))

    when {
        link.url.contains(".m3u8", ignoreCase = true) || link.streamTypeName.contains("HLS", true) ->
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        link.url.contains(".mpd", ignoreCase = true) || link.streamTypeName.contains("DASH", true) ->
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_MPD)
    }

    if (attachedSubtitles.isNotEmpty()) {
        val subtitleConfigs = attachedSubtitles.entries
            .sortedBy { it.key }
            .map { (idx, payload) ->
                MediaItem.SubtitleConfiguration.Builder(payload.memoryUri)
                    .setId("${Media3TrackInspector.EXTERNAL_SUBTITLE_ID_PREFIX}$idx")
                    .setMimeType(payload.mimeType)
                    .setLanguage(payload.language)
                    .setLabel(payload.label)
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

    return mediaItemBuilder.build()
}

private fun findParserCause(t: Throwable): ParserException? {
    var cur: Throwable? = t
    var depth = 0
    while (cur != null && depth < 8) {
        if (cur is ParserException) return cur
        cur = cur.cause
        depth++
    }
    return null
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
