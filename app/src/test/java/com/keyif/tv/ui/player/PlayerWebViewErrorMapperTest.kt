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
    fun `shouldAutoRecoverRenderProcessGone retries once on memory reclaim and avoids crash loop on didCrash`() {
        assertTrue(PlayerWebViewErrorMapper.shouldAutoRecoverRenderProcessGone(attemptCount = 0, didCrash = false))
        assertFalse(PlayerWebViewErrorMapper.shouldAutoRecoverRenderProcessGone(attemptCount = 1, didCrash = false))
        assertFalse(PlayerWebViewErrorMapper.shouldAutoRecoverRenderProcessGone(attemptCount = 0, didCrash = true))
    }

    @Test
    fun `shouldFallbackToSoftwareOnRenderProcessGone retries once with software layer when hardware layer was active`() {
        assertTrue(
            PlayerWebViewErrorMapper.shouldFallbackToSoftwareOnRenderProcessGone(
                useSoftwareLayer = false,
                attemptCount = 0
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldFallbackToSoftwareOnRenderProcessGone(
                useSoftwareLayer = true,
                attemptCount = 0
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldFallbackToSoftwareOnRenderProcessGone(
                useSoftwareLayer = false,
                attemptCount = 1
            )
        )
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

    @Test
    fun `shouldPreferSoftwareWebViewLayer returns true only on no-render-node emulator and false when render node or physical TV exists`() {
        assertTrue(
            PlayerWebViewErrorMapper.shouldPreferSoftwareWebViewLayer(
                fingerprint = "google/sdk_google_atv64_arm64/emulator64_arm64:14",
                hardware = "ranchu",
                model = "sdk_google_atv64_arm64",
                product = "sdk_google_atv64_arm64",
                hasRenderNode = false
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldPreferSoftwareWebViewLayer(
                fingerprint = "google/sdk_google_atv64_arm64/emulator64_arm64:14",
                hardware = "ranchu",
                model = "sdk_google_atv64_arm64",
                product = "sdk_google_atv64_arm64",
                hasRenderNode = true
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.shouldPreferSoftwareWebViewLayer(
                fingerprint = "amlogic/h726/h726:12/SQ1D",
                hardware = "amlogic",
                model = "H726 TV Box",
                product = "h726",
                hasRenderNode = false
            )
        )
        assertTrue(
            PlayerWebViewErrorMapper.isNoRenderNodeEmulatorEnvironment(
                fingerprint = "google/sdk_google_atv64_arm64/emulator64_arm64:14",
                hardware = "ranchu",
                model = "sdk_google_atv64_arm64",
                product = "sdk_google_atv64_arm64",
                hasRenderNode = false
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.isNoRenderNodeEmulatorEnvironment(
                fingerprint = "google/sdk_google_atv64_arm64/emulator64_arm64:14",
                hardware = "ranchu",
                model = "sdk_google_atv64_arm64",
                product = "sdk_google_atv64_arm64",
                hasRenderNode = true
            )
        )
        assertTrue(
            PlayerWebViewErrorMapper.isEmulatorEnvironment(
                fingerprint = "google/sdk_google_atv64_arm64/emulator64_arm64:14",
                hardware = "ranchu",
                model = "sdk_google_atv64_arm64",
                product = "sdk_google_atv64_arm64"
            )
        )
        assertFalse(
            PlayerWebViewErrorMapper.isEmulatorEnvironment(
                fingerprint = "amlogic/h726/h726:12/SQ1D",
                hardware = "amlogic",
                model = "H726 TV Box",
                product = "h726"
            )
        )
    }

    @Test
    fun `WebViewResourceGuard blocks ad trackers popunders and devtools traps while allowing video streams`() {
        val allowed = setOf("vidlink.pro", "youtube.com")

        assertTrue(
            WebViewResourceGuard.shouldBlockUrl(
                url = "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
                isMainFrame = false,
                allowedHosts = allowed
            )
        )
        assertTrue(
            WebViewResourceGuard.shouldBlockUrl(
                url = "https://cdn.popads.net/pop.js",
                isMainFrame = true,
                allowedHosts = allowed
            )
        )
        assertTrue(
            WebViewResourceGuard.shouldBlockUrl(
                url = "https://cdn.example.com/assets/disable-devtool.min.js",
                isMainFrame = false,
                allowedHosts = allowed
            )
        )
        assertTrue(
            WebViewResourceGuard.shouldBlockUrl(
                url = "intent://launch#Intent;end",
                isMainFrame = true,
                allowedHosts = allowed
            )
        )

        assertFalse(
            WebViewResourceGuard.shouldBlockUrl(
                url = "https://vidlink.pro/movie/550",
                isMainFrame = true,
                allowedHosts = allowed
            )
        )
        assertFalse(
            WebViewResourceGuard.shouldBlockUrl(
                url = "https://rr3---sn-4g5e6nsz.googlevideo.com/videoplayback?id=123",
                isMainFrame = false,
                allowedHosts = allowed
            )
        )
        assertFalse(
            WebViewResourceGuard.shouldBlockUrl(
                url = "blob:https://vidlink.pro/1234-5678",
                isMainFrame = false,
                allowedHosts = allowed
            )
        )
        assertFalse(
            WebViewResourceGuard.shouldBlockUrl(
                url = "about:blank",
                isMainFrame = true,
                allowedHosts = allowed
            )
        )
        assertTrue(
            WebViewResourceGuard.shouldBlockUrl(
                url = "https://vidlink.pro/favicon.ico",
                isMainFrame = false,
                allowedHosts = allowed
            )
        )
        assertTrue(
            WebViewResourceGuard.shouldBlockUrl(
                url = "https://vidlink.pro/sw.js",
                isMainFrame = false,
                allowedHosts = allowed
            )
        )
        assertTrue(
            WebViewResourceGuard.shouldBlockUrl(
                url = "https://cdn.bidgear.com/ads.js",
                isMainFrame = false,
                allowedHosts = allowed
            )
        )
    }

    @Test
    fun `buildDocumentStartHardeningScript disables WebGL WebRTC ServiceWorker popups and emulator EME`() {
        val emulatorScript = buildDocumentStartHardeningScript(
            disableWebGl = true,
            disableMediaKeys = true
        )
        assertTrue(emulatorScript.contains("webgl2"))
        assertTrue(emulatorScript.contains("serviceWorker"))
        assertTrue(emulatorScript.contains("RTCPeerConnection"))
        assertTrue(emulatorScript.contains("window.open"))
        assertTrue(emulatorScript.contains("requestMediaKeySystemAccess"))
        assertTrue(emulatorScript.contains("'gpu' in navigator"))
        assertTrue(emulatorScript.contains("if (true)"))

        val tvScript = buildDocumentStartHardeningScript(
            disableWebGl = true,
            disableMediaKeys = false
        )
        assertTrue(tvScript.contains("if (false)"))
    }
}
