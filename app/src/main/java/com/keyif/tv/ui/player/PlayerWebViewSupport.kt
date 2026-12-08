package com.keyif.tv.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout

object PlayerWebViewErrorMapper {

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
        maxAutoRecoverAttempts: Int = 1
    ): Boolean = attemptCount < maxAutoRecoverAttempts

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

fun releaseWebView(webView: WebView?) {
    if (webView == null) return
    detachFromParent(webView)
    runCatching {
        webView.stopLoading()
        webView.onPause()
        webView.webChromeClient = null
        webView.clearHistory()
        webView.clearCache(false)
        webView.removeAllViews()
        webView.destroy()
    }
}

@SuppressLint("SetJavaScriptEnabled")
fun createConfiguredWebView(
    context: Context,
    userAgent: String,
    useSoftwareLayer: Boolean = false,
    onShowCustomView: (View?, WebChromeClient.CustomViewCallback?) -> Unit,
    onHideCustomView: () -> Unit
): Result<WebView> = runCatching {
    val view = WebView(context)
    try {
        view.setBackgroundColor(AndroidColor.BLACK)
        view.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        if (useSoftwareLayer) {
            view.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        }
        runCatching {
            view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
        }
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            runCatching { safeBrowsingEnabled = false }
            runCatching { setNeedInitialFocus(false) }
            runCatching {
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            runCatching { setSupportMultipleWindows(false) }
            runCatching { javaScriptCanOpenWindowsAutomatically = false }
            userAgentString = userAgent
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
