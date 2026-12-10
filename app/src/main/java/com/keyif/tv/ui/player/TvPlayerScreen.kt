@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import android.annotation.SuppressLint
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.CloudStreamPluginManager
import com.keyif.tv.cloudstream.CloudStreamSearchCoordinator
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.MediaFullDetail
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.TvEpisodeItem
import com.keyif.tv.domain.model.TvSeasonSummary
import com.keyif.tv.domain.model.UserPreferences
import com.keyif.tv.domain.model.formatWatchMinuteLabel
import com.keyif.tv.domain.player.EmbedPlayerCatalog
import com.keyif.tv.domain.player.PlaybackQualityFilter
import com.keyif.tv.domain.player.PlaybackSessionStore
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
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
    var isPageLoading by remember { mutableStateOf(true) }
    var isMedia3Buffering by remember { mutableStateOf(false) }
    var playerErrorMessage by remember { mutableStateOf<String?>(null) }
    var rollbackNoticeMessage by remember { mutableStateOf<String?>(null) }
    var lastInteractionTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var elapsedWatchSec by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var media3PositionMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var media3DurationMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var lastMedia3SaveAtMs by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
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
    var preferredSubtitleDisabled by remember { mutableStateOf(false) }
    var preferredSubtitleLanguage by remember { mutableStateOf<String?>(null) }
    var subtitleSearchState by remember(activeSeason, activeEpisode, isTrailerMode) {
        mutableStateOf<SubtitleSearchUiState>(SubtitleSearchUiState.Idle)
    }
    var isDocumentPickerOpen by remember { mutableStateOf(false) }
    var transientOsdText by remember { mutableStateOf<String?>(null) }
    var resolvingCandidateKey by remember { mutableStateOf<String?>(null) }
    var candidateResolutionError by remember { mutableStateOf<String?>(null) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var webViewGeneration by remember { mutableIntStateOf(0) }

    val userPrefs by repository.preferencesFlow.collectAsStateWithLifecycle(initialValue = snapshot.preferences)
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
            cloudSession = ready.session
            selectedCloudLinkIndex = ready.activeLinkIndex
            usingCloudStreamLink = true
            forceWebViewFallback = false
            playerErrorMessage = null
            isPageLoading = true
            if (!ready.fallbackNotice.isNullOrBlank()) {
                transientOsdText = ready.fallbackNotice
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

    val exitButtonFocus = remember { FocusRequester() }
    val topBarFocusRequester = remember { FocusRequester() }
    val media3PlayerFocusRequester = remember { FocusRequester() }
    val episodesButtonFocus = remember { FocusRequester() }
    val subtitlesAudioButtonFocus = remember { FocusRequester() }
    val sourcesButtonFocus = remember { FocusRequester() }
    val errorRetryFocus = remember { FocusRequester() }
    val fullscreenContainer = remember { FrameLayout(context) }
    var activeCustomViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var rendererAutoRecoverCount by remember(activeUrl) { mutableIntStateOf(0) }
    var useSoftwareLayer by remember(activeUrl) {
        mutableStateOf(false)
    }
    var isPlayerPlaybackReady by remember(activeUrl, reloadNonce, isMedia3Active) { mutableStateOf(false) }

    val webViewInitResult = remember(context, webViewGeneration, useSoftwareLayer, isMedia3Active, isAutoScanOverlayActive) {
        if (isMedia3Active || isAutoScanOverlayActive) {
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
    val webViewInitError = remember(webViewInitResult, isMedia3Active, isAutoScanOverlayActive) {
        if (isMedia3Active || isAutoScanOverlayActive) {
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

    LaunchedEffect(isMedia3Active, isAutoScanOverlayActive) {
        if (!isMedia3Active && !isAutoScanOverlayActive) {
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

    LaunchedEffect(activeUrl, reloadNonce, webView, webViewInitError, isMedia3Active, isAutoScanOverlayActive) {
        if (isAutoScanOverlayActive) {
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
        isAutoScanOverlayActive,
        isPageLoading,
        isPlayerPlaybackReady,
        activeUrl,
        reloadNonce,
        webView,
        webViewInitError,
        playerErrorMessage
    ) {
        if (isMedia3Active ||
            isAutoScanOverlayActive ||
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
        isAutoScanOverlayActive,
        isPageLoading,
        isPlayerPlaybackReady,
        activeUrl,
        reloadNonce,
        webViewInitError,
        playerErrorMessage
    ) {
        if (isMedia3Active ||
            isAutoScanOverlayActive ||
            !PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
                isPageLoading = isPageLoading,
                isPlaybackReady = isPlayerPlaybackReady,
                hasError = webViewInitError != null || playerErrorMessage != null
            ) || activeUrl.isBlank()
        ) {
            return@LaunchedEffect
        }
        delay(PlayerWebViewErrorMapper.PLAYER_LOAD_TIMEOUT_MS)
        if (!isMedia3Active && !isAutoScanOverlayActive && PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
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
        isAutoScanOverlayActive,
        isPageLoading,
        isPlayerPlaybackReady,
        webViewInitError,
        playerErrorMessage
    ) {
        if (isAutoScanOverlayActive ||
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

    LaunchedEffect(transientOsdText) {
        if (transientOsdText != null) {
            delay(1_500L)
            transientOsdText = null
        }
    }

    val activeErrorMessage = webViewInitError ?: playerErrorMessage
    val isCurrentlyPlaying = if (isMedia3Active) trackState.isPlaying else true
    val shouldAutoHide = PlayerAutoHidePolicy.shouldScheduleAutoHide(
        controlsVisible = controlsVisible,
        activeMenuOpen = activeTopRightMenu != PlayerTopRightMenu.NONE || isDocumentPickerOpen,
        hasError = activeErrorMessage != null,
        isPlaying = isCurrentlyPlaying
    )

    LaunchedEffect(shouldAutoHide, lastInteractionTick) {
        if (shouldAutoHide) {
            delay(PlayerAutoHidePolicy.AUTO_HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    LaunchedEffect(activeTopRightMenu, activeErrorMessage) {
        if (activeTopRightMenu != PlayerTopRightMenu.NONE) {
            lastOpenedMenu = activeTopRightMenu
        } else if (activeErrorMessage == null && controlsVisible && lastOpenedMenu != PlayerTopRightMenu.NONE) {
            val targetFocus = lastOpenedMenuOrigin ?: when (lastOpenedMenu) {
                PlayerTopRightMenu.SOURCES -> sourcesButtonFocus
                PlayerTopRightMenu.EPISODES -> episodesButtonFocus
                PlayerTopRightMenu.SUBTITLES -> subtitlesAudioButtonFocus
                PlayerTopRightMenu.AUDIO -> subtitlesAudioButtonFocus
                PlayerTopRightMenu.SYNC -> subtitlesAudioButtonFocus
                PlayerTopRightMenu.NONE -> exitButtonFocus
            }
            lastOpenedMenu = PlayerTopRightMenu.NONE
            lastOpenedMenuOrigin = null
            runCatching { targetFocus.requestFocus() }
        }
    }

    LaunchedEffect(controlsVisible, activeErrorMessage, isMedia3Active, media3Controller) {
        if (activeTopRightMenu != PlayerTopRightMenu.NONE) return@LaunchedEffect
        if (activeErrorMessage != null) {
            runCatching { errorRetryFocus.requestFocus() }
        } else if (!controlsVisible) {
            controlsShownByPointer = false
        } else if (lastOpenedMenu == PlayerTopRightMenu.NONE) {
            if (isMedia3Active) {
                media3Controller?.syncControllerVisibility(
                    visible = true,
                    focusTimelineOnShow = true
                )
            } else if (!controlsShownByPointer) {
                val initialFocus = if (!isTrailerMode) sourcesButtonFocus else exitButtonFocus
                runCatching { initialFocus.requestFocus() }
            }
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

    val goToPreviousEpisode: () -> Unit = {
        if (mediaType == MediaType.TV && !isTrailerMode && activeEpisode > 1) {
            saveCurrentEpisodeIfStarted()
            hasManualSourceSelection = false
            usingCloudStreamLink = false
            cloudSession = null
            activeEpisode -= 1
            drawerSeasonNumber = activeSeason.coerceAtLeast(1)
            activeTopRightMenu = PlayerTopRightMenu.NONE
            lastInteractionTick = System.currentTimeMillis()
            transientOsdText = "S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}"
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
            usingCloudStreamLink = false
            cloudSession = null
            activeEpisode += 1
            drawerSeasonNumber = activeSeason.coerceAtLeast(1)
            activeTopRightMenu = PlayerTopRightMenu.NONE
            transientOsdText = "S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}"
        }
    }

    val exitAndSave: () -> Unit = {
        autoSourceController?.cleanupSession()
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
        } else if (activeTopRightMenu != PlayerTopRightMenu.NONE) {
            activeTopRightMenu = PlayerTopRightMenu.NONE
            lastInteractionTick = System.currentTimeMillis()
        } else if (customFullscreenView != null) {
            runCatching { webView?.webChromeClient?.onHideCustomView() }
            runCatching { fullscreenContainer.removeAllViews() }
            customFullscreenView = null
            activeCustomViewCallback = null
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
                            if (!controlsVisible) {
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

                // Never steal D-pad / Enter / Back events from open drawer menus, document picker, auto-scan overlay, or error card
                if (isAutoScanOverlayActive ||
                    activeTopRightMenu != PlayerTopRightMenu.NONE ||
                    isDocumentPickerOpen ||
                    activeErrorMessage != null
                ) {
                    return@onPreviewKeyEvent false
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
                            val willPlay = !trackState.isPlaying
                            media3Controller?.togglePlayPause()
                            transientOsdText = if (willPlay) "Oynatılıyor" else "Duraklatıldı"
                            if (!willPlay) {
                                controlsShownByPointer = false
                                controlsVisible = true
                            }
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaFastForward -> {
                        if (isMedia3Active) {
                            media3Controller?.seekBy(10_000L)
                            transientOsdText = "+10 sn"
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaRewind -> {
                        if (isMedia3Active) {
                            media3Controller?.seekBy(-10_000L)
                            transientOsdText = "-10 sn"
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionRight -> {
                        if (!controlsVisible && isMedia3Active) {
                            media3Controller?.seekBy(10_000L)
                            transientOsdText = "+10 sn"
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!controlsVisible && isMedia3Active) {
                            media3Controller?.seekBy(-10_000L)
                            transientOsdText = "-10 sn"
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
        val directCloudLink = activeCloudLink?.takeIf { isMedia3Active && !isAutoScanOverlayActive }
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
                preferredAudioLanguage = snapshot.preferences.preferredAudioLanguage,
                onAudioLanguagePreferred = { chosenLangCode ->
                    scope.launch {
                        repository.updatePreferences { prefs ->
                            prefs.copy(preferredAudioLanguage = chosenLangCode)
                        }
                    }
                },
                controlsVisible = controlsVisible,
                controlsFocusAllowed = activeTopRightMenu == PlayerTopRightMenu.NONE && activeErrorMessage == null,
                playerFocusRequester = media3PlayerFocusRequester,
                onFocusTopBar = {
                    lastInteractionTick = System.currentTimeMillis()
                    runCatching { topBarFocusRequester.requestFocus() }
                },
                onUserInteraction = {
                    lastInteractionTick = System.currentTimeMillis()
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
                onProgressSample = { posMs, durMs ->
                    media3PositionMs = posMs
                    media3DurationMs = durMs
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
        } else if (!isAutoScanOverlayActive && webView != null && isWebViewAlive && !webViewDestroyed.get()) {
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
        } else if (isPageLoading || (isMedia3Active && isMedia3Buffering)) {
            Box(
                modifier = Modifier
                    .align(if (controlsVisible && isMedia3Active) Alignment.TopCenter else Alignment.Center)
                    .then(
                        if (controlsVisible && isMedia3Active) {
                            Modifier.padding(top = TvOverscan.Vertical + 74.dp)
                        } else {
                            Modifier
                        }
                    )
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

        AnimatedVisibility(
            visible = !isAutoScanOverlayActive &&
                transientOsdText != null &&
                !controlsVisible &&
                activeTopRightMenu == PlayerTopRightMenu.NONE &&
                activeErrorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = TvOverscan.Vertical)
        ) {
            Text(
                text = transientOsdText.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                color = KeyifTvColors.PrimaryAmber,
                modifier = Modifier
                    .background(KeyifTvColors.Background.copy(alpha = 0.88f), RoundedCornerShape(999.dp))
                    .border(1.dp, KeyifTvColors.PrimaryAmber.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
                    .testTag("player_transient_osd")
            )
        }

        AnimatedVisibility(
            visible = !isAutoScanOverlayActive && controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.0f to KeyifTvColors.Background.copy(alpha = 0.90f),
                            0.72f to KeyifTvColors.Background.copy(alpha = 0.62f),
                            1.0f to Color.Transparent
                        )
                    )
                    .padding(
                        start = TvOverscan.Horizontal,
                        top = TvOverscan.Vertical,
                        end = TvOverscan.Horizontal,
                        bottom = 24.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Top Overlay Bar: Geri butonu, İçerik adı, Bölüm bilgisi, Sağ üst kaynak/bölüm butonları
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(topBarFocusRequester)
                        .focusProperties {
                            canFocus = activeTopRightMenu == PlayerTopRightMenu.NONE
                        }
                        .focusRestorer {
                            when {
                                !isTrailerMode && isMedia3Active -> subtitlesAudioButtonFocus
                                !isTrailerMode -> sourcesButtonFocus
                                else -> exitButtonFocus
                            }
                        }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.key == Key.DirectionDown &&
                                activeTopRightMenu == PlayerTopRightMenu.NONE &&
                                activeErrorMessage == null
                            ) {
                                lastInteractionTick = System.currentTimeMillis()
                                if (isMedia3Active) {
                                    media3Controller?.focusNativeControllerFromTop()
                                } else {
                                    runCatching { webView?.requestFocus() }
                                }
                                true
                            } else {
                                false
                            }
                        },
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
                            onClick = exitAndSave,
                            borderColor = KeyifTvColors.HairlineBorder,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .focusRequester(exitButtonFocus)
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
                            val titlePrefix = mediaTitle.ifBlank { "Keyif TV Oynatıcı" }
                            val episodeLabel = when {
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

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = titlePrefix,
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
                            }

                            val (livePosMs, _) = currentPlaybackPosAndDurMs()
                            val resumeInfo = when {
                                effectiveResumeMs >= 15_000L && elapsedWatchSec < 10L ->
                                    " · ${formatWatchMinuteLabel(effectiveResumeMs)}'dan devam"
                                livePosMs >= 15_000L ->
                                    " · ${formatWatchMinuteLabel(livePosMs)}"
                                else -> ""
                            }
                            val sourceSummary = if (isTrailerMode) {
                                "YouTube Resmi Oynatıcı"
                            } else {
                                "$activeSourceTitle$resumeInfo · İzlenen: ${formatElapsedSeconds(elapsedWatchSec)}"
                            }
                            Text(
                                text = sourceSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = KeyifTvColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isMedia3Active) {
                                PlayerMedia3TrackSummaryLine(
                                    trackState = trackState,
                                    activeSourceTitle = activeSourceTitle
                                )
                            }
                        }
                    }

                    if (!isTrailerMode) {
                        PlayerTopRightActionButtons(
                            mediaType = mediaType,
                            isMedia3Active = isMedia3Active,
                            trackState = trackState,
                            activeTopRightMenu = activeTopRightMenu,
                            subtitlesAudioButtonFocus = subtitlesAudioButtonFocus,
                            sourcesButtonFocus = sourcesButtonFocus,
                            episodesButtonFocus = episodesButtonFocus,
                            onToggleSubtitlesAudio = {
                                lastInteractionTick = System.currentTimeMillis()
                                lastOpenedMenuOrigin = subtitlesAudioButtonFocus
                                activeTopRightMenu = if (activeTopRightMenu == PlayerTopRightMenu.SUBTITLES) {
                                    PlayerTopRightMenu.NONE
                                } else {
                                    PlayerTopRightMenu.SUBTITLES
                                }
                            },
                            onToggleSources = {
                                lastInteractionTick = System.currentTimeMillis()
                                lastOpenedMenuOrigin = sourcesButtonFocus
                                activeTopRightMenu = if (activeTopRightMenu == PlayerTopRightMenu.SOURCES) {
                                    PlayerTopRightMenu.NONE
                                } else {
                                    PlayerTopRightMenu.SOURCES
                                }
                            },
                            onToggleEpisodes = {
                                lastInteractionTick = System.currentTimeMillis()
                                lastOpenedMenuOrigin = episodesButtonFocus
                                drawerSeasonNumber = activeSeason.coerceAtLeast(1)
                                activeTopRightMenu = if (activeTopRightMenu == PlayerTopRightMenu.EPISODES) {
                                    PlayerTopRightMenu.NONE
                                } else {
                                    PlayerTopRightMenu.EPISODES
                                }
                            }
                        )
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
        }

        var lastVisibleDrawerMenu by remember { mutableStateOf(PlayerTopRightMenu.SOURCES) }
        LaunchedEffect(activeTopRightMenu) {
            if (activeTopRightMenu != PlayerTopRightMenu.NONE) {
                lastVisibleDrawerMenu = activeTopRightMenu
            }
        }

        // Cloudstream-style Compact Right-Edge Slide-In Drawer
        AnimatedVisibility(
            visible = !isAutoScanOverlayActive && !isTrailerMode && activeTopRightMenu != PlayerTopRightMenu.NONE,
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
                    transientOsdText = quality.label
                },
                onSelectAutoVideoQuality = {
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectAutoVideoQuality()
                    transientOsdText = "Kalite: Otomatik"
                },
                onSelectAudioTrack = { audioTrack ->
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectAudioTrack(audioTrack)
                },
                onSelectAutoAudioTrack = {
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectAutoAudio()
                },
                onOpenSourcesFromAudio = {
                    lastInteractionTick = System.currentTimeMillis()
                    lastOpenedMenuOrigin = sourcesButtonFocus
                    activeTopRightMenu = PlayerTopRightMenu.SOURCES
                },
                onSelectSubtitleTrack = { subtitleTrack ->
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectSubtitleTrack(subtitleTrack)
                },
                onDisableSubtitles = {
                    lastInteractionTick = System.currentTimeMillis()
                    preferredSubtitleDisabled = true
                    media3Controller?.disableSubtitles()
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

@Composable
internal fun PlayerTopRightActionButtons(
    mediaType: MediaType,
    isMedia3Active: Boolean,
    trackState: PlayerTrackState,
    activeTopRightMenu: PlayerTopRightMenu,
    subtitlesAudioButtonFocus: FocusRequester,
    sourcesButtonFocus: FocusRequester,
    episodesButtonFocus: FocusRequester,
    onToggleSubtitlesAudio: () -> Unit,
    onToggleSources: () -> Unit,
    onToggleEpisodes: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isMedia3Active) {
            val subtitlesAudioOpen = activeTopRightMenu == PlayerTopRightMenu.SUBTITLES
            val hasActiveSubOrMultiAudio = trackState.selectedSubtitleTrack != null ||
                trackState.subtitleOffsetMs != 0L ||
                trackState.hasMultipleAudioTracks
            KeyifTvOutlinedButton(
                onClick = onToggleSubtitlesAudio,
                containerColor = if (subtitlesAudioOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                contentColor = if (subtitlesAudioOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                borderColor = if (subtitlesAudioOpen || hasActiveSubOrMultiAudio) {
                    KeyifTvColors.PrimaryAmber
                } else {
                    KeyifTvColors.HairlineBorder
                },
                focusedBorderColor = KeyifTvColors.PrimaryAmber,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .focusRequester(subtitlesAudioButtonFocus)
                    .testTag("player_subtitles_audio_menu_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Subtitles,
                    contentDescription = null,
                    tint = if (subtitlesAudioOpen) Color(0xFF0B0E14) else KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Altyazı / Ses",
                    maxLines = 1,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }

        val sourcesOpen = activeTopRightMenu == PlayerTopRightMenu.SOURCES
        KeyifTvOutlinedButton(
            onClick = onToggleSources,
            containerColor = if (sourcesOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
            contentColor = if (sourcesOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
            borderColor = KeyifTvColors.PrimaryAmber,
            focusedBorderColor = KeyifTvColors.PrimaryAmber,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = Modifier
                .focusRequester(sourcesButtonFocus)
                .testTag("player_sources_menu_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Tune,
                contentDescription = null,
                tint = if (sourcesOpen) Color(0xFF0B0E14) else KeyifTvColors.PrimaryAmber,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Kaynaklar",
                maxLines = 1,
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        if (mediaType == MediaType.TV) {
            val episodesOpen = activeTopRightMenu == PlayerTopRightMenu.EPISODES
            KeyifTvOutlinedButton(
                onClick = onToggleEpisodes,
                containerColor = if (episodesOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                contentColor = if (episodesOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                borderColor = KeyifTvColors.PrimaryAmber,
                focusedBorderColor = KeyifTvColors.PrimaryAmber,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .focusRequester(episodesButtonFocus)
                    .testTag("player_episodes_menu_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription = null,
                    tint = if (episodesOpen) Color(0xFF0B0E14) else KeyifTvColors.PrimaryAmber,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Sezon & Bölümler",
                    maxLines = 1,
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }
    }
}

private fun formatElapsedSeconds(totalSec: Long): String {
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
