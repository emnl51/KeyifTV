package com.test.plugin

import android.content.Context
import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.AcraApplication
import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.ErrorLoadingException
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.addActors
import com.lagradost.cloudstream3.LoadResponse.Companion.addImdbId
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.base64Decode
import com.lagradost.cloudstream3.base64Encode
import com.lagradost.cloudstream3.fixUrlNull
import com.lagradost.cloudstream3.getBaseDomain
import com.lagradost.cloudstream3.httpsify
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.utils.AppUtils
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.JsUnpacker
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.getQualityFromName
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.jsoup.Jsoup

data class SampleJacksonItem(
    @JsonProperty("stream_title") val streamTitle: String = "",
    @JsonProperty("stream_url") val streamUrl: String = ""
)

@CloudstreamPlugin
class SampleCs3Plugin : Plugin() {
    override fun load(context: Context) {
        registerMainAPI(SampleStreamProvider())
        registerExtractorAPI(SampleHostExtractor())
        openSettings = { ctx ->
            AcraApplication.setKey("sample_plugin_settings_invoked", ctx.packageName)
        }
        AcraApplication.setKey("sample_plugin_loaded_file", __filename.orEmpty())
    }
}

class SampleHostExtractor : ExtractorApi() {
    override val name: String = "SampleHost"
    override val mainUrl: String = "https://samplehost.example"
    override val requiresReferer: Boolean = true

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        subtitleCallback(
            newSubtitleFile(
                lang = "Türkçe",
                url = "https://cdn.example.com/subs/tr.vtt"
            )
        )
        callback(
            newExtractorLink(
                source = name,
                name = "$name 1080p",
                url = "https://cdn.example.com/hls/master.m3u8",
                type = ExtractorLinkType.M3U8
            ) {
                this.referer = referer ?: mainUrl
                this.quality = getQualityFromName("1080p")
                this.headers = mapOf("X-Test-Header" to "ok")
            }
        )
    }
}

class SampleStreamProvider : MainAPI() {
    override var name: String = "SampleProvider"
    override var mainUrl: String = "https://sampleprovider.example"
    override var lang: String = "tr"
    override val supportedTypes: Set<TvType> = setOf(TvType.Movie, TvType.TvSeries)

    override suspend fun search(query: String): List<SearchResponse> {
        val doc = Jsoup.parse("<html><body><div class='item'><h2>${query}</h2></div></body></html>")
        val title = doc.selectFirst("h2")?.text().orEmpty()
        return listOf(
            newMovieSearchResponse(
                name = title,
                url = "/watch/movie-1",
                type = TvType.Movie
            ) {
                year = 2024
                score = Score.from10(8.6)
                posterUrl = fixUrlNull("/poster/movie.jpg")
            },
            newTvSeriesSearchResponse(
                name = "$title Dizi",
                url = "/watch/series-1",
                type = TvType.TvSeries
            ) {
                year = 2024
                score = Score.from10(9.1)
            }
        )
    }

    override suspend fun load(url: String): LoadResponse {
        require(CloudStreamApp.context != null) { "CloudStreamApp.context must be bound" }
        return if (url.contains("series-1")) {
            val eps = listOf(
                newEpisode("ep:s1:e2") {
                    name = "Bölüm 2"
                    season = 1
                    episode = 2
                }
            )
            newTvSeriesLoadResponse(
                name = "Sample Series",
                url = url,
                type = TvType.TvSeries,
                episodes = eps
            ) {
                year = 2024
                score = Score.from10(9.1)
                addImdbId("tt1234567")
                addActors(listOf(Actor("Bryan Cranston", "https://img.example/bc.jpg") to "Walter White"))
                addTrailer("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            }
        } else {
            newMovieLoadResponse(
                name = "Sample Movie",
                url = url,
                type = TvType.Movie,
                dataUrl = "https://samplehost.example/embed/abc"
            ) {
                year = 2024
                score = Score.from10(8.6)
                addImdbId("tt7654321")
                addActors(listOf("Matthew McConaughey"))
                addTrailer("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
            }
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val parsed = AppUtils.tryParseJson<SampleJacksonItem>(
            """{"stream_title":"Direct MP4","stream_url":"https://cdn.example.com/video/$data.mp4"}"""
        ) ?: return false
        val encodedToken = base64Encode("ok")
        val decodedToken = base64Decode(encodedToken)
        require(decodedToken == "ok")
        require(getBaseDomain("//cdn.example.com/test".httpsify()) == "https://cdn.example.com")
        val unpacked = JsUnpacker("eval(function(p,a,c,k,e,d){return p}('0 1',2,2,'hello|world'.split('|'),0,{}))").unpack()
        require(unpacked == "hello world")

        if (data.startsWith("https://samplehost.example")) {
            loadExtractor(data, mainUrl, subtitleCallback, callback)
        } else {
            callback(
                newExtractorLink(
                    source = name,
                    name = parsed.streamTitle,
                    url = parsed.streamUrl,
                    type = ExtractorLinkType.VIDEO
                ) {
                    this.quality = Qualities.P720.value
                }
            )
        }
        return true
    }
}

/**
 * Mirrors CloudStream v2 plugins (like BigBullPremium) that override search(query, page)
 * returning SearchResponseList and access top-level MainActivityKt.getApp() + ErrorLoadingException.
 */
class PagedSearchAbiProvider : MainAPI() {
    override var name: String = "PagedAbiProvider"
    override var mainUrl: String = "https://paged.example"
    override var lang: String = "tr"
    override val supportedTypes: Set<TvType> = setOf(TvType.Movie, TvType.TvSeries)

    override suspend fun search(query: String, page: Int): SearchResponseList {
        if (query == "error_trigger") {
            throw ErrorLoadingException("Test error loading exception")
        }
        val items = listOf(
            newMovieSearchResponse("$query ($page)", "/paged/$query", TvType.Movie) {
                year = 2025
                score = Score.from10(8.2)
            }
        )
        return newSearchResponseList(items, hasNext = false)
    }

    suspend fun fetchWithAppClient(url: String): String {
        return app.get(url).text
    }

    override suspend fun load(url: String): LoadResponse {
        return newMovieLoadResponse(
            name = "Paged Movie",
            url = url,
            type = TvType.Movie,
            dataUrl = "https://cdn.example.com/paged.m3u8"
        ) {
            year = 2025
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        callback(
            newExtractorLink(name, "$name HLS", data, ExtractorLinkType.M3U8) {
                this.quality = Qualities.P1080.value
                this.referer = mainUrl
            }
        )
        return true
    }
}
