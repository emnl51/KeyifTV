@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.keyif.tv.ui.player

import android.annotation.SuppressLint
import android.net.Uri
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.ProviderSearchResult
import com.keyif.tv.data.repository.KeyifTvEngineSnapshot
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.model.MediaFullDetail
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.TvEpisodeItem
import com.keyif.tv.domain.model.TvSeasonSummary
import com.keyif.tv.domain.model.formatWatchMinuteLabel
import com.keyif.tv.domain.player.EmbedPlayerCatalog
import com.keyif.tv.domain.player.PlaybackSessionStore
import com.keyif.tv.domain.player.PlayerAutoHidePolicy
import com.keyif.tv.domain.player.PlayerTrackState
import com.keyif.tv.domain.player.ResolvedPlaybackSession
import com.keyif.tv.ui.components.KeyifTvButton
import com.keyif.tv.ui.components.KeyifTvOutlinedButton
import com.keyif.tv.ui.components.KeyifTvPlaySymbol
import com.keyif.tv.ui.theme.KeyifTvColors
import com.keyif.tv.ui.theme.TvOverscan
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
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

private const val DESKTOP_PLAYER_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

private val AUTO_UNMUTE_JS = """
    (function() {
        try {
            function unmuteMedia(root) {
                if (!root || !root.querySelectorAll) return;
                var els = root.querySelectorAll('video, audio');
                for (var i = 0; i < els.length; i++) {
                    var el = els[i];
                    if (!el.dataset.keyifTvUnmuted) {
                        el.dataset.keyifTvUnmuted = '1';
                        try {
                            el.defaultMuted = false;
                            el.removeAttribute('muted');
                            el.muted = false;
                            if (typeof el.volume === 'number' && el.volume === 0) {
                                el.volume = 1.0;
                            }
                        } catch (e) {}
                    }
                }
            }
            unmuteMedia(document);
            if (!window.__keyifTvPlayerApiUnmuted) {
                window.__keyifTvPlayerApiUnmuted = true;
                try {
                    if (typeof jwplayer === 'function') {
                        var jw = jwplayer();
                        if (jw && typeof jw.setMute === 'function') jw.setMute(false);
                        if (jw && typeof jw.setVolume === 'function') jw.setVolume(100);
                    }
                } catch (e) {}
                try {
                    if (window.player && typeof window.player.muted !== 'undefined') {
                        window.player.muted = false;
                        if (typeof window.player.volume === 'number' && window.player.volume === 0) {
                            window.player.volume = 1.0;
                        }
                    }
                } catch (e) {}
                try {
                    var muteBtns = document.querySelectorAll('[aria-label*="Unmute" i], [aria-label*="Sesi aç" i], .jw-icon-volume[aria-label*="Unmute" i], .plyr__control[data-plyr="mute"][aria-pressed="true"]');
                    for (var k = 0; k < muteBtns.length; k++) {
                        muteBtns[k].click();
                    }
                } catch (e) {}
            }
        } catch (e) {}
    })();
""".trimIndent()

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
    playbackSessionStore: PlaybackSessionStore? = null,
    linkResolver: CloudStreamLinkResolver? = null,
    snapshot: KeyifTvEngineSnapshot,
    repository: KeyifTvRepository,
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
    var resolvingCandidateKey by remember { mutableStateOf<String?>(null) }
    var candidateResolutionError by remember { mutableStateOf<String?>(null) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var webViewGeneration by remember { mutableIntStateOf(0) }

    // Top-right Floating Menus State
    var activeTopRightMenu by remember { mutableStateOf(PlayerTopRightMenu.NONE) }
    var lastOpenedMenu by remember { mutableStateOf(PlayerTopRightMenu.NONE) }
    var lastOpenedMenuOrigin by remember { mutableStateOf<FocusRequester?>(null) }
    var seasons by remember(mediaKey) { mutableStateOf<List<TvSeasonSummary>>(emptyList()) }
    var drawerSeasonNumber by remember(defaultTvEpisode) { mutableIntStateOf(defaultTvEpisode.first.coerceAtLeast(1)) }
    var drawerEpisodes by remember(mediaKey) { mutableStateOf<List<TvEpisodeItem>>(emptyList()) }
    var drawerEpisodesLoading by remember(mediaKey) { mutableStateOf(false) }
    var loadedDetail by remember(mediaKey) { mutableStateOf<MediaFullDetail?>(null) }
    var showFallbackPosterPath by remember(mediaKey) {
        mutableStateOf(
            entry?.media?.posterPath?.takeIf { it.isNotBlank() }
                ?: entry?.media?.backdropPath?.takeIf { it.isNotBlank() }
        )
    }

    LaunchedEffect(mediaId, mediaType) {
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
    val sourcesButtonFocus = remember { FocusRequester() }
    val episodesButtonFocus = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val subtitlesButtonFocus = remember { FocusRequester() }
    val audioButtonFocus = remember { FocusRequester() }
    val syncButtonFocus = remember { FocusRequester() }
    val bottomSourcesButtonFocus = remember { FocusRequester() }
    val errorRetryFocus = remember { FocusRequester() }
    val fullscreenContainer = remember { FrameLayout(context) }
    var activeCustomViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var rendererAutoRecoverCount by remember(activeUrl) { mutableIntStateOf(0) }
    var useSoftwareLayer by remember(activeUrl) { mutableStateOf(false) }
    var isPlayerPlaybackReady by remember(activeUrl, reloadNonce, isMedia3Active) { mutableStateOf(false) }

    val webViewInitResult = remember(context, webViewGeneration, useSoftwareLayer, isMedia3Active) {
        if (isMedia3Active) {
            Result.success<WebView?>(null)
        } else {
            createConfiguredWebView(
                context = context,
                userAgent = DESKTOP_PLAYER_USER_AGENT,
                useSoftwareLayer = useSoftwareLayer,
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
    val webViewInitError = remember(webViewInitResult, isMedia3Active) {
        if (isMedia3Active) {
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

    DisposableEffect(webView) {
        if (webView == null) {
            return@DisposableEffect onDispose { }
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
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                isPageLoading = false
                if (view == null || url.isNullOrBlank() || url == "about:blank" || webViewDestroyed.get()) {
                    return
                }
                isPlayerPlaybackReady = true
                pendingSwitchBackup = null
                val gen = ++pageFinishGeneration
                val delays = longArrayOf(0L, 400L, 1_200L, 2_500L)
                for (delayMs in delays) {
                    view.postDelayed({
                        if (pageFinishGeneration == gen && !webViewDestroyed.get()) {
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

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val reqUri = request?.url ?: return true
                val scheme = reqUri.scheme?.lowercase() ?: return true
                if (scheme != "https" && scheme != "http") {
                    return true
                }
                if (request.isForMainFrame) {
                    if (request.isRedirect) {
                        return false
                    }
                    val host = reqUri.host?.lowercase()?.removePrefix("www.") ?: ""
                    val activeCloudHost = activeCloudLink?.url
                        ?.let { runCatching { Uri.parse(it).host?.lowercase()?.removePrefix("www.") }.getOrNull() }
                        .orEmpty()
                    val refererHost = activeCloudLink?.referer
                        ?.takeIf { it.isNotBlank() }
                        ?.let { runCatching { Uri.parse(it).host?.lowercase()?.removePrefix("www.") }.getOrNull() }
                        .orEmpty()
                    val matchesCloudHost = activeCloudHost.isNotBlank() &&
                        (host == activeCloudHost || host.endsWith(".$activeCloudHost"))
                    val matchesRefererHost = refererHost.isNotBlank() &&
                        (host == refererHost || host.endsWith(".$refererHost"))
                    val allowed = matchesCloudHost ||
                        matchesRefererHost ||
                        ALLOWED_TOP_LEVEL_HOSTS.any { host == it || host.endsWith(".$it") }
                    return !allowed
                }
                return false
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                if (view !== webView) return true
                val didCrash = detail?.didCrash() ?: true
                Log.w("TvPlayerScreen", "WebView renderer gone (didCrash=$didCrash, attempt=$rendererAutoRecoverCount)")
                isPageLoading = false
                isWebViewAlive = false
                runCatching { fullscreenContainer.removeAllViews() }
                customFullscreenView = null
                activeCustomViewCallback = null
                if (webViewDestroyed.compareAndSet(false, true)) {
                    releaseWebView(webView)
                }
                if (PlayerWebViewErrorMapper.shouldAutoRecoverRenderProcessGone(rendererAutoRecoverCount)) {
                    rendererAutoRecoverCount += 1
                    useSoftwareLayer = true
                    webViewGeneration += 1
                    reloadNonce += 1
                } else {
                    playerErrorMessage = PlayerWebViewErrorMapper.describeRenderProcessGone(didCrash)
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
                    if (!webViewDestroyed.get()) {
                        runCatching {
                            webView.onPause()
                            webView.pauseTimers()
                        }
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (!webViewDestroyed.get()) {
                        runCatching {
                            webView.resumeTimers()
                            webView.onResume()
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { webView.resumeTimers() }
        }
    }

    LaunchedEffect(activeUrl, reloadNonce, webView, webViewInitError, isMedia3Active) {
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
        isPageLoading,
        isPlayerPlaybackReady,
        activeUrl,
        reloadNonce,
        webView,
        webViewInitError,
        playerErrorMessage
    ) {
        if (isMedia3Active ||
            !isPageLoading ||
            isPlayerPlaybackReady ||
            webView == null ||
            webViewInitError != null ||
            playerErrorMessage != null ||
            activeUrl.isBlank()
        ) {
            return@LaunchedEffect
        }
        while (isPageLoading && !isPlayerPlaybackReady && !webViewDestroyed.get()) {
            delay(1_500L)
            if (webViewDestroyed.get() || isPlayerPlaybackReady) break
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
        isPageLoading,
        isPlayerPlaybackReady,
        activeUrl,
        reloadNonce,
        webViewInitError,
        playerErrorMessage
    ) {
        if (isMedia3Active ||
            !PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
                isPageLoading = isPageLoading,
                isPlaybackReady = isPlayerPlaybackReady,
                hasError = webViewInitError != null || playerErrorMessage != null
            ) || activeUrl.isBlank()
        ) {
            return@LaunchedEffect
        }
        delay(PlayerWebViewErrorMapper.PLAYER_LOAD_TIMEOUT_MS)
        if (!isMedia3Active && PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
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
        isPageLoading,
        isPlayerPlaybackReady,
        webViewInitError,
        playerErrorMessage
    ) {
        if (!PlayerWebViewErrorMapper.shouldAdvanceWatchTimer(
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

    val activeErrorMessage = webViewInitError ?: playerErrorMessage
    val isCurrentlyPlaying = if (isMedia3Active) trackState.isPlaying else true
    val shouldAutoHide = PlayerAutoHidePolicy.shouldScheduleAutoHide(
        controlsVisible = controlsVisible,
        activeMenuOpen = activeTopRightMenu != PlayerTopRightMenu.NONE,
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
                PlayerTopRightMenu.SUBTITLES -> subtitlesButtonFocus
                PlayerTopRightMenu.AUDIO -> audioButtonFocus
                PlayerTopRightMenu.SYNC -> syncButtonFocus
                PlayerTopRightMenu.NONE -> exitButtonFocus
            }
            lastOpenedMenu = PlayerTopRightMenu.NONE
            lastOpenedMenuOrigin = null
            runCatching { targetFocus.requestFocus() }
        }
    }

    LaunchedEffect(controlsVisible, activeErrorMessage, isMedia3Active) {
        if (activeTopRightMenu != PlayerTopRightMenu.NONE) return@LaunchedEffect
        if (activeErrorMessage != null) {
            runCatching { errorRetryFocus.requestFocus() }
        } else if (controlsVisible && lastOpenedMenu == PlayerTopRightMenu.NONE) {
            val initialFocus = when {
                isMedia3Active -> playPauseFocusRequester
                !isTrailerMode -> bottomSourcesButtonFocus
                else -> exitButtonFocus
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
        val livePos = captureLivePositionMs()
        pendingSwitchBackup = prepareBackupAndResetSync(livePos)
        usingCloudStreamLink = false
        selectedSourceIndex = idx
        forceWebViewFallback = false
        activeTopRightMenu = PlayerTopRightMenu.NONE
    }

    val switchToCloudStreamLink: (Int) -> Unit = { idx ->
        lastInteractionTick = System.currentTimeMillis()
        val livePos = captureLivePositionMs()
        pendingSwitchBackup = prepareBackupAndResetSync(livePos)
        selectedCloudLinkIndex = idx
        usingCloudStreamLink = true
        forceWebViewFallback = false
        playbackSessionStore?.updateActiveLinkIndex(initialSessionId, idx)
        activeTopRightMenu = PlayerTopRightMenu.NONE
    }

    val switchToProviderCandidate: (ProviderSearchResult) -> Unit = { candidate ->
        lastInteractionTick = System.currentTimeMillis()
        val resolver = linkResolver
        if (resolver == null) {
            candidateResolutionError = "Sağlayıcı çözümleyici bu oturumda kullanılabilir değil."
        } else if (resolvingCandidateKey == null) {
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
                    if (resolved.links.isEmpty()) {
                        candidateResolutionError = "${candidate.providerName} için oynatılabilir akış bulunamadı."
                        return@onSuccess
                    }
                    val livePos = captureLivePositionMs()
                    val backup = prepareBackupAndResetSync(livePos)
                    val updatedSession = if (initialSessionId.isNotBlank()) {
                        playbackSessionStore?.updateSessionLinks(
                            sessionId = initialSessionId,
                            providerName = resolved.providerName,
                            loadedTitle = resolved.loadedTitle,
                            links = resolved.links,
                            selectedIndex = 0
                        )
                    } else {
                        null
                    }
                    cloudSession = updatedSession ?: (cloudSession?.copy(
                        providerName = resolved.providerName,
                        loadedTitle = resolved.loadedTitle,
                        links = resolved.links,
                        activeLinkIndex = 0
                    ) ?: ResolvedPlaybackSession(
                        sessionId = initialSessionId.ifBlank { "inline" },
                        mediaId = mediaId,
                        mediaType = mediaType,
                        season = activeSeason,
                        episode = activeEpisode,
                        providerName = resolved.providerName,
                        loadedTitle = resolved.loadedTitle,
                        links = resolved.links,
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

    val exitAndSave: () -> Unit = {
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
        if (activeTopRightMenu != PlayerTopRightMenu.NONE) {
            activeTopRightMenu = PlayerTopRightMenu.NONE
            lastInteractionTick = System.currentTimeMillis()
        } else if (customFullscreenView != null) {
            runCatching { webView?.webChromeClient?.onHideCustomView() }
            runCatching { fullscreenContainer.removeAllViews() }
            customFullscreenView = null
            activeCustomViewCallback = null
        } else if (activeErrorMessage == null && !controlsVisible) {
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
                                controlsVisible = true
                            }
                        }
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                lastInteractionTick = System.currentTimeMillis()
                when (event.key) {
                    Key.Menu, Key.Info, Key.DirectionUp, Key.DirectionDown,
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!controlsVisible && activeErrorMessage == null && activeTopRightMenu == PlayerTopRightMenu.NONE) {
                            controlsVisible = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaPlayPause, Key.Spacebar -> {
                        if (activeErrorMessage == null && activeTopRightMenu == PlayerTopRightMenu.NONE) {
                            if (!controlsVisible) controlsVisible = true
                            if (isMedia3Active) {
                                media3Controller?.togglePlayPause()
                                true
                            } else {
                                false
                            }
                        } else {
                            false
                        }
                    }
                    Key.MediaFastForward -> {
                        if (activeErrorMessage == null && activeTopRightMenu == PlayerTopRightMenu.NONE && isMedia3Active) {
                            if (!controlsVisible) controlsVisible = true
                            media3Controller?.seekBy(10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaRewind -> {
                        if (activeErrorMessage == null && activeTopRightMenu == PlayerTopRightMenu.NONE && isMedia3Active) {
                            if (!controlsVisible) controlsVisible = true
                            media3Controller?.seekBy(-10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionRight -> {
                        if (!controlsVisible && activeErrorMessage == null && activeTopRightMenu == PlayerTopRightMenu.NONE) {
                            controlsVisible = true
                            if (isMedia3Active) media3Controller?.seekBy(10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!controlsVisible && activeErrorMessage == null && activeTopRightMenu == PlayerTopRightMenu.NONE) {
                            controlsVisible = true
                            if (isMedia3Active) media3Controller?.seekBy(-10_000L)
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaNext -> {
                        if (mediaType == MediaType.TV && !isTrailerMode) {
                            saveCurrentEpisodeIfStarted()
                            usingCloudStreamLink = false
                            cloudSession = null
                            activeEpisode += 1
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaPrevious -> {
                        if (mediaType == MediaType.TV && !isTrailerMode && activeEpisode > 1) {
                            saveCurrentEpisodeIfStarted()
                            usingCloudStreamLink = false
                            cloudSession = null
                            activeEpisode -= 1
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
    ) {
        val directCloudLink = activeCloudLink?.takeIf { isMedia3Active }
        if (directCloudLink != null) {
            Media3DirectPlayerHost(
                link = directCloudLink,
                resumePositionMs = effectiveResumeMs,
                minimumSeekPositionMs = minimumSeekMs,
                reloadNonce = reloadNonce,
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
                },
                onControllerReady = { controller ->
                    media3Controller = controller
                },
                onPlaybackError = { errorMsg ->
                    isMedia3Buffering = false
                    isPageLoading = false
                    if (!triggerRollbackIfPending(errorMsg)) {
                        playerErrorMessage = errorMsg
                        controlsVisible = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else if (webView != null && isWebViewAlive && !webViewDestroyed.get()) {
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

        if (activeErrorMessage != null) {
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

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to KeyifTvColors.Background.copy(alpha = 0.90f),
                            0.26f to Color.Transparent,
                            0.68f to Color.Transparent,
                            1.0f to KeyifTvColors.Background.copy(alpha = 0.94f)
                        )
                    )
                    .padding(
                        horizontal = TvOverscan.Horizontal,
                        vertical = TvOverscan.Vertical
                    ),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top Overlay Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties {
                            canFocus = activeTopRightMenu == PlayerTopRightMenu.NONE
                        }
                        .focusRestorer(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val titlePrefix = mediaTitle.ifBlank { "Keyif TV Oynatıcı" }
                        val epSuffix = if (mediaType == MediaType.TV && !isTrailerMode && activeSeason > 0) {
                            " · S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}"
                        } else if (isTrailerMode) {
                            " · Resmi Fragman"
                        } else {
                            ""
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KeyifTvPlaySymbol(
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = titlePrefix + epSuffix,
                                style = MaterialTheme.typography.headlineMedium,
                                color = KeyifTvColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                            "YouTube Resmi Oynatıcı · Gizlemek için Geri/Bekleyin"
                        } else {
                            "$activeSourceTitle$resumeInfo · İzlenen: ${formatElapsedSeconds(elapsedWatchSec)}"
                        }
                        Text(
                            text = sourceSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = KeyifTvColors.PrimaryAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        modifier = Modifier.focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isTrailerMode) {
                            val sourcesOpen = activeTopRightMenu == PlayerTopRightMenu.SOURCES
                            val totalSourcesCount = embedSources.size + cloudLinks.size
                            KeyifTvOutlinedButton(
                                onClick = {
                                    lastInteractionTick = System.currentTimeMillis()
                                    lastOpenedMenuOrigin = sourcesButtonFocus
                                    activeTopRightMenu = if (sourcesOpen) {
                                        PlayerTopRightMenu.NONE
                                    } else {
                                        PlayerTopRightMenu.SOURCES
                                    }
                                },
                                containerColor = if (sourcesOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                                contentColor = if (sourcesOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                                borderColor = KeyifTvColors.PrimaryAmber,
                                focusedBorderColor = KeyifTvColors.PrimaryAmber,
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
                                    text = "Kaynaklar ($totalSourcesCount)",
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }

                        if (mediaType == MediaType.TV && !isTrailerMode) {
                            val episodesOpen = activeTopRightMenu == PlayerTopRightMenu.EPISODES
                            KeyifTvOutlinedButton(
                                onClick = {
                                    lastInteractionTick = System.currentTimeMillis()
                                    lastOpenedMenuOrigin = episodesButtonFocus
                                    drawerSeasonNumber = activeSeason.coerceAtLeast(1)
                                    activeTopRightMenu = if (episodesOpen) {
                                        PlayerTopRightMenu.NONE
                                    } else {
                                        PlayerTopRightMenu.EPISODES
                                    }
                                },
                                containerColor = if (episodesOpen) KeyifTvColors.PrimaryAmber else Color.Transparent,
                                contentColor = if (episodesOpen) Color(0xFF0B0E14) else KeyifTvColors.TextPrimary,
                                borderColor = KeyifTvColors.PrimaryAmber,
                                focusedBorderColor = KeyifTvColors.PrimaryAmber,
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
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }

                        if (initialTrailerKey.isNotBlank()) {
                            KeyifTvOutlinedButton(
                                onClick = {
                                    lastInteractionTick = System.currentTimeMillis()
                                    activeTopRightMenu = PlayerTopRightMenu.NONE
                                    trackState = PlayerTrackState()
                                    isTrailerMode = !isTrailerMode
                                },
                                borderColor = KeyifTvColors.PrimaryAmber,
                                focusedBorderColor = KeyifTvColors.PrimaryAmber,
                                modifier = Modifier.testTag("player_trailer_toggle_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Movie,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isTrailerMode) "Tam Yapıma Geç (${embedSources.size} Kaynak)" else "Fragmana Dön",
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }

                        if (!isTrailerMode) {
                            KeyifTvOutlinedButton(
                                onClick = {
                                    lastInteractionTick = System.currentTimeMillis()
                                    scope.launch {
                                        if (mediaType == MediaType.TV && activeSeason > 0 && activeEpisode > 0) {
                                            repository.markEpisodeCompleted(
                                                mediaId = mediaId,
                                                seasonNumber = activeSeason,
                                                episodeNumber = activeEpisode,
                                                completed = true
                                            )
                                        } else {
                                            repository.saveWatchProgress(
                                                mediaId = mediaId,
                                                mediaType = mediaType,
                                                positionMs = estimatedDurationMs,
                                                durationMs = estimatedDurationMs
                                            )
                                        }
                                    }
                                },
                                borderColor = KeyifTvColors.EmeraldWatched,
                                focusedBorderColor = KeyifTvColors.PrimaryAmber,
                                modifier = Modifier.testTag("player_mark_completed_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = KeyifTvColors.EmeraldWatched,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (mediaType == MediaType.TV) "Bölümü Tamamla" else "İzlendi İşaretle",
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }

                        KeyifTvOutlinedButton(
                            onClick = exitAndSave,
                            borderColor = KeyifTvColors.HairlineBorder,
                            focusedBorderColor = KeyifTvColors.PrimaryAmber,
                            modifier = Modifier
                                .focusRequester(exitButtonFocus)
                                .testTag("player_exit_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("Çıkış", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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

                    val (liveBarPosMs, liveBarDurMs) = currentPlaybackPosAndDurMs()
                    PlayerBottomControlBar(
                        isMedia3Active = isMedia3Active,
                        isTrailerMode = isTrailerMode,
                        activeSourceTitle = activeSourceTitle,
                        currentPositionMs = liveBarPosMs,
                        durationMs = liveBarDurMs,
                        trackState = trackState,
                        activeMenu = activeTopRightMenu,
                        playPauseFocusRequester = playPauseFocusRequester,
                        subtitlesButtonFocus = subtitlesButtonFocus,
                        audioButtonFocus = audioButtonFocus,
                        syncButtonFocus = syncButtonFocus,
                        bottomSourcesButtonFocus = bottomSourcesButtonFocus,
                        onInteraction = {
                            lastInteractionTick = System.currentTimeMillis()
                        },
                        onTogglePlayPause = {
                            media3Controller?.togglePlayPause()
                        },
                        onSeekBackward = {
                            media3Controller?.seekBy(-10_000L)
                        },
                        onSeekForward = {
                            media3Controller?.seekBy(10_000L)
                        },
                        onOpenSubtitles = {
                            lastOpenedMenuOrigin = subtitlesButtonFocus
                            activeTopRightMenu = if (activeTopRightMenu == PlayerTopRightMenu.SUBTITLES) {
                                PlayerTopRightMenu.NONE
                            } else {
                                PlayerTopRightMenu.SUBTITLES
                            }
                        },
                        onOpenAudio = {
                            lastOpenedMenuOrigin = audioButtonFocus
                            activeTopRightMenu = if (activeTopRightMenu == PlayerTopRightMenu.AUDIO) {
                                PlayerTopRightMenu.NONE
                            } else {
                                PlayerTopRightMenu.AUDIO
                            }
                        },
                        onOpenSync = {
                            lastOpenedMenuOrigin = syncButtonFocus
                            activeTopRightMenu = if (activeTopRightMenu == PlayerTopRightMenu.SYNC) {
                                PlayerTopRightMenu.NONE
                            } else {
                                PlayerTopRightMenu.SYNC
                            }
                        },
                        onOpenSources = {
                            lastOpenedMenuOrigin = bottomSourcesButtonFocus
                            activeTopRightMenu = if (activeTopRightMenu == PlayerTopRightMenu.SOURCES) {
                                PlayerTopRightMenu.NONE
                            } else {
                                PlayerTopRightMenu.SOURCES
                            }
                        }
                    )
                }
            }
        }

        // Top-right Floating Compact Menus (Sources / Seasons & Episodes / Subtitles / Audio / Sync)
        if (!isTrailerMode && activeTopRightMenu != PlayerTopRightMenu.NONE) {
            val episodeHistoryMap = remember(snapshot.episodeHistories, mediaKey) {
                snapshot.episodeHistories
                    .filter { it.mediaKey == mediaKey }
                    .associateBy { "${it.seasonNumber}_${it.episodeNumber}" }
            }
            PlayerTopRightMenuHost(
                activeMenu = activeTopRightMenu,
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
                onSelectAudioTrack = { audioTrack ->
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectAudioTrack(audioTrack)
                },
                onSelectSubtitleTrack = { subtitleTrack ->
                    lastInteractionTick = System.currentTimeMillis()
                    media3Controller?.selectSubtitleTrack(subtitleTrack)
                },
                onDisableSubtitles = {
                    lastInteractionTick = System.currentTimeMillis()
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
                    usingCloudStreamLink = false
                    cloudSession = null
                    activeSeason = seasonNum
                    activeEpisode = episodeNum
                    activeTopRightMenu = PlayerTopRightMenu.NONE
                    lastInteractionTick = System.currentTimeMillis()
                },
                onPreviousEpisode = {
                    if (activeEpisode > 1) {
                        saveCurrentEpisodeIfStarted()
                        usingCloudStreamLink = false
                        cloudSession = null
                        activeEpisode -= 1
                    }
                    activeTopRightMenu = PlayerTopRightMenu.NONE
                    lastInteractionTick = System.currentTimeMillis()
                },
                onNextEpisode = {
                    lastInteractionTick = System.currentTimeMillis()
                    scope.launch {
                        repository.markEpisodeCompleted(
                            mediaId = mediaId,
                            seasonNumber = activeSeason,
                            episodeNumber = activeEpisode,
                            completed = true
                        )
                    }
                    usingCloudStreamLink = false
                    cloudSession = null
                    activeEpisode += 1
                    activeTopRightMenu = PlayerTopRightMenu.NONE
                },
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
