package com.test.plugin

import android.content.Context
import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.AcraApplication
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.addImdbId
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.Qualities
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.base64Decode
import com.lagradost.cloudstream3.base64Encode
import com.lagradost.cloudstream3.getBaseDomain
import com.lagradost.cloudstream3.httpsify
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.utils.AppUtils
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.JsUnpacker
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
            SubtitleFile(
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
                this.quality = Qualities.P1080.value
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
            },
            newTvSeriesSearchResponse(
                name = "$title Dizi",
                url = "/watch/series-1",
                type = TvType.TvSeries
            ) {
                year = 2024
            }
        )
    }

    override suspend fun load(url: String): LoadResponse {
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
                addImdbId("tt1234567")
            }
        } else {
            newMovieLoadResponse(
                name = "Sample Movie",
                url = url,
                type = TvType.Movie,
                dataUrl = "https://samplehost.example/embed/abc"
            ) {
                year = 2024
                addImdbId("tt7654321")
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
