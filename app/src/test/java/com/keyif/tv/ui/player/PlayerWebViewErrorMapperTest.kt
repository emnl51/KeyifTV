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
    fun `shouldAutoRecoverRenderProcessGone allows single automatic retry`() {
        assertTrue(PlayerWebViewErrorMapper.shouldAutoRecoverRenderProcessGone(attemptCount = 0))
        assertFalse(PlayerWebViewErrorMapper.shouldAutoRecoverRenderProcessGone(attemptCount = 1))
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

    @Test
    fun `describeLoadTimeout formats source and trailer timeout messages`() {
        assertEquals(20_000L, PlayerWebViewErrorMapper.PLAYER_LOAD_TIMEOUT_MS)
        val sourceMsg = PlayerWebViewErrorMapper.describeLoadTimeout(
            sourceTitle = "VidLink",
            isTrailerMode = false
        )
        val trailerMsg = PlayerWebViewErrorMapper.describeLoadTimeout(
            sourceTitle = "VidLink",
            isTrailerMode = true
        )
        assertTrue(sourceMsg.contains("VidLink"))
        assertTrue(sourceMsg.contains("20 saniye"))
        assertTrue(trailerMsg.contains("Resmi fragman"))
        assertTrue(trailerMsg.contains("20 saniye"))
    }

    @Test
    fun `shouldTriggerLoadTimeout cancels timeout once playback is ready or error occurred`() {
        assertTrue(
            PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
                isPageLoading = true,
                isPlaybackReady = false,
                hasError = false
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
                isPageLoading = true,
                isPlaybackReady = true,
                hasError = false
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
                isPageLoading = true,
                isPlaybackReady = false,
                hasError = true
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldTriggerLoadTimeout(
                isPageLoading = false,
                isPlaybackReady = false,
                hasError = false
            )
        )
    }

    @Test
    fun `shouldIgnoreLateHttpError suppresses errors after playback becomes ready`() {
        assertTrue(PlayerWebViewErrorMapper.shouldIgnoreLateHttpError(isPlaybackReady = true))
        assertFalse(PlayerWebViewErrorMapper.shouldIgnoreLateHttpError(isPlaybackReady = false))
    }

    @Test
    fun `shouldAdvanceWatchTimer advances when page loaded or playback ready`() {
        assertTrue(
            PlayerWebViewErrorMapper.shouldAdvanceWatchTimer(
                isPageLoading = false,
                isPlaybackReady = false,
                isTrailerMode = false,
                hasError = false
            )
        )
        assertTrue(
            PlayerWebViewErrorMapper.shouldAdvanceWatchTimer(
                isPageLoading = true,
                isPlaybackReady = true,
                isTrailerMode = false,
                hasError = false
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldAdvanceWatchTimer(
                isPageLoading = true,
                isPlaybackReady = false,
                isTrailerMode = false,
                hasError = false
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldAdvanceWatchTimer(
                isPageLoading = false,
                isPlaybackReady = true,
                isTrailerMode = true,
                hasError = false
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldAdvanceWatchTimer(
                isPageLoading = false,
                isPlaybackReady = true,
                isTrailerMode = false,
                hasError = true
            )
        )
    }
}
