@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.cinandro.tv.ui.player

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.data.repository.CinandroRepository
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.TvEpisodeItem
import com.cinandro.tv.domain.model.TvSeasonSummary
import com.cinandro.tv.domain.player.EmbedPlayerCatalog
import com.cinandro.tv.ui.components.CinandroButton
import com.cinandro.tv.ui.components.CinandroFilterChip
import com.cinandro.tv.ui.components.CinandroOutlinedButton
import com.cinandro.tv.ui.theme.CinandroColors
import com.cinandro.tv.ui.theme.TvOverscan
import java.net.URI
import java.util.Locale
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

    // In-player Season & Episode Picker Drawer State
    var episodeDrawerOpen by remember { mutableStateOf(false) }
    var seasons by remember(mediaKey) { mutableStateOf<List<TvSeasonSummary>>(emptyList()) }
    var drawerSeasonNumber by remember(defaultTvEpisode) { mutableIntStateOf(defaultTvEpisode.first.coerceAtLeast(1)) }
    var drawerEpisodes by remember(mediaKey) { mutableStateOf<List<TvEpisodeItem>>(emptyList()) }
    var drawerEpisodesLoading by remember(mediaKey) { mutableStateOf(false) }

    LaunchedEffect(mediaId, mediaType) {
        if (mediaType == MediaType.TV) {
            val detail = repository.loadMediaFullDetail(mediaId, MediaType.TV)
            seasons = detail?.seasons.orEmpty().sortedBy { it.seasonNumber }
        }
    }

    LaunchedEffect(episodeDrawerOpen, drawerSeasonNumber, mediaType) {
        if (mediaType == MediaType.TV && episodeDrawerOpen) {
            drawerEpisodesLoading = true
            drawerEpisodes = repository.loadTvSeasonEpisodes(mediaId, drawerSeasonNumber)
            drawerEpisodesLoading = false
        }
    }

    val resumeBaseMs = remember(mediaKey, activeSeason, activeEpisode, snapshot.episodeHistories) {
        if (mediaType == MediaType.TV && activeSeason > 0 && activeEpisode > 0) {
            val ep = snapshot.episodeHistories.find {
                it.mediaKey == mediaKey &&
                    it.seasonNumber == activeSeason &&
                    it.episodeNumber == activeEpisode
            }
            if (ep != null && !ep.completed && ep.progressRatio in 0.02f..0.89f) ep.positionMs else 0L
        } else {
            val saved = interaction
            if (saved != null && !saved.isWatched && saved.progressRatio in 0.02f..0.89f) {
                saved.progressPositionMs
            } else {
                0L
            }
        }
    }

    val estimatedDurationMs = remember(entry, mediaType) {
        val mins = entry?.media?.runtimeMinutes ?: 0
        val resolvedMins = when {
            mins > 0 -> mins
            mediaType == MediaType.TV -> 45
            else -> 110
        }
        resolvedMins * 60_000L
    }

    val mediaTitle = entry?.media?.title.orEmpty()
    val embedSources = remember(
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
        ExoPlayer.Builder(context).build()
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

    val webView = remember(context) {
        WebView(context).apply {
            setBackgroundColor(AndroidColor.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowContentAccess = true
                useWideViewPort = true
                loadWithOverviewMode = true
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

    DisposableEffect(webView, dynamicAllowedHosts, allowAllHttpRedirectsForActiveSource) {
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(
                view: WebView?,
                url: String?,
                favicon: android.graphics.Bitmap?
            ) {
                isPageLoading = true
                playerErrorMessage = null
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                isPageLoading = false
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
        }
        onDispose { }
    }

    LaunchedEffect(activeUrl, useDirectExoPlayer, activeSource.requiresTemplateSetup, reloadNonce) {
        playerErrorMessage = null
        if (!isTrailerMode && activeSource.requiresTemplateSetup) {
            isPageLoading = false
            webView.stopLoading()
            exoPlayer.pause()
            return@LaunchedEffect
        }
        if (useDirectExoPlayer) {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            isPageLoading = true
            exoPlayer.setMediaItem(ExoMediaItem.fromUri(activeUrl))
            if (resumeBaseMs > 0L) {
                exoPlayer.seekTo(resumeBaseMs)
            }
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } else {
            exoPlayer.pause()
            if (activeUrl.isNotBlank()) {
                isPageLoading = true
                webView.loadUrl(activeUrl)
            } else {
                isPageLoading = false
                playerErrorMessage = "Bu kaynak için geçerli bir oynatma adresi bulunamadı."
            }
        }
    }

    // Track real playback elapsed time and persist watch progress every 15s (skip trailer mode)
    LaunchedEffect(activeSeason, activeEpisode, isTrailerMode) {
        if (isTrailerMode) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            elapsedWatchSec += 1L
            if (elapsedWatchSec % 15L == 0L) {
                val posMs = (resumeBaseMs + elapsedWatchSec * 1000L).coerceAtMost(estimatedDurationMs)
                repository.saveWatchProgress(
                    mediaId = mediaId,
                    mediaType = mediaType,
                    positionMs = posMs,
                    durationMs = estimatedDurationMs,
                    seasonNumber = activeSeason,
                    episodeNumber = activeEpisode
                )
            }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            if (!isTrailerMode && elapsedWatchSec >= 5L) {
                val finalPos = (resumeBaseMs + elapsedWatchSec * 1000L).coerceAtMost(estimatedDurationMs)
                val seasonSnapshot = activeSeason
                val episodeSnapshot = activeEpisode
                CoroutineScope(Dispatchers.IO).launch {
                    withContext(NonCancellable) {
                        repository.saveWatchProgress(
                            mediaId = mediaId,
                            mediaType = mediaType,
                            positionMs = finalPos,
                            durationMs = estimatedDurationMs,
                            seasonNumber = seasonSnapshot,
                            episodeNumber = episodeSnapshot
                        )
                    }
                }
            }
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
    }

    LaunchedEffect(controlsVisible, episodeDrawerOpen, lastInteractionTick) {
        if (controlsVisible && !episodeDrawerOpen) {
            delay(6_000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlsVisible) {
        if (controlsVisible && !episodeDrawerOpen) {
            runCatching { exitButtonFocus.requestFocus() }
        }
    }

    val exitAndSave: () -> Unit = {
        scope.launch {
            if (!isTrailerMode && elapsedWatchSec >= 5L) {
                val finalPos = (resumeBaseMs + elapsedWatchSec * 1000L).coerceAtMost(estimatedDurationMs)
                withContext(NonCancellable) {
                    repository.saveWatchProgress(
                        mediaId = mediaId,
                        mediaType = mediaType,
                        positionMs = finalPos,
                        durationMs = estimatedDurationMs,
                        seasonNumber = activeSeason,
                        episodeNumber = activeEpisode
                    )
                }
            }
            onBack()
        }
    }

    BackHandler {
        if (episodeDrawerOpen) {
            episodeDrawerOpen = false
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
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )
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
                            colors = listOf(
                                CinandroColors.Background.copy(alpha = 0.92f),
                                Color.Transparent,
                                Color.Transparent,
                                CinandroColors.Background.copy(alpha = 0.96f)
                            )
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
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val titlePrefix = entry?.media?.title ?: "Cinandro Oynatıcı"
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
                        val sourceSummary = if (isTrailerMode) {
                            "YouTube Resmi Oynatıcı · Gizlemek için Geri/Bekleyin"
                        } else {
                            "${activeSource.title} · Geçen süre: ${formatElapsedSeconds(elapsedWatchSec)} · Kontroller için Yukarı Tuş"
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (mediaType == MediaType.TV && !isTrailerMode) {
                            CinandroOutlinedButton(
                                onClick = {
                                    lastInteractionTick = System.currentTimeMillis()
                                    drawerSeasonNumber = activeSeason.coerceAtLeast(1)
                                    episodeDrawerOpen = !episodeDrawerOpen
                                },
                                borderColor = CinandroColors.PrimaryAmber,
                                focusedBorderColor = CinandroColors.PrimaryAmber
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.List,
                                    contentDescription = null,
                                    tint = CinandroColors.PrimaryAmber,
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
                                    isTrailerMode = !isTrailerMode
                                },
                                borderColor = CinandroColors.PrimaryAmber,
                                focusedBorderColor = CinandroColors.PrimaryAmber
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
                                focusedBorderColor = CinandroColors.PrimaryAmber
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

                // Bottom Source Switcher & Episode Navigation
                if (!isTrailerMode) {
                    val repoCount = embedSources.count { it.isFromRepo }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomStart),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = null,
                                    tint = CinandroColors.PrimaryAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (repoCount > 0) {
                                        "Oynatıcı Kaynakları ($repoCount Repo + ${embedSources.size - repoCount} Yerleşik)"
                                    } else {
                                        "Oynatıcı Kaynakları (${embedSources.size} Kaynak)"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CinandroColors.TextPrimary
                                )
                            }

                            if (mediaType == MediaType.TV && activeSeason > 0) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (activeEpisode > 1) {
                                        CinandroOutlinedButton(
                                            onClick = {
                                                lastInteractionTick = System.currentTimeMillis()
                                                activeEpisode -= 1
                                            },
                                            borderColor = CinandroColors.HairlineBorder,
                                            focusedBorderColor = CinandroColors.PrimaryAmber
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.SkipPrevious,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text("Önceki Bölüm", modifier = Modifier.padding(start = 4.dp))
                                        }
                                    }

                                    CinandroButton(
                                        onClick = {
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
                                        },
                                        containerColor = CinandroColors.PrimaryAmber,
                                        contentColor = Color(0xFF0B0E14),
                                        focusedContainerColor = Color(0xFFFBBF24),
                                        focusedContentColor = Color(0xFF0B0E14)
                                    ) {
                                        Text("Sonraki Bölüm (B${activeEpisode + 1})")
                                        Icon(
                                            imageVector = Icons.Filled.SkipNext,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .padding(start = 4.dp)
                                                .size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(end = 16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRestorer()
                        ) {
                            itemsIndexed(embedSources, key = { _, src -> src.id }) { idx, src ->
                                val selected = idx == safeSourceIndex
                                val tag = buildString {
                                    if (src.isFromRepo) append(" [Repo]")
                                    if (src.isDirectStream) append(" · Akış")
                                    if (src.recommended) append(" ★")
                                    else if (src.fast) append(" ⚡")
                                }
                                CinandroButton(
                                    onClick = {
                                        lastInteractionTick = System.currentTimeMillis()
                                        selectedSourceIndex = idx
                                    },
                                    containerColor = if (selected) CinandroColors.PrimaryAmber else CinandroColors.Surface,
                                    contentColor = if (selected) Color(0xFF0B0E14) else CinandroColors.TextPrimary,
                                    focusedContainerColor = Color(0xFFFBBF24),
                                    focusedContentColor = Color(0xFF0B0E14),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("player_source_${src.id}")
                                ) {
                                    Text(
                                        text = "${src.title}$tag",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Right-side D-Pad Season & Episode Picker Drawer
        if (episodeDrawerOpen && mediaType == MediaType.TV) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(410.dp)
                    .background(CinandroColors.Background.copy(alpha = 0.97f))
                    .border(1.dp, CinandroColors.PrimaryAmber)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sezon & Bölümler",
                        style = MaterialTheme.typography.titleLarge,
                        color = CinandroColors.TextPrimary
                    )
                    CinandroOutlinedButton(onClick = { episodeDrawerOpen = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(16.dp))
                        Text("Kapat", modifier = Modifier.padding(start = 4.dp))
                    }
                }

                if (seasons.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.focusRestorer()
                    ) {
                        items(seasons, key = { it.id }) { s ->
                            val selected = s.seasonNumber == drawerSeasonNumber
                            CinandroFilterChip(
                                selected = selected,
                                onClick = { drawerSeasonNumber = s.seasonNumber }
                            ) {
                                Text(if (s.seasonNumber == 0) "Özel" else "${s.seasonNumber}. Sezon")
                            }
                        }
                    }
                }

                if (drawerEpisodesLoading) {
                    Text(
                        text = "Bölümler yükleniyor...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextSecondary
                    )
                } else if (drawerEpisodes.isEmpty()) {
                    Text(
                        text = "Bölüm listesi bulunamadı. TMDB API anahtarını kontrol edin veya doğrudan sonraki bölüm butonunu kullanın.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CinandroColors.TextMuted
                    )
                } else {
                    val episodeHistoryMap = remember(snapshot.episodeHistories, mediaKey) {
                        snapshot.episodeHistories
                            .filter { it.mediaKey == mediaKey }
                            .associateBy { "${it.seasonNumber}_${it.episodeNumber}" }
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .focusRestorer()
                    ) {
                        items(drawerEpisodes, key = { "${it.seasonNumber}_${it.episodeNumber}" }) { ep ->
                            val isCurrent = ep.seasonNumber == activeSeason && ep.episodeNumber == activeEpisode
                            val epHist = episodeHistoryMap["${ep.seasonNumber}_${ep.episodeNumber}"]
                            CinandroButton(
                                onClick = {
                                    activeSeason = ep.seasonNumber
                                    activeEpisode = ep.episodeNumber
                                    episodeDrawerOpen = false
                                    lastInteractionTick = System.currentTimeMillis()
                                },
                                containerColor = if (isCurrent) CinandroColors.PrimaryAmber else CinandroColors.Surface,
                                contentColor = if (isCurrent) Color(0xFF0B0E14) else CinandroColors.TextPrimary,
                                focusedContainerColor = Color(0xFFFBBF24),
                                focusedContentColor = Color(0xFF0B0E14),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "B${ep.episodeNumber.toString().padStart(2, '0')} · ${ep.name}",
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (epHist?.completed == true) {
                                            Text("✓", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    if (ep.runtimeMinutes > 0 || !ep.airDate.isNullOrBlank()) {
                                        Text(
                                            text = listOfNotNull(
                                                ep.airDate?.takeIf { it.isNotBlank() },
                                                ep.runtimeMinutes.takeIf { it > 0 }?.let { "$it dk" }
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatElapsedSeconds(totalSec: Long): String {
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
