package com.keyif.tv.ui.player

import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.CloudStreamSearchCoordinator
import com.keyif.tv.cloudstream.TmdbSearchContext
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.PlaybackQualityRange
import com.keyif.tv.domain.player.PlaybackSessionStore
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.Qualities
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TvPlayerAutoSourceControllerTest {

    private fun testContext(
        mediaId: Int = 157336,
        mediaType: MediaType = MediaType.MOVIE,
        title: String = "Interstellar",
        season: Int = 0,
        episode: Int = 0
    ) = TmdbSearchContext(
        tmdbId = mediaId,
        mediaTypeRaw = mediaType.apiValue,
        title = title,
        originalTitle = title,
        releaseYear = 2014,
        season = season,
        episode = episode
    )

    private fun directLink(
        url: String,
        quality: Int,
        source: String = "CDN"
    ) = ExtractorLink(
        source = source,
        name = source,
        url = url,
        referer = "https://provider.example.com",
        quality = quality,
        type = ExtractorLinkType.M3U8
    )

    @Test
    fun `auto scan ranks confident matches, skips empty and out-of-range providers, and plays highest quality inside range`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val ambiguousLoadCalls = AtomicInteger(0)

        // Ambiguous provider (two identical search results -> MatchConfidence.AMBIGUOUS) must NOT be loaded
        val ambiguousProvider = object : MainAPI() {
            override var name = "AmbiguousProvider"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie)
            override suspend fun search(query: String): List<SearchResponse> = listOf(
                MovieSearchResponse("Interstellar", "https://amb.example.com/1", name, TvType.Movie, year = 2014),
                MovieSearchResponse("Interstellar", "https://amb.example.com/2", name, TvType.Movie, year = 2014)
            )
            override suspend fun load(url: String): LoadResponse? {
                ambiguousLoadCalls.incrementAndGet()
                return null
            }
        }

        // Exact match 1: load succeeds, loadLinks returns empty -> skipped
        val emptyLinksProvider = object : MainAPI() {
            override var name = "EmptyLinksProvider"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie)
            override suspend fun search(query: String): List<SearchResponse> = listOf(
                MovieSearchResponse("Interstellar", "https://empty.example.com/1", name, TvType.Movie, year = 2014)
            )
            override suspend fun load(url: String): LoadResponse = MovieLoadResponse(
                name = "Interstellar",
                url = url,
                apiName = name,
                type = TvType.Movie,
                dataUrl = "movie_empty"
            )
            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean = false
        }

        // Exact match 2: only returns 2160p (above maxQuality=1080) -> skipped
        val tooHighProvider = object : MainAPI() {
            override var name = "TooHighProvider"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie)
            override suspend fun search(query: String): List<SearchResponse> = listOf(
                MovieSearchResponse("Interstellar", "https://uhd.example.com/1", name, TvType.Movie, year = 2014)
            )
            override suspend fun load(url: String): LoadResponse = MovieLoadResponse(
                name = "Interstellar",
                url = url,
                apiName = name,
                type = TvType.Movie,
                dataUrl = "movie_uhd"
            )
            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                callback(directLink("https://cdn.example.com/2160.m3u8", Qualities.P2160.value))
                return true
            }
        }

        // High/Exact match 3: returns 2160p (excluded), 720p, and 1080p -> must auto-select 1080p
        val workingProvider = object : MainAPI() {
            override var name = "WorkingProvider"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie)
            override suspend fun search(query: String): List<SearchResponse> = listOf(
                MovieSearchResponse("Interstellar", "https://work.example.com/1", name, TvType.Movie, year = 2014)
            )
            override suspend fun load(url: String): LoadResponse = MovieLoadResponse(
                name = "Interstellar",
                url = url,
                apiName = name,
                type = TvType.Movie,
                dataUrl = "movie_work"
            )
            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                callback(directLink("https://cdn.example.com/2160.m3u8", Qualities.P2160.value, "UHD"))
                callback(directLink("https://cdn.example.com/720.m3u8", Qualities.P720.value, "HD"))
                callback(directLink("https://cdn.example.com/1080.m3u8", Qualities.P1080.value, "FHD"))
                return true
            }
        }

        val providers = listOf(ambiguousProvider, emptyLinksProvider, tooHighProvider, workingProvider)
        val sessionStore = PlaybackSessionStore()
        val controller = TvPlayerAutoSourceController(
            mediaId = 157336,
            mediaType = MediaType.MOVIE,
            searchCoordinator = CloudStreamSearchCoordinator(
                providersSupplier = { providers }
            ),
            linkResolver = CloudStreamLinkResolver(
                apiLookup = { id -> providers.firstOrNull { it.name == id } }
            ),
            playbackSessionStore = sessionStore,
            compatibleProvidersSupplier = { providers },
            qualityRangeSupplier = { PlaybackQualityRange(minQuality = 720, maxQuality = 1080) },
            searchContextBuilder = { _, _ -> testContext() },
            ioDispatcher = dispatcher
        )

        controller.startIfNeeded(scope = this, season = 0, episode = 0, retryNonce = 0)
        advanceUntilIdle()

        assertEquals(0, ambiguousLoadCalls.get())
        val ready = controller.phase.value as AutoSourceScanPhase.Ready
        assertEquals("https://cdn.example.com/1080.m3u8", ready.activeLink.url)
        assertEquals(1080, ready.activeLink.quality)
        assertEquals(listOf(1080, 720), ready.session.links.map { it.quality })
        assertNotNull(sessionStore.getSession(ready.session.sessionId))

        // Duplicate trigger for same key must be ignored
        controller.startIfNeeded(scope = this, season = 0, episode = 0, retryNonce = 0)
        advanceUntilIdle()
        assertEquals("https://cdn.example.com/1080.m3u8", (controller.phase.value as AutoSourceScanPhase.Ready).activeLink.url)

        // Media3 failure on 1080p falls back to 720p within same provider, then stops cleanly when exhausted
        assertTrue(controller.handlePlaybackFailure(scope = this, errorMessage = "403 Forbidden"))
        advanceUntilIdle()
        val secondReady = controller.phase.value as AutoSourceScanPhase.Ready
        assertEquals("https://cdn.example.com/720.m3u8", secondReady.activeLink.url)

        assertTrue(controller.handlePlaybackFailure(scope = this, errorMessage = "404 Not Found"))
        advanceUntilIdle()
        val failed = controller.phase.value as AutoSourceScanPhase.Failed
        assertTrue(failed.message.contains("404 Not Found"))

        controller.cleanupSession()
        assertEquals(0, sessionStore.size())
    }

    @Test
    fun `auto scan preserves TV season and episode and fails cleanly across sequential provider fallback`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val loadedEpisodes = mutableListOf<String>()

        val firstTvProvider = object : MainAPI() {
            override var name = "TvProvider1"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.TvSeries)
            override suspend fun search(query: String): List<SearchResponse> = listOf(
                TvSeriesSearchResponse("Breaking Bad", "https://tv1.example.com/bb", name, TvType.TvSeries, year = 2008)
            )
            override suspend fun load(url: String): LoadResponse = TvSeriesLoadResponse(
                name = "Breaking Bad",
                url = url,
                apiName = name,
                type = TvType.TvSeries,
                episodes = listOf(
                    Episode(data = "ep_1_1", name = "S1E1", season = 1, episode = 1),
                    Episode(data = "ep_2_5", name = "S2E5", season = 2, episode = 5)
                )
            )
            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                loadedEpisodes.add("$name:$data")
                callback(directLink("https://tv1.example.com/s2e5.m3u8", Qualities.P1080.value))
                return true
            }
        }

        val backupTvProvider = object : MainAPI() {
            override var name = "TvProvider2"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.TvSeries)
            override suspend fun search(query: String): List<SearchResponse> = listOf(
                TvSeriesSearchResponse("Breaking Bad", "https://tv2.example.com/bb", name, TvType.TvSeries, year = 2008)
            )
            override suspend fun load(url: String): LoadResponse = TvSeriesLoadResponse(
                name = "Breaking Bad",
                url = url,
                apiName = name,
                type = TvType.TvSeries,
                episodes = listOf(
                    Episode(data = "backup_2_5", name = "S2E5", season = 2, episode = 5)
                )
            )
            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                loadedEpisodes.add("$name:$data")
                callback(directLink("https://tv2.example.com/s2e5.m3u8", Qualities.P720.value))
                return true
            }
        }

        val providers = listOf(firstTvProvider, backupTvProvider)
        val sessionStore = PlaybackSessionStore()
        val controller = TvPlayerAutoSourceController(
            mediaId = 1396,
            mediaType = MediaType.TV,
            searchCoordinator = CloudStreamSearchCoordinator(providersSupplier = { providers }),
            linkResolver = CloudStreamLinkResolver(apiLookup = { id -> providers.firstOrNull { it.name == id } }),
            playbackSessionStore = sessionStore,
            compatibleProvidersSupplier = { providers },
            qualityRangeSupplier = { PlaybackQualityRange(360, 2160) },
            searchContextBuilder = { s, e -> testContext(1396, MediaType.TV, "Breaking Bad", s, e) },
            ioDispatcher = dispatcher
        )

        controller.startIfNeeded(scope = this, season = 2, episode = 5, retryNonce = 0)
        advanceUntilIdle()

        val firstReady = controller.phase.value as AutoSourceScanPhase.Ready
        assertEquals("https://tv1.example.com/s2e5.m3u8", firstReady.activeLink.url)
        assertEquals(2, firstReady.session.season)
        assertEquals(5, firstReady.session.episode)

        // Fail first provider -> sequentially moves to TvProvider2
        assertTrue(controller.handlePlaybackFailure(scope = this, errorMessage = "Decoder failed"))
        advanceUntilIdle()

        val secondReady = controller.phase.value as AutoSourceScanPhase.Ready
        assertEquals("https://tv2.example.com/s2e5.m3u8", secondReady.activeLink.url)
        assertEquals(listOf("TvProvider1:ep_2_5", "TvProvider2:backup_2_5"), loadedEpisodes)
    }

    @Test
    fun `cancel stops active scan and empty provider list reports failed cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sessionStore = PlaybackSessionStore()

        val emptyController = TvPlayerAutoSourceController(
            mediaId = 550,
            mediaType = MediaType.MOVIE,
            searchCoordinator = CloudStreamSearchCoordinator(providersSupplier = { emptyList() }),
            linkResolver = CloudStreamLinkResolver(apiLookup = { null }),
            playbackSessionStore = sessionStore,
            compatibleProvidersSupplier = { emptyList() },
            qualityRangeSupplier = { PlaybackQualityRange(360, 2160) },
            searchContextBuilder = { _, _ -> testContext(550, MediaType.MOVIE, "Fight Club") },
            ioDispatcher = dispatcher
        )

        emptyController.startIfNeeded(scope = this, season = 0, episode = 0, retryNonce = 0)
        advanceUntilIdle()
        val failed = emptyController.phase.value as AutoSourceScanPhase.Failed
        assertFalse(failed.message.isBlank())

        val slowProvider = object : MainAPI() {
            override var name = "SlowProvider"
            override val supportedTypes = setOf(TvType.Movie)
            override suspend fun search(query: String): List<SearchResponse> {
                delay(10_000L)
                return emptyList()
            }
        }
        val slowController = TvPlayerAutoSourceController(
            mediaId = 550,
            mediaType = MediaType.MOVIE,
            searchCoordinator = CloudStreamSearchCoordinator(providersSupplier = { listOf(slowProvider) }),
            linkResolver = CloudStreamLinkResolver(apiLookup = { slowProvider }),
            playbackSessionStore = sessionStore,
            compatibleProvidersSupplier = { listOf(slowProvider) },
            qualityRangeSupplier = { PlaybackQualityRange(360, 2160) },
            searchContextBuilder = { _, _ -> testContext(550, MediaType.MOVIE, "Fight Club") },
            ioDispatcher = dispatcher
        )
        slowController.startIfNeeded(scope = this, season = 0, episode = 0, retryNonce = 0)
        slowController.cleanupSession()
        advanceUntilIdle()
        assertEquals(0, sessionStore.size())
        assertNull(sessionStore.getSession("missing"))
    }

    @Test
    fun `starts playback immediately at 10 confident matches while slow providers keep scanning silently into pool`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val slowProviderCompleted = AtomicInteger(0)

        fun fastProvider(index: Int): MainAPI = object : MainAPI() {
            override var name = "FastProvider_$index"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie)
            override suspend fun search(query: String): List<SearchResponse> = listOf(
                MovieSearchResponse(
                    name = "Interstellar",
                    url = "https://fast$index.example.com/1",
                    apiName = name,
                    type = TvType.Movie,
                    year = 2014
                )
            )
            override suspend fun load(url: String): LoadResponse = MovieLoadResponse(
                name = "Interstellar",
                url = url,
                apiName = name,
                type = TvType.Movie,
                dataUrl = "movie_fast_$index"
            )
            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                // Only FastProvider_10 works immediately; 1..9 fail quickly to test first-10 threshold.
                if (index == 10) {
                    callback(directLink("https://cdn.example.com/fast10.m3u8", Qualities.P1080.value, "Fast10"))
                    return true
                }
                return false
            }
        }

        val slowProvider11 = object : MainAPI() {
            override var name = "SlowProvider_11"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie)
            override suspend fun search(query: String): List<SearchResponse> {
                delay(5_000L)
                slowProviderCompleted.incrementAndGet()
                return listOf(
                    MovieSearchResponse("Interstellar", "https://slow11.example.com/1", name, TvType.Movie, year = 2014)
                )
            }
            override suspend fun load(url: String): LoadResponse = MovieLoadResponse(
                name = "Interstellar",
                url = url,
                apiName = name,
                type = TvType.Movie,
                dataUrl = "movie_slow_11"
            )
            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                callback(directLink("https://cdn.example.com/slow11.m3u8", Qualities.P1080.value, "Slow11"))
                return true
            }
        }

        val slowProvider12 = object : MainAPI() {
            override var name = "SlowProvider_12"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie)
            override suspend fun search(query: String): List<SearchResponse> {
                delay(8_000L)
                slowProviderCompleted.incrementAndGet()
                return listOf(
                    MovieSearchResponse("Interstellar", "https://slow12.example.com/1", name, TvType.Movie, year = 2014)
                )
            }
        }

        val providers = (1..10).map { fastProvider(it) } + listOf(slowProvider11, slowProvider12)
        val sessionStore = PlaybackSessionStore()
        val controller = TvPlayerAutoSourceController(
            mediaId = 157336,
            mediaType = MediaType.MOVIE,
            searchCoordinator = CloudStreamSearchCoordinator(providersSupplier = { providers }),
            linkResolver = CloudStreamLinkResolver(apiLookup = { id -> providers.firstOrNull { it.name == id } }),
            playbackSessionStore = sessionStore,
            compatibleProvidersSupplier = { providers },
            qualityRangeSupplier = { PlaybackQualityRange(720, 1080) },
            searchContextBuilder = { _, _ -> testContext() },
            ioDispatcher = dispatcher
        )

        controller.startIfNeeded(scope = this, season = 0, episode = 0, retryNonce = 0)
        // Advance only 100ms — long before the 5000ms and 8000ms slow providers complete
        testScheduler.advanceTimeBy(100L)
        testScheduler.runCurrent()

        assertEquals(0, slowProviderCompleted.get())
        val earlyReady = controller.phase.value as AutoSourceScanPhase.Ready
        assertEquals("https://cdn.example.com/fast10.m3u8", earlyReady.activeLink.url)
        assertTrue(earlyReady.isBackgroundScanActive)
        assertEquals(10, earlyReady.session.providerCandidates.size)

        // Now let the background slow providers finish
        advanceUntilIdle()
        assertEquals(2, slowProviderCompleted.get())

        val updatedReady = controller.phase.value as AutoSourceScanPhase.Ready
        // Active stream stays untouched while background candidates silently populate Kaynaklar pool
        assertEquals("https://cdn.example.com/fast10.m3u8", updatedReady.activeLink.url)
        assertNull(updatedReady.fallbackNotice)
        assertFalse(updatedReady.isBackgroundScanActive)
        assertEquals(12, updatedReady.session.providerCandidates.size)
        assertTrue(updatedReady.session.providerCandidates.any { it.providerName == "SlowProvider_11" })
        assertTrue(updatedReady.session.providerCandidates.any { it.providerName == "SlowProvider_12" })

        // Playback failure on fast10 smoothly falls back to background-discovered SlowProvider_11
        assertTrue(controller.handlePlaybackFailure(scope = this, errorMessage = "502 Bad Gateway"))
        advanceUntilIdle()
        val fallbackReady = controller.phase.value as AutoSourceScanPhase.Ready
        assertEquals("https://cdn.example.com/slow11.m3u8", fallbackReady.activeLink.url)

        controller.cleanupSession()
    }
}
