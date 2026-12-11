@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.webkit.WebViewFeature
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.CloudStreamPluginManager
import com.keyif.tv.cloudstream.CloudStreamSearchCoordinator
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.MediaFullDetail
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.TvEpisodeItem
import com.keyif.tv.domain.model.TvSeasonSummary
import com.keyif.tv.domain.model.formatWatchMinuteLabel
import com.keyif.tv.domain.player.EmbedPlayerCatalog
import com.keyif.tv.domain.player.ExternalCompatibilityResult
import com.keyif.tv.domain.player.ExternalLaunchPreparation
import com.keyif.tv.domain.player.ExternalPlaybackCompatibility
import com.keyif.tv.domain.player.ExternalPlayerDescriptor
import com.keyif.tv.domain.player.ExternalPlayerManager
import com.keyif.tv.domain.player.ExternalPlayerResultParser
import com.keyif.tv.domain.player.PlaybackQualityFilter
import com.keyif.tv.domain.player.PlaybackRouteDecision
import com.keyif.tv.domain.player.PlaybackSessionStore
import com.keyif.tv.domain.player.PlaybackSpeedPreset
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerManager
import com.keyif.tv.domain.player.PlayerMode
import com.keyif.tv.domain.player.PlayerResizeMode
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.domain.player.ResolvedPlaybackSession
import com.keyif.tv.domain.player.SeparateDubLinkInfo
import com.keyif.tv.domain.player.SubtitleAppearanceSettings
import com.keyif.tv.domain.player.SubtitleBackgroundOpacity
import com.keyif.tv.domain.player.SubtitleSearchService
import com.keyif.tv.domain.player.SubtitleSearchUiState
import com.keyif.tv.domain.player.SubtitleStylePreset
import com.keyif.tv.domain.player.SubtitleTextSizePreset
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvOverscan
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PlaybackSourceBackup(
    val cloudSession: ResolvedPlaybackSession?,
    val usingCloudStreamLink: Boolean,
    val selectedCloudLinkIndex: Int,
    val selectedSourceIndex: Int,
    val forceWebViewFallback: Boolean,
    val resumePositionMs: Long
)

private enum class ActivePlaybackRoute {
    UNDECIDED,
    INTERNAL,
    CHOOSER,
    EXTERNAL_LAUNCHING,
    EXTERNAL_RETURNED,
    EXTERNAL_BLOCKED
}

private data class ExternalStatusUi(
    val title: String,
    val message: String,
    val isBlockedError: Boolean,
    val canChooseAnotherPlayer: Boolean
)

private val ALLOWED_TOP_LEVEL_HOSTS = setOf(
    "vidlink.pro",
    "vidking.net",
    "embed.su",
    "multiembed.mov",
    "filmku.stream",
    "nontongo.win",
    "autoembed.co",
    "player.autoembed.cc",
    "2embed.cc",
    "vidsrc.xyz",
    "vidsrc.to",
    "vidsrc.icu",
    "vidsrc.cc",
    "moviesapi.club",
    "youtube.com",
    "youtube-nocookie.com",
    "youtu.be"
)

private const val ANDROID_TV_PLAYER_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 13; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

private val AUTO_UNMUTE_JS: String by lazy { buildStartupUnmuteScript() }

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TvPlayerScreen(
    mediaId: Int,
    mediaType: MediaType,
    initialSeason: Int = 0,
    initialEpisode: Int = 0,
    initialTrailerKey: String = "",
    initialSessionId: String = "",
    initialSourceIndex: Int = 0,
    autoCloudStream: Boolean = false,
    playbackSessionStore: PlaybackSessionStore? = null,
    linkResolver: CloudStreamLinkResolver? = null,
    pluginManager: CloudStreamPluginManager? = null,
    searchCoordinator: CloudStreamSearchCoordinator? = null,
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
    onOpenManualSources: ((season: Int, episode: Int) -> Unit)? = null,
    onOpenPlaybackSettings: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaKey = "${mediaType.apiValue}_$mediaId"
    val entry = remember(snapshot.catalog, mediaKey) {
        snapshot.catalog.find { it.media.mediaKey == mediaKey }
    }
    val interaction = snapshot.interactionsByKey[mediaKey]

    var cloudSession by remember(initialSessionId) {
        mutableStateOf(playbackSessionStore?.getSession(initialSessionId))
    }
    DisposableEffect(initialSessionId, playbackSessionStore) {
        onDispose {
            playbackSessionStore?.removeSession(initialSessionId)
        }
    }

    val defaultTvEpisode = remember(mediaKey, snapshot.episodeHistories, initialSeason, initialEpisode) {
        if (mediaType != MediaType.TV) {
            0 to 0
        } else if (initialSeason > 0 && initialEpisode > 0) {
            initialSeason to initialEpisode
        } else {
            val latest = snapshot.episodeHistories
                .filter { it.mediaKey == mediaKey && !it.completed && it.positionMs >= 15_000L }
                .maxByOrNull { it.updatedAtMs }
                ?: snapshot.episodeHistories
                    .filter { it.mediaKey == mediaKey }
                    .maxByOrNull { it.updatedAtMs }
            if (latest != null) {
                latest.seasonNumber.coerceAtLeast(1) to latest.episodeNumber.coerceAtLeast(1)
            } else {
                1 to 1
            }
        }
    }

    var activeSeason by remember(defaultTvEpisode) { mutableIntStateOf(defaultTvEpisode.first) }
    var activeEpisode by remember(defaultTvEpisode) { mutableIntStateOf(defaultTvEpisode.second) }
    var isTrailerMode by remember(initialTrailerKey) { mutableStateOf(initialTrailerKey.isNotBlank()) }
    var selectedSourceIndex by remember(initialSourceIndex) { mutableIntStateOf(initialSourceIndex.coerceAtLeast(0)) }
    var usingCloudStreamLink by remember(initialSessionId) {
        mutableStateOf(cloudSession?.links?.isNotEmpty() == true)
    }
    var selectedCloudLinkIndex by remember(initialSessionId) {
        mutableIntStateOf(cloudSession?.activeLinkIndex ?: 0)
    }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var forceWebViewFallback by remember(initialSessionId) { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsShownByPointer by remember { mutableStateOf(false) }
    var isControlsLocked by remember { mutableStateOf(false) }
    var lockBadgeVisible by remember { mutableStateOf(false) }
    var isPageLoading by remember { mutableStateOf(true) }
    var isMedia3Buffering by remember { mutableStateOf(false) }
    var playerErrorMessage by remember { mutableStateOf<String?>(null) }
    var rollbackNoticeMessage by remember { mutableStateOf<String?>(null) }
    var lastInteractionTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var elapsedWatchSec by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var media3PositionMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var media3DurationMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var media3BufferedMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var lastMedia3SaveAtMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var isSeeking by remember(activeSeason, activeEpisode, isTrailerMode) { mutableStateOf(false) }
    var seekPreviewPositionMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var seekDeltaAccumulatedMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var seekPreviewTriggerNonce by remember(activeSeason, activeEpisode, isTrailerMode) { mutableIntStateOf(0) }
    var switchResumePositionMs by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf<Long?>(null)
    }
    var pendingSwitchBackup by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf<PlaybackSourceBackup?>(null)
    }
    var media3Controller by remember { mutableStateOf<Media3PlayerController?>(null) }
    var trackState by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf(PlayerTrackState())
    }

    val userPrefs by repository.preferencesFlow.collectAsStateWithLifecycle(initialValue = snapshot.preferences)
    val initialSubPrefRaw = userPrefs.preferredSubtitleLanguage.trim()
    var hasSessionSubtitleOverride by remember(activeSeason, activeEpisode, isTrailerMode) { mutableStateOf(false) }
    var preferredSubtitleDisabled by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf(initialSubPrefRaw.equals("off", ignoreCase = true))
    }
    var preferredSubtitleLanguage by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf(
            if (initialSubPrefRaw.equals("off", ignoreCase = true) || initialSubPrefRaw.isBlank()) {
                null
            } else {
                initialSubPrefRaw
            }
        )
    }
    LaunchedEffect(userPrefs.preferredSubtitleLanguage, hasSessionSubtitleOverride) {
        if (!hasSessionSubtitleOverride) {
            val clean = userPrefs.preferredSubtitleLanguage.trim()
            preferredSubtitleDisabled = clean.equals("off", ignoreCase = true)
            preferredSubtitleLanguage = if (clean.equals("off", ignoreCase = true) || clean.isBlank()) null else clean
        }
    }

    var subtitleSearchState by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf<SubtitleSearchUiState>(SubtitleSearchUiState.Idle)
    }
    var isDocumentPickerOpen by remember { mutableStateOf(false) }
    var osdEvent by remember { mutableStateOf<PlayerOsdEvent?>(null) }
    val emitOsd: (PlayerOsdIconType, String, String) -> Unit = { iconType, title, detail ->
        osdEvent = PlayerOsdEvent(iconType = iconType, title = title, detail = detail)
    }
    var resolvingCandidateKey by remember { mutableStateOf<String?>(null) }
    var candidateResolutionError by remember { mutableStateOf<String?>(null) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var webViewGeneration by remember { mutableIntStateOf(0) }

    val subtitleAppearance = remember(userPrefs.subtitleTextSize, userPrefs.subtitleStyle, userPrefs.subtitleBgOpacity) {
        SubtitleAppearanceSettings(
            textSize = SubtitleTextSizePreset.fromName(userPrefs.subtitleTextSize),
            stylePreset = SubtitleStylePreset.fromName(userPrefs.subtitleStyle),
            backgroundOpacity = SubtitleBackgroundOpacity.fromName(userPrefs.subtitleBgOpacity)
        )
    }

    var hasManualSourceSelection by remember(initialSessionId, autoCloudStream) {
        mutableStateOf(false)
    }
    var autoScanRetryNonce by remember { mutableIntStateOf(0) }
    val isAutoCloudStreamEnabled = autoCloudStream && !isTrailerMode && initialSessionId.isBlank()

    val autoSourceController = remember(
        mediaId,
        mediaType,
        isAutoCloudStreamEnabled,
        playbackSessionStore,
        linkResolver,
        searchCoordinator,
        pluginManager,
        repository
    ) {
        if (isAutoCloudStreamEnabled &&
            playbackSessionStore != null &&
            linkResolver != null &&
            searchCoordinator != null
        ) {
            TvPlayerAutoSourceController(
                mediaId = mediaId,
                mediaType = mediaType,
                searchCoordinator = searchCoordinator,
                linkResolver = linkResolver,
                playbackSessionStore = playbackSessionStore,
                pluginManager = pluginManager,
                repository = repository
            )
        } else {
            null
        }
    }

    val emptyScanPhaseFlow = remember { MutableStateFlow<AutoSourceScanPhase>(AutoSourceScanPhase.Idle) }
    val autoScanPhase by (autoSourceController?.phase ?: emptyScanPhaseFlow).collectAsStateWithLifecycle()

    DisposableEffect(autoSourceController) {
        onDispose {
            autoSourceController?.cleanupSession()
        }
    }

    LaunchedEffect(
        autoSourceController,
        isAutoCloudStreamEnabled,
        hasManualSourceSelection,
        activeSeason,
        activeEpisode,
        autoScanRetryNonce
    ) {
        if (isAutoCloudStreamEnabled && !hasManualSourceSelection && autoSourceController != null) {
            autoSourceController.startIfNeeded(
                scope = scope,
                season = activeSeason,
                episode = activeEpisode,
                retryNonce = autoScanRetryNonce
            )
        }
    }

    LaunchedEffect(autoScanPhase, hasManualSourceSelection) {
        val ready = autoScanPhase as? AutoSourceScanPhase.Ready ?: return@LaunchedEffect
        if (!hasManualSourceSelection) {
            val previousActiveUrl = cloudSession?.activeLink?.url
            val linkChanged = !usingCloudStreamLink ||
                previousActiveUrl != ready.activeLink.url ||
                selectedCloudLinkIndex != ready.activeLinkIndex
            cloudSession = ready.session
            if (linkChanged) {
                selectedCloudLinkIndex = ready.activeLinkIndex
                usingCloudStreamLink = true
                forceWebViewFallback = false
                playerErrorMessage = null
                isPageLoading = true
                if (!ready.fallbackNotice.isNullOrBlank()) {
                    emitOsd(PlayerOsdIconType.INFO, ready.fallbackNotice, "")
                }
            }
        }
    }

    val normalizedUserQualityRange = remember(userPrefs.minPlaybackQuality, userPrefs.maxPlaybackQuality) {
        PlaybackQualityFilter.normalizeRange(
            minQuality = userPrefs.minPlaybackQuality,
            maxQuality = userPrefs.maxPlaybackQuality
        )
    }
    LaunchedEffect(autoScanPhase, normalizedUserQualityRange, hasManualSourceSelection) {
        val failed = autoScanPhase as? AutoSourceScanPhase.Failed ?: return@LaunchedEffect
        if (!hasManualSourceSelection &&
            failed.usedRange != null &&
            failed.usedRange != normalizedUserQualityRange
        ) {
            autoScanRetryNonce += 1
        }
    }

    // Top-right Floating Menus State
    var activeTopRightMenu by remember { mutableStateOf(PlayerTopRightMenu.NONE) }
    var lastOpenedMenu by remember { mutableStateOf(PlayerTopRightMenu.NONE) }
    var lastOpenedMenuOrigin by remember { mutableStateOf<FocusRequester?>(null) }
    var seasons by remember(mediaKey) { mutableStateOf<List<TvSeasonSummary>>(emptyList()) }
    var drawerSeasonNumber by remember(defaultTvEpisode) { mutableIntStateOf(defaultTvEpisode.first.coerceAtLeast(1)) }
    var drawerEpisodes by remember(mediaKey) { mutableStateOf<List<TvEpisodeItem>>(emptyList()) }
    var drawerEpisodesLoading by remember(mediaKey) { mutableStateOf(false) }
    var loadedDetail by remember(mediaKey) { mutableStateOf<MediaFullDetail?>(null) }
    var imdbId by remember(mediaKey) { mutableStateOf<String?>(null) }
    var showFallbackPosterPath by remember(mediaKey) {
        mutableStateOf(
            entry?.media?.posterPath?.takeIf { it.isNotBlank() }
                ?: entry?.media?.backdropPath?.takeIf { it.isNotBlank() }
        )
    }

    val openSubtitleDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri: Uri? ->
        isDocumentPickerOpen = false
        lastInteractionTick = System.currentTimeMillis()
        if (pickedUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loadedPair = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = context.contentResolver.query(
                        pickedUri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val colIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (colIdx >= 0) cursor.getString(colIdx) else null
                        } else {
                            null
                        }
                    } ?: pickedUri.lastPathSegment?.substringAfterLast('/') ?: "altyazi.srt"

                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    val maxBytes = 5 * 1024 * 1024
                    context.contentResolver.openInputStream(pickedUri)?.use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > maxBytes) {
                                error("Altyazı dosyası 5 MB sınırını aşıyor")
                            }
                            out.write(buf, 0, n)
                        }
                    } ?: error("Seçilen dosya açılamadı")
                    fileName to out.toByteArray()
                }
            }
            loadedPair.onSuccess { (fileName, bytes) ->
                media3Controller?.attachLocalSubtitleBytes(fileName, bytes)
            }.onFailure { err ->
                trackState = trackState.copy(
                    activeSubtitleError = err.message ?: "Yerel altyazı dosyası okunamadı"
                )
            }
        }
    }

    LaunchedEffect(mediaId, mediaType) {
        imdbId = repository.loadImdbExternalId(mediaId, mediaType)
        if (mediaType == MediaType.TV || entry == null) {
            val detail = repository.loadMediaFullDetail(mediaId, mediaType)
            loadedDetail = detail
            if (mediaType == MediaType.TV) {
                seasons = detail?.seasons.orEmpty().sortedBy { it.seasonNumber }
            }
            showFallbackPosterPath = detail?.media?.posterPath?.takeIf { it.isNotBlank() }
                ?: entry?.media?.posterPath?.takeIf { it.isNotBlank() }
                ?: detail?.media?.backdropPath?.takeIf { it.isNotBlank() }
                ?: entry?.media?.backdropPath?.takeIf { it.isNotBlank() }
        }
    }

    LaunchedEffect(activeTopRightMenu, drawerSeasonNumber, mediaType) {
        if (mediaType == MediaType.TV && activeTopRightMenu == PlayerTopRightMenu.EPISODES) {
            drawerEpisodesLoading = true
            drawerEpisodes = repository.loadTvSeasonEpisodes(mediaId, drawerSeasonNumber)
            drawerEpisodesLoading = false
        }
    }

    val resumeBaseMs = remember(mediaKey, activeSeason, activeEpisode) {
        if (mediaType == MediaType.TV && activeSeason > 0 && activeEpisode > 0) {
            val ep = snapshot.episodeHistories.find {
                it.mediaKey == mediaKey &&
                    it.seasonNumber == activeSeason &&
                    it.episodeNumber == activeEpisode
            }
            if (ep != null && !ep.completed && ep.positionMs >= 15_000L && ep.progressRatio < 0.90f) {
                ep.positionMs
            } else {
                0L
            }
        } else {
            val saved = interaction
            if (saved != null &&
                !saved.isWatched &&
                saved.progressPositionMs >= 15_000L &&
                saved.progressRatio < 0.90f
            ) {
                saved.progressPositionMs
            } else {
                0L
            }
        }
    }

    val estimatedDurationMs = remember(entry, loadedDetail, mediaType) {
        val mins = loadedDetail?.media?.runtimeMinutes?.takeIf { it > 0 }
            ?: entry?.media?.runtimeMinutes
            ?: 0
        val resolvedMins = when {
            mins > 0 -> mins
            mediaType == MediaType.TV -> 45
            else -> 110
        }
        resolvedMins * 60_000L
    }

    val mediaTitle = loadedDetail?.media?.title ?: entry?.media?.title.orEmpty()
    val effectiveResumeMs = switchResumePositionMs ?: resumeBaseMs
    val minimumSeekMs = if (switchResumePositionMs != null) 1_000L else 15_000L
    val embedSources = remember(
        mediaId,
        mediaType,
        activeSeason,
        activeEpisode,
        effectiveResumeMs
    ) {
        val startAtSec = (effectiveResumeMs / 1000L).toInt()
        if (mediaType == MediaType.TV) {
            EmbedPlayerCatalog.getTvShowPlayers(
                id = mediaId,
                season = activeSeason,
                episode = activeEpisode,
                startAtSec = startAtSec
            )
        } else {
            EmbedPlayerCatalog.getMoviePlayers(
                id = mediaId,
                startAtSec = startAtSec
            )
        }
    }

    val cloudLinks = cloudSession?.links.orEmpty()
    val safeCloudLinkIndex = if (cloudLinks.isEmpty()) 0 else selectedCloudLinkIndex.coerceIn(0, cloudLinks.lastIndex)
    val activeCloudLink = if (!isTrailerMode && usingCloudStreamLink) cloudLinks.getOrNull(safeCloudLinkIndex) else null
    val isMedia3Active = !isTrailerMode && activeCloudLink != null && activeCloudLink.isDirectStream && !forceWebViewFallback
    val isAutoScanOverlayActive = isAutoCloudStreamEnabled &&
        autoSourceController != null &&
        !hasManualSourceSelection &&
        (autoScanPhase is AutoSourceScanPhase.Scanning ||
            autoScanPhase is AutoSourceScanPhase.Failed ||
            (autoScanPhase is AutoSourceScanPhase.Idle && !usingCloudStreamLink))
    val separateDubLinks = remember(cloudLinks) {
        if (cloudLinks.size <= 1) {
            emptyList()
        } else {
            cloudLinks.mapIndexedNotNull { idx, candidate ->
                if (candidate.language.isNotBlank()) {
                    SeparateDubLinkInfo(
                        linkIndex = idx,
                        label = "${candidate.sourceName} · ${candidate.qualityLabel}",
                        language = candidate.language,
                        qualityLabel = candidate.qualityLabel
                    )
                } else {
                    null
                }
            }
        }
    }

    val safeSourceIndex = selectedSourceIndex.coerceIn(0, (embedSources.size - 1).coerceAtLeast(0))
    val activeSource = embedSources[safeSourceIndex]
    val activeSourceTitle = when {
        isTrailerMode -> "Resmi Fragman"
        activeCloudLink != null -> "${activeCloudLink.providerName} · ${activeCloudLink.sourceName} (${activeCloudLink.qualityLabel})"
        else -> activeSource.title
    }
    val activeUrl = remember(isTrailerMode, initialTrailerKey, activeSource, activeCloudLink) {
        when {
            isTrailerMode && initialTrailerKey.isNotBlank() ->
                EmbedPlayerCatalog.getYouTubeTrailerEmbedUrl(initialTrailerKey)
            activeCloudLink != null -> activeCloudLink.url
            else -> activeSource.sourceUrl
        }
    }
    val activeCloudWebHeaders = remember(activeCloudLink) {
        if (activeCloudLink == null) emptyMap()
        else buildMap {
            putAll(activeCloudLink.headers)
            if (activeCloudLink.referer.isNotBlank() && keys.none { it.equals("Referer", true) }) {
                put("Referer", activeCloudLink.referer)
            }
            if (!activeCloudLink.cookies.isNullOrBlank() && keys.none { it.equals("Cookie", true) }) {
                put("Cookie", activeCloudLink.cookies!!)
            }
        }
    }

    val focusTargets = remember { PlayerControlFocusTargets() }
    val errorRetryFocus = remember { FocusRequester() }
    val fullscreenContainer = remember { FrameLayout(context) }
    var activeCustomViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val externalPlayerManager = remember(context) { ExternalPlayerManager(context) }
    val discoveredExternalPlayers = remember(context) {
        externalPlayerManager.discoverKnownAndInstalledPlayers()
    }
    val installedExternalPlayers = remember(discoveredExternalPlayers) {
        discoveredExternalPlayers.filter { it.isInstalled }
    }
    var activeRoute by remember(activeSeason, activeEpisode, isTrailerMode, reloadNonce) {
        mutableStateOf(ActivePlaybackRoute.UNDECIDED)
    }
    var forceInternalForSession by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf(false)
    }
    var chooserAskState by remember { mutableStateOf<PlaybackRouteDecision.AskPlayerChoice?>(null) }
    var externalStatusUi by remember(activeSeason, activeEpisode, isTrailerMode, reloadNonce) {
        mutableStateOf<ExternalStatusUi?>(null)
    }
    var activeExternalLaunchInfo by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var lastEvaluatedRouteKey by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf<String?>(null)
    }

    DisposableEffect(externalPlayerManager) {
        onDispose {
            externalPlayerManager.cleanupStagedSubtitles()
        }
    }

    val externalPlayerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val parsed = ExternalPlayerResultParser.parse(activityResult.data)
        val launchedPlayerName = activeExternalLaunchInfo?.first ?: "Harici Oynatıcı"
        val fallbackDur = activeExternalLaunchInfo?.second ?: estimatedDurationMs
        if (parsed.hasUsablePosition) {
            val durToSave = parsed.durationMs ?: fallbackDur.takeIf { it > 0L } ?: 0L
            val rawPos = if (parsed.completed && durToSave > 0L) durToSave else (parsed.positionMs ?: 0L)
            val clampedPos = if (durToSave > 0L) rawPos.coerceIn(0L, durToSave) else rawPos.coerceAtLeast(0L)
            if (!isTrailerMode && durToSave > 0L && (clampedPos >= 15_000L || parsed.completed)) {
                scope.launch {
                    repository.saveWatchProgress(
                        mediaId = mediaId,
                        mediaType = mediaType,
                        positionMs = clampedPos,
                        durationMs = durToSave,
                        seasonNumber = activeSeason,
                        episodeNumber = activeEpisode
                    )
                }
            }
            if (clampedPos > 0L) {
                switchResumePositionMs = clampedPos
            }
        }
        val returnMsg = if (parsed.positionMs != null && parsed.positionMs > 0L) {
            "$launchedPlayerName oturumu kapandı · ${formatWatchMinuteLabel(parsed.positionMs)} konumunda."
        } else {
            "$launchedPlayerName oturumu kapandı."
        }
        activeRoute = ActivePlaybackRoute.EXTERNAL_RETURNED
        externalStatusUi = ExternalStatusUi(
            title = "Harici Oynatıcıdan Dönüldü",
            message = returnMsg,
            isBlockedError = false,
            canChooseAnotherPlayer = installedExternalPlayers.size > 1
        )
    }

    val launchExternalPlayer: (ExternalPlayerDescriptor, ResolvedCloudStreamLink) -> Unit = { descriptor, linkToLaunch ->
        scope.launch {
            activeRoute = ActivePlaybackRoute.EXTERNAL_LAUNCHING
            chooserAskState = null
            externalStatusUi = null
            val livePos = if (isMedia3Active) {
                media3Controller?.currentPositionMs()?.takeIf { it > 0L } ?: media3PositionMs
            } else {
                0L
            }
            val resumeStart = livePos.takeIf { it >= minimumSeekMs } ?: effectiveResumeMs
            val epLabel = if (mediaType == MediaType.TV && activeSeason > 0) {
                "S${activeSeason.toString().padStart(2, '0')}B${activeEpisode.toString().padStart(2, '0')}"
            } else {
                ""
            }
            val prep = externalPlayerManager.prepareLaunch(
                descriptor = descriptor,
                title = listOf(mediaTitle.ifBlank { "KeyifTV" }, epLabel)
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                link = linkToLaunch,
                startPositionMs = resumeStart,
                activeSubtitlePayload = media3Controller?.activeValidatedSubtitlePayload(),
                preferredSubtitleLanguage = preferredSubtitleLanguage
            )
            when (prep) {
                is ExternalLaunchPreparation.Ready -> {
                    activeExternalLaunchInfo = descriptor.displayName to estimatedDurationMs
                    runCatching {
                        externalPlayerLauncher.launch(prep.intent)
                    }.onFailure { err ->
                        activeRoute = ActivePlaybackRoute.EXTERNAL_BLOCKED
                        externalStatusUi = ExternalStatusUi(
                            title = "${descriptor.displayName} başlatılamadı",
                            message = err.localizedMessage ?: "Harici oynatıcı başlatılırken sistem hatası oluştu.",
                            isBlockedError = true,
                            canChooseAnotherPlayer = installedExternalPlayers.size > 1
                        )
                    }
                }
                is ExternalLaunchPreparation.Blocked -> {
                    activeRoute = ActivePlaybackRoute.EXTERNAL_BLOCKED
                    externalStatusUi = ExternalStatusUi(
                        title = prep.title,
                        message = prep.reason,
                        isBlockedError = true,
                        canChooseAnotherPlayer = !prep.requiresInternalOnly && installedExternalPlayers.size > 1
                    )
                }
            }
        }
    }

    val routeEvaluationKey = "${activeUrl}_${usingCloudStreamLink}_${safeCloudLinkIndex}_${forceWebViewFallback}_${userPrefs.playerMode}_${userPrefs.preferredExternalPlayerPackage}_${isTrailerMode}"
    LaunchedEffect(isAutoScanOverlayActive, forceInternalForSession, routeEvaluationKey) {
        if (isAutoScanOverlayActive) {
            return@LaunchedEffect
        }
        if (forceInternalForSession) {
            activeRoute = ActivePlaybackRoute.INTERNAL
            chooserAskState = null
            externalStatusUi = null
            return@LaunchedEffect
        }
        if (activeRoute != ActivePlaybackRoute.UNDECIDED && lastEvaluatedRouteKey == routeEvaluationKey) {
            return@LaunchedEffect
        }
        lastEvaluatedRouteKey = routeEvaluationKey
        when (
            val decision = PlayerManager.decideRoute(
                preferences = userPrefs,
                activeLink = activeCloudLink,
                isTrailerMode = isTrailerMode,
                forceWebViewFallback = forceWebViewFallback,
                installedExternalPlayers = installedExternalPlayers,
                allKnownAndInstalledPlayers = discoveredExternalPlayers
            )
        ) {
            PlaybackRouteDecision.UseInternal -> {
                activeRoute = ActivePlaybackRoute.INTERNAL
                chooserAskState = null
                externalStatusUi = null
            }
            is PlaybackRouteDecision.AskPlayerChoice -> {
                activeRoute = ActivePlaybackRoute.CHOOSER
                chooserAskState = decision
                externalStatusUi = null
            }
            is PlaybackRouteDecision.UseExternal -> {
                val targetLink = activeCloudLink
                if (targetLink != null) {
                    launchExternalPlayer(decision.targetPlayer, targetLink)
                } else {
                    activeRoute = ActivePlaybackRoute.INTERNAL
                }
            }
            is PlaybackRouteDecision.ExternalUnavailableFallbackToInternal -> {
                activeRoute = ActivePlaybackRoute.EXTERNAL_BLOCKED
                chooserAskState = null
                externalStatusUi = ExternalStatusUi(
                    title = if (decision.requiresInternalOnly) {
                        "Harici Oynatıcı Desteklenmiyor"
                    } else {
                        "Harici Oynatıcı Kullanılamıyor"
                    },
                    message = decision.reason,
                    isBlockedError = true,
                    canChooseAnotherPlayer = !decision.requiresInternalOnly && installedExternalPlayers.isNotEmpty()
                )
            }
        }
    }

    val isInternalHostActive = !isAutoScanOverlayActive && activeRoute == ActivePlaybackRoute.INTERNAL

    val lifecycleOwner = LocalLifecycleOwner.current
    var rendererAutoRecoverCount by remember(activeUrl) { mutableIntStateOf(0) }
    var useSoftwareLayer by remember(activeUrl) {
        mutableStateOf(false)
    }
    var isPlayerPlaybackReady by remember(activeUrl, reloadNonce, isMedia3Active) { mutableStateOf(false) }

    val webViewInitResult = remember(context, webViewGeneration, useSoftwareLayer, isMedia3Active, isInternalHostActive) {
        if (isMedia3Active || !isInternalHostActive) {
            Result.success<WebView?>(null)
        } else {
            runCatching { SingletonImageLoader.get(context).memoryCache?.clear() }
            repository.trimMemoryCaches(aggressive = true)
            createConfiguredWebView(
                context = context,
                userAgent = ANDROID_TV_PLAYER_USER_AGENT,
                useSoftwareLayer = useSoftwareLayer,
                hardenEmulatorRenderer = PlayerWebViewErrorMapper.isEmulatorEnvironment() ||
                    !PlayerWebViewErrorMapper.hasDrmRenderNode(),
                onShowCustomView = { view, callback ->
                    if (view == null) return@createConfiguredWebView
                    isPlayerPlaybackReady = true
                    pendingSwitchBackup = null
                    isPageLoading = false
                    runCatching { activeCustomViewCallback?.onCustomViewHidden() }
                    activeCustomViewCallback = callback
                    detachFromParent(view)
                    runCatching {
                        fullscreenContainer.removeAllViews()
                        fullscreenContainer.addView(
                            view,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                        customFullscreenView = view
                    }
                },
                onHideCustomView = {
                    runCatching { fullscreenContainer.removeAllViews() }
                    customFullscreenView = null
                    runCatching { activeCustomViewCallback?.onCustomViewHidden() }
                    activeCustomViewCallback = null
                }
            ).map { it as WebView? }
        }
    }
    val webView = webViewInitResult.getOrNull()
    val webViewInitError = remember(webViewInitResult, isMedia3Active, isInternalHostActive) {
        if (isMedia3Active || !isInternalHostActive) {
            null
        } else {
            webViewInitResult.exceptionOrNull()?.let { err ->
                Log.e("TvPlayerScreen", "Failed to initialize WebView", err)
                PlayerWebViewErrorMapper.describeInitFailure(err)
            }
        }
    }
    val webViewDestroyed = remember(webView) { AtomicBoolean(webView == null) }
    var isWebViewAlive by remember(webView) { mutableStateOf(webView != null) }

    LaunchedEffect(isMedia3Active, isInternalHostActive) {
        if (!isMedia3Active && isInternalHostActive) {
            runCatching { SingletonImageLoader.get(context).memoryCache?.clear() }
            repository.trimMemoryCaches(aggressive = true)
        }
    }

    val activeAllowedHosts = remember(activeCloudLink) {
        buildSet {
            addAll(ALLOWED_TOP_LEVEL_HOSTS)
            val activeCloudHost = WebViewResourceGuard.extractNormalizedHost(activeCloudLink?.url)
            if (activeCloudHost.isNotBlank()) add(activeCloudHost)
            val refererHost = WebViewResourceGuard.extractNormalizedHost(activeCloudLink?.referer)
            if (refererHost.isNotBlank()) add(refererHost)
        }
    }
    val allowedHostsRef = remember { AtomicReference(activeAllowedHosts) }
    SideEffect {
        allowedHostsRef.set(activeAllowedHosts)
    }

    DisposableEffect(webView) {
        if (webView == null) {
            return@DisposableEffect onDispose { }
        }
        val fallbackHardeningJs = if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            buildDocumentStartHardeningScript(
                disableWebGl = true,
                disableMediaKeys = PlayerWebViewErrorMapper.isEmulatorEnvironment() ||
                    !PlayerWebViewErrorMapper.hasDrmRenderNode()
            )
        } else {
            null
        }
        webView.webViewClient = object : WebViewClient() {
            private var pageFinishGeneration = 0

            override fun onPageStarted(
                view: WebView?,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {
                pageFinishGeneration += 1
                if (!isPlayerPlaybackReady) {
                    isPageLoading = true
                }
                playerErrorMessage = null
                if (fallbackHardeningJs != null && view != null && !url.isNullOrBlank() && url != "about:blank") {
                    runCatching { view.evaluateJavascript(fallbackHardeningJs, null) }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                isPageLoading = false
                if (view == null || url.isNullOrBlank() || url == "about:blank" || !isWebViewAlive || webViewDestroyed.get()) {
                    return
                }
                isPlayerPlaybackReady = true
                pendingSwitchBackup = null
                val gen = ++pageFinishGeneration
                val delays = longArrayOf(0L, 400L, 1_200L, 2_500L)
                for (delayMs in delays) {
                    view.postDelayed({
                        if (pageFinishGeneration == gen && isWebViewAlive && !webViewDestroyed.get()) {
                            runCatching { view.evaluateJavascript(AUTO_UNMUTE_JS, null) }
                        }
                    }, delayMs)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true && !isPlayerPlaybackReady) {
                    isPageLoading = false
                    val desc = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: "Bağlantı hatası"
                    playerErrorMessage = "Kaynak yüklenemedi: $desc"
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                if (request?.isForMainFrame == true &&
                    (errorResponse?.statusCode ?: 0) >= 400 &&
                    !PlayerWebViewErrorMapper.shouldIgnoreLateHttpError(isPlayerPlaybackReady)
                ) {
                    isPageLoading = false
                    playerErrorMessage = "Kaynak sunucusu HTTP ${errorResponse?.statusCode} döndürdü."
                }
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                if (WebViewResourceGuard.shouldBlockUrl(
                        url = reqUrl,
                        isMainFrame = request.isForMainFrame,
                        allowedHosts = allowedHostsRef.get()
                    )
                ) {
                    return WebViewResourceGuard.buildEmptyBlockedResponse(reqUrl)
                }
                return null
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val reqUri = request?.url ?: return true
                val scheme = reqUri.scheme?.lowercase() ?: return true
                if (scheme != "https" && scheme != "http") {
                    return true
                }
                val reqUrl = reqUri.toString()
                val currentAllowedHosts = allowedHostsRef.get()
                if (WebViewResourceGuard.shouldBlockUrl(
                        url = reqUrl,
                        isMainFrame = request.isForMainFrame,
                        allowedHosts = currentAllowedHosts
                    )
                ) {
                    return true
                }
                if (request.isForMainFrame) {
                    if (request.isRedirect) {
                        return false
                    }
                    val host = reqUri.host?.lowercase()?.removePrefix("www.") ?: ""
                    val allowed = currentAllowedHosts.any { host == it || host.endsWith(".$it") }
                    return !allowed
                }
                return false
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                if (view !== webView || webViewDestroyed.get()) return true
                val didCrash = detail?.didCrash() ?: true
                Log.w(
                    "TvPlayerScreen",
                    "WebView renderer gone (didCrash=$didCrash, softwareLayer=$useSoftwareLayer, attempt=$rendererAutoRecoverCount)"
                )
                isPageLoading = false
                isWebViewAlive = false
                runCatching { fullscreenContainer.removeAllViews() }
                customFullscreenView = null
                activeCustomViewCallback = null
                if (webViewDestroyed.compareAndSet(false, true)) {
                    releaseWebView(webView, afterRenderProcessGone = true)
                }
                runCatching { SingletonImageLoader.get(context).memoryCache?.clear() }
                repository.trimMemoryCaches(aggressive = true)
                val recovery = PlayerWebViewErrorMapper.resolveRenderProcessRecovery(
                    useSoftwareLayer = useSoftwareLayer,
                    attemptCount = rendererAutoRecoverCount,
                    didCrash = didCrash
                )
                if (recovery.shouldRecover) {
                    rendererAutoRecoverCount += 1
                    useSoftwareLayer = recovery.nextUseSoftwareLayer
                    webViewGeneration += 1
                    reloadNonce += 1
                } else {
                    playerErrorMessage = PlayerWebViewErrorMapper.describeRenderProcessGone(didCrash)
                    controlsVisible = true
                }
                return true
            }
        }
        onDispose {
            if (webViewDestroyed.compareAndSet(false, true)) {
                runCatching { fullscreenContainer.removeAllViews() }
                customFullscreenView = null
                activeCustomViewCallback = null
                releaseWebView(webView)
            }
        }
    }

    DisposableEffect(lifecycleOwner, webView) {
        if (webView == null) {
            return@DisposableEffect onDispose { }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (isWebViewAlive && !webViewDestroyed.get()) {
                        runCatching { webView.onPause() }
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (isWebViewAlive && !webViewDestroyed.get()) {
                        runCatching { webView.onResume() }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(activeUrl, reloadNonce, webView, webViewInitError, isMedia3Active, isInternalHostActive) {
        if (!isInternalHostActive) {
            return@LaunchedEffect
        }
        if (isMedia3Active) {
            playerErrorMessage = null
            isPlayerPlaybackReady = false
            isPageLoading = true
            return@LaunchedEffect
        }
        if (webViewInitError != null) {
            isPageLoading = false
            playerErrorMessage = webViewInitError
            controlsVisible = true
            return@LaunchedEffect
        }
        if (webView == null) {
            isPageLoading = false
            playerErrorMessage = "Oynatıcı web motoru hazır değil. Lütfen tekrar deneyin."
            controlsVisible = true
            return@LaunchedEffect
        }
        if (playerErrorMessage != null) {
            return@LaunchedEffect
        }
        if (webViewDestroyed.get() || !isWebViewAlive) {
            webViewGeneration += 1
            return@LaunchedEffect
        }

        playerErrorMessage = null
        if (activeUrl.isNotBlank()) {
            isPlayerPlaybackReady = false
            isPageLoading = true
            runCatching {
                webView.onResume()
                if (activeCloudWebHeaders.isNotEmpty()) {
                    webView.loadUrl(activeUrl, activeCloudWebHeaders)
                } else {
                    webView.loadUrl(activeUrl)
                }
            }.onFailure { err ->
                Log.e("TvPlayerScreen", "Failed to load URL into WebView", err)
                isPageLoading = false
                playerErrorMessage = PlayerWebViewErrorMapper.describeInitFailure(err)
            }
        } else {
            isPageLoading = false
            playerErrorMessage = "Bu kaynak için geçerli bir oynatma adresi bulunamadı."
        }
    }

    LaunchedEffect(
        isMedia3Active,
        isInternalHostActive,
        isPageLoading,
        isPlayerPlaybackReady,
        activeUrl,
        reloadNonce,
        webView,
        webViewInitError,
        playerErrorMessage
    ) {
        if (isMedia3Active ||
            !isInternalHostActive ||
            !isPageLoading ||
            isPlayerPlaybackReady ||
            webView == null ||
            webViewInitError != null ||
            playerErrorMessage != null ||
            activeUrl.isBlank()
        ) {
            return@LaunchedEffect
        }
        while (isPageLoading && !isPlayerPlaybackReady && isWebViewAlive && !webViewDestroyed.get()) {
            delay(1_500L)
            if (!isWebViewAlive || webViewDestroyed.get() || isPlayerPlaybackReady) break
            runCatching {
                webView.evaluateJavascript(PLAYER_READINESS_CHECK_JS) { result ->
                    if (result == "\"1\"" || result == "1") {
                        isPlayerPlaybackReady = true
                        pendingSwitchBackup = null
                        isPageLoading = false
                    }
                }
            }
        }
    }

    LaunchedEffect(
        isMedia3Active,
        isInternalHostActive,
        isPageLoading,
        isPlayerPlaybackReady,
        activeUrl,
        reloadNonce,
        webViewInitError,
        playerErrorMessage
    ) {
        if (isMedia3Active ||
            !isInternalHostActive ||
            !PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
                isPageLoading = isPageLoading,
                isPlaybackReady = isPlayerPlaybackReady,
                hasError = webViewInitError != null || playerErrorMessage != null
            ) || activeUrl.isBlank()
        ) {
            return@LaunchedEffect
        }
        delay(PlayerWebViewErrorMapper.PLAYER_LOAD_TIMEOUT_MS)
        if (!isMedia3Active && isInternalHostActive && PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
                isPageLoading = isPageLoading,
                isPlaybackReady = isPlayerPlaybackReady,
                hasError = playerErrorMessage != null
            )
        ) {
            isPageLoading = false
            if (webView != null && !webViewDestroyed.get()) {
                runCatching { webView.stopLoading() }
            }
            playerErrorMessage = PlayerWebViewErrorMapper.describeLoadTimeout(
                sourceTitle = activeSourceTitle,
                isTrailerMode = isTrailerMode
            )
            controlsVisible = true
        }
    }

    val currentPlaybackPosAndDurMs: () -> Pair<Long, Long> = {
        if (isMedia3Active && media3DurationMs > 0L) {
            media3PositionMs.coerceAtMost(media3DurationMs) to media3DurationMs
        } else {
            val dur = estimatedDurationMs
            val pos = (effectiveResumeMs + elapsedWatchSec * 1000L).coerceAtMost(dur)
            pos to dur
        }
    }

    // Track real playback elapsed time and persist watch progress every 15s (skip loading, trailer, or error state)
    LaunchedEffect(
        activeSeason,
        activeEpisode,
        isTrailerMode,
        isInternalHostActive,
        isPageLoading,
        isPlayerPlaybackReady,
        webViewInitError,
        playerErrorMessage
    ) {
        if (!isInternalHostActive ||
            !PlayerWebViewErrorMapper.shouldAdvanceWatchTimer(
                isPageLoading = isPageLoading,
                isPlaybackReady = isPlayerPlaybackReady,
                isTrailerMode = isTrailerMode,
                hasError = webViewInitError != null || playerErrorMessage != null
            )
        ) {
            return@LaunchedEffect
        }
        while (true) {
            delay(1_000L)
            elapsedWatchSec += 1L
            if (elapsedWatchSec % 15L == 0L) {
                val (posMs, durMs) = currentPlaybackPosAndDurMs()
                repository.saveWatchProgress(
                    mediaId = mediaId,
                    mediaType = mediaType,
                    positionMs = posMs,
                    durationMs = durMs,
                    seasonNumber = activeSeason,
                    episodeNumber = activeEpisode
                )
            }
        }
    }

    val latestIsTrailerMode by rememberUpdatedState(isTrailerMode)
    val latestElapsedWatchSec by rememberUpdatedState(elapsedWatchSec)
    val latestActiveSeason by rememberUpdatedState(activeSeason)
    val latestActiveEpisode by rememberUpdatedState(activeEpisode)
    val latestPosAndDur by rememberUpdatedState(currentPlaybackPosAndDurMs())

    DisposableEffect(Unit) {
        onDispose {
            if (!latestIsTrailerMode && latestElapsedWatchSec >= 5L) {
                val (finalPos, finalDur) = latestPosAndDur
                val seasonSnapshot = latestActiveSeason
                val episodeSnapshot = latestActiveEpisode
                CoroutineScope(Dispatchers.IO).launch {
                    withContext(NonCancellable) {
                        repository.saveWatchProgress(
                            mediaId = mediaId,
                            mediaType = mediaType,
                            positionMs = finalPos,
                            durationMs = finalDur,
                            seasonNumber = seasonSnapshot,
                            episodeNumber = episodeSnapshot
                        )
                    }
                }
            }
        }
    }

    val rawErrorMessage = webViewInitError ?: playerErrorMessage

    val triggerRollbackIfPending: (String) -> Boolean = { errorMsg ->
        val backup = pendingSwitchBackup
        if (backup != null && !isPlayerPlaybackReady) {
            pendingSwitchBackup = null
            cloudSession = backup.cloudSession
            if (backup.cloudSession != null && initialSessionId.isNotBlank()) {
                playbackSessionStore?.updateSessionLinks(
                    sessionId = initialSessionId,
                    providerName = backup.cloudSession.providerName,
                    loadedTitle = backup.cloudSession.loadedTitle,
                    links = backup.cloudSession.links,
                    selectedIndex = backup.selectedCloudLinkIndex
                )
            }
            usingCloudStreamLink = backup.usingCloudStreamLink
            selectedCloudLinkIndex = backup.selectedCloudLinkIndex
            selectedSourceIndex = backup.selectedSourceIndex
            switchResumePositionMs = backup.resumePositionMs
            trackState = PlayerTrackState()
            forceWebViewFallback = backup.forceWebViewFallback
            reloadNonce += 1
            playerErrorMessage = null
            rollbackNoticeMessage = "Yeni kaynak yüklenemedi ($errorMsg). Önceki çalışan kaynağa dönüldü."
            controlsVisible = true
            lastInteractionTick = System.currentTimeMillis()
            true
        } else {
            false
        }
    }

    LaunchedEffect(rawErrorMessage, pendingSwitchBackup, isPlayerPlaybackReady) {
        if (rawErrorMessage != null) {
            triggerRollbackIfPending(rawErrorMessage)
        }
    }

    LaunchedEffect(rollbackNoticeMessage) {
        if (rollbackNoticeMessage != null) {
            delay(5_000L)
            rollbackNoticeMessage = null
        }
    }

    LaunchedEffect(osdEvent?.id) {
        if (osdEvent != null) {
            delay(1_500L)
            osdEvent = null
        }
    }

    LaunchedEffect(isSeeking, seekPreviewTriggerNonce) {
        if (isSeeking) {
            delay(1_400L)
            isSeeking = false
            seekDeltaAccumulatedMs = 0L
        }
    }

    LaunchedEffect(isControlsLocked, lockBadgeVisible, lastInteractionTick) {
        if (isControlsLocked && lockBadgeVisible) {
            delay(PlayerAutoHidePolicy.LOCK_BADGE_HIDE_DELAY_MS)
            lockBadgeVisible = false
        }
    }

    val seekPreviewCache = remember(activeUrl, reloadNonce) { PlayerSeekPreviewCache() }
    var seekPreviewBitmap by remember(activeUrl, reloadNonce) { mutableStateOf<Bitmap?>(null) }
    DisposableEffect(seekPreviewCache) {
        onDispose { seekPreviewCache.clear() }
    }
    LaunchedEffect(
        isSeeking,
        seekPreviewPositionMs,
        isMedia3Active,
        isInternalHostActive,
        trackState.canPreviewSeekFrames,
        activeCloudLink?.url
    ) {
        val link = activeCloudLink
        if (!isSeeking || !isMedia3Active || !isInternalHostActive || !trackState.canPreviewSeekFrames || link == null) {
            if (!isSeeking) seekPreviewBitmap = null
            return@LaunchedEffect
        }
        val headers = buildRequestHeadersMap(link.headers, link.referer, link.cookies)
        val bmp = seekPreviewCache.extractFrame(
            url = link.url,
            headers = headers,
            targetPositionMs = seekPreviewPositionMs
        )
        if (isSeeking) {
            seekPreviewBitmap = bmp
        }
    }

    val activeErrorMessage = webViewInitError ?: playerErrorMessage
    val isCurrentlyPlaying = if (isMedia3Active) trackState.isPlaying else true
    val shouldAutoHide = PlayerAutoHidePolicy.shouldScheduleAutoHide(
        controlsVisible = controlsVisible,
        activeMenuOpen = activeTopRightMenu != PlayerTopRightMenu.NONE ||
            isDocumentPickerOpen ||
            chooserAskState != null ||
            externalStatusUi != null,
        hasError = activeErrorMessage != null,
        isPlaying = isCurrentlyPlaying,
        isSeeking = isSeeking,
        isLocked = isControlsLocked
    )

    LaunchedEffect(shouldAutoHide, lastInteractionTick) {
        if (shouldAutoHide) {
            delay(PlayerAutoHidePolicy.AUTO_HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    LaunchedEffect(activeTopRightMenu, activeErrorMessage, isControlsLocked) {
        if (activeTopRightMenu != PlayerTopRightMenu.NONE) {
            lastOpenedMenu = activeTopRightMenu
        } else if (!isControlsLocked && activeErrorMessage == null && controlsVisible && lastOpenedMenu != PlayerTopRightMenu.NONE) {
            val targetFocus = lastOpenedMenuOrigin ?: when (lastOpenedMenu) {
                PlayerTopRightMenu.SOURCES ->
                    if (isMedia3Active) focusTargets.sourceButtonFocus else focusTargets.topSourcesButtonFocus
                PlayerTopRightMenu.EPISODES -> focusTargets.episodesButtonFocus
                PlayerTopRightMenu.SUBTITLES -> focusTargets.subtitleButtonFocus
                PlayerTopRightMenu.AUDIO -> focusTargets.tracksButtonFocus
                PlayerTopRightMenu.SPEED -> focusTargets.speedButtonFocus
                PlayerTopRightMenu.RESIZE -> focusTargets.resizeButtonFocus
                PlayerTopRightMenu.SYNC -> focusTargets.subtitleButtonFocus
                PlayerTopRightMenu.NONE -> focusTargets.exitButtonFocus
            }
            lastOpenedMenu = PlayerTopRightMenu.NONE
            lastOpenedMenuOrigin = null
            runCatching { targetFocus.requestFocus() }
        }
    }

    LaunchedEffect(controlsVisible, isControlsLocked, lockBadgeVisible, activeErrorMessage, isMedia3Active, isInternalHostActive) {
        if (!isInternalHostActive || activeTopRightMenu != PlayerTopRightMenu.NONE) return@LaunchedEffect
        if (activeErrorMessage != null) {
            runCatching { errorRetryFocus.requestFocus() }
        } else if (isControlsLocked) {
            if (lockBadgeVisible) {
                runCatching { focusTargets.unlockButtonFocus.requestFocus() }
            }
        } else if (!controlsVisible) {
            controlsShownByPointer = false
        } else if (lastOpenedMenu == PlayerTopRightMenu.NONE && !controlsShownByPointer) {
            val initialFocus = when {
                isMedia3Active -> focusTargets.playPauseButtonFocus
                !isTrailerMode -> focusTargets.topSourcesButtonFocus
                else -> focusTargets.exitButtonFocus
            }
            runCatching { initialFocus.requestFocus() }
        }
    }

    val captureLivePositionMs: () -> Long = {
        if (isMedia3Active) {
            media3Controller?.currentPositionMs()?.takeIf { it > 0L } ?: media3PositionMs
        } else {
            currentPlaybackPosAndDurMs().first
        }.coerceAtLeast(0L)
    }

    val prepareBackupAndResetSync: (Long) -> PlaybackSourceBackup? = { livePos ->
        val backup = pendingSwitchBackup ?: if (isPlayerPlaybackReady) {
            PlaybackSourceBackup(
                cloudSession = cloudSession,
                usingCloudStreamLink = usingCloudStreamLink,
                selectedCloudLinkIndex = safeCloudLinkIndex,
                selectedSourceIndex = safeSourceIndex,
                forceWebViewFallback = forceWebViewFallback,
                resumePositionMs = livePos
            )
        } else {
            null
        }
        media3Controller?.setSubtitleOffsetMs(0L)
        trackState = PlayerTrackState()
        switchResumePositionMs = livePos
        rollbackNoticeMessage = null
        candidateResolutionError = null
        playerErrorMessage = null
        backup
    }

    val switchToBuiltinSource: (Int) -> Unit = { idx ->
        lastInteractionTick = System.currentTimeMillis()
        hasManualSourceSelection = true
        autoSourceController?.disableForManualOverride()
        val livePos = captureLivePositionMs()
        pendingSwitchBackup = prepareBackupAndResetSync(livePos)
        usingCloudStreamLink = false
        selectedSourceIndex = idx
        forceWebViewFallback = false
        activeTopRightMenu = PlayerTopRightMenu.NONE
    }

    val switchToCloudStreamLink: (Int) -> Unit = { idx ->
        lastInteractionTick = System.currentTimeMillis()
        hasManualSourceSelection = true
        autoSourceController?.disableForManualOverride()
        val livePos = captureLivePositionMs()
        pendingSwitchBackup = prepareBackupAndResetSync(livePos)
        selectedCloudLinkIndex = idx
        usingCloudStreamLink = true
        forceWebViewFallback = false
        val sessionIdToUpdate = cloudSession?.sessionId?.takeIf { it.isNotBlank() } ?: initialSessionId
        if (sessionIdToUpdate.isNotBlank()) {
            playbackSessionStore?.updateActiveLinkIndex(sessionIdToUpdate, idx)
        }
        activeTopRightMenu = PlayerTopRightMenu.NONE
    }

    val switchToProviderCandidate: (ProviderSearchResult) -> Unit = { candidate ->
        lastInteractionTick = System.currentTimeMillis()
        val resolver = linkResolver
        if (resolver == null) {
            candidateResolutionError = "Sağlayıcı çözümleyici bu oturumda kullanılabilir değil."
        } else if (resolvingCandidateKey == null) {
            hasManualSourceSelection = true
            autoSourceController?.disableForManualOverride()
            resolvingCandidateKey = candidate.stableKey
            candidateResolutionError = null
            scope.launch {
                val targetCandidate = if (mediaType == MediaType.TV && activeSeason > 0 && activeEpisode > 0) {
                    candidate.copy(season = activeSeason, episode = activeEpisode)
                } else {
                    candidate
                }
                val result = resolver.resolveLinks(targetCandidate)
                resolvingCandidateKey = null
                result.onSuccess { resolved ->
                    val qualityFiltered = PlaybackQualityFilter.filterManualLinks(
                        links = resolved.links,
                        minQuality = normalizedUserQualityRange.minQuality,
                        maxQuality = normalizedUserQualityRange.maxQuality
                    )
                    if (qualityFiltered.isEmpty()) {
                        candidateResolutionError = if (resolved.links.isNotEmpty()) {
                            "${candidate.providerName}: ${normalizedUserQualityRange.formattedRange} aralığında oynatılabilir akış bulunamadı."
                        } else {
                            "${candidate.providerName} için oynatılabilir akış bulunamadı."
                        }
                        return@onSuccess
                    }
                    val livePos = captureLivePositionMs()
                    val backup = prepareBackupAndResetSync(livePos)
                    val targetSessionId = cloudSession?.sessionId?.takeIf { it.isNotBlank() } ?: initialSessionId
                    val updatedSession = if (targetSessionId.isNotBlank()) {
                        playbackSessionStore?.updateSessionLinks(
                            sessionId = targetSessionId,
                            providerName = resolved.providerName,
                            loadedTitle = resolved.loadedTitle,
                            links = qualityFiltered,
                            selectedIndex = 0
                        )
                    } else {
                        null
                    }
                    cloudSession = updatedSession ?: (cloudSession?.copy(
                        providerName = resolved.providerName,
                        loadedTitle = resolved.loadedTitle,
                        links = qualityFiltered,
                        activeLinkIndex = 0
                    ) ?: ResolvedPlaybackSession(
                        sessionId = targetSessionId.ifBlank { "inline" },
                        mediaId = mediaId,
                        mediaType = mediaType,
                        season = activeSeason,
                        episode = activeEpisode,
                        providerName = resolved.providerName,
                        loadedTitle = resolved.loadedTitle,
                        links = qualityFiltered,
                        activeLinkIndex = 0,
                        providerCandidates = listOf(candidate)
                    ))
                    pendingSwitchBackup = backup
                    selectedCloudLinkIndex = 0
                    usingCloudStreamLink = true
                    forceWebViewFallback = false
                    activeTopRightMenu = PlayerTopRightMenu.NONE
                }.onFailure { err ->
                    candidateResolutionError = err.message ?: "${candidate.providerName} çözümlenemedi."
                }
            }
        }
    }

    val saveCurrentEpisodeIfStarted: () -> Unit = {
        if (!isTrailerMode && elapsedWatchSec >= 5L) {
            val (posMs, durMs) = currentPlaybackPosAndDurMs()
            val seasonSnapshot = activeSeason
            val episodeSnapshot = activeEpisode
            scope.launch {
                withContext(NonCancellable) {
                    repository.saveWatchProgress(
                        mediaId = mediaId,
                        mediaType = mediaType,
                        positionMs = posMs,
                        durationMs = durMs,
                        seasonNumber = seasonSnapshot,
                        episodeNumber = episodeSnapshot
                    )
                }
            }
        }
    }

    val handleSeekBy: (Long) -> Unit = { deltaMs ->
        if (isMedia3Active && trackState.isSeekable) {
            val basePos = if (isSeeking) {
                seekPreviewPositionMs
            } else {
                media3Controller?.currentPositionMs() ?: media3PositionMs
            }
            val dur = media3DurationMs.takeIf { it > 0L } ?: media3Controller?.durationMs() ?: 0L
            val target = if (dur > 0L) {
                (basePos + deltaMs).coerceIn(0L, dur)
            } else {
                (basePos + deltaMs).coerceAtLeast(0L)
            }
            seekPreviewPositionMs = target
            seekDeltaAccumulatedMs += deltaMs
            isSeeking = true
            seekPreviewTriggerNonce += 1
            media3Controller?.seekTo(target)
            media3PositionMs = target
            val deltaSec = deltaMs / 1_000L
            emitOsd(
                PlayerOsdIconType.SEEK,
                if (deltaSec >= 0L) "+${deltaSec} sn" else "${deltaSec} sn",
                formatPlaybackTimestamp(target)
            )
        }
    }

    val handleScrubTo: (Long, Boolean) -> Unit = { targetMs, commit ->
        if (isMedia3Active && trackState.isSeekable) {
            val dur = media3DurationMs.takeIf { it > 0L } ?: media3Controller?.durationMs() ?: 0L
            val clamped = if (dur > 0L) targetMs.coerceIn(0L, dur) else targetMs.coerceAtLeast(0L)
            seekPreviewPositionMs = clamped
            isSeeking = true
            seekPreviewTriggerNonce += 1
            if (commit) {
                media3Controller?.seekTo(clamped)
                media3PositionMs = clamped
                emitOsd(PlayerOsdIconType.SEEK, formatPlaybackTimestamp(clamped), "")
            }
        }
    }

    val handleTogglePlayPause: () -> Unit = {
        if (isMedia3Active) {
            val willPlay = !trackState.isPlaying
            media3Controller?.togglePlayPause()
            emitOsd(
                PlayerOsdIconType.PLAY_PAUSE,
                if (willPlay) "Oynatılıyor" else "Duraklatıldı",
                ""
            )
            if (!willPlay) {
                controlsShownByPointer = false
                controlsVisible = true
            }
        }
    }

    val goToPreviousEpisode: () -> Unit = {
        if (mediaType == MediaType.TV && !isTrailerMode && activeEpisode > 1) {
            saveCurrentEpisodeIfStarted()
            hasManualSourceSelection = false
            forceInternalForSession = false
            usingCloudStreamLink = false
            cloudSession = null
            activeEpisode -= 1
            drawerSeasonNumber = activeSeason.coerceAtLeast(1)
            activeTopRightMenu = PlayerTopRightMenu.NONE
            lastInteractionTick = System.currentTimeMillis()
            emitOsd(
                PlayerOsdIconType.INFO,
                "Önceki Bölüm",
                "S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}"
            )
        }
    }

    val goToNextEpisode: () -> Unit = {
        if (mediaType == MediaType.TV && !isTrailerMode) {
            lastInteractionTick = System.currentTimeMillis()
            scope.launch {
                repository.markEpisodeCompleted(
                    mediaId = mediaId,
                    seasonNumber = activeSeason,
                    episodeNumber = activeEpisode,
                    completed = true
                )
            }
            hasManualSourceSelection = false
            forceInternalForSession = false
            usingCloudStreamLink = false
            cloudSession = null
            activeEpisode += 1
            drawerSeasonNumber = activeSeason.coerceAtLeast(1)
            activeTopRightMenu = PlayerTopRightMenu.NONE
            emitOsd(
                PlayerOsdIconType.INFO,
                "Sonraki Bölüm",
                "S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}"
            )
        }
    }

    val exitAndSave: () -> Unit = {
        autoSourceController?.cleanupSession()
        externalPlayerManager.cleanupStagedSubtitles()
        scope.launch {
            if (!isTrailerMode && elapsedWatchSec >= 5L) {
                val (finalPos, finalDur) = currentPlaybackPosAndDurMs()
                withContext(NonCancellable) {
                    repository.saveWatchProgress(
                        mediaId = mediaId,
                        mediaType = mediaType,
                        positionMs = finalPos,
                        durationMs = finalDur,
                        seasonNumber = activeSeason,
                        episodeNumber = activeEpisode
                    )
                }
            }
            onBack()
        }
    }

    BackHandler {
        if (isAutoScanOverlayActive) {
            autoSourceController?.cleanupSession()
            onBack()
        } else if (chooserAskState != null || externalStatusUi != null) {
            chooserAskState = null
            externalStatusUi = null
            exitAndSave()
        } else if (activeTopRightMenu != PlayerTopRightMenu.NONE) {
            activeTopRightMenu = PlayerTopRightMenu.NONE
            lastInteractionTick = System.currentTimeMillis()
        } else if (customFullscreenView != null) {
            runCatching { webView?.webChromeClient?.onHideCustomView() }
            runCatching { fullscreenContainer.removeAllViews() }
            customFullscreenView = null
            activeCustomViewCallback = null
        } else if (isControlsLocked) {
            lastInteractionTick = System.currentTimeMillis()
            lockBadgeVisible = true
            runCatching { focusTargets.unlockButtonFocus.requestFocus() }
            emitOsd(PlayerOsdIconType.LOCK, "Kontroller Kilitli", "Açmak için Kilidi Aç butonuna basın")
        } else if (!controlsVisible) {
            controlsShownByPointer = false
            controlsVisible = true
            lastInteractionTick = System.currentTimeMillis()
        } else {
            exitAndSave()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Move || event.type == PointerEventType.Press) {
                            lastInteractionTick = System.currentTimeMillis()
                            if (isControlsLocked) {
                                lockBadgeVisible = true
                            } else if (!controlsVisible) {
                                controlsShownByPointer = true
                                controlsVisible = true
                            }
                        }
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                lastInteractionTick = System.currentTimeMillis()

                // Emit non-blocking Audio Volume OSD while allowing Android TV system/CEC to apply hardware change
                if (event.key == Key.VolumeUp || event.key == Key.VolumeDown) {
                    val audioManager = runCatching {
                        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    }.getOrNull()
                    if (audioManager != null) {
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val nextEst = if (event.key == Key.VolumeUp) {
                            (curVol + 1).coerceAtMost(maxVol)
                        } else {
                            (curVol - 1).coerceAtLeast(0)
                        }
                        val pct = ((nextEst.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                        emitOsd(PlayerOsdIconType.VOLUME, "Ses", "%$pct")
                    }
                    return@onPreviewKeyEvent false
                }

                // Never steal D-pad / Enter / Back events from open drawer menus, dialogs, auto-scan overlay, or error card
                if (isAutoScanOverlayActive ||
                    chooserAskState != null ||
                    externalStatusUi != null ||
                    activeTopRightMenu != PlayerTopRightMenu.NONE ||
                    isDocumentPickerOpen ||
                    activeErrorMessage != null
                ) {
                    return@onPreviewKeyEvent false
                }

                if (isControlsLocked) {
                    return@onPreviewKeyEvent when (event.key) {
                        Key.Back, Key.Escape -> false
                        else -> {
                            lockBadgeVisible = true
                            runCatching { focusTargets.unlockButtonFocus.requestFocus() }
                            true
                        }
                    }
                }

                when (event.key) {
                    Key.Menu, Key.Info -> {
                        controlsShownByPointer = false
                        controlsVisible = !controlsVisible
                        true
                    }
                    Key.DirectionUp,
                    Key.DirectionDown -> {
                        if (!controlsVisible && isMedia3Active) {
                            controlsShownByPointer = false
                            controlsVisible = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionCenter,
                    Key.Enter,
                    Key.NumPadEnter -> {
                        if (!controlsVisible && isMedia3Active) {
                            controlsShownByPointer = false
                            controlsVisible = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaPlayPause,
                    Key.Spacebar -> {
                        if (isMedia3Active) {
                            handleTogglePlayPause()
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaFastForward -> {
                        if (isMedia3Active) {
                            handleSeekBy(10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaRewind -> {
                        if (isMedia3Active) {
                            handleSeekBy(-10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionRight -> {
                        if (!controlsVisible && isMedia3Active) {
                            handleSeekBy(10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!controlsVisible && isMedia3Active) {
                            handleSeekBy(-10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaNext -> {
                        if (mediaType == MediaType.TV && !isTrailerMode) {
                            goToNextEpisode()
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaPrevious -> {
                        if (mediaType == MediaType.TV && !isTrailerMode && activeEpisode > 1) {
                            goToPreviousEpisode()
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
    ) {
        val directCloudLink = activeCloudLink?.takeIf { isMedia3Active && isInternalHostActive }
        if (directCloudLink != null) {
            Media3DirectPlayerHost(
                link = directCloudLink,
                separateDubLinks = separateDubLinks,
                resumePositionMs = effectiveResumeMs,
                minimumSeekPositionMs = minimumSeekMs,
                reloadNonce = reloadNonce,
                subtitleAppearance = subtitleAppearance,
                preferredSubtitleDisabled = preferredSubtitleDisabled,
                preferredSubtitleLanguage = preferredSubtitleLanguage,
                preferredAudioLanguage = userPrefs.preferredAudioLanguage,
                initialPlaybackSpeed = PlaybackSpeedPreset.normalizeSpeed(userPrefs.defaultPlaybackSpeed),
                initialResizeMode = PlayerResizeMode.fromName(userPrefs.defaultResizeMode),
                initialSubtitleOffsetMs = userPrefs.defaultSubtitleOffsetMs,
                onAudioLanguagePreferred = { chosenLangCode ->
                    scope.launch {
                        repository.updatePreferences { prefs ->
                            prefs.copy(preferredAudioLanguage = chosenLangCode)
                        }
                    }
                },
                onBufferingChanged = { buffering ->
                    isMedia3Buffering = buffering
                },
                onPlaybackReady = {
                    isMedia3Buffering = false
                    isPageLoading = false
                    isPlayerPlaybackReady = true
                    pendingSwitchBackup = null
                    playerErrorMessage = null
                },
                onProgressSample = { posMs, durMs, bufMs ->
                    media3PositionMs = posMs
                    media3DurationMs = durMs
                    media3BufferedMs = bufMs
                    val now = System.currentTimeMillis()
                    if (posMs >= 15_000L && now - lastMedia3SaveAtMs >= 15_000L) {
                        lastMedia3SaveAtMs = now
                        scope.launch {
                            repository.saveWatchProgress(
                                mediaId = mediaId,
                                mediaType = mediaType,
                                positionMs = posMs,
                                durationMs = durMs,
                                seasonNumber = activeSeason,
                                episodeNumber = activeEpisode
                            )
                        }
                    }
                },
                onTrackStateChanged = { updatedTracks ->
                    trackState = updatedTracks
                    if (updatedTracks.subtitlesDisabled) {
                        preferredSubtitleDisabled = true
                    } else if (updatedTracks.selectedSubtitleTrack != null) {
                        preferredSubtitleDisabled = false
                        val code = updatedTracks.selectedSubtitleTrack!!.languageCode
                        if (code.isNotBlank()) {
                            preferredSubtitleLanguage = code
                        }
                    }
                },
                onControllerReady = { controller ->
                    media3Controller = controller
                },
                onPlaybackError = { errorMsg ->
                    isMedia3Buffering = false
                    isPageLoading = false
                    if (!triggerRollbackIfPending(errorMsg)) {
                        val handledByAutoFallback = if (
                            isAutoCloudStreamEnabled &&
                            !hasManualSourceSelection &&
                            !forceWebViewFallback &&
                            autoSourceController != null
                        ) {
                            autoSourceController.handlePlaybackFailure(scope, errorMsg)
                        } else {
                            false
                        }
                        if (!handledByAutoFallback) {
                            playerErrorMessage = errorMsg
                            controlsVisible = true
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else if (isInternalHostActive && webView != null && isWebViewAlive && !webViewDestroyed.get()) {
            key(webViewGeneration, webView) {
                AndroidView(
                    factory = {
                        detachFromParent(webView)
                        webView
                    },
                    onRelease = { view ->
                        detachFromParent(view)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .focusProperties {
                            canFocus = activeTopRightMenu == PlayerTopRightMenu.NONE && activeErrorMessage == null
                        }
                )
            }
        }

        if (customFullscreenView != null) {
            AndroidView(
                factory = {
                    detachFromParent(fullscreenContainer)
                    fullscreenContainer
                },
                onRelease = { view ->
                    detachFromParent(view)
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        val autoEpisodeBadge = if (mediaType == MediaType.TV && activeSeason > 0) {
            "S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}"
        } else {
            ""
        }

        if (isAutoScanOverlayActive) {
            when (val phase = autoScanPhase) {
                is AutoSourceScanPhase.Failed -> {
                    TvPlayerAutoScanFailedOverlay(
                        mediaTitle = mediaTitle,
                        episodeLabel = autoEpisodeBadge,
                        failedState = phase,
                        onRetry = {
                            autoScanRetryNonce += 1
                            autoSourceController?.retry(
                                scope = scope,
                                season = activeSeason,
                                episode = activeEpisode,
                                retryNonce = autoScanRetryNonce
                            )
                        },
                        onOpenManualSources = onOpenManualSources?.let { openManual ->
                            {
                                autoSourceController?.cleanupSession()
                                openManual(activeSeason, activeEpisode)
                            }
                        },
                        onOpenPlaybackSettings = onOpenPlaybackSettings,
                        onBack = {
                            autoSourceController?.cleanupSession()
                            onBack()
                        }
                    )
                }
                is AutoSourceScanPhase.Scanning -> {
                    TvPlayerAutoScanOverlay(
                        mediaTitle = mediaTitle,
                        episodeLabel = autoEpisodeBadge,
                        scanningState = phase,
                        onCancelAndBack = {
                            autoSourceController?.cleanupSession()
                            onBack()
                        }
                    )
                }
                else -> {
                    TvPlayerAutoScanOverlay(
                        mediaTitle = mediaTitle,
                        episodeLabel = autoEpisodeBadge,
                        scanningState = AutoSourceScanPhase.Scanning(
                            totalProviders = 0,
                            matchedCount = 0,
                            resolvingLinks = false
                        ),
                        onCancelAndBack = {
                            autoSourceController?.cleanupSession()
                            onBack()
                        }
                    )
                }
            }
        } else if (chooserAskState != null) {
            val askDecision = chooserAskState!!
            ExternalPlayerChooserOverlay(
                mediaTitle = mediaTitle.ifBlank { "Keyif TV Oynatıcı" },
                episodeLabel = autoEpisodeBadge,
                sourceTitle = activeSourceTitle,
                installedPlayers = askDecision.installedPlayers,
                compatibilityWarnings = askDecision.linkCompatibilityWarnings,
                onSelectInternalPlayer = {
                    forceInternalForSession = true
                    chooserAskState = null
                    externalStatusUi = null
                    activeRoute = ActivePlaybackRoute.INTERNAL
                    controlsVisible = true
                    lastInteractionTick = System.currentTimeMillis()
                },
                onSelectExternalPlayer = { selectedPlayer ->
                    val linkToLaunch = activeCloudLink
                    if (linkToLaunch != null) {
                        launchExternalPlayer(selectedPlayer, linkToLaunch)
                    }
                },
                onCancel = {
                    chooserAskState = null
                    exitAndSave()
                }
            )
        } else if (externalStatusUi != null) {
            val statusUi = externalStatusUi!!
            ExternalPlayerStatusOverlay(
                title = statusUi.title,
                message = statusUi.message,
                isBlockedError = statusUi.isBlockedError,
                onContinueInternal = {
                    forceInternalForSession = true
                    externalStatusUi = null
                    chooserAskState = null
                    activeRoute = ActivePlaybackRoute.INTERNAL
                    controlsVisible = true
                    lastInteractionTick = System.currentTimeMillis()
                },
                onChooseAnotherPlayer = if (statusUi.canChooseAnotherPlayer && activeCloudLink != null) {
                    {
                        val link = activeCloudLink!!
                        val reqPreview = com.keyif.tv.domain.player.ExternalPlayerRequest(
                            title = link.label,
                            streamUrl = link.url,
                            mimeType = ExternalPlaybackCompatibility.resolveVideoMimeType(link),
                            headers = link.headers,
                            referer = link.referer,
                            cookies = link.cookies,
                            hasDrm = link.drmConfig != null,
                            isDirectStream = link.isDirectStream
                        )
                        val warnings = linkedMapOf<String, String>()
                        installedExternalPlayers.forEach { p ->
                            val compat = ExternalPlaybackCompatibility.evaluate(reqPreview, p.capabilities, p.displayName)
                            if (compat is ExternalCompatibilityResult.Blocked) {
                                warnings[p.packageName] = compat.reason
                            }
                        }
                        externalStatusUi = null
                        activeRoute = ActivePlaybackRoute.CHOOSER
                        chooserAskState = PlaybackRouteDecision.AskPlayerChoice(
                            installedPlayers = installedExternalPlayers,
                            linkCompatibilityWarnings = warnings
                        )
                    }
                } else {
                    null
                },
                onBack = exitAndSave
            )
        } else if (activeErrorMessage != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(560.dp)
                    .background(KeyifTvColors.Surface.copy(alpha = 0.96f), RoundedCornerShape(16.dp))
                    .border(1.dp, KeyifTvColors.CrimsonAlert, RoundedCornerShape(16.dp))
                    .padding(24.dp)
                    .focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = PlayerWebViewErrorMapper.resolveErrorTitle(
                        webViewFailed = !isMedia3Active && webViewInitError != null,
                        isTrailerMode = isTrailerMode,
                        activeSourceTitle = activeSourceTitle
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = KeyifTvColors.TextPrimary
                )
                Text(
                    text = activeErrorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeyifTvColors.TextSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KeyifTvButton(
                        onClick = {
                            lastInteractionTick = System.currentTimeMillis()
                            playerErrorMessage = null
                            rendererAutoRecoverCount = 0
                            if (!isMedia3Active && PlayerWebViewErrorMapper.shouldRecreateWebViewOnRetry(
                                    hasWebView = webView != null,
                                    isDestroyed = webViewDestroyed.get()
                                )
                            ) {
                                webViewGeneration += 1
                            }
                            reloadNonce += 1
                        },
                        containerColor = KeyifTvColors.PrimaryAmber,
                        contentColor = Color(0xFF0B0E14),
                        modifier = Modifier
                            .focusRequester(errorRetryFocus)
                            .testTag("player_retry_button")
                    ) {
                        Text("Tekrar Dene")
                    }
                    if (activeCloudLink != null && activeCloudLink.isDirectStream && !forceWebViewFallback) {
                        KeyifTvOutlinedButton(
                            onClick = {
                                lastInteractionTick = System.currentTimeMillis()
                                hasManualSourceSelection = true
                                autoSourceController?.disableForManualOverride()
                                playerErrorMessage = null
                                forceWebViewFallback = true
                            },
                            borderColor = KeyifTvColors.HairlineBorder,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.testTag("player_open_in_webview_button")
                        ) {
                            Text("Web Oynatıcıda Aç")
                        }
                    }
                    if (!isTrailerMode && (cloudLinks.size > 1 || embedSources.size > 1)) {
                        KeyifTvOutlinedButton(
                            onClick = {
                                lastInteractionTick = System.currentTimeMillis()
                                playerErrorMessage = null
                                if (usingCloudStreamLink && safeCloudLinkIndex + 1 < cloudLinks.size) {
                                    switchToCloudStreamLink(safeCloudLinkIndex + 1)
                                } else {
                                    switchToBuiltinSource((safeSourceIndex + 1) % embedSources.size)
                                }
                            },
                            borderColor = KeyifTvColors.PrimaryAmber,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier.testTag("player_next_source_button")
                        ) {
                            Text("Sonraki Kaynağa Geç")
                        }
                    }
                    KeyifTvOutlinedButton(
                        onClick = exitAndSave,
                        borderColor = KeyifTvColors.HairlineBorder,
                        focusedBorderColor = KeyifTvColors.PrimaryAmber,
                        modifier = Modifier.testTag("player_error_exit_button")
                    ) {
                        Text("Çıkış")
                    }
                }
            }
        } else if (isInternalHostActive && (isPageLoading || (isMedia3Active && isMedia3Buffering && !controlsVisible))) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(KeyifTvColors.Background.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            ) {
                val loadingText = if (isMedia3Active && isPlayerPlaybackReady && isMedia3Buffering) {
                    "$activeSourceTitle önbelleğe alınıyor..."
                } else {
                    "$activeSourceTitle yükleniyor..."
                }
                Text(
                    text = loadingText,
                    style = MaterialTheme.typography.titleMedium,
                    color = KeyifTvColors.TextPrimary
                )
            }
        }

        if (isInternalHostActive && activeErrorMessage == null) {
            val episodeBadge = when {
                mediaType == MediaType.TV && !isTrailerMode && activeSeason > 0 ->
                    "S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}"
                isTrailerMode -> "Resmi Fragman"
                else -> ""
            }
            val qualityBadge = when {
                isTrailerMode -> "YouTube"
                isMedia3Active -> trackState.videoQualityLabel.ifBlank {
                    activeCloudLink?.qualityLabel.orEmpty()
                }
                else -> "Web"
            }
            val (livePosMs, liveDurMs) = currentPlaybackPosAndDurMs()
            val resumeInfo = when {
                effectiveResumeMs >= 15_000L && elapsedWatchSec < 10L ->
                    " · ${formatWatchMinuteLabel(effectiveResumeMs)}'dan devam"
                livePosMs >= 15_000L ->
                    " · ${formatWatchMinuteLabel(livePosMs)}"
                else -> ""
            }
            val statusSubtitleText = if (isTrailerMode) {
                "YouTube Resmi Oynatıcı"
            } else {
                "$activeSourceTitle$resumeInfo · İzlenen: ${formatElapsedSeconds(elapsedWatchSec)}"
            }

            CloudStreamInternalPlayerOverlay(
                mediaTitle = mediaTitle.ifBlank { "Keyif TV Oynatıcı" },
                mediaType = mediaType,
                episodeLabel = episodeBadge,
                qualityBadge = qualityBadge,
                activeSourceTitle = activeSourceTitle,
                statusSubtitleText = statusSubtitleText,
                isTrailerMode = isTrailerMode,
                isMedia3Active = isMedia3Active,
                isBuffering = isMedia3Buffering,
                controlsVisible = controlsVisible,
                isControlsLocked = isControlsLocked,
                lockBadgeVisible = lockBadgeVisible,
                controlsFocusAllowed = activeTopRightMenu == PlayerTopRightMenu.NONE,
                activeMenu = activeTopRightMenu,
                trackState = trackState,
                positionMs = livePosMs,
                durationMs = liveDurMs,
                bufferedPositionMs = media3BufferedMs,
                isSeeking = isSeeking,
                seekPreviewPositionMs = seekPreviewPositionMs,
                seekDeltaAccumulatedMs = seekDeltaAccumulatedMs,
                seekPreviewBitmap = seekPreviewBitmap,
                rollbackNoticeMessage = rollbackNoticeMessage,
                osdEvent = osdEvent,
                focusTargets = focusTargets,
                onExit = exitAndSave,
                onUnlockControls = {
                    isControlsLocked = false
                    lockBadgeVisible = false
                    controlsShownByPointer = false
                    controlsVisible = true
                    lastInteractionTick = System.currentTimeMillis()
                    emitOsd(PlayerOsdIconType.LOCK, "Kilit Açıldı", "")
                },
                onToggleLockControls = {
                    isControlsLocked = true
                    lockBadgeVisible = true
                    activeTopRightMenu = PlayerTopRightMenu.NONE
                    lastInteractionTick = System.currentTimeMillis()
                    emitOsd(PlayerOsdIconType.LOCK, "Kontroller Kilitlendi", "")
                },
                onTogglePlayPause = handleTogglePlayPause,
                onSeekBy = handleSeekBy,
                onScrubStep = handleSeekBy,
                onScrubTo = handleScrubTo,
                onOpenMenu = { targetMenu, originRequester ->
                    lastInteractionTick = System.currentTimeMillis()
                    if (targetMenu == PlayerTopRightMenu.EPISODES) {
                        drawerSeasonNumber = activeSeason.coerceAtLeast(1)
                    }
                    lastOpenedMenuOrigin = originRequester
                    activeTopRightMenu = targetMenu
                },
                onUserInteraction = {
                    lastInteractionTick = System.currentTimeMillis()
                }
            )
        }

        var lastVisibleDrawerMenu by remember { mutableStateOf(PlayerTopRightMenu.SOURCES) }
        LaunchedEffect(activeTopRightMenu) {
            if (activeTopRightMenu != PlayerTopRightMenu.NONE) {
                lastVisibleDrawerMenu = activeTopRightMenu
            }
        }

        // Cloudstream-style Compact Right-Edge Slide-In Drawer
        AnimatedVisibility(
            visible = isInternalHostActive && !isTrailerMode && activeTopRightMenu != PlayerTopRightMenu.NONE,
            enter = slideInHorizontally(initialOffsetX = { it / 2 }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it / 2 }) + fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val drawerMenu = if (activeTopRightMenu != PlayerTopRightMenu.NONE) {
                activeTopRightMenu
            } else {
                lastVisibleDrawerMenu
            }
            val episodeHistoryMap = remember(snapshot.episodeHistories, mediaKey) {
                snapshot.episodeHistories
                    .filter { it.mediaKey == mediaKey }
                    .associateBy { "${it.seasonNumber}_${it.episodeNumber}" }
            }
            val searchContextLabel = remember(mediaTitle, mediaType, activeSeason, activeEpisode, cloudSession?.providerName, imdbId) {
                buildString {
                    append(mediaTitle.ifBlank { "İçerik" })
                    if (mediaType == MediaType.TV && activeSeason > 0) {
                        append(" · S${activeSeason.toString().padStart(2, '0')}B${activeEpisode.toString().padStart(2, '0')}")
                    }
                    cloudSession?.providerName?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                    imdbId?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                }
            }

            val externalLinkCompat = ExternalPlaybackCompatibility.evaluateLinkDirectness(
                link = activeCloudLink,
                isTrailerMode = isTrailerMode,
                forceWebViewFallback = forceWebViewFallback
            )
            val canOpenExternal = externalLinkCompat is ExternalCompatibilityResult.Compatible &&
                installedExternalPlayers.isNotEmpty()
            val externalReason = when {
                externalLinkCompat is ExternalCompatibilityResult.Blocked -> externalLinkCompat.reason
                installedExternalPlayers.isEmpty() -> "Cihazda VLC, MPV, Just Player veya Kodi yüklü değil."
                else -> null
            }

            PlayerTopRightMenuHost(
                activeMenu = drawerMenu,
                sources = embedSources,
                selectedSourceIndex = safeSourceIndex,
                onSelectSource = switchToBuiltinSource,
                cloudStreamProviderName = cloudSession?.providerName.orEmpty(),
                cloudStreamLinks = cloudLinks,
                selectedCloudStreamIndex = safeCloudLinkIndex,
                usingCloudStreamSource = usingCloudStreamLink,
                onSelectCloudStreamLink = switchToCloudStreamLink,
                providerCandidates = cloudSession?.providerCandidates.orEmpty(),
                resolvingCandidateKey = resolvingCandidateKey,
                candidateResolutionError = candidateResolutionError,
                onSelectProviderCandidate = switchToProviderCandidate,
                trackState = trackState,
                onSelectVideoQualityTrack = { quality ->
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectVideoQualityTrack(quality)
                    emitOsd(PlayerOsdIconType.INFO, "Kalite", quality.label)
                },
                onSelectAutoVideoQuality = {
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectAutoVideoQuality()
                    emitOsd(PlayerOsdIconType.INFO, "Kalite", "Otomatik")
                },
                onSelectAudioTrack = { audioTrack ->
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectAudioTrack(audioTrack)
                    emitOsd(PlayerOsdIconType.AUDIO, "Ses", audioTrack.displayName)
                },
                onSelectAutoAudioTrack = {
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectAutoAudio()
                    emitOsd(PlayerOsdIconType.AUDIO, "Ses", "Otomatik")
                },
                onOpenSourcesFromAudio = {
                    lastInteractionTick = System.currentTimeMillis()
                    lastOpenedMenuOrigin = if (isMedia3Active) focusTargets.sourceButtonFocus else focusTargets.topSourcesButtonFocus
                    activeTopRightMenu = PlayerTopRightMenu.SOURCES
                },
                onSelectPlaybackSpeed = { speed ->
                    lastInteractionTick = System.currentTimeMillis()
                    val ok = media3Controller?.setPlaybackSpeed(speed) == true
                    if (ok) {
                        emitOsd(
                            PlayerOsdIconType.SPEED,
                            "Oynatma Hızı",
                            PlaybackSpeedPreset.formatLabel(speed)
                        )
                    } else {
                        emitOsd(
                            PlayerOsdIconType.SPEED,
                            "Hız Uygulanamadı",
                            "Bu akış hız değişimini desteklemiyor"
                        )
                    }
                },
                onSaveDefaultPlaybackSpeed = { speed ->
                    lastInteractionTick = System.currentTimeMillis()
                    val norm = PlaybackSpeedPreset.normalizeSpeed(speed)
                    scope.launch {
                        repository.updatePreferences { prefs ->
                            prefs.copy(defaultPlaybackSpeed = norm)
                        }
                    }
                    emitOsd(
                        PlayerOsdIconType.SPEED,
                        "Varsayılan Hız Kaydedildi",
                        PlaybackSpeedPreset.formatLabel(norm)
                    )
                },
                onSelectResizeMode = { mode ->
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.setResizeMode(mode)
                    emitOsd(PlayerOsdIconType.RESIZE, "Ekran Boyutu", mode.label)
                },
                onSaveDefaultResizeMode = { mode ->
                    lastInteractionTick = System.currentTimeMillis()
                    scope.launch {
                        repository.updatePreferences { prefs ->
                            prefs.copy(defaultResizeMode = mode.name)
                        }
                    }
                    emitOsd(PlayerOsdIconType.RESIZE, "Varsayılan Boyut Kaydedildi", mode.shortLabel)
                },
                canOpenExternalPlayer = canOpenExternal,
                externalPlayerUnavailableReason = externalReason,
                onOpenExternalPlayer = {
                    val link = activeCloudLink
                    if (link != null && installedExternalPlayers.isNotEmpty()) {
                        activeTopRightMenu = PlayerTopRightMenu.NONE
                        val reqPreview = com.keyif.tv.domain.player.ExternalPlayerRequest(
                            title = link.label,
                            streamUrl = link.url,
                            mimeType = ExternalPlaybackCompatibility.resolveVideoMimeType(link),
                            headers = link.headers,
                            referer = link.referer,
                            cookies = link.cookies,
                            hasDrm = link.drmConfig != null,
                            isDirectStream = link.isDirectStream
                        )
                        val warnings = linkedMapOf<String, String>()
                        installedExternalPlayers.forEach { player ->
                            val compat = ExternalPlaybackCompatibility.evaluate(reqPreview, player.capabilities, player.displayName)
                            if (compat is ExternalCompatibilityResult.Blocked) {
                                warnings[player.packageName] = compat.reason
                            }
                        }
                        chooserAskState = PlaybackRouteDecision.AskPlayerChoice(
                            installedPlayers = installedExternalPlayers,
                            linkCompatibilityWarnings = warnings
                        )
                        activeRoute = ActivePlaybackRoute.CHOOSER
                    }
                },
                onSelectSubtitleTrack = { subtitleTrack ->
                    lastInteractionTick = System.currentTimeMillis()
                    hasSessionSubtitleOverride = true
                    preferredSubtitleDisabled = false
                    media3Controller?.selectSubtitleTrack(subtitleTrack)
                    emitOsd(PlayerOsdIconType.SUBTITLE, "Altyazı", subtitleTrack.displayName)
                },
                onDisableSubtitles = {
                    lastInteractionTick = System.currentTimeMillis()
                    hasSessionSubtitleOverride = true
                    preferredSubtitleDisabled = true
                    media3Controller?.disableSubtitles()
                    emitOsd(PlayerOsdIconType.SUBTITLE, "Altyazı", "Kapalı")
                },
                onAdjustSubtitleOffset = { deltaMs ->
                    lastInteractionTick = System.currentTimeMillis()
                    val nextOffset = trackState.subtitleOffsetMs + deltaMs
                    media3Controller?.setSubtitleOffsetMs(nextOffset)
                },
                onResetSubtitleOffset = {
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.setSubtitleOffsetMs(0L)
                },
                subtitleSearchState = subtitleSearchState,
                subtitleSearchContextLabel = searchContextLabel,
                subtitleAppearance = subtitleAppearance,
                onMenuInteraction = {
                    lastInteractionTick = System.currentTimeMillis()
                },
                onSearchSubtitles = { langFilter, query ->
                    lastInteractionTick = System.currentTimeMillis()
                    subtitleSearchState = SubtitleSearchUiState.Loading
                    scope.launch {
                        val sessionSubs = activeCloudLink?.subtitles.orEmpty()
                        subtitleSearchState = SubtitleSearchService.searchSubtitles(
                            mediaType = mediaType,
                            imdbId = imdbId,
                            mediaTitle = mediaTitle,
                            season = activeSeason,
                            episode = activeEpisode,
                            providerName = cloudSession?.providerName.orEmpty(),
                            sessionSubtitles = sessionSubs,
                            languageFilterCode = langFilter,
                            customQuery = query
                        )
                    }
                },
                onSelectSearchedSubtitle = { result ->
                    lastInteractionTick = System.currentTimeMillis()
                    hasSessionSubtitleOverride = true
                    preferredSubtitleDisabled = false
                    media3Controller?.attachSearchResultSubtitle(result)
                },
                onUpdateSubtitleAppearance = { nextAppearance ->
                    lastInteractionTick = System.currentTimeMillis()
                    scope.launch {
                        repository.updatePreferences { prefs ->
                            prefs.copy(
                                subtitleTextSize = nextAppearance.textSize.name,
                                subtitleStyle = nextAppearance.stylePreset.name,
                                subtitleBgOpacity = nextAppearance.backgroundOpacity.name
                            )
                        }
                    }
                },
                onPickLocalSubtitleFile = {
                    lastInteractionTick = System.currentTimeMillis()
                    hasSessionSubtitleOverride = true
                    isDocumentPickerOpen = true
                    runCatching {
                        openSubtitleDocumentLauncher.launch(
                            arrayOf(
                                "*/*",
                                "application/x-subrip",
                                "text/vtt",
                                "text/plain",
                                "text/x-ssa",
                                "application/ttml+xml",
                                "text/xml"
                            )
                        )
                    }.onFailure {
                        isDocumentPickerOpen = false
                    }
                },
                seasons = seasons,
                drawerSeasonNumber = drawerSeasonNumber,
                onSelectSeason = { seasonNum ->
                    lastInteractionTick = System.currentTimeMillis()
                    drawerSeasonNumber = seasonNum
                },
                episodes = drawerEpisodes,
                episodesLoading = drawerEpisodesLoading,
                fallbackShowPosterPath = showFallbackPosterPath,
                activeSeason = activeSeason,
                activeEpisode = activeEpisode,
                episodeHistoryMap = episodeHistoryMap,
                onSelectEpisode = { seasonNum, episodeNum ->
                    saveCurrentEpisodeIfStarted()
                    hasManualSourceSelection = false
                    forceInternalForSession = false
                    usingCloudStreamLink = false
                    cloudSession = null
                    activeSeason = seasonNum
                    activeEpisode = episodeNum
                    activeTopRightMenu = PlayerTopRightMenu.NONE
                    lastInteractionTick = System.currentTimeMillis()
                },
                onPreviousEpisode = goToPreviousEpisode,
                onNextEpisode = goToNextEpisode,
                onDismiss = {
                    lastInteractionTick = System.currentTimeMillis()
                    activeTopRightMenu = PlayerTopRightMenu.NONE
                }
            )
        }
    }
}

private fun formatElapsedSeconds(totalSec: Long): String {
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
