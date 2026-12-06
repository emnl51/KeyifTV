package com.cinandro.tv.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

@Serializable
private data class CloudStreamRepoManifestDto(
    val name: String = "",
    val description: String = "",
    val manifestVersion: Int = 1,
    val pluginLists: List<String> = emptyList()
)

@Serializable
private data class CloudStreamPluginDto(
    val name: String = "",
    val internalName: String = "",
    val description: String = "",
    val url: String = "",
    val iconUrl: String? = null,
    val language: String? = null,
    val languages: List<String> = emptyList(),
    val tvTypes: List<String> = emptyList(),
    val status: Int = 1,
    val version: Int = 1,
    val mainUrl: String? = null,
    val sourceUrl: String? = null,
    val embedUrl: String? = null,
    val streamUrl: String? = null,
    val siteUrl: String? = null
)

data class ParsedCloudStreamPlugin(
    val internalKey: String,
    val name: String,
    val description: String,
    val iconUrl: String?,
    val languagesLabel: String,
    val tvTypesCsv: String,
    val pluginUrl: String,
    val derivedSiteUrl: String?,
    val statusCode: Int
)

data class FetchedCloudStreamRepo(
    val resolvedRepoUrl: String,
    val name: String,
    val description: String,
    val plugins: List<ParsedCloudStreamPlugin>
)

/**
 * Fetches and parses CloudStream JSON repository manifests (`repo.json` & `plugins.json`)
 * and resolves CloudStream shortcodes (via HTTP redirect Location header) without executing
 * external `.cs3`/`.dex` binaries.
 */
class CloudStreamRepoClient {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val noRedirectClient = HttpClient(OkHttp) {
        followRedirects = false
        install(HttpTimeout) {
            requestTimeoutMillis = 12_000
            connectTimeoutMillis = 8_000
        }
    }

    private val fetchClient = HttpClient(OkHttp) {
        followRedirects = true
        install(HttpTimeout) {
            requestTimeoutMillis = 18_000
            connectTimeoutMillis = 10_000
        }
    }

    suspend fun fetchRepository(rawInput: String): Result<FetchedCloudStreamRepo> = runCatching {
        val resolvedRepoUrl = resolveRepoInput(rawInput)
        val rawBody = fetchText(resolvedRepoUrl)
        val trimmed = rawBody.trim().removePrefix("\uFEFF")
        require(trimmed.isNotEmpty()) { "Repo adresi boş yanıt döndürdü." }

        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrElse {
            throw IllegalStateException("Geçersiz repo JSON formatı. Doğru bir CloudStream repo URL'si veya kısa kodu girin.")
        }

        when (element) {
            is JsonArray -> {
                val plugins = parsePluginArray(trimmed, resolvedRepoUrl)
                val fallbackName = deriveRepoNameFromUrl(resolvedRepoUrl)
                FetchedCloudStreamRepo(
                    resolvedRepoUrl = resolvedRepoUrl,
                    name = fallbackName,
                    description = "${plugins.size} kaynak içeren doğrudan eklenti listesi",
                    plugins = plugins
                )
            }
            is JsonObject -> {
                val manifest = json.decodeFromString<CloudStreamRepoManifestDto>(trimmed)
                val listUrls = manifest.pluginLists
                    .map { resolveRelativeUrl(resolvedRepoUrl, it) }
                    .filter { it.isNotBlank() }
                    .distinct()
                require(listUrls.isNotEmpty()) {
                    "Repo manifesti içinde hiç kaynak listesi (pluginLists) bulunamadı."
                }
                val fetchedLists = coroutineScope {
                    listUrls.map { listUrl ->
                        async {
                            runCatching {
                                val listBody = fetchText(listUrl).trim().removePrefix("\uFEFF")
                                parsePluginArray(listBody, listUrl)
                            }.getOrDefault(emptyList())
                        }
                    }.awaitAll()
                }
                val mergedPlugins = fetchedLists
                    .flatten()
                    .distinctBy { it.internalKey.lowercase() }
                require(mergedPlugins.isNotEmpty()) {
                    "Repo listesindeki kaynaklar okunamadı veya liste boş."
                }
                FetchedCloudStreamRepo(
                    resolvedRepoUrl = resolvedRepoUrl,
                    name = manifest.name.trim().ifBlank { deriveRepoNameFromUrl(resolvedRepoUrl) },
                    description = manifest.description.trim(),
                    plugins = mergedPlugins
                )
            }
            else -> throw IllegalStateException("Desteklenmeyen repo JSON yapısı.")
        }
    }

    suspend fun resolveRepoInput(rawInput: String): String {
        val cleaned = rawInput.trim()
        require(cleaned.isNotBlank()) { "Repo URL veya kısa kod boş bırakılamaz." }

        // Handle cloudstreamrepo:// and https://cs.repo/?... schemes
        val normalizedScheme = when {
            cleaned.startsWith("cloudstreamrepo://", ignoreCase = true) -> {
                val tail = cleaned.substringAfter("://").trimStart('/')
                if (tail.startsWith("http://", ignoreCase = true) || tail.startsWith("https://", ignoreCase = true)) {
                    tail
                } else {
                    "https://$tail"
                }
            }
            cleaned.startsWith("https://cs.repo/", ignoreCase = true) ||
                cleaned.startsWith("http://cs.repo/", ignoreCase = true) -> {
                val queryPart = cleaned.substringAfter("cs.repo/").trimStart('?', '/')
                if (queryPart.startsWith("http://", ignoreCase = true) || queryPart.startsWith("https://", ignoreCase = true)) {
                    queryPart
                } else {
                    "https://$queryPart"
                }
            }
            else -> cleaned
        }

        if (normalizedScheme.startsWith("http://", ignoreCase = true) ||
            normalizedScheme.startsWith("https://", ignoreCase = true)
        ) {
            return normalizeGitHubRawUrl(normalizedScheme)
        }

        // Otherwise treat as CloudStream short code (e.g., cutt.ly/<shortCode>)
        val safeCode = normalizedScheme.trim().trimStart('/')
        val resolvedRedirect = resolveCuttlyShortCode(safeCode)
            ?: throw IllegalStateException(
                "\"$safeCode\" kısa kodu çözümlenemedi. Kısa kodu kontrol edin veya doğrudan repo.json URL'sini yapıştırın."
            )
        return normalizeGitHubRawUrl(resolvedRedirect)
    }

    private suspend fun resolveCuttlyShortCode(shortCode: String): String? {
        val candidateUrl = "https://cutt.ly/$shortCode"
        return runCatching {
            val response = noRedirectClient.get(candidateUrl) {
                header(HttpHeaders.UserAgent, "CloudStream-Cinandro/1.0")
            }
            val location = response.headers[HttpHeaders.Location]?.trim()
            if (location.isNullOrBlank() ||
                location.startsWith("https://cutt.ly/404", ignoreCase = true) ||
                location.startsWith("http://cutt.ly/404", ignoreCase = true) ||
                location.trimEnd('/') == "https://cutt.ly" ||
                location.trimEnd('/') == "http://cutt.ly"
            ) {
                null
            } else {
                location
            }
        }.getOrNull()
    }

    private suspend fun fetchText(url: String): String {
        val response = fetchClient.get(url) {
            header(HttpHeaders.UserAgent, "CinandroTV/1.0")
            header(HttpHeaders.Accept, "application/json, text/plain, */*")
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Repo sunucusu hata döndürdü (HTTP ${response.status.value}).")
        }
        return response.bodyAsText()
    }

    private fun parsePluginArray(rawJson: String, listUrl: String): List<ParsedCloudStreamPlugin> {
        val dtos = json.decodeFromString<List<CloudStreamPluginDto>>(rawJson)
        return dtos.mapNotNull { dto ->
            val displayName = dto.name.trim().ifBlank { dto.internalName.trim() }
            if (displayName.isBlank()) return@mapNotNull null

            val langs = (dto.languages + listOfNotNull(dto.language))
                .map { it.trim().uppercase() }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")
                .ifBlank { "GENEL" }

            val resolvedPluginUrl = resolveRelativeUrl(listUrl, dto.url.trim())
            val resolvedIconUrl = dto.iconUrl?.trim()?.takeIf { it.isNotBlank() }?.let { rawIcon ->
                rawIcon.replace("%size%", "64")
            }

            val derivedSite = derivePlayableOrSiteUrl(dto, resolvedPluginUrl, resolvedIconUrl)
            val internalKey = dto.internalName.trim().ifBlank { displayName }

            ParsedCloudStreamPlugin(
                internalKey = internalKey,
                name = displayName,
                description = dto.description.trim(),
                iconUrl = resolvedIconUrl,
                languagesLabel = langs,
                tvTypesCsv = dto.tvTypes.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(","),
                pluginUrl = resolvedPluginUrl,
                derivedSiteUrl = derivedSite,
                statusCode = dto.status
            )
        }
    }

    private fun derivePlayableOrSiteUrl(
        dto: CloudStreamPluginDto,
        resolvedPluginUrl: String,
        resolvedIconUrl: String?
    ): String? {
        // 1. Explicit web/embed/stream fields if present in custom or extended manifests
        val explicit = listOf(dto.streamUrl, dto.embedUrl, dto.sourceUrl, dto.mainUrl, dto.siteUrl)
            .firstOrNull { !it.isNullOrBlank() }
            ?.trim()
        if (!explicit.isNullOrBlank() && (explicit.startsWith("http://") || explicit.startsWith("https://"))) {
            return explicit
        }

        // 2. If plugin's url itself is a web/embed/stream URL (not a compiled .cs3/.jar/.dex/.zip)
        if (resolvedPluginUrl.startsWith("http://") || resolvedPluginUrl.startsWith("https://")) {
            val lower = resolvedPluginUrl.lowercase().substringBefore('?')
            val isBinaryPlugin = lower.endsWith(".cs3") ||
                lower.endsWith(".jar") ||
                lower.endsWith(".dex") ||
                lower.endsWith(".apk") ||
                lower.endsWith(".zip")
            if (!isBinaryPlugin) {
                return resolvedPluginUrl
            }
        }

        // 3. Extract site domain from Google S2 favicon URLs (very common in CloudStream plugins.json)
        if (!resolvedIconUrl.isNullOrBlank()) {
            val domainParam = extractQueryParam(resolvedIconUrl, "domain")
                ?: extractQueryParam(resolvedIconUrl, "url")
            if (!domainParam.isNullOrBlank()) {
                val normalized = domainParam.trim().trimEnd('/')
                return if (normalized.startsWith("http://") || normalized.startsWith("https://")) {
                    normalized
                } else {
                    "https://$normalized"
                }
            }
        }

        // 4. Extract explicit URL from description text if present
        val urlRegex = Regex("""https?://[^\s)\]"']+""")
        val descMatch = urlRegex.find(dto.description)?.value?.trimEnd('.', ',', ';')
        if (!descMatch.isNullOrBlank()) {
            return descMatch
        }

        return null
    }

    private fun extractQueryParam(rawUrl: String, key: String): String? {
        return runCatching {
            val query = URI(rawUrl).rawQuery ?: return null
            query.split("&")
                .mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) null
                    else {
                        val k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name())
                        val v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
                        k to v
                    }
                }
                .firstOrNull { it.first.equals(key, ignoreCase = true) }
                ?.second
        }.getOrNull()
    }

    private fun normalizeGitHubRawUrl(url: String): String {
        val trimmed = url.trim()
        val ghBlob = Regex("""^https?://github\.com/([^/]+)/([^/]+)/blob/(.+)$""")
        val match = ghBlob.matchEntire(trimmed) ?: return trimmed
        val (owner, repo, path) = match.destructured
        return "https://raw.githubusercontent.com/$owner/$repo/$path"
    }

    private fun resolveRelativeUrl(baseUrl: String, target: String): String {
        val t = target.trim()
        if (t.isBlank()) return ""
        if (t.startsWith("http://", ignoreCase = true) || t.startsWith("https://", ignoreCase = true)) {
            return normalizeGitHubRawUrl(t)
        }
        return runCatching {
            normalizeGitHubRawUrl(URI(baseUrl).resolve(t).toString())
        }.getOrDefault(t)
    }

    private fun deriveRepoNameFromUrl(url: String): String {
        return runCatching {
            val uri = URI(url)
            val segments = uri.path.orEmpty().split("/").filter { it.isNotBlank() }
            segments.firstOrNull { !it.endsWith(".json", ignoreCase = true) }
                ?: uri.host
                ?: "CloudStream Repo"
        }.getOrDefault("CloudStream Repo")
    }
}
