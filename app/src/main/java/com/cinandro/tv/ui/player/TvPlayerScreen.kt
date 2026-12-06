@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.player

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn as AndroidOptIn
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
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.MediaFullDetail
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.TvEpisodeItem
import com.cinandro.tv.domain.model.TvSeasonSummary
import com.cinandro.tv.domain.model.formatWatchMinuteLabel
import com.cinandro.tv.domain.player.EmbedPlayerCatalog
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroFilterChip
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

private val AUTO_UNMUTE_JS = """
    (function() {
        function unmuteMedia(root) {
            if (!root || !root.querySelectorAll) return;
            var els = root.querySelectorAll('video, audio');
            for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (!el.dataset.cinandroUnmuted) {
                    el.dataset.cinandroUnmuted = '1';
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
            var all = root.querySelectorAll('*');
            for (var j = 0; j < all.length; j++) {
                if (all[j].shadowRoot) {
                    unmuteMedia(all[j].shadowRoot);
                }
            }
        }
        unmuteMedia(document);
        if (!window.__cinandroPlayerApiUnmuted) {
            window.__cinandroPlayerApiUnmuted = true;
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
    })();
""".trimIndent()

@AndroidOptIn(UnstableApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TvPlayerScreen(
    mediaId: Int,
    mediaType: MediaType,
    initialSeason: Int = 0,
    initialEpisode: Int = 0,
    initialTrailerKey: String = "",
    snapshot: CinandroEngineSnapshot,
    repository: CinandroRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaKey = "${mediaType.apiValue}_$mediaId"
    val entry = remember(snapshot.catalog, mediaKey) {
        snapshot.catalog.find { it.media.mediaKey == mediaKey }
    }
    val interaction = snapshot.interactionsByKey[mediaKey]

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
    var selectedSourceIndex by remember { mutableIntStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPageLoading by remember { mutableStateOf(true) }
    var playerErrorMessage by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var lastInteractionTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var elapsedWatchSec by remember(activeSeason, activeEpisode, isTrailerMode) { mutableLongStateOf(0L) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var webViewGeneration by remember { mutableIntStateOf(0) }

    // Top-right Floating Menus State (Sources & TV Season/Episode Picker)
    var activeTopRightMenu by remember { mutableStateOf(PlayerTopRightMenu.NONE) }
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
    val effectiveSourcePluginId = loadedDetail?.media?.sourcePluginId ?: entry?.media?.sourcePluginId
    val effectiveSourceDetailUrl = loadedDetail?.media?.sourceDetailUrl ?: entry?.media?.sourceDetailUrl
    var pluginResolvedSources by remember(mediaKey, activeSeason, activeEpisode) {
        mutableStateOf<List<com.cinandro.tv.domain.model.EmbedPlayerSource>>(emptyList())
    }

    LaunchedEffect(
        mediaId,
        mediaType,
        mediaTitle,
        activeSeason,
        activeEpisode,
        effectiveSourcePluginId,
        effectiveSourceDetailUrl,
        snapshot.installedPlugins
    ) {
        val localItemStreams = (loadedDetail?.media?.streamSources ?: entry?.media?.streamSources.orEmpty())
            .map { stream ->
                val direct = stream.isDirectStream || EmbedPlayerCatalog.isDirectStreamUrl(stream.url)
                com.cinandro.tv.domain.model.EmbedPlayerSource(
                    id = "item_stream_${stream.id}",
                    title = if (stream.qualityLabel.isNotBlank()) "${stream.label} (${stream.qualityLabel})" else stream.label,
                    sourceUrl = stream.url,
                    recommended = direct,
                    fast = direct,
                    resumable = direct,
                    isFromRepo = true,
                    repoName = stream.pluginName.ifBlank { "Eklenti" },
                    isDirectStream = direct,
                    headers = stream.headers,
                    cookies = stream.cookies,
                    subtitles = stream.subtitles,
                    drmConfig = stream.drmConfig,
                    qualityLabel = stream.qualityLabel,
                    pluginId = stream.pluginId
                )
            }
        val dynamicSources = repository.resolvePluginStreamsForMedia(
            mediaId = mediaId,
            mediaType = mediaType,
            title = mediaTitle,
            season = activeSeason,
            episode = activeEpisode,
            sourcePluginId = effectiveSourcePluginId,
            sourceDetailUrl = effectiveSourceDetailUrl
        )
        pluginResolvedSources = (dynamicSources + localItemStreams).distinctBy { it.sourceUrl }
    }

    val baseEmbedSources = remember(
        mediaId,
        mediaType,
        mediaTitle,
        activeSeason,
        activeEpisode,
        resumeBaseMs,
        snapshot.repoSources
    ) {
        val startAtSec = (resumeBaseMs / 1000L).toInt()
        if (mediaType == MediaType.TV) {
            EmbedPlayerCatalog.getAllTvShowPlayers(
                id = mediaId,
                mediaTitle = mediaTitle,
                season = activeSeason,
                episode = activeEpisode,
                repoSources = snapshot.repoSources,
                startAtSec = startAtSec
            )
        } else {
            EmbedPlayerCatalog.getAllMoviePlayers(
                id = mediaId,
                mediaTitle = mediaTitle,
                repoSources = snapshot.repoSources,
                startAtSec = startAtSec
            )
        }
    }

    val embedSources = remember(pluginResolvedSources, baseEmbedSources) {
        (pluginResolvedSources + baseEmbedSources).distinctBy { it.id }
    }

    val safeSourceIndex = selectedSourceIndex.coerceIn(0, (embedSources.size - 1).coerceAtLeast(0))
    val activeSource = embedSources[safeSourceIndex]
    val useDirectExoPlayer = !isTrailerMode && activeSource.isDirectStream && activeSource.sourceUrl.isNotBlank()
    val activeUrl = remember(isTrailerMode, initialTrailerKey, activeSource) {
        if (isTrailerMode && initialTrailerKey.isNotBlank()) {
            EmbedPlayerCatalog.getYouTubeTrailerEmbedUrl(initialTrailerKey)
        } else {
            activeSource.sourceUrl
        }
    }
    val dynamicAllowedHosts = remember(embedSources) {
        val repoHosts = embedSources.mapNotNull { src ->
            runCatching { URI(src.sourceUrl).host?.lowercase()?.removePrefix("www.") }.getOrNull()
        }.filter { it.isNotBlank() }
        ALLOWED_TOP_LEVEL_HOSTS + repoHosts
    }
    val allowAllHttpRedirectsForActiveSource = !isTrailerMode && activeSource.isFromRepo

    val exitButtonFocus = remember { FocusRequester() }
    val fullscreenContainer = remember { FrameLayout(context) }

    val exoPlayer = remember(context) {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context)
            .setAudioAttributes(audioAttributes, true)
            .build()
            .apply {
                volume = 1f
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isPageLoading = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    playerErrorMessage = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isPageLoading = false
                playerErrorMessage = "Akış oynatılamadı (${error.errorCodeName}). Başka bir kaynak deneyin."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var rendererAutoRecoverCount by remember(activeUrl) { mutableIntStateOf(0) }

    val webView = remember(context, webViewGeneration) {
        WebView(context).apply {
            setBackgroundColor(AndroidColor.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowContentAccess = true
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                userAgentString =
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            }
            webChromeClient = object : WebChromeClient() {
                private var customCallback: CustomViewCallback? = null

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (view == null) return
                    customCallback?.onCustomViewHidden()
                    customCallback = callback
                    (view.parent as? ViewGroup)?.removeView(view)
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

                override fun onHideCustomView() {
                    fullscreenContainer.removeAllViews()
                    customFullscreenView = null
                    customCallback?.onCustomViewHidden()
                    customCallback = null
                }
            }
        }
    }
    val webViewDestroyed = remember(webView) { AtomicBoolean(false) }

    DisposableEffect(webView, dynamicAllowedHosts, allowAllHttpRedirectsForActiveSource) {
        webView.webViewClient = object : WebViewClient() {
            private var pageFinishGeneration = 0

            override fun onPageStarted(
                view: WebView?,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {
                pageFinishGeneration += 1
                isPageLoading = true
                playerErrorMessage = null
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                isPageLoading = false
                if (view == null || url.isNullOrBlank() || url == "about:blank" || webViewDestroyed.get()) {
                    return
                }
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
                if (request?.isForMainFrame == true) {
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
                if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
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
                    if (allowAllHttpRedirectsForActiveSource || request.isRedirect) {
                        return false
                    }
                    val host = reqUri.host?.lowercase()?.removePrefix("www.") ?: ""
                    val allowed = dynamicAllowedHosts.any { host == it || host.endsWith(".$it") }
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
                Log.w("TvPlayerScreen", "WebView renderer gone (didCrash=$didCrash)")
                isPageLoading = false
                fullscreenContainer.removeAllViews()
                customFullscreenView = null
                if (webViewDestroyed.compareAndSet(false, true)) {
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    runCatching {
                        webView.stopLoading()
                        webView.webChromeClient = null
                        webView.removeAllViews()
                        webView.destroy()
                    }
                }
                webViewGeneration += 1
                if (!didCrash && rendererAutoRecoverCount == 0) {
                    rendererAutoRecoverCount += 1
                    reloadNonce += 1
                } else {
                    playerErrorMessage =
                        "Oynatıcı web motoru beklenmedik şekilde kapandı. Tekrar deneyebilir veya başka bir kaynağa geçebilirsiniz."
                }
                return true
            }
        }
        onDispose { }
    }

    DisposableEffect(lifecycleOwner, webView, exoPlayer, useDirectExoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    exoPlayer.pause()
                    if (!webViewDestroyed.get()) {
                        runCatching { webView.onPause() }
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (!useDirectExoPlayer && !webViewDestroyed.get()) {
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

    LaunchedEffect(activeUrl, useDirectExoPlayer, activeSource.requiresTemplateSetup, reloadNonce) {
        playerErrorMessage = null
        if (!isTrailerMode && activeSource.requiresTemplateSetup) {
            isPageLoading = false
            if (!webViewDestroyed.get()) {
                runCatching {
                    webView.stopLoading()
                    webView.onPause()
                }
            }
            exoPlayer.pause()
            return@LaunchedEffect
        }
        if (useDirectExoPlayer) {
            if (!webViewDestroyed.get()) {
                runCatching {
                    webView.stopLoading()
                    webView.onPause()
                    webView.loadUrl("about:blank")
                }
            }
            isPageLoading = true
            exoPlayer.volume = 1f

            val requestHeaders = LinkedHashMap<String, String>(activeSource.headers)
            activeSource.cookies?.takeIf { it.isNotBlank() }?.let { cookie ->
                requestHeaders["Cookie"] = cookie
            }
            val userAgent = requestHeaders["User-Agent"] ?: requestHeaders["user-agent"] ?: "CinandroTV/1.0"
            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(userAgent)
                .setAllowCrossProtocolRedirects(true)
            if (requestHeaders.isNotEmpty()) {
                httpFactory.setDefaultRequestProperties(requestHeaders)
            }

            val mediaItemBuilder = ExoMediaItem.Builder().setUri(activeUrl)
            if (activeSource.subtitles.isNotEmpty()) {
                val subtitleConfigs = activeSource.subtitles.mapIndexed { idx, sub ->
                    ExoMediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                        .setMimeType(sub.mimeType.ifBlank { "text/vtt" })
                        .setLanguage(sub.language)
                        .setLabel(sub.label)
                        .setSelectionFlags(if (idx == 0) C.SELECTION_FLAG_DEFAULT else 0)
                        .build()
                }
                mediaItemBuilder.setSubtitleConfigurations(subtitleConfigs)
            }
            activeSource.drmConfig?.let { drm ->
                val schemeUuid = when (drm.scheme.trim().lowercase()) {
                    "clearkey" -> C.CLEARKEY_UUID
                    "playready" -> C.PLAYREADY_UUID
                    else -> C.WIDEVINE_UUID
                }
                mediaItemBuilder.setDrmConfiguration(
                    ExoMediaItem.DrmConfiguration.Builder(schemeUuid)
                        .setLicenseUri(drm.licenseUrl)
                        .setLicenseRequestHeaders(drm.headers)
                        .setMultiSession(drm.multiSession)
                        .build()
                )
            }

            val mediaSource = DefaultMediaSourceFactory(httpFactory)
                .createMediaSource(mediaItemBuilder.build())
            exoPlayer.setMediaSource(mediaSource)
            if (resumeBaseMs > 0L) {
                exoPlayer.seekTo(resumeBaseMs)
            }
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } else {
            exoPlayer.pause()
            if (activeUrl.isNotBlank()) {
                isPageLoading = true
                if (!webViewDestroyed.get()) {
                    runCatching {
                        activeSource.cookies?.takeIf { it.isNotBlank() }?.let { cookieStr ->
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setCookie(activeUrl, cookieStr)
                        }
                        webView.onResume()
                        if (activeSource.headers.isNotEmpty()) {
                            webView.loadUrl(activeUrl, activeSource.headers)
                        } else {
                            webView.loadUrl(activeUrl)
                        }
                    }
                }
            } else {
                isPageLoading = false
                playerErrorMessage = "Bu kaynak için geçerli bir oynatma adresi bulunamadı."
            }
        }
    }

    val currentPlaybackPosAndDurMs: () -> Pair<Long, Long> = {
        val dur = if (useDirectExoPlayer && exoPlayer.duration > 0L) {
            exoPlayer.duration
        } else {
            estimatedDurationMs
        }
        val pos = if (useDirectExoPlayer && exoPlayer.currentPosition > 0L) {
            exoPlayer.currentPosition.coerceAtMost(dur)
        } else {
            (resumeBaseMs + elapsedWatchSec * 1000L).coerceAtMost(dur)
        }
        pos to dur
    }

    // Track real playback elapsed time and persist watch progress every 15s (skip trailer mode)
    LaunchedEffect(activeSeason, activeEpisode, isTrailerMode, useDirectExoPlayer) {
        if (isTrailerMode) return@LaunchedEffect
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

    DisposableEffect(webView) {
        onDispose {
            if (webViewDestroyed.compareAndSet(false, true)) {
                (webView.parent as? ViewGroup)?.removeView(webView)
                fullscreenContainer.removeAllViews()
                customFullscreenView = null
                runCatching {
                    webView.stopLoading()
                    webView.onPause()
                    webView.webChromeClient = null
                    webView.clearHistory()
                    webView.removeAllViews()
                    webView.destroy()
                }
            }
        }
    }

    LaunchedEffect(controlsVisible, activeTopRightMenu, lastInteractionTick) {
        if (controlsVisible && activeTopRightMenu == PlayerTopRightMenu.NONE) {
            delay(6_000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlsVisible, activeTopRightMenu) {
        if (controlsVisible && activeTopRightMenu == PlayerTopRightMenu.NONE) {
            runCatching { exitButtonFocus.requestFocus() }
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
            webView.webChromeClient?.onHideCustomView()
        } else if (!controlsVisible) {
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
                    Key.Menu, Key.Info, Key.DirectionUp -> {
                        if (!controlsVisible) {
                            controlsVisible = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaNext -> {
                        if (mediaType == MediaType.TV && !isTrailerMode) {
                            activeEpisode += 1
                            true
                        } else {
                            false
                        }
                    }
                    Key.MediaPrevious -> {
                        if (mediaType == MediaType.TV && !isTrailerMode && activeEpisode > 1) {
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
        if (useDirectExoPlayer) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = true
                        player = exoPlayer
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            key(webViewGeneration) {
                AndroidView(
                    factory = { webView },
                    onRelease = { view ->
                        (view.parent as? ViewGroup)?.removeView(view)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (customFullscreenView != null && !useDirectExoPlayer) {
            AndroidView(
                factory = { fullscreenContainer },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (!isTrailerMode && activeSource.requiresTemplateSetup) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(560.dp)
                    .background(CinandroColors.Surface.copy(alpha = 0.96f), RoundedCornerShape(16.dp))
                    .border(1.dp, CinandroColors.PrimaryAmber, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "${activeSource.title} için Oynatma Şablonu Gerekli",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.PrimaryAmber
                )
                Text(
                    text = "Bu CloudStream repo kaynağı yalnızca eklenti meta verisi içeriyor. Güvenlik politikası gereği harici .cs3 kodları çalıştırılmaz; Ayarlar → CloudStream Kaynak Repoları bölümünden bu kaynak için bir web/embed veya .m3u8 akış şablonu tanımlayabilirsiniz.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )
                if (embedSources.size > 1) {
                    CinandroButton(
                        onClick = {
                            lastInteractionTick = System.currentTimeMillis()
                            selectedSourceIndex = (safeSourceIndex + 1) % embedSources.size
                        },
                        containerColor = CinandroColors.PrimaryAmber,
                        contentColor = Color(0xFF0B0E14),
                        modifier = Modifier.testTag("player_next_source_button")
                    ) {
                        Text("Sonraki Kaynağa Geç")
                    }
                }
            }
        } else if (playerErrorMessage != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(540.dp)
                    .background(CinandroColors.Surface.copy(alpha = 0.96f), RoundedCornerShape(16.dp))
                    .border(1.dp, CinandroColors.CrimsonAlert, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "${activeSource.title} Yanıt Vermedi",
                    style = MaterialTheme.typography.titleLarge,
                    color = CinandroColors.TextPrimary
                )
                Text(
                    text = playerErrorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = CinandroColors.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CinandroOutlinedButton(
                        onClick = {
                            lastInteractionTick = System.currentTimeMillis()
                            reloadNonce += 1
                        },
                        borderColor = CinandroColors.HairlineBorder,
                        focusedBorderColor = CinandroColors.PrimaryAmber
                    ) {
                        Text("Tekrar Dene")
                    }
                    if (embedSources.size > 1) {
                        CinandroButton(
                            onClick = {
                                lastInteractionTick = System.currentTimeMillis()
                                selectedSourceIndex = (safeSourceIndex + 1) % embedSources.size
                            },
                            containerColor = CinandroColors.PrimaryAmber,
                            contentColor = Color(0xFF0B0E14),
                            modifier = Modifier.testTag("player_next_source_button")
                        ) {
                            Text("Sonraki Kaynağa Geç")
                        }
                    }
                }
            }
        } else if (isPageLoading) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(CinandroColors.Background.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            ) {
                val targetLabel = if (isTrailerMode) "Resmi Fragman" else activeSource.title
                Text(
                    text = "$targetLabel yükleniyor...",
                    style = MaterialTheme.typography.titleMedium,
                    color = CinandroColors.TextPrimary
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to CinandroColors.Background.copy(alpha = 0.90f),
                            0.28f to Color.Transparent,
                            1.0f to Color.Transparent
                        )
                    )
                    .padding(
                        horizontal = TvOverscan.Horizontal,
                        vertical = TvOverscan.Vertical
                    )
            ) {
                // Top Overlay Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopStart)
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
                        val titlePrefix = mediaTitle.ifBlank { "Cinandro Oynatıcı" }
                        val epSuffix = if (mediaType == MediaType.TV && !isTrailerMode && activeSeason > 0) {
                            " · S${activeSeason.toString().padStart(2, '0')} B${activeEpisode.toString().padStart(2, '0')}"
                        } else if (isTrailerMode) {
                            " · Resmi Fragman"
                        } else {
                            ""
                        }
                        Text(
                            text = titlePrefix + epSuffix,
                            style = MaterialTheme.typography.headlineMedium,
                            color = CinandroColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val (livePosMs, _) = currentPlaybackPosAndDurMs()
                        val resumeInfo = when {
                            resumeBaseMs >= 15_000L && elapsedWatchSec < 10L ->
                                " · ${formatWatchMinuteLabel(resumeBaseMs)}'dan devam"
                            livePosMs >= 15_000L ->
                                " · ${formatWatchMinuteLabel(livePosMs)}"
                            else -> ""
                        }
                        val sourceSummary = if (isTrailerMode) {
                            "YouTube Resmi Oynatıcı · Gizlemek için Geri/Bekleyin"
                        } else {
                            "${activeSource.title}$resumeInfo · İzlenen: ${formatElapsedSeconds(elapsedWatchSec)} · Kontroller için Yukarı Tuş"
                        }
                        Text(
                            text = sourceSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = CinandroColors.PrimaryAmber,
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
                            CinandroOutlinedButton(
                                onClick = {
                                    lastInteractionTick = System.currentTimeMillis()
                                    activeTopRightMenu = if (sourcesOpen) {
                                        PlayerTopRightMenu.NONE
                                    } else {
                                        PlayerTopRightMenu.SOURCES
                                    }
                                },
                                containerColor = if (sourcesOpen) CinandroColors.PrimaryAmber else Color.Transparent,
                                contentColor = if (sourcesOpen) Color(0xFF0B0E14) else CinandroColors.TextPrimary,
                                borderColor = CinandroColors.PrimaryAmber,
                                focusedBorderColor = CinandroColors.PrimaryAmber,
                                modifier = Modifier.testTag("player_sources_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = null,
                                    tint = if (sourcesOpen) Color(0xFF0B0E14) else CinandroColors.PrimaryAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Kaynaklar (${embedSources.size})",
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }

                        if (mediaType == MediaType.TV && !isTrailerMode) {
                            val episodesOpen = activeTopRightMenu == PlayerTopRightMenu.EPISODES
                            CinandroOutlinedButton(
                                onClick = {
                                    lastInteractionTick = System.currentTimeMillis()
                                    drawerSeasonNumber = activeSeason.coerceAtLeast(1)
                                    activeTopRightMenu = if (episodesOpen) {
                                        PlayerTopRightMenu.NONE
                                    } else {
                                        PlayerTopRightMenu.EPISODES
                                    }
                                },
                                containerColor = if (episodesOpen) CinandroColors.PrimaryAmber else Color.Transparent,
                                contentColor = if (episodesOpen) Color(0xFF0B0E14) else CinandroColors.TextPrimary,
                                borderColor = CinandroColors.PrimaryAmber,
                                focusedBorderColor = CinandroColors.PrimaryAmber,
                                modifier = Modifier.testTag("player_episodes_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.List,
                                    contentDescription = null,
                                    tint = if (episodesOpen) Color(0xFF0B0E14) else CinandroColors.PrimaryAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Sezon & Bölümler",
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }

                        if (initialTrailerKey.isNotBlank()) {
                            CinandroOutlinedButton(
                                onClick = {
                                    lastInteractionTick = System.currentTimeMillis()
                                    activeTopRightMenu = PlayerTopRightMenu.NONE
                                    isTrailerMode = !isTrailerMode
                                },
                                borderColor = CinandroColors.PrimaryAmber,
                                focusedBorderColor = CinandroColors.PrimaryAmber,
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
                            CinandroOutlinedButton(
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
                                borderColor = CinandroColors.EmeraldWatched,
                                focusedBorderColor = CinandroColors.PrimaryAmber,
                                modifier = Modifier.testTag("player_mark_completed_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = CinandroColors.EmeraldWatched,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (mediaType == MediaType.TV) "Bölümü Tamamla" else "İzlendi İşaretle",
                                    modifier = Modifier.padding(start = 6.dp)
                                )
                            }
                        }

                        CinandroOutlinedButton(
                            onClick = exitAndSave,
                            borderColor = CinandroColors.HairlineBorder,
                            focusedBorderColor = CinandroColors.PrimaryAmber,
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
            }
        }

        // Top-right Floating Compact Menus (Sources / Seasons & Episodes)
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
                onSelectSource = { idx ->
                    lastInteractionTick = System.currentTimeMillis()
                    selectedSourceIndex = idx
                    activeTopRightMenu = PlayerTopRightMenu.NONE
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
                    activeSeason = seasonNum
                    activeEpisode = episodeNum
                    activeTopRightMenu = PlayerTopRightMenu.NONE
                    lastInteractionTick = System.currentTimeMillis()
                },
                onPreviousEpisode = {
                    if (activeEpisode > 1) {
                        saveCurrentEpisodeIfStarted()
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
