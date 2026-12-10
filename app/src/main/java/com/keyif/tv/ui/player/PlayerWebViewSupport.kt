package com.keyif.tv.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewRenderProcess
import androidx.webkit.WebViewRenderProcessClient
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object WebViewResourceGuard {

    private val BLOCKED_AD_AND_TRACKER_HOSTS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "googletagmanager.com",
        "google-analytics.com",
        "analytics.google.com",
        "imasdk.googleapis.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "adsterra.com",
        "effectivegatecpm.com",
        "highperformanceformat.com",
        "topcreativeformat.com",
        "profitabledisplaynetwork.com",
        "hilltopads.net",
        "onclicka.com",
        "onclickalgo.com",
        "exoclick.com",
        "realsrv.com",
        "realsrv.net",
        "exosrv.com",
        "exosrv.net",
        "tsyndicate.com",
        "tsyndicate.net",
        "juicyads.com",
        "trafficjunky.net",
        "trafficstars.com",
        "admaven.com",
        "a-ads.com",
        "monetag.com",
        "acscdn.com",
        "dtscout.com",
        "histats.com",
        "statcounter.com",
        "mc.yandex.ru",
        "mc.yandex.com",
        "connect.facebook.net",
        "facebook.net",
        "scorecardresearch.com",
        "quantserve.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "criteo.net",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "adnxs.com",
        "casalemedia.com",
        "bidswitch.net",
        "smartadserver.com",
        "sharethrough.com",
        "mgid.com",
        "revcontent.com",
        "adroll.com",
        "hotjar.com",
        "clarity.ms",
        "sentry.io",
        "sentry-cdn.com",
        "newrelic.com",
        "nr-data.net",
        "coinhive.com",
        "coin-hive.com",
        "jsecoin.com",
        "authedmine.com",
        "adsco.re",
        "adskeeper.com",
        "adskeeper.co.uk",
        "wpadmngr.com",
        "betteradsystem.com",
        "pubfuture.com",
        "galaksion.com",
        "alexametrics.com",
        "cloudflareinsights.com",
        "whos.amung.us",
        "amung.us",
        "bidgear.com",
        "richads.com",
        "acint.net",
        "doubleverify.com",
        "moatads.com",
        "adsafeprotected.com",
        "amazon-adsystem.com"
    )

    private val BLOCKED_SCRIPT_MARKERS = listOf(
        "disable-devtool",
        "devtools-detect",
        "/popunder",
        "popunder.js",
        "anti-adblock",
        "fuckadblock",
        "blockadblock",
        "/gtag/js",
        "/gtm.js",
        "fbevents.js",
        "/pagead/",
        "/vast",
        "/vpaid",
        "/favicon.ico",
        "/service-worker",
        "/sw.js"
    )

    private val serviceWorkerConfigured = AtomicBoolean(false)

    private fun parseScheme(url: String): String {
        val uriScheme = runCatching { java.net.URI(url).scheme?.lowercase() }.getOrNull()
        if (!uriScheme.isNullOrBlank()) return uriScheme
        val colonIdx = url.indexOf(':')
        return if (colonIdx in 1..15 && url.substring(0, colonIdx).all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
            url.substring(0, colonIdx).lowercase()
        } else {
            runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull().orEmpty()
        }
    }

    fun extractNormalizedHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val trimmed = url.trim()
        val javaHost = runCatching { java.net.URI(trimmed).host }.getOrNull()
        val resolved = if (!javaHost.isNullOrBlank()) {
            javaHost
        } else {
            val schemeEnd = trimmed.indexOf("://")
            if (schemeEnd >= 0) {
                val afterScheme = trimmed.substring(schemeEnd + 3)
                afterScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
            } else {
                runCatching { Uri.parse(trimmed).host }.getOrNull().orEmpty()
            }
        }
        return resolved.lowercase().removePrefix("www.")
    }

    fun isHostBlocked(host: String): Boolean {
        if (host.isBlank()) return false
        return BLOCKED_AD_AND_TRACKER_HOSTS.any { blocked ->
            host == blocked || host.endsWith(".$blocked")
        }
    }

    fun shouldBlockUrl(
        url: String?,
        isMainFrame: Boolean,
        allowedHosts: Set<String> = emptySet()
    ): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        val lower = trimmed.lowercase()
        if (lower == "about:blank") return false
        val scheme = parseScheme(trimmed)
        if (!isMainFrame && (scheme == "blob" || scheme == "data" || scheme == "about")) {
            return false
        }
        if (scheme.isNotEmpty() && scheme != "http" && scheme != "https") {
            return true
        }
        if (!isMainFrame && BLOCKED_SCRIPT_MARKERS.any { lower.contains(it) }) {
            return true
        }
        val host = extractNormalizedHost(trimmed)
        val isExplicitlyAllowed = host.isNotBlank() && allowedHosts.any { allowed ->
            host == allowed || host.endsWith(".$allowed")
        }
        if (isExplicitlyAllowed) return false
        if (isHostBlocked(host)) return true
        return false
    }

    fun buildEmptyBlockedResponse(url: String?): WebResourceResponse {
        val lower = url.orEmpty().lowercase()
        val isJs = lower.contains(".js") || BLOCKED_SCRIPT_MARKERS.any { lower.contains(it) }
        val mime = if (isJs) "application/javascript" else "text/plain"
        val body = if (isJs) "/* blocked */".toByteArray() else ByteArray(0)
        return WebResourceResponse(
            mime,
            "utf-8",
            200,
            "OK",
            mapOf(
                "Cache-Control" to "no-store",
                "Access-Control-Allow-Origin" to "*"
            ),
            ByteArrayInputStream(body)
        )
    }

    fun ensureServiceWorkerFiltered() {
        if (!serviceWorkerConfigured.compareAndSet(false, true)) return
        runCatching {
            val controller = ServiceWorkerController.getInstance()
            controller.serviceWorkerWebSettings.apply {
                allowFileAccess = false
                allowContentAccess = false
                // Embed players never require persistent background ServiceWorkers;
                // blocking SW network loads prevents background threads inside :sandboxed_process.
                blockNetworkLoads = true
            }
            controller.setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse? {
                    val reqUrl = request?.url?.toString()
                    return buildEmptyBlockedResponse(reqUrl)
                }
            })
        }
    }
}

object PlayerWebViewErrorMapper {

    fun hasDrmRenderNode(): Boolean = runCatching {
        val driDir = File("/dev/dri")
        driDir.isDirectory && driDir.listFiles()?.any { it.name.startsWith("renderD") } == true
    }.getOrDefault(false)

    fun isEmulatorEnvironment(
        fingerprint: String = Build.FINGERPRINT.orEmpty(),
        hardware: String = Build.HARDWARE.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        product: String = Build.PRODUCT.orEmpty(),
        device: String = Build.DEVICE.orEmpty(),
        board: String = Build.BOARD.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
        manufacturer: String = Build.MANUFACTURER.orEmpty()
    ): Boolean {
        val combined = "$fingerprint $hardware $model $product $device $board $brand $manufacturer".lowercase()
        return combined.contains("ranchu") ||
            combined.contains("goldfish") ||
            combined.contains("emulator") ||
            combined.contains("sdk_gphone") ||
            combined.contains("sdk_google_atv") ||
            combined.contains("sdk_atv") ||
            combined.contains("aosp_tv") ||
            combined.contains("cf_x86") ||
            combined.contains("cf_arm") ||
            combined.contains("android_x86") ||
            combined.contains("google_sdk") ||
            combined.contains("qemu") ||
            combined.contains("crosvm") ||
            combined.contains("generic") ||
            combined.contains("cuttlefish") ||
            combined.contains("vsoc") ||
            combined.contains("vbox86")
    }

    fun isNoRenderNodeEmulatorEnvironment(
        fingerprint: String = Build.FINGERPRINT.orEmpty(),
        hardware: String = Build.HARDWARE.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        product: String = Build.PRODUCT.orEmpty(),
        hasRenderNode: Boolean = hasDrmRenderNode()
    ): Boolean {
        if (hasRenderNode) return false
        return isEmulatorEnvironment(
            fingerprint = fingerprint,
            hardware = hardware,
            model = model,
            product = product
        )
    }

    fun shouldPreferSoftwareWebViewLayer(
        fingerprint: String = Build.FINGERPRINT.orEmpty(),
        hardware: String = Build.HARDWARE.orEmpty(),
        model: String = Build.MODEL.orEmpty(),
        product: String = Build.PRODUCT.orEmpty(),
        hasRenderNode: Boolean = hasDrmRenderNode()
    ): Boolean = isNoRenderNodeEmulatorEnvironment(
        fingerprint = fingerprint,
        hardware = hardware,
        model = model,
        product = product,
        hasRenderNode = hasRenderNode
    )

    fun describeInitFailure(error: Throwable): String {
        val root = generateSequence(error) { it.cause }.lastOrNull() ?: error
        val className = root::class.java.simpleName.ifBlank { error::class.java.simpleName }
        val rawMsg = (root.message ?: error.message).orEmpty()
        val combined = "$className $rawMsg".lowercase()

        return when {
            combined.contains("missingwebviewpackage") ||
                combined.contains("webview package") ||
                combined.contains("no webview") ||
                combined.contains("namenotfound") ->
                "Cihazdaki Android System WebView bileşeni bulunamadı veya şu anda güncelleniyor. Sistem WebView bileşenini kontrol edip tekrar deneyin."

            combined.contains("unsatisfiedlink") ||
                combined.contains("noclassdeffound") ||
                combined.contains("libwebviewchromium") ->
                "Cihazdaki WebView yerel kütüphanesi yüklenemedi ($className). Lütfen tekrar deneyin."

            combined.contains("androidruntimeexception") ||
                combined.contains("webviewprovider") ->
                "Oynatıcı web motoru cihazda başlatılamadı ($className). Tekrar deneyebilirsiniz."

            else ->
                "Oynatıcı web motoru başlatılırken bir hata oluştu ($className). Lütfen tekrar deneyin."
        }
    }

    fun describeRenderProcessGone(didCrash: Boolean): String = if (didCrash) {
        "Oynatıcı web motoru beklenmedik şekilde sonlandı. Tekrar deneyebilir veya başka bir kaynağa geçebilirsiniz."
    } else {
        "Sistem belleği nedeniyle oynatıcı web motoru durduruldu. Tekrar deneyebilirsiniz."
    }

    fun shouldRecreateWebViewOnRetry(
        hasWebView: Boolean,
        isDestroyed: Boolean
    ): Boolean = !hasWebView || isDestroyed

    fun shouldAutoRecoverRenderProcessGone(
        attemptCount: Int,
        maxAutoRecoverAttempts: Int = 1,
        didCrash: Boolean = false
    ): Boolean = !didCrash && attemptCount < maxAutoRecoverAttempts

    fun shouldFallbackToSoftwareOnRenderProcessGone(
        useSoftwareLayer: Boolean,
        attemptCount: Int,
        maxFallbackAttempts: Int = 1
    ): Boolean = !useSoftwareLayer && attemptCount < maxFallbackAttempts

    data class RenderProcessRecoveryPlan(
        val shouldRecover: Boolean,
        val nextUseSoftwareLayer: Boolean
    )

    fun resolveRenderProcessRecovery(
        useSoftwareLayer: Boolean,
        attemptCount: Int,
        didCrash: Boolean,
        maxAttempts: Int = 2
    ): RenderProcessRecoveryPlan {
        if (attemptCount >= maxAttempts) {
            return RenderProcessRecoveryPlan(
                shouldRecover = false,
                nextUseSoftwareLayer = useSoftwareLayer
            )
        }
        if (attemptCount == 0) {
            return RenderProcessRecoveryPlan(
                shouldRecover = true,
                nextUseSoftwareLayer = !useSoftwareLayer
            )
        }
        return RenderProcessRecoveryPlan(
            shouldRecover = !didCrash,
            nextUseSoftwareLayer = useSoftwareLayer
        )
    }

    const val PLAYER_LOAD_TIMEOUT_MS = 20_000L

    fun describeLoadTimeout(sourceTitle: String, isTrailerMode: Boolean): String = if (isTrailerMode) {
        "Resmi fragman ${PLAYER_LOAD_TIMEOUT_MS / 1000} saniye içinde yanıt vermedi. Bağlantınızı kontrol edip tekrar deneyebilirsiniz."
    } else {
        "$sourceTitle kaynağı ${PLAYER_LOAD_TIMEOUT_MS / 1000} saniye içinde yanıt vermedi. Tekrar deneyebilir veya sonraki kaynağa geçebilirsiniz."
    }

    fun resolveErrorTitle(
        webViewFailed: Boolean,
        isTrailerMode: Boolean,
        activeSourceTitle: String
    ): String = when {
        webViewFailed -> "Oynatıcı Motoru Başlatılamadı"
        isTrailerMode -> "Resmi Fragman Yanıt Vermedi"
        else -> "$activeSourceTitle Yanıt Vermedi"
    }

    fun shouldTriggerLoadTimeout(
        isPageLoading: Boolean,
        isPlaybackReady: Boolean,
        hasError: Boolean
    ): Boolean = isPageLoading && !isPlaybackReady && !hasError

    fun shouldIgnoreLateHttpError(
        isPlaybackReady: Boolean
    ): Boolean = isPlaybackReady

    fun shouldAdvanceWatchTimer(
        isPageLoading: Boolean,
        isPlaybackReady: Boolean,
        isTrailerMode: Boolean,
        hasError: Boolean
    ): Boolean = !isTrailerMode && !hasError && (!isPageLoading || isPlaybackReady)
}

internal fun buildDocumentStartHardeningScript(
    disableWebGl: Boolean = true,
    disableMediaKeys: Boolean = false
): String = """
    (function() {
        try {
            if (window.__keyifTvHardened) return;
            window.__keyifTvHardened = true;
            try { window.open = function() { return null; }; } catch (e) {}
            try {
                if (navigator && navigator.serviceWorker) {
                    Object.defineProperty(navigator, 'serviceWorker', {
                        configurable: true,
                        get: function() {
                            return {
                                register: function() { return Promise.reject(new Error('disabled')); },
                                getRegistrations: function() { return Promise.resolve([]); },
                                getRegistration: function() { return Promise.resolve(undefined); },
                                ready: new Promise(function() {})
                            };
                        }
                    });
                }
            } catch (e) {}
            try {
                var NoRtc = function() { throw new Error('WebRTC disabled'); };
                window.RTCPeerConnection = NoRtc;
                window.webkitRTCPeerConnection = NoRtc;
                window.mozRTCPeerConnection = NoRtc;
            } catch (e) {}
            if ($disableWebGl) {
                var guardCtx = function(orig) {
                    return function(type) {
                        var t = String(type || '').toLowerCase();
                        if (t === 'webgl' || t === 'webgl2' || t === 'experimental-webgl' || t === 'webgl2-compute' || t === 'webgpu') {
                            return null;
                        }
                        return orig.apply(this, arguments);
                    };
                };
                try {
                    if (typeof HTMLCanvasElement !== 'undefined' && HTMLCanvasElement.prototype.getContext) {
                        HTMLCanvasElement.prototype.getContext = guardCtx(HTMLCanvasElement.prototype.getContext);
                    }
                } catch (e) {}
                try {
                    if (typeof OffscreenCanvas !== 'undefined' && OffscreenCanvas.prototype.getContext) {
                        OffscreenCanvas.prototype.getContext = guardCtx(OffscreenCanvas.prototype.getContext);
                    }
                } catch (e) {}
                try {
                    if (navigator && 'gpu' in navigator) {
                        Object.defineProperty(navigator, 'gpu', {
                            configurable: true,
                            get: function() { return undefined; }
                        });
                    }
                } catch (e) {}
            }
            if ($disableMediaKeys) {
                try {
                    if (navigator && typeof navigator.requestMediaKeySystemAccess === 'function') {
                        navigator.requestMediaKeySystemAccess = function() {
                            return Promise.reject(new DOMException('MediaKeySystem disabled', 'NotSupportedError'));
                        };
                    }
                } catch (e) {}
            }
        } catch (e) {}
    })();
""".trimIndent()

internal fun buildStartupUnmuteScript(): String = """
    (function() {
        try {
            function unmuteRoot(doc) {
                if (!doc || !doc.querySelectorAll) return;
                var els = doc.querySelectorAll('video, audio');
                for (var i = 0; i < els.length; i++) {
                    var el = els[i];
                    try {
                        if (el.muted === true || el.defaultMuted === true || el.hasAttribute('muted') || (typeof el.volume === 'number' && el.volume === 0)) {
                            el.defaultMuted = false;
                            el.removeAttribute('muted');
                            el.muted = false;
                            if (typeof el.volume === 'number' && el.volume === 0) {
                                el.volume = 1.0;
                            }
                        }
                    } catch (e) {}
                }
                try {
                    var plyrMuted = doc.querySelectorAll('.plyr__control[data-plyr="mute"][aria-pressed="true"]');
                    for (var p = 0; p < plyrMuted.length; p++) {
                        plyrMuted[p].click();
                    }
                    var vjsMuted = doc.querySelectorAll('.vjs-mute-control.vjs-vol-0');
                    for (var v = 0; v < vjsMuted.length; v++) {
                        vjsMuted[v].click();
                    }
                } catch (e) {}
                try {
                    var frames = doc.querySelectorAll('iframe');
                    for (var f = 0; f < frames.length; f++) {
                        try {
                            if (frames[f].contentDocument) {
                                unmuteRoot(frames[f].contentDocument);
                            }
                        } catch (e) {}
                    }
                } catch (e) {}
            }
            unmuteRoot(document);
            try {
                if (typeof jwplayer === 'function') {
                    var jw = jwplayer();
                    if (jw) {
                        if (typeof jw.getMute === 'function' && jw.getMute() === true && typeof jw.setMute === 'function') {
                            jw.setMute(false);
                        }
                        if (typeof jw.getVolume === 'function' && jw.getVolume() === 0 && typeof jw.setVolume === 'function') {
                            jw.setVolume(100);
                        }
                    }
                }
            } catch (e) {}
            try {
                if (window.player && typeof window.player.muted !== 'undefined') {
                    if (window.player.muted === true) {
                        window.player.muted = false;
                    }
                    if (typeof window.player.volume === 'number' && window.player.volume === 0) {
                        window.player.volume = 1.0;
                    }
                }
            } catch (e) {}
        } catch (e) {}
    })();
""".trimIndent()

internal val PLAYER_READINESS_CHECK_JS = """
    (function() {
        try {
            var els = document.querySelectorAll('video, audio');
            for (var i = 0; i < els.length; i++) {
                var el = els[i];
                if (el.readyState >= 2 || (!el.paused && el.currentTime > 0)) return '1';
            }
            var frames = document.querySelectorAll('iframe');
            if (frames.length > 0 && document.readyState === 'complete') {
                for (var j = 0; j < frames.length; j++) {
                    var r = frames[j].getBoundingClientRect();
                    if (r.width >= 200 && r.height >= 120) return '1';
                }
            }
        } catch (e) {}
        return '0';
    })();
""".trimIndent()

fun detachFromParent(view: View?) {
    val parent = view?.parent as? ViewGroup ?: return
    runCatching { parent.removeView(view) }
}

fun releaseWebView(webView: WebView?, afterRenderProcessGone: Boolean = false) {
    if (webView == null) return
    detachFromParent(webView)
    runCatching { webView.handler?.removeCallbacksAndMessages(null) }
    runCatching {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_VIEW_RENDERER_CLIENT_BASIC_USAGE)) {
            WebViewCompat.setWebViewRenderProcessClient(webView, null)
        }
    }
    runCatching {
        if (!afterRenderProcessGone) {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.onPause()
        }
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        webView.removeAllViews()
        webView.destroy()
    }
}

fun pruneEmptyWebViewSeedFiles(appDataDir: File?) {
    if (appDataDir == null || !appDataDir.isDirectory) return
    val webViewDir = File(appDataDir, "app_webview")
    if (!webViewDir.isDirectory) return
    listOf("variations_seed", "variations_seed_new").forEach { fileName ->
        val candidate = File(webViewDir, fileName)
        if (candidate.isFile && candidate.length() == 0L) {
            runCatching { candidate.delete() }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Suppress("DEPRECATION")
fun createConfiguredWebView(
    context: Context,
    userAgent: String,
    useSoftwareLayer: Boolean = false,
    hardenEmulatorRenderer: Boolean = PlayerWebViewErrorMapper.isEmulatorEnvironment() || !PlayerWebViewErrorMapper.hasDrmRenderNode(),
    onRendererUnresponsive: (() -> Unit)? = null,
    onShowCustomView: (View?, WebChromeClient.CustomViewCallback?) -> Unit,
    onHideCustomView: () -> Unit
): Result<WebView> = runCatching {
    runCatching {
        val dataDir = context.applicationInfo?.dataDir?.let(::File) ?: context.filesDir?.parentFile
        pruneEmptyWebViewSeedFiles(dataDir)
    }
    WebViewResourceGuard.ensureServiceWorkerFiltered()
    val view = WebView(context)
    try {
        view.setBackgroundColor(AndroidColor.BLACK)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        view.setLayerType(
            if (useSoftwareLayer) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_NONE,
            null
        )
        runCatching {
            // Keep active visible renderer at IMPORTANT priority and waive when hidden to avoid OOM kills.
            view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
        }
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            runCatching { setGeolocationEnabled(false) }
            runCatching { allowFileAccessFromFileURLs = false }
            runCatching { allowUniversalAccessFromFileURLs = false }
            runCatching { safeBrowsingEnabled = false }
            runCatching { setNeedInitialFocus(false) }
            runCatching {
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            runCatching { setSupportMultipleWindows(false) }
            runCatching { javaScriptCanOpenWindowsAutomatically = false }
            userAgentString = userAgent
        }
        runCatching {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                WebSettingsCompat.setSafeBrowsingEnabled(view.settings, false)
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.OFF_SCREEN_PRERASTER)) {
                WebSettingsCompat.setOffscreenPreRaster(view.settings, false)
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(
                    view,
                    buildDocumentStartHardeningScript(
                        disableWebGl = true,
                        disableMediaKeys = hardenEmulatorRenderer
                    ),
                    setOf("*")
                )
            }
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_VIEW_RENDERER_CLIENT_BASIC_USAGE)) {
                WebViewCompat.setWebViewRenderProcessClient(
                    view,
                    object : WebViewRenderProcessClient() {
                        override fun onRenderProcessUnresponsive(
                            webView: WebView,
                            renderer: WebViewRenderProcess?
                        ) {
                            Log.w("PlayerWebView", "WebView renderer unresponsive")
                            onRendererUnresponsive?.invoke()
                        }

                        override fun onRenderProcessResponsive(
                            webView: WebView,
                            renderer: WebViewRenderProcess?
                        ) = Unit
                    }
                )
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(
                customView: View?,
                callback: CustomViewCallback?
            ) {
                onShowCustomView(customView, callback)
            }

            override fun onHideCustomView() {
                onHideCustomView()
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                // Deny protected-media/hardware permission prompts cleanly to prevent DRM HAL crashes
                runCatching { request?.deny() }
            }

            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                result?.cancel()
                return true
            }

            override fun onJsConfirm(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                result?.cancel()
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean {
                result?.cancel()
                return true
            }
        }
        view
    } catch (t: Throwable) {
        releaseWebView(view)
        throw t
    }
}
