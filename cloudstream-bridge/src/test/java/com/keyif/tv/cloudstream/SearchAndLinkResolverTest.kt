package com.keyif.tv.cloudstream

import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.ActorRole
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.Qualities
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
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

    @Test
    fun `coordinator uses search(query, page) and surfaces raw fallback candidates with TV season episode when TMDB match is weak`() = runTest {
        val pagedQueries = mutableListOf<Pair<String, Int>>()
        val pagedTvProvider = object : MainAPI() {
            override var name = "BigBullStyleProvider"
            override var lang = "tr"
            override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)

            override suspend fun search(query: String, page: Int): com.lagradost.cloudstream3.SearchResponseList {
                pagedQueries += query to page
                return com.lagradost.cloudstream3.SearchResponseList(
                    items = listOf(
                        TvSeriesSearchResponse(
                            name = "Tamamen Farklı Yerel İsim",
                            url = "https://bb.example.com/dizi/ozel",
                            apiName = name,
                            type = TvType.TvSeries,
                            year = 2023
                        )
                    ),
                    hasNext = false
                )
            }
        }

        val coordinator = CloudStreamSearchCoordinator(
            providersSupplier = { listOf(pagedTvProvider) },
            providerTimeoutMs = 5_000L
        )
        val tmdb = TmdbSearchContext(
            tmdbId = 777,
            mediaTypeRaw = "tv",
            title = "Completely Unmatched Title",
            originalTitle = "Original Title",
            releaseYear = 2023,
            season = 3,
            episode = 4
        )

        val events = coordinator.searchProgressively("s_paged", tmdb).toList()
        assertEquals(listOf("Completely Unmatched Title" to 1, "Original Title" to 1), pagedQueries)

        val foundEvent = events.filterIsInstance<ProviderSearchEvent.ResultFound>().firstOrNull()
        assertTrue("Expected raw fallback ResultFound event, got $events", foundEvent != null)
        assertEquals(MatchConfidence.CANDIDATE, foundEvent!!.result.matchConfidence)
        assertEquals("Tamamen Farklı Yerel İsim", foundEvent.result.title)
        assertEquals(3, foundEvent.result.season)
        assertEquals(4, foundEvent.result.episode)
    }

    @Test
    fun `link resolver falls back to first episode with warning when S0E0 is passed for TvSeries`() = runTest {
        val requestedData = mutableListOf<String>()
        val tvProvider = object : MainAPI() {
            override var name = "SeriesFallbackProvider"
            override suspend fun load(url: String): LoadResponse = TvSeriesLoadResponse(
                name = "Mini Show",
                url = url,
                apiName = name,
                type = TvType.TvSeries,
                episodes = listOf(
                    Episode(data = "ep_1_1_data", name = "Bölüm 1", season = 1, episode = 1),
                    Episode(data = "ep_1_2_data", name = "Bölüm 2", season = 1, episode = 2)
                )
            )

            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                requestedData += data
                callback(
                    ExtractorLink(
                        source = name,
                        name = "Stream",
                        url = "https://cdn.example.com/$data/master.m3u8",
                        referer = "",
                        quality = Qualities.P1080.value,
                        type = ExtractorLinkType.M3U8
                    )
                )
                return true
            }
        }

        val resolver = CloudStreamLinkResolver(apiLookup = { if (it == "SeriesFallbackProvider") tvProvider else null })
        val resolved = resolver.resolveLinks(
            ProviderSearchResult(
                providerId = "SeriesFallbackProvider",
                providerName = "SeriesFallbackProvider",
                providerLang = "tr",
                title = "Mini Show",
                url = "https://series.example.com/mini",
                season = 0,
                episode = 0
            )
        ).getOrThrow()

        assertEquals(listOf("ep_1_1_data"), requestedData)
        assertTrue(resolved.warnings.isNotEmpty())
        assertEquals(1, resolved.links.size)
    }

    @Test
    fun `addActors handles Pair of String, Actor models, empty and null lists across movie and series load and loadLinks`() = runTest {
        val bbSeriesProvider = object : MainAPI() {
            override var name = "BigBullActorsTestProvider"

            override suspend fun load(url: String): LoadResponse {
                return when {
                    url.endsWith("/tv/1396") -> newTvSeriesLoadResponse(
                        name = "Breaking Bad",
                        url = url,
                        type = TvType.TvSeries,
                        episodes = listOf(
                            newEpisode("https://vidy.st/embed/1396/1/1") {
                                name = "Pilot"
                                season = 1
                                episode = 1
                            }
                        )
                    ) {
                        addActors(
                            listOf(
                                Actor("Bryan Cranston", "https://img.example/bc.jpg") to "Walter White",
                                Actor("Aaron Paul", "https://img.example/ap.jpg") to null
                            )
                        )
                    }
                    url.endsWith("/movie/stringpair") -> newMovieLoadResponse(
                        name = "String Pair Movie",
                        url = url,
                        type = TvType.Movie,
                        dataUrl = "https://vidy.st/embed/movie/1"
                    ) {
                        addActors(listOf("Al Pacino" to "Michael Corleone", "Marlon Brando" to "Vito"))
                    }
                    url.endsWith("/movie/empty") -> newMovieLoadResponse(
                        name = "Empty Actors Movie",
                        url = url,
                        type = TvType.Movie,
                        dataUrl = "https://vidy.st/embed/movie/empty"
                    ) {
                        val emptyActorPairs: List<Pair<Actor, String?>> = emptyList()
                        addActors(emptyActorPairs)
                    }
                    url.endsWith("/movie/null") -> newMovieLoadResponse(
                        name = "Null Actors Movie",
                        url = url,
                        type = TvType.Movie,
                        dataUrl = "https://vidy.st/embed/movie/null"
                    ) {
                        val nullActors: List<Pair<Actor, String?>>? = null
                        addActors(nullActors)
                    }
                    url.endsWith("/movie/roles") -> newMovieLoadResponse(
                        name = "Role And ActorData Movie",
                        url = url,
                        type = TvType.Movie,
                        dataUrl = "https://vidy.st/embed/movie/roles"
                    ) {
                        addActors(listOf(Actor("Robert De Niro") to ActorRole.Main))
                    }
                    else -> newMovieLoadResponse(
                        name = "Actor Only Movie",
                        url = url,
                        type = TvType.Movie,
                        dataUrl = "https://vidy.st/embed/movie/only"
                    ) {
                        addActors(listOf(Actor("Cillian Murphy")))
                    }
                }
            }

            override suspend fun loadLinks(
                data: String,
                isCasting: Boolean,
                subtitleCallback: (SubtitleFile) -> Unit,
                callback: (ExtractorLink) -> Unit
            ): Boolean {
                callback(
                    newExtractorLink(
                        source = name,
                        name = "Direct Stream",
                        url = "https://cdn.example.com/play.m3u8?src=${data.substringAfterLast('/')}",
                        type = ExtractorLinkType.M3U8
                    ) {
                        quality = Qualities.P1080.value
                    }
                )
                return true
            }
        }

        val resolver = CloudStreamLinkResolver(apiLookup = { if (it == bbSeriesProvider.name) bbSeriesProvider else null })

        // 1. TV Series with List<Pair<Actor, String?>> (exact BigBullPremium loadTmdb shape) + loadLinks()
        val seriesResolved = resolver.resolveLinks(
            ProviderSearchResult(
                providerId = bbSeriesProvider.name,
                providerName = bbSeriesProvider.name,
                providerLang = "tr",
                title = "Breaking Bad",
                url = "https://www.vidy.st/tv/1396",
                season = 1,
                episode = 1
            )
        ).getOrThrow()
        val seriesActors = seriesResolved.loadResponse?.actors.orEmpty()
        assertEquals(2, seriesActors.size)
        assertEquals("Bryan Cranston", seriesActors[0].actor.name)
        assertEquals("https://img.example/bc.jpg", seriesActors[0].actor.image)
        assertEquals("Walter White", seriesActors[0].roleString)
        assertEquals("Aaron Paul", seriesActors[1].actor.name)
        assertEquals(null, seriesActors[1].roleString)
        assertEquals(1, seriesResolved.links.size)

        // 2. Movie with List<Pair<String, String>> + loadLinks()
        val stringPairResolved = resolver.resolveLinks(
            ProviderSearchResult(
                providerId = bbSeriesProvider.name,
                providerName = bbSeriesProvider.name,
                providerLang = "tr",
                title = "String Pair Movie",
                url = "https://www.vidy.st/movie/stringpair"
            )
        ).getOrThrow()
        val spActors = stringPairResolved.loadResponse?.actors.orEmpty()
        assertEquals(2, spActors.size)
        assertEquals("Al Pacino", spActors[0].actor.name)
        assertEquals("Michael Corleone", spActors[0].roleString)
        assertEquals(1, stringPairResolved.links.size)

        // 3. Empty & Null actor lists + ActorRole / Actor-only / ActorData
        val emptyResp = bbSeriesProvider.load("https://www.vidy.st/movie/empty")
        assertEquals(emptyList<ActorData>(), emptyResp.actors)

        val nullResp = bbSeriesProvider.load("https://www.vidy.st/movie/null")
        assertEquals(null, nullResp.actors)

        val roleResp = bbSeriesProvider.load("https://www.vidy.st/movie/roles")
        assertEquals(ActorRole.Main, roleResp.actors?.first()?.role)

        val actorOnlyResp = bbSeriesProvider.load("https://www.vidy.st/movie/only")
        assertEquals("Cillian Murphy", actorOnlyResp.actors?.first()?.actor?.name)

        // 4. Erased JVM invocation of LoadResponse$Companion.addActors(LoadResponse, List) with mixed runtime types
        val companionClass = LoadResponse.Companion::class.java
        val erasedAddActorsMethod = companionClass.getMethod("addActors", LoadResponse::class.java, List::class.java)
        val erasedTarget = MovieLoadResponse("Erased", "https://ex.com/e", "Test", dataUrl = "https://ex.com/e")
        erasedAddActorsMethod.invoke(
            LoadResponse.Companion,
            erasedTarget,
            listOf(
                "Plain Name",
                "String Pair" to "Detective",
                Actor("Structured Actor", "https://img.example/s.jpg") to "Lead",
                ActorData(Actor("Direct Data"), role = ActorRole.Supporting)
            )
        )
        assertEquals(4, erasedTarget.actors?.size)
        assertEquals("Plain Name", erasedTarget.actors?.get(0)?.actor?.name)
        assertEquals("Detective", erasedTarget.actors?.get(1)?.roleString)
        assertEquals("Structured Actor", erasedTarget.actors?.get(2)?.actor?.name)
        assertEquals(ActorRole.Supporting, erasedTarget.actors?.get(3)?.role)
    }

    @Test
    fun `CloudStreamLinkMapper preserves SubtitleFile headers, inherits link referer cookies, and flags unsupported subtitle formats`() {
        val rawLinks = listOf(
            ExtractorLink(
                source = "CDN-A",
                name = "Stream A",
                url = "https://cdn.example.com/movie.m3u8",
                referer = "https://player.example.com/",
                quality = Qualities.P1080.value,
                type = ExtractorLinkType.M3U8,
                headers = mapOf(
                    "Referer" to "https://player.example.com/",
                    "Cookie" to "cf_clearance=link_cookie",
                    "X-Stream-Token" to "stream_tok"
                )
            )
        )
        val rawSubtitles = listOf(
            SubtitleFile(
                lang = "Türkçe",
                url = "https://subs.example.com/tr.srt?token=abc",
                headers = mapOf(
                    "referer" to "https://sub-origin.example.com/",
                    "Authorization" to "Bearer sub_auth"
                )
            ),
            SubtitleFile(
                lang = "İngilizce",
                url = "https://subs.example.com/en.ass"
            ),
            SubtitleFile(
                lang = "Almanca",
                url = "https://subs.example.com/de.sub"
            ),
            SubtitleFile(
                lang = "Fransızca",
                url = "https://subs.example.com/fr.sup"
            )
        )

        val (mappedLinks, mappedSubs) = CloudStreamLinkMapper.mapLinksAndSubtitles(
            providerId = "SubTestProvider",
            providerName = "SubTestProvider",
            rawLinks = rawLinks,
            rawSubtitles = rawSubtitles
        )

        assertEquals(1, mappedLinks.size)
        assertEquals(4, mappedSubs.size)

        val srtTrack = mappedSubs[0]
        assertTrue(srtTrack.isSupported)
        assertEquals("application/x-subrip", srtTrack.mimeType)
        assertEquals("https://sub-origin.example.com/", srtTrack.referer)
        assertEquals("cf_clearance=link_cookie", srtTrack.cookies)
        assertEquals("Bearer sub_auth", srtTrack.headers["Authorization"])
        assertEquals("stream_tok", srtTrack.headers["X-Stream-Token"])

        val assTrack = mappedSubs[1]
        assertTrue(assTrack.isSupported)
        assertEquals("text/x-ssa", assTrack.mimeType)
        assertEquals("https://player.example.com/", assTrack.referer)
        assertEquals("cf_clearance=link_cookie", assTrack.cookies)

        val subTrack = mappedSubs[2]
        assertFalse(subTrack.isSupported)
        assertTrue(subTrack.unsupportedReason?.contains("SUB") == true)

        val supTrack = mappedSubs[3]
        assertFalse(supTrack.isSupported)
        assertTrue(supTrack.unsupportedReason?.contains("SUP") == true)
    }

    @Test
    fun `CloudStreamLinkMapper defers extensionless subtitle format to runtime sniffing and extracts only explicit dub languages`() {
        val rawLinks = listOf(
            ExtractorLink(
                source = "VidyTR · Türkçe Dublaj",
                name = "1080p",
                url = "https://cdn.example.com/trdub.m3u8",
                referer = "https://vidy.example.com/",
                quality = Qualities.P1080.value,
                type = ExtractorLinkType.M3U8
            ),
            ExtractorLink(
                source = "VidyEN · English Dub",
                name = "720p",
                url = "https://cdn.example.com/endub.m3u8",
                referer = "https://vidy.example.com/",
                quality = Qualities.P720.value,
                type = ExtractorLinkType.M3U8
            ),
            ExtractorLink(
                source = "FastMirror",
                name = "1080p",
                url = "https://cdn.example.com/unlabeled.m3u8",
                referer = "https://vidy.example.com/",
                quality = Qualities.P1080.value,
                type = ExtractorLinkType.M3U8
            )
        )
        val rawSubtitles = listOf(
            SubtitleFile(
                lang = "Türkçe",
                url = "https://subs.example.com/download?id=98765&token=opaque"
            ),
            SubtitleFile(
                lang = "İngilizce",
                url = "https://subs.example.com/captions/en.xml"
            ),
            SubtitleFile(
                lang = "İspanyolca",
                url = "https://subs.example.com/captions/es.sami"
            )
        )

        val (mappedLinks, mappedSubs) = CloudStreamLinkMapper.mapLinksAndSubtitles(
            providerId = "MultiDubProvider",
            providerName = "MultiDubProvider",
            rawLinks = rawLinks,
            rawSubtitles = rawSubtitles
        )

        assertEquals(3, mappedLinks.size)
        val linksByUrl = mappedLinks.associateBy { it.url }
        assertEquals("Türkçe Dublaj", linksByUrl["https://cdn.example.com/trdub.m3u8"]?.language)
        assertEquals("İngilizce Dublaj", linksByUrl["https://cdn.example.com/endub.m3u8"]?.language)
        assertEquals("", linksByUrl["https://cdn.example.com/unlabeled.m3u8"]?.language)

        assertEquals(3, mappedSubs.size)
        val extensionless = mappedSubs[0]
        assertTrue(extensionless.isSupported)
        assertFalse(extensionless.formatFromUrlKnown)
        assertEquals("", extensionless.mimeType)

        val xmlSub = mappedSubs[1]
        assertTrue(xmlSub.isSupported)
        assertFalse(xmlSub.formatFromUrlKnown)
        assertEquals("", xmlSub.mimeType)

        val samiSub = mappedSubs[2]
        assertFalse(samiSub.isSupported)
        assertTrue(samiSub.unsupportedReason?.contains("SAMI") == true)
    }
}
