package com.keyif.tv.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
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

    fun resolveErrorTitle(
        webViewFailed: Boolean,
        isTrailerMode: Boolean,
        activeSourceTitle: String
    ): String = when {
        webViewFailed -> "Oynatıcı Motoru Başlatılamadı"
        isTrailerMode -> "Resmi Fragman Yanıt Vermedi"
        else -> "$activeSourceTitle Yanıt Vermedi"
    }
}

fun detachFromParent(view: View?) {
    val parent = view?.parent as? ViewGroup ?: return
    runCatching { parent.removeView(view) }
}

@SuppressLint("SetJavaScriptEnabled")
fun createConfiguredWebView(
    context: Context,
    userAgent: String,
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
        runCatching {
            view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            cacheMode = WebSettings.LOAD_DEFAULT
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
        }
        view
    } catch (t: Throwable) {
        runCatching {
            view.stopLoading()
            view.webChromeClient = null
            view.removeAllViews()
            view.destroy()
        }
        throw t
    }
}
