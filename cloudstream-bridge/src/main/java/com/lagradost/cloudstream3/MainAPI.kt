package com.lagradost.cloudstream3

import android.util.Base64
import com.fasterxml.jackson.databind.ObjectMapper
import com.keyif.tv.cloudstream.CloudStreamProviderRegistry
import com.keyif.tv.cloudstream.CloudStreamRuntimeHost
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.nicehttp.Requests
import java.net.URI

val app: Requests
    get() = CloudStreamRuntimeHost.niceHttpClient

val mapper: ObjectMapper
    get() = CloudStreamRuntimeHost.jacksonMapper

abstract class MainAPI {
    open var name: String = "NONE"
    open var mainUrl: String = "NONE"
    open var lang: String = "en"
    open val hasMainPage: Boolean = false
    open val hasQuickSearch: Boolean = false
    open val hasChromecastSupport: Boolean = true
    open val hasDownloadSupport: Boolean = true
    open val sequentialMainPage: Boolean = false
    open val sequentialMainPageDelay: Long = 0L
    open val sequentialMainPageScrollDelay: Long = 0L
    open val instantLinkLoading: Boolean = false
    open val supportedTypes: Set<TvType> = setOf(TvType.Movie, TvType.TvSeries)
    open val vpnStatus: VPNStatus = VPNStatus.None
    open val providerType: ProviderType = ProviderType.MetaProvider
    open val mainPage: List<MainPageData> = emptyList()
    open var usesWebView: Boolean = false

    open suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null

    open suspend fun search(query: String): List<SearchResponse>? = emptyList()

    open suspend fun search(query: String, page: Int): SearchResponseList? =
        search(query)?.let { SearchResponseList(it, hasNext = false) }

    open suspend fun quickSearch(query: String): List<SearchResponse>? = null

    open suspend fun load(url: String): LoadResponse? = null

    open suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean = false

    fun fixUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return mainUrl
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (trimmed.startsWith("//")) return "https:$trimmed"
        return runCatching {
            URI(mainUrl.trimEnd('/') + "/").resolve(trimmed).toString()
        }.getOrElse {
            val base = mainUrl.trimEnd('/')
            if (trimmed.startsWith("/")) "$base$trimmed" else "$base/$trimmed"
        }
    }

    fun fixUrlNull(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return fixUrl(url)
    }

    fun newMovieSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.Movie,
        fix: Boolean = true,
        initializer: MovieSearchResponse.() -> Unit = {}
    ): MovieSearchResponse {
        val resolvedUrl = if (fix) fixUrl(url) else url
        return MovieSearchResponse(
            name = name,
            url = resolvedUrl,
            apiName = this.name,
            type = type
        ).apply(initializer)
    }

    fun newTvSeriesSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.TvSeries,
        fix: Boolean = true,
        initializer: TvSeriesSearchResponse.() -> Unit = {}
    ): TvSeriesSearchResponse {
        val resolvedUrl = if (fix) fixUrl(url) else url
        return TvSeriesSearchResponse(
            name = name,
            url = resolvedUrl,
            apiName = this.name,
            type = type
        ).apply(initializer)
    }

    fun newAnimeSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.Anime,
        fix: Boolean = true,
        initializer: AnimeSearchResponse.() -> Unit = {}
    ): AnimeSearchResponse {
        val resolvedUrl = if (fix) fixUrl(url) else url
        return AnimeSearchResponse(
            name = name,
            url = resolvedUrl,
            apiName = this.name,
            type = type
        ).apply(initializer)
    }

    fun newLiveSearchResponse(
        name: String,
        url: String,
        type: TvType = TvType.Live,
        fix: Boolean = true,
        initializer: LiveSearchResponse.() -> Unit = {}
    ): LiveSearchResponse {
        val resolvedUrl = if (fix) fixUrl(url) else url
        return LiveSearchResponse(
            name = name,
            url = resolvedUrl,
            apiName = this.name,
            type = type
        ).apply(initializer)
    }

    suspend fun newMovieLoadResponse(
        name: String,
        url: String,
        type: TvType = TvType.Movie,
        dataUrl: String?,
        initializer: suspend MovieLoadResponse.() -> Unit = {}
    ): MovieLoadResponse {
        val resolvedUrl = fixUrl(url)
        val resolvedData = dataUrl ?: resolvedUrl
        return MovieLoadResponse(
            name = name,
            url = resolvedUrl,
            apiName = this.name,
            type = type,
            dataUrl = resolvedData
        ).also { it.initializer() }
    }

    suspend fun newTvSeriesLoadResponse(
        name: String,
        url: String,
        type: TvType = TvType.TvSeries,
        episodes: List<Episode>,
        initializer: suspend TvSeriesLoadResponse.() -> Unit = {}
    ): TvSeriesLoadResponse {
        val resolvedUrl = fixUrl(url)
        return TvSeriesLoadResponse(
            name = name,
            url = resolvedUrl,
            apiName = this.name,
            type = type,
            episodes = episodes
        ).also { it.initializer() }
    }

    suspend fun newAnimeLoadResponse(
        name: String,
        url: String,
        type: TvType = TvType.Anime,
        comingSoon: Boolean = false,
        initializer: suspend AnimeLoadResponse.() -> Unit = {}
    ): AnimeLoadResponse {
        val resolvedUrl = fixUrl(url)
        return AnimeLoadResponse(
            name = name,
            url = resolvedUrl,
            apiName = this.name,
            type = type,
            comingSoon = comingSoon
        ).also { it.initializer() }
    }

    suspend fun newLiveStreamLoadResponse(
        name: String,
        url: String,
        dataUrl: String,
        initializer: suspend LiveStreamLoadResponse.() -> Unit = {}
    ): LiveStreamLoadResponse {
        val resolvedUrl = fixUrl(url)
        return LiveStreamLoadResponse(
            name = name,
            url = resolvedUrl,
            apiName = this.name,
            dataUrl = dataUrl
        ).also { it.initializer() }
    }

    suspend fun newEpisode(
        data: Any?,
        fix: Boolean = true,
        initializer: suspend Episode.() -> Unit = {}
    ): Episode {
        val raw = data?.toString().orEmpty()
        val resolved = if (fix && raw.isNotBlank() && !raw.startsWith("{") && !raw.startsWith("[")) {
            fixUrl(raw)
        } else {
            raw
        }
        return Episode(data = resolved).also { it.initializer() }
    }
}

data class MainPageRequest(
    val name: String,
    val data: String,
    val horizontalImages: Boolean = false
)

object APIHolder {
    val allApis: List<MainAPI>
        get() = CloudStreamProviderRegistry.allApis()

    val apis: List<MainAPI>
        get() = CloudStreamProviderRegistry.allApis()

    val unixTime: Long
        get() = System.currentTimeMillis() / 1000L

    val unixTimeMS: Long
        get() = System.currentTimeMillis()

    fun getApiFromNameNull(apiName: String?): MainAPI? =
        CloudStreamProviderRegistry.getApiByName(apiName)

    fun getApiFromUrlNull(url: String?): MainAPI? =
        CloudStreamProviderRegistry.getApiByUrl(url)

    fun getApiFromName(apiName: String): MainAPI =
        getApiFromNameNull(apiName)
            ?: throw NoSuchElementException("MainAPI not found: $apiName")

    fun String.capitalize(): String =
        replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}

fun base64Decode(string: String): String =
    String(base64DecodeArray(string), Charsets.UTF_8)

fun base64DecodeArray(string: String): ByteArray {
    val clean = string.trim()
        .replace('-', '+')
        .replace('_', '/')
    return Base64.decode(clean, Base64.DEFAULT)
}

fun base64Encode(array: ByteArray): String =
    Base64.encodeToString(array, Base64.NO_WRAP)

fun base64Encode(string: String): String =
    base64Encode(string.toByteArray(Charsets.UTF_8))

fun getBaseDomain(url: String): String =
    runCatching {
        val uri = URI(url)
        val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: "https"
        val host = uri.host ?: return@runCatching url
        "$scheme://$host"
    }.getOrDefault(url)

fun String.httpsify(): String =
    when {
        startsWith("//") -> "https:$this"
        else -> this
    }
