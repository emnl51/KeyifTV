package com.keyif.tv.domain.player

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.test.core.app.ApplicationProvider
import com.keyif.tv.cloudstream.ResolvedDrmInfo
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.cloudstream.ResolvedSubtitleTrack
import com.keyif.tv.data.local.UserPreferencesRepository
import com.keyif.tv.domain.model.UserPreferences
import com.keyif.tv.ui.player.PlayerSeekPreviewSupport
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExternalPlayerAndRoutingTest {

    private fun directMp4Link(
        headers: Map<String, String> = emptyMap(),
        referer: String = "",
        cookies: String? = null,
        drmConfig: ResolvedDrmInfo? = null,
        isDirectStream: Boolean = true,
        url: String = "https://cdn.example.com/movie.mp4",
        streamType: String = "MP4"
    ) = ResolvedCloudStreamLink(
        id = "lnk_1",
        providerId = "P1",
        providerName = "TestProvider",
        sourceName = "DirectCDN",
        label = "1080p",
        url = url,
        referer = referer,
        headers = headers,
        cookies = cookies,
        quality = 1080,
        qualityLabel = "1080p",
        streamTypeName = streamType,
        drmConfig = drmConfig,
        isDirectStream = isDirectStream,
        subtitles = listOf(
            ResolvedSubtitleTrack(
                url = "https://subs.example.com/tr.srt",
                language = "tr",
                label = "Türkçe",
                mimeType = MimeTypes.APPLICATION_SUBRIP,
                isSupported = true
            )
        )
    )

    private fun descriptorFor(
        preset: KnownExternalPlayer,
        installed: Boolean = true
    ) = ExternalPlayerDescriptor(
        packageName = preset.packageName,
        displayName = preset.displayName,
        activityClassName = preset.preferredActivityClass,
        isInstalled = installed,
        isKnownPreset = true,
        capabilities = ExternalPlayerCapabilities(
            supportsCustomHeaders = preset.supportsCustomHeaders,
            supportsReferer = preset.supportsReferer,
            supportsCookies = preset.supportsCookies,
            supportsSubtitles = preset.supportsSubtitles,
            supportsResumePosition = preset.supportsResumePosition,
            supportsReturnResult = preset.supportsReturnResult
        )
    )

    @Test
    fun `VLC, MPV, Just Player, Kodi, and Generic adapters build valid intents with FileProvider content URI`() {
        val stagedSub = StagedExternalSubtitle(
            contentUri = Uri.parse("content://com.keyif.tv.fileprovider/external_subtitles/tr_123.srt"),
            fileName = "tr_123.srt",
            label = "Türkçe",
            mimeType = MimeTypes.APPLICATION_SUBRIP
        )
        val req = ExternalPlayerRequest(
            title = "Örnek Film",
            streamUrl = "https://cdn.example.com/video.mp4",
            mimeType = "video/mp4",
            headers = mapOf("X-Custom" to "abc"),
            referer = "https://ref.example.com/",
            cookies = "sid=xyz",
            startPositionMs = 45_000L,
            stagedSubtitle = stagedSub,
            hasDrm = false,
            isDirectStream = true
        )

        // Just Player supports headers, referer, cookies, subs, position, return_result
        val justAdapter = JustPlayerExternalPlayerAdapter(descriptorFor(KnownExternalPlayer.JUST_PLAYER))
        assertEquals(ExternalCompatibilityResult.Compatible, justAdapter.evaluateCompatibility(req))
        val justIntent = justAdapter.buildLaunchIntent(req)
        assertEquals(KnownExternalPlayer.JUST_PLAYER.packageName, justIntent.`package`)
        assertEquals("Örnek Film", justIntent.getStringExtra("title"))
        assertTrue(justIntent.getBooleanExtra("return_result", false))
        assertEquals(45_000, justIntent.getIntExtra("position", -1))
        assertNotNull(justIntent.getStringArrayExtra("headers"))
        assertTrue((justIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertNotNull(justIntent.clipData)
        assertEquals("content", justIntent.clipData!!.getItemAt(0).uri.scheme)

        // Plain request without private headers works for VLC, MPV, Kodi, Generic
        val cleanReq = req.copy(headers = emptyMap(), referer = "", cookies = null)

        val vlcIntent = VlcExternalPlayerAdapter(descriptorFor(KnownExternalPlayer.VLC)).buildLaunchIntent(cleanReq)
        assertEquals(KnownExternalPlayer.VLC.packageName, vlcIntent.`package`)
        assertFalse(vlcIntent.getBooleanExtra("from_start", true))
        assertEquals(45_000L, vlcIntent.getLongExtra("position", -1L))
        assertEquals(stagedSub.contentUri, vlcIntent.getParcelableExtra("subtitles_location", Uri::class.java))
        assertTrue((vlcIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        val mpvIntent = MpvExternalPlayerAdapter(descriptorFor(KnownExternalPlayer.MPV)).buildLaunchIntent(cleanReq)
        assertEquals(KnownExternalPlayer.MPV.packageName, mpvIntent.`package`)
        assertEquals(45_000, mpvIntent.getIntExtra("position", -1))
        assertNotNull(mpvIntent.getParcelableArrayExtra("subs"))
        assertNotNull(mpvIntent.getParcelableArrayExtra("subs.enable"))
        assertTrue((mpvIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        val kodiIntent = KodiExternalPlayerAdapter(descriptorFor(KnownExternalPlayer.KODI)).buildLaunchIntent(cleanReq)
        assertEquals(KnownExternalPlayer.KODI.packageName, kodiIntent.`package`)
        assertEquals("Örnek Film", kodiIntent.getStringExtra("title"))

        val genericDesc = ExternalPlayerDescriptor(
            packageName = "com.custom.player",
            displayName = "CustomPlayer",
            activityClassName = "com.custom.player.MainActivity",
            isInstalled = true,
            isKnownPreset = false,
            capabilities = ExternalPlayerCapabilities(false, false, false, false, false, false)
        )
        val genericIntent = GenericExternalPlayerAdapter(genericDesc).buildLaunchIntent(cleanReq)
        assertEquals("com.custom.player", genericIntent.`package`)
        assertEquals(Uri.parse("https://cdn.example.com/video.mp4"), genericIntent.data)
    }

    @Test
    fun `Compatibility guards block DRM, WebView-only links, and unsupported Cookie-Referer-Headers`() {
        val drmCompat = ExternalPlaybackCompatibility.evaluateLinkDirectness(
            link = directMp4Link(drmConfig = ResolvedDrmInfo(scheme = "widevine", licenseUrl = "https://license.example.com")),
            isTrailerMode = false,
            forceWebViewFallback = false
        )
        assertTrue(drmCompat is ExternalCompatibilityResult.Blocked && drmCompat.requiresInternalOnly)

        val webViewCompat = ExternalPlaybackCompatibility.evaluateLinkDirectness(
            link = directMp4Link(isDirectStream = false),
            isTrailerMode = false,
            forceWebViewFallback = false
        )
        assertTrue(webViewCompat is ExternalCompatibilityResult.Blocked && webViewCompat.requiresInternalOnly)

        val trailerCompat = ExternalPlaybackCompatibility.evaluateLinkDirectness(
            link = directMp4Link(),
            isTrailerMode = true,
            forceWebViewFallback = false
        )
        assertTrue(trailerCompat is ExternalCompatibilityResult.Blocked && trailerCompat.requiresInternalOnly)

        // VLC blocks cookies & referer
        val vlcAdapter = VlcExternalPlayerAdapter(descriptorFor(KnownExternalPlayer.VLC))
        val cookieRes = vlcAdapter.evaluateCompatibility(
            ExternalPlayerRequest(
                title = "Test",
                streamUrl = "https://cdn.example.com/v.mp4",
                mimeType = "video/mp4",
                cookies = "cf_clearance=secret"
            )
        )
        assertTrue(cookieRes is ExternalCompatibilityResult.Blocked && !cookieRes.requiresInternalOnly)

        val refererRes = vlcAdapter.evaluateCompatibility(
            ExternalPlayerRequest(
                title = "Test",
                streamUrl = "https://cdn.example.com/v.mp4",
                mimeType = "video/mp4",
                referer = "https://embed.example.com"
            )
        )
        assertTrue(refererRes is ExternalCompatibilityResult.Blocked && !refererRes.requiresInternalOnly)
    }

    @Test
    fun `PlayerManager routes Internal, External, AlwaysAsk, MissingApp, DRM, and WebView properly`() {
        val vlc = descriptorFor(KnownExternalPlayer.VLC, installed = true)
        val mpv = descriptorFor(KnownExternalPlayer.MPV, installed = true)
        val kodiMissing = descriptorFor(KnownExternalPlayer.KODI, installed = false)

        // 1. INTERNAL mode always uses internal
        val d1 = PlayerManager.decideRoute(
            preferences = UserPreferences(playerMode = PlayerMode.INTERNAL.name),
            activeLink = directMp4Link(),
            isTrailerMode = false,
            forceWebViewFallback = false,
            installedExternalPlayers = listOf(vlc)
        )
        assertEquals(PlaybackRouteDecision.UseInternal, d1)

        // 2. ALWAYS_ASK returns installed players + per-player compatibility warning map
        val d2 = PlayerManager.decideRoute(
            preferences = UserPreferences(playerMode = PlayerMode.ALWAYS_ASK.name),
            activeLink = directMp4Link(referer = "https://ref.example.com"),
            isTrailerMode = false,
            forceWebViewFallback = false,
            installedExternalPlayers = listOf(vlc, descriptorFor(KnownExternalPlayer.JUST_PLAYER, true))
        )
        assertTrue(d2 is PlaybackRouteDecision.AskPlayerChoice)
        val ask = d2 as PlaybackRouteDecision.AskPlayerChoice
        assertTrue(ask.linkCompatibilityWarnings.containsKey(KnownExternalPlayer.VLC.packageName))
        assertFalse(ask.linkCompatibilityWarnings.containsKey(KnownExternalPlayer.JUST_PLAYER.packageName))

        // 3. EXTERNAL mode uses preferred installed player
        val d3 = PlayerManager.decideRoute(
            preferences = UserPreferences(
                playerMode = PlayerMode.EXTERNAL.name,
                preferredExternalPlayerPackage = KnownExternalPlayer.MPV.packageName
            ),
            activeLink = directMp4Link(),
            isTrailerMode = false,
            forceWebViewFallback = false,
            installedExternalPlayers = listOf(vlc, mpv),
            allKnownAndInstalledPlayers = listOf(vlc, mpv, kodiMissing)
        )
        assertTrue(d3 is PlaybackRouteDecision.UseExternal && d3.targetPlayer.packageName == mpv.packageName)

        // 4. EXTERNAL mode with uninstalled preferred app surfaces clear fallback without crash
        val d4 = PlayerManager.decideRoute(
            preferences = UserPreferences(
                playerMode = PlayerMode.EXTERNAL.name,
                preferredExternalPlayerPackage = KnownExternalPlayer.KODI.packageName
            ),
            activeLink = directMp4Link(),
            isTrailerMode = false,
            forceWebViewFallback = false,
            installedExternalPlayers = listOf(vlc, mpv),
            allKnownAndInstalledPlayers = listOf(vlc, mpv, kodiMissing)
        )
        assertTrue(d4 is PlaybackRouteDecision.ExternalUnavailableFallbackToInternal && !d4.requiresInternalOnly)

        // 5. EXTERNAL mode on DRM stream forces internal-only explanation
        val d5 = PlayerManager.decideRoute(
            preferences = UserPreferences(
                playerMode = PlayerMode.EXTERNAL.name,
                preferredExternalPlayerPackage = KnownExternalPlayer.VLC.packageName
            ),
            activeLink = directMp4Link(drmConfig = ResolvedDrmInfo(scheme = "widevine", licenseUrl = "https://drm.example.com")),
            isTrailerMode = false,
            forceWebViewFallback = false,
            installedExternalPlayers = listOf(vlc)
        )
        assertTrue(d5 is PlaybackRouteDecision.ExternalUnavailableFallbackToInternal && d5.requiresInternalOnly)
    }

    @Test
    fun `ExternalPlayerResultParser handles position, duration, completion, and null-canceled safely`() {
        val emptyResult = ExternalPlayerResultParser.parse(null)
        assertFalse(emptyResult.hasUsablePosition)
        assertNull(emptyResult.positionMs)

        val partialIntent = Intent().apply {
            putExtra("position", 125_000)
            putExtra("duration", 600_000L)
            putExtra("end_by", "user")
        }
        val partial = ExternalPlayerResultParser.parse(partialIntent)
        assertTrue(partial.hasUsablePosition)
        assertEquals(125_000L, partial.positionMs)
        assertEquals(600_000L, partial.durationMs)
        assertFalse(partial.completed)

        val completedIntent = Intent().apply {
            putExtra("extra_position", 590_000L)
            putExtra("extra_duration", 600_000L)
            putExtra("end_by", "playback_completion")
        }
        val completed = ExternalPlayerResultParser.parse(completedIntent)
        assertTrue(completed.hasUsablePosition)
        assertTrue(completed.completed)
    }

    @Test
    fun `ExternalPlayerManager discovers installed players via PackageManager and cleans up staged subtitles`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = Shadows.shadowOf(context.packageManager)

        val vlcPkgInfo = PackageInfo().apply {
            packageName = KnownExternalPlayer.VLC.packageName
            applicationInfo = ApplicationInfo().apply {
                packageName = KnownExternalPlayer.VLC.packageName
                name = "VLC"
            }
        }
        shadowPm.installPackage(vlcPkgInfo)

        val vlcResolve = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = KnownExternalPlayer.VLC.packageName
                name = KnownExternalPlayer.VLC.preferredActivityClass
            }
        }
        val probe = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("https://example.com/stream.mp4"), "video/*")
            setPackage(KnownExternalPlayer.VLC.packageName)
        }
        shadowPm.addResolveInfoForIntent(probe, vlcResolve)

        val manager = ExternalPlayerManager(context)
        val installed = manager.getInstalledExternalPlayers()
        assertTrue(installed.any { it.packageName == KnownExternalPlayer.VLC.packageName })

        // Test staging directory cleanup
        val stageDir = File(context.cacheDir, ExternalPlayerManager.SUBTITLE_STAGE_DIR).apply { mkdirs() }
        val dummyFile = File(stageDir, "sub_1.srt").apply { writeText("1\n00:00:01,000 --> 00:00:02,000\nHi") }
        assertTrue(dummyFile.exists())
        manager.cleanupStagedSubtitles()
        assertFalse(dummyFile.exists())
    }

    @Test
    fun `PlayerModes, SeekPreviewSupport, and AutoHidePolicy obey strict constraints`() {
        assertEquals("0.5x", PlaybackSpeedPreset.formatLabel(0.1f))
        assertEquals("2.0x", PlaybackSpeedPreset.formatLabel(5.0f))
        assertEquals("1.0x", PlaybackSpeedPreset.formatLabel(Float.NaN))
        assertEquals(PlayerResizeMode.FILL, PlayerResizeMode.FIT.next())
        assertEquals(PlayerResizeMode.FIT, PlayerResizeMode.RATIO_16_9.next())

        // Seek frame preview enabled on direct MP4 without DRM; disabled on HLS, DASH, DRM, WebView
        assertTrue(PlayerSeekPreviewSupport.isFramePreviewSupported(directMp4Link()))
        assertFalse(
            PlayerSeekPreviewSupport.isFramePreviewSupported(
                directMp4Link(url = "https://cdn.example.com/master.m3u8", streamType = "HLS (M3U8)")
            )
        )
        assertFalse(
            PlayerSeekPreviewSupport.isFramePreviewSupported(
                directMp4Link(url = "https://cdn.example.com/manifest.mpd", streamType = "DASH (MPD)")
            )
        )
        assertFalse(
            PlayerSeekPreviewSupport.isFramePreviewSupported(
                directMp4Link(drmConfig = ResolvedDrmInfo(scheme = "widevine", licenseUrl = "https://drm.example.com"))
            )
        )
        assertFalse(
            PlayerSeekPreviewSupport.isFramePreviewSupported(
                directMp4Link(isDirectStream = false)
            )
        )
        assertEquals(12_000L, PlayerSeekPreviewSupport.bucketPositionMs(13_999L))

        // AutoHide respects isSeeking and isLocked
        assertTrue(PlayerAutoHidePolicy.shouldScheduleAutoHide(controlsVisible = true, activeMenuOpen = false, hasError = false, isPlaying = true))
        assertFalse(PlayerAutoHidePolicy.shouldScheduleAutoHide(controlsVisible = true, activeMenuOpen = false, hasError = false, isPlaying = true, isSeeking = true))
        assertFalse(PlayerAutoHidePolicy.shouldScheduleAutoHide(controlsVisible = true, activeMenuOpen = false, hasError = false, isPlaying = true, isLocked = true))
    }

    @Test
    fun `UserPreferencesRepository persists player mode, external package, subtitle language, speed, resize, and offset`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = UserPreferencesRepository(context)
        repo.updatePreferences { prefs ->
            prefs.copy(
                playerMode = PlayerMode.ALWAYS_ASK.name,
                preferredExternalPlayerPackage = KnownExternalPlayer.JUST_PLAYER.packageName,
                preferredSubtitleLanguage = "off",
                defaultPlaybackSpeed = 1.5f,
                defaultResizeMode = PlayerResizeMode.ZOOM.name,
                defaultSubtitleOffsetMs = -750L
            )
        }
        val reloaded = repo.preferencesFlow.first()
        assertEquals(PlayerMode.ALWAYS_ASK.name, reloaded.playerMode)
        assertEquals(KnownExternalPlayer.JUST_PLAYER.packageName, reloaded.preferredExternalPlayerPackage)
        assertEquals("off", reloaded.preferredSubtitleLanguage)
        assertEquals(1.5f, reloaded.defaultPlaybackSpeed, 0.01f)
        assertEquals(PlayerResizeMode.ZOOM.name, reloaded.defaultResizeMode)
        assertEquals(-750L, reloaded.defaultSubtitleOffsetMs)
    }
}
