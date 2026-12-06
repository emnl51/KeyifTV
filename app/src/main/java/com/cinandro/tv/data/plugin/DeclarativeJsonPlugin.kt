package com.cinandro.tv.data.plugin

import com.cinandro.tv.domain.model.GenreEntry
import com.cinandro.tv.domain.model.MediaFullDetail
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaStreamSource
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.player.EmbedPlayerCatalog
import com.cinandro.tv.plugin.api.Category
import com.cinandro.tv.plugin.api.ContentDetails
import com.cinandro.tv.plugin.api.ContentItem
import com.cinandro.tv.plugin.api.ContentSourcePlugin
import com.cinandro.tv.plugin.api.DeclarativeEndpointConfig
import com.cinandro.tv.plugin.api.PluginApiConstants
import com.cinandro.tv.plugin.api.PluginManifest
import com.cinandro.tv.plugin.api.StreamResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

/**
 * Safe runtime interpreter for verified HTTPS declarative JSON plugin packages.
 * Never loads or executes external bytecode (`.dex`, `.jar`, `.so`).
 */
class DeclarativeJsonPlugin(
    private val manifest: PluginManifest,
    private val httpsOnly: Boolean = true,
    private val requestTimeoutMs: Long = PluginApiConstants.DEFAULT_REQUEST_TIMEOUT_MS
) : ContentSourcePlugin {

    override val id: String = manifest.id.ifBlank {
        manifest.name.lowercase().replace(Regex("[^a-z0-9._-]"), "_")
    }
    override val name: String = manifest.name
    override val version: Int = manifest.version.coerceAtLeast(1)
    override val apiVersion: Int = manifest.apiVersion
    override val language: String = manifest.language.ifBlank { "GENEL" }
    override val description: String = manifest.description
    override val authors: List<String> = manifest.authors
    override val isBundled: Boolean = false

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val client = HttpClient(OkHttp) {
        followRedirects = true
        install(HttpTimeout) {
            requestTimeoutMillis = requestTimeoutMs
            connectTimeoutMillis = (requestTimeoutMs / 2L).coerceAtLeast(4_000L)
        }
    }

    private val config: DeclarativeEndpointConfig
        get() = manifest.declarative ?: DeclarativeEndpointConfig()

    override suspend fun search(query: String): List<ContentItem> {
        val q = query.trim()
        val staticMatches = filterItems(config.staticItems, q)
        val searchTemplate = config.searchEndpointTemplate?.trim().orEmpty()
        val catalogUrl = config.catalogJsonUrl?.trim().orEmpty()

        val remoteItems = when {
            searchTemplate.isNotBlank() && q.isNotBlank() -> {
                val encoded = URLEncoder.encode(q, StandardCharsets.UTF_8.name()).replace("+", "%20")
                val url = searchTemplate
                    .replace("{query}", encoded)
                    .replace("{title}", encoded)
                fetchItemsFromJsonUrl(url)
            }
            catalogUrl.isNotBlank() -> {
                filterItems(fetchItemsFromJsonUrl(catalogUrl), q)
            }
            else -> emptyList()
        }

        return (remoteItems + staticMatches)
            .distinctBy { it.mediaKey }
            .map { item ->
                item.copy(
                    sourcePluginId = id,
                    sourcePluginName = name,
                    sourceDetailUrl = item.sourceDetailUrl ?: "plugin://$id/${item.mediaType.apiValue}/${item.id}"
                )
            }
    }

    override suspend fun getCategories(): List<Category> {
        return config.categories.ifEmpty {
            listOf(
                GenreEntry(28, "Aksiyon"),
                GenreEntry(18, "Dram"),
                GenreEntry(35, "Komedi"),
                GenreEntry(878, "Bilim Kurgu")
            )
        }
    }

    override suspend fun getDetails(url: String): ContentDetails {
        val allStatic = config.staticItems
        val matched = allStatic.firstOrNull {
            it.sourceDetailUrl == url || "plugin://$id/${it.mediaType.apiValue}/${it.id}" == url
        }
        if (matched != null) {
            return MediaFullDetail(media = matched, credits = emptyList())
        }
        val cleanUrl = url.trim()
        if (cleanUrl.startsWith("https://", ignoreCase = true) ||
            (!httpsOnly && cleanUrl.startsWith("http://", ignoreCase = true))
        ) {
            val detailBody = fetchTextSafely(cleanUrl)
            val parsed = runCatching { json.decodeFromString<MediaFullDetail>(detailBody) }.getOrNull()
            if (parsed != null) return parsed
            val singleItem = runCatching { json.decodeFromString<MediaItem>(detailBody) }.getOrNull()
            if (singleItem != null) {
                return MediaFullDetail(
                    media = singleItem.copy(sourcePluginId = id, sourcePluginName = name),
                    credits = emptyList()
                )
            }
        }
        throw IllegalStateException("$name eklentisinden içerik detayı alınamadı.")
    }

    override suspend fun getStreams(url: String): List<StreamResult> {
        val staticMatch = config.staticItems.firstOrNull {
            it.sourceDetailUrl == url || "plugin://$id/${it.mediaType.apiValue}/${it.id}" == url
        }
        if (staticMatch != null && staticMatch.streamSources.isNotEmpty()) {
            return staticMatch.streamSources.map {
                it.copy(
                    pluginId = id,
                    pluginName = name,
                    isDirectStream = it.isDirectStream || EmbedPlayerCatalog.isDirectStreamUrl(it.url)
                )
            }
        }
        return resolveTemplates(
            mediaId = 0,
            mediaType = MediaType.MOVIE,
            title = "",
            season = 1,
            episode = 1,
            overrideUrl = url
        )
    }

    override suspend fun getStreamsForMedia(
        mediaId: Int,
        mediaType: MediaType,
        title: String,
        season: Int,
        episode: Int
    ): List<StreamResult> {
        val staticMatch = config.staticItems.firstOrNull { item ->
            item.id == mediaId ||
                (title.isNotBlank() && item.title.equals(title.trim(), ignoreCase = true))
        }
        if (staticMatch != null && staticMatch.streamSources.isNotEmpty()) {
            return staticMatch.streamSources.map {
                it.copy(
                    pluginId = id,
                    pluginName = name,
                    isDirectStream = it.isDirectStream || EmbedPlayerCatalog.isDirectStreamUrl(it.url)
                )
            }
        }
        return resolveTemplates(
            mediaId = mediaId,
            mediaType = mediaType,
            title = title,
            season = season,
            episode = episode,
            overrideUrl = null
        )
    }

    private fun resolveTemplates(
        mediaId: Int,
        mediaType: MediaType,
        title: String,
        season: Int,
        episode: Int,
        overrideUrl: String?
    ): List<StreamResult> {
        val templates = config.streamTemplates
        if (templates.isNotEmpty()) {
            return templates
                .filter { tmpl ->
                    tmpl.mediaType.equals("all", ignoreCase = true) ||
                        tmpl.mediaType.equals(mediaType.apiValue, ignoreCase = true)
                }
                .mapIndexedNotNull { idx, tmpl ->
                    val rawResolved = EmbedPlayerCatalog.resolveTemplateUrl(
                        template = tmpl.urlTemplate,
                        id = mediaId,
                        mediaType = mediaType,
                        title = title,
                        season = season,
                        episode = episode
                    ).let { candidate ->
                        if (!overrideUrl.isNullOrBlank()) candidate.replace("{url}", overrideUrl) else candidate
                    }
                    if (!isAllowedUrl(rawResolved)) return@mapIndexedNotNull null
                    val mergedHeaders = config.headers + tmpl.headers
                    val direct = tmpl.isDirectStream || EmbedPlayerCatalog.isDirectStreamUrl(rawResolved)
                    MediaStreamSource(
                        id = "${id}_stream_$idx",
                        label = "$name · ${tmpl.label}",
                        qualityLabel = tmpl.qualityLabel,
                        url = rawResolved,
                        headers = mergedHeaders,
                        cookies = tmpl.cookies,
                        subtitles = tmpl.subtitles.filter { isAllowedUrl(it.url) },
                        drmConfig = tmpl.drmConfig?.takeIf { isAllowedUrl(it.licenseUrl) },
                        isDirectStream = direct,
                        pluginId = id,
                        pluginName = name
                    )
                }
        }

        val fallbackBase = manifest.baseUrl.trim().trimEnd('/')
        if (fallbackBase.isNotBlank() && isAllowedUrl(fallbackBase) && title.isNotBlank()) {
            val encodedTitle = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.name()).replace("+", "%20")
            val resolved = if (fallbackBase.contains("{")) {
                EmbedPlayerCatalog.resolveTemplateUrl(
                    template = fallbackBase,
                    id = mediaId,
                    mediaType = mediaType,
                    title = title,
                    season = season,
                    episode = episode
                )
            } else {
                "$fallbackBase/?s=$encodedTitle"
            }
            return listOf(
                MediaStreamSource(
                    id = "${id}_web_bridge",
                    label = name,
                    qualityLabel = "Web",
                    url = resolved,
                    headers = config.headers,
                    isDirectStream = EmbedPlayerCatalog.isDirectStreamUrl(resolved),
                    pluginId = id,
                    pluginName = name
                )
            )
        }
        return emptyList()
    }

    private suspend fun fetchItemsFromJsonUrl(url: String): List<MediaItem> {
        if (!isAllowedUrl(url)) return emptyList()
        val body = fetchTextSafely(url)
        return runCatching { json.decodeFromString<List<MediaItem>>(body) }
            .getOrDefault(emptyList())
    }

    private suspend fun fetchTextSafely(url: String): String = withTimeout(requestTimeoutMs) {
        require(isAllowedUrl(url)) { "Güvenlik nedeniyle yalnızca HTTPS isteklerine izin verilir: $url" }
        val response = client.get(url) {
            header(HttpHeaders.UserAgent, "CinandroTV/1.0")
            config.headers.forEach { (k, v) -> header(k, v) }
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("$name HTTP ${response.status.value} döndürdü.")
        }
        response.bodyAsText()
    }

    private fun filterItems(items: List<MediaItem>, query: String): List<MediaItem> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return items
        return items.filter {
            it.title.lowercase().contains(q) ||
                it.originalTitle.lowercase().contains(q) ||
                it.overview.lowercase().contains(q)
        }
    }

    private fun isAllowedUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase().orEmpty()
        return if (httpsOnly) {
            scheme == "https" && !uri.host.isNullOrBlank()
        } else {
            (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
        }
    }
}
