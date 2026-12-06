package com.keyif.tv.ui.player

import android.content.pm.PackageManager
import android.util.AndroidRuntimeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerWebViewErrorMapperTest {

    @Test
    fun `describeInitFailure detects missing WebView package`() {
        val msg = PlayerWebViewErrorMapper.describeInitFailure(
            IllegalStateException("No WebView installed on this device")
        )
        assertTrue(msg.contains("System WebView"))
    }

    @Test
    fun `describeInitFailure handles AndroidRuntimeException`() {
        val msg = PlayerWebViewErrorMapper.describeInitFailure(AndroidRuntimeException())
        assertTrue(msg.contains("başlatılamadı"))
    }

    @Test
    fun `describeInitFailure inspects wrapped cause`() {
        val wrapped = IllegalStateException(
            "init failed",
            PackageManager.NameNotFoundException("com.google.android.webview")
        )
        val msg = PlayerWebViewErrorMapper.describeInitFailure(wrapped)
        assertTrue(msg.contains("System WebView"))
    }

    @Test
    fun `describeInitFailure handles native link failure`() {
        val msg = PlayerWebViewErrorMapper.describeInitFailure(
            UnsatisfiedLinkError("libwebviewchromium.so not found")
        )
        assertTrue(msg.contains("yerel kütüphanesi"))
    }

    @Test
    fun `describeRenderProcessGone distinguishes crash vs memory reclaim`() {
        val crashed = PlayerWebViewErrorMapper.describeRenderProcessGone(didCrash = true)
        val reclaimed = PlayerWebViewErrorMapper.describeRenderProcessGone(didCrash = false)
        assertTrue(crashed.contains("beklenmedik"))
        assertTrue(reclaimed.contains("belleği"))
    }

    @Test
    fun `shouldRecreateWebViewOnRetry returns true when missing or destroyed`() {
        assertTrue(PlayerWebViewErrorMapper.shouldRecreateWebViewOnRetry(hasWebView = false, isDestroyed = false))
        assertTrue(PlayerWebViewErrorMapper.shouldRecreateWebViewOnRetry(hasWebView = true, isDestroyed = true))
        assertFalse(PlayerWebViewErrorMapper.shouldRecreateWebViewOnRetry(hasWebView = true, isDestroyed = false))
    }

    @Test
    fun `resolveErrorTitle distinguishes engine failure trailer and source`() {
        assertEquals(
            "Oynatıcı Motoru Başlatılamadı",
            PlayerWebViewErrorMapper.resolveErrorTitle(
                webViewFailed = true,
                isTrailerMode = false,
                activeSourceTitle = "VidLink"
            )
        )
        assertEquals(
            "Resmi Fragman Yanıt Vermedi",
            PlayerWebViewErrorMapper.resolveErrorTitle(
                webViewFailed = false,
                isTrailerMode = true,
                activeSourceTitle = "VidLink"
            )
        )
        assertEquals(
            "VidLink Yanıt Vermedi",
            PlayerWebViewErrorMapper.resolveErrorTitle(
                webViewFailed = false,
                isTrailerMode = false,
                activeSourceTitle = "VidLink"
            )
        )
    }
}
