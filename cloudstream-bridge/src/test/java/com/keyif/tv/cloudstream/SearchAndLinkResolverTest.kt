package com.keyif.tv.cloudstream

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
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchAndLinkResolverTest {

    @Test
    fun `progressive search streams fast results before slow providers finish and isolates errors without calling load`() = runTest {
        val slowGate = CompletableDeferred<Unit>()
        val failOnce = AtomicBoolean(true)
        val loadCallCount = AtomicInteger(0)

        val fastProvider = object : MainAPI() {
            override var name = "FastProvider"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)

            override suspend fun search(query: String): List<SearchResponse> = listOf(
                MovieSearchResponse(
                    name = "Çığlık",
                    url = "https://fast.example.com/movie/tt0117571",
                    apiName = name,
                    type = TvType.Movie,
                    year = 1996
                )
            )

            override suspend fun load(url: String): LoadResponse? {
                loadCallCount.incrementAndGet()
                return null
            }
        }

        val slowProvider = object : MainAPI() {
            override var name = "SlowProvider"
            override var lang = "en"
            override val supportedTypes = setOf(TvType.Movie)

            override suspend fun search(query: String): List<SearchResponse> {
                slowGate.await()
                return emptyList()
            }
        }

        val flakyProvider = object : MainAPI() {
            override var name = "FlakyProvider"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie)

            override suspend fun search(query: String): List<SearchResponse> {
                if (failOnce.getAndSet(false)) {
                    throw IllegalStateException("Sunucu geçici olarak yanıt vermedi")
                }
                return listOf(
                    MovieSearchResponse(
                        name = "Scream (1996)",
                        url = "https://flaky.example.com/scream",
                        apiName = name,
                        type = TvType.Movie,
                        year = 1996
                    )
                )
            }
        }

        val coordinator = CloudStreamSearchCoordinator(
            providersSupplier = { listOf(fastProvider, slowProvider, flakyProvider) },
            concurrencyLimit = 3,
            providerTimeoutMs = 5_000L
        )

        val tmdb = TmdbSearchContext(
            tmdbId = 4232,
            mediaTypeRaw = "movie",
            title = "Çığlık",
            originalTitle = "Scream",
            releaseYear = 1996,
            imdbId = "tt0117571"
        )

        val observed = mutableListOf<ProviderSearchEvent>()
        val job = launch {
            coordinator.searchProgressively("s1", tmdb).collect { observed += it }
        }

        // Wait briefly until FastProvider & FlakyProvider emit while SlowProvider is blocked on slowGate
        while (observed.none { it is ProviderSearchEvent.ResultFound && it.providerName == "FastProvider" } ||
            observed.none { it is ProviderSearchEvent.Error && it.providerName == "FlakyProvider" }
        ) {
            kotlinx.coroutines.yield()
        }

        assertEquals(0, loadCallCount.get())
        assertTrue(observed.none { it is ProviderSearchEvent.Empty && it.providerName == "SlowProvider" })

        slowGate.complete(Unit)
        job.join()

        assertTrue(observed.any { it is ProviderSearchEvent.Empty && it.providerName == "SlowProvider" })
        assertEquals(0, loadCallCount.get())

        // Single-provider retry succeeds for FlakyProvider
        val retryEvents = coordinator.retrySingleProvider("s1", "FlakyProvider", tmdb).toList()
        val matched = retryEvents.filterIsInstance<ProviderSearchEvent.ResultFound>().first()
        assertEquals("Scream (1996)", matched.result.title)
        assertEquals(0, loadCallCount.get())
    }

    @Test
    fun `matcher flags ambiguous close scores and preserves TV season episode`() {
        val provider = object : MainAPI() {
            override var name = "SeriesProvider"
            override var lang = "tr"
        }
        val tmdb = TmdbSearchContext(
            tmdbId = 1396,
            mediaTypeRaw = "tv",
            title = "Karanlık",
            originalTitle = "Dark",
            releaseYear = 2017,
            season = 2,
            episode = 5
        )
        val raw = listOf(
            TvSeriesSearchResponse("Dark", "https://ex.com/dark-1", "SeriesProvider", TvType.TvSeries, year = 2017),
            TvSeriesSearchResponse("Dark", "https://ex.com/dark-2", "SeriesProvider", TvType.TvSeries, year = 2017)
        )

        val matched = ProviderResultMatcher.matchAndRank(provider, tmdb, raw)
        assertTrue(matched.isAmbiguous)
        assertEquals(2, matched.results.size)
        assertEquals(MatchConfidence.AMBIGUOUS, matched.results[0].matchConfidence)
        assertEquals(2, matched.results[0].season)
        assertEquals(5, matched.results[0].episode)
    }

    @Test
    fun `link resolver resolves selected TV episode on demand and filters torrent magnet links`() = runTest {
        val loadedUrls = mutableListOf<String>()
        val loadedEpisodeData = mutableListOf<String>()

        val seriesProvider = object : MainAPI() {
            override var name = "SeriesProvider"
            override suspend fun load(url: String): LoadResponse {
                loadedUrls += url
                return TvSeriesLoadResponse(
                    name = "Test Show",
                    url = url,
                    apiName = name,
                    type = TvType.TvSeries,
                    episodes = listOf(
                        Episode(data = "ep_1_1", name = "S1E1", season = 1, episode = 1),
                        Episode(data = "ep_2_5", name = "S2E5", season = 2, episode = 5)
                    )
                )
            }

            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                loadedEpisodeData += data
                subtitleCallback(SubtitleFile("Türkçe", "https://sub.example.com/tr.vtt"))
                callback(
                    ExtractorLink(
                        source = "Torr",
                        name = "MagnetIgnored",
                        url = "magnet:?xt=urn:btih:1234",
                        referer = "",
                        quality = Qualities.P1080.value,
                        type = ExtractorLinkType.MAGNET
                    )
                )
                callback(
                    DrmExtractorLink(
                        source = "FastCDN",
                        name = "DRM Stream",
                        url = "https://cdn.example.com/ep25/manifest.mpd",
                        referer = "https://series.example.com",
                        quality = Qualities.P1080.value,
                        type = ExtractorLinkType.DASH,
                        licenseUrl = "https://license.example.com/wv",
                        uuid = "widevine",
                        keyRequestParameters = hashMapOf("X-Token" to "abc")
                    )
                )
                return true
            }
        }

        val resolver = CloudStreamLinkResolver(apiLookup = { if (it == "SeriesProvider") seriesProvider else null })
        val candidate = ProviderSearchResult(
            providerId = "SeriesProvider",
            providerName = "SeriesProvider",
            providerLang = "tr",
            title = "Test Show",
            url = "https://series.example.com/show/test",
            year = 2024,
            tvTypeName = "TvSeries",
            matchScore = 100,
            matchConfidence = MatchConfidence.EXACT,
            matchReason = "Tam başlık eşleşmesi",
            season = 2,
            episode = 5
        )

        val resolved = resolver.resolveLinks(candidate).getOrThrow()
        assertEquals(listOf("https://series.example.com/show/test"), loadedUrls)
        assertEquals(listOf("ep_2_5"), loadedEpisodeData)
        assertEquals(1, resolved.links.size)
        val link = resolved.links.first()
        assertEquals("FastCDN", link.sourceName)
        assertEquals("DASH (MPD)", link.streamTypeName)
        assertEquals("1080p", link.qualityLabel)
        assertTrue(link.isDirectStream)
        assertEquals("https://license.example.com/wv", link.drmConfig?.licenseUrl)
        assertEquals(1, link.subtitles.size)
        assertEquals("text/vtt", link.subtitles.first().mimeType)
        assertFalse(resolved.links.any { it.url.startsWith("magnet:") })
    }
}
