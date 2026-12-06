package com.cinandro.tv.data.remote

import com.cinandro.tv.domain.model.RepoConnectionTestResult
import com.cinandro.tv.plugin.api.PluginApiConstants
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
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
    val id: String = "",
    val name: String = "",
    val internalName: String = "",
    val description: String = "",
    val url: String = "",
    val iconUrl: String? = null,
    val language: String? = null,
    val languages: List<String> = emptyList(),
    val authors: List<String> = emptyList(),
    val author: String? = null,
    val tvTypes: List<String> = emptyList(),
    val status: Int = 1,
    val version: Int = 1,
    val apiVersion: Int = PluginApiConstants.CURRENT_API_VERSION,
    val fileSize: Long = 0L,
    val fileHash: String? = null,
    val sha256: String? = null,
    val mainUrl: String? = null,
    val sourceUrl: String? = null,
    val embedUrl: String? = null,
    val streamUrl: String? = null,
    val siteUrl: String? = null
)

data class ParsedCloudStreamPlugin(
    val id: String,
    val internalKey: String,
    val name: String,
    val version: Int,
    val apiVersion: Int,
    val description: String,
    val authors: List<String>,
    val iconUrl: String?,
    val languagesLabel: String,
    val tvTypesCsv: String,
    val pluginUrl: String,
    val fileSize: Long,
    val fileHash: String?,
    val derivedSiteUrl: String?,
    val statusCode: Int
)

data class FetchedCloudStreamRepo(
    val resolvedRepoUrl: String,
    val name: String,
    val description: String,
    val manifestVersion: Int,
    val pluginLists: List<String>,
    val plugins: List<ParsedCloudStreamPlugin>
)

/**
 * Fetches and parses CloudStream JSON repository manifests (`repo.json` & `plugins.json`),
 * enforces HTTPS-only security policy, supports connection diagnostics, and downloads
 * verified declarative JSON packages within strict size and timeout bounds.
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
            requestTimeoutMillis = PluginApiConstants.DEFAULT_DOWNLOAD_TIMEOUT_MS
            connectTimeoutMillis = 10_000
        }
    }

    suspend fun testConnection(
        rawInput: String,
        enforceHttps: Boolean = true
    ): RepoConnectionTestResult {
        val started = System.currentTimeMillis()
        val resolved = runCatching { resolveRepoInput(rawInput, enforceHttps) }
            .getOrElse { err ->
                return RepoConnectionTestResult(
                    success = false,
                    latencyMs = System.currentTimeMillis() - started,
                    resolvedUrl = rawInput.trim(),
                    errorMessage = err.message ?: "Geçersiz repository adresi."
                )
            }
        return fetchRepository(resolved, enforceHttps).fold(
            onSuccess = { fetched ->
                RepoConnectionTestResult(
                    success = true,
                    latencyMs = System.currentTimeMillis() - started,
                    resolvedUrl = fetched.resolvedRepoUrl,
                    repoName = fetched.name,
                    pluginCount = fetched.plugins.size
                )
            },
            onFailure = { err ->
                RepoConnectionTestResult(
                    success = false,
                    latencyMs = System.currentTimeMillis() - started,
                    resolvedUrl = resolved,
                    errorMessage = err.message ?: "Repository bağlantısı kurulamadı."
                )
            }
        )
    }

    suspend fun fetchRepository(
        rawInput: String,
        enforceHttps: Boolean = true
    ): Result<FetchedCloudStreamRepo> = runCatching {
        val resolvedRepoUrl = resolveRepoInput(rawInput, enforceHttps)
        val rawBody = fetchText(resolvedRepoUrl, enforceHttps = enforceHttps)
        val trimmed = rawBody.trim().removePrefix("\uFEFF")
        require(trimmed.isNotEmpty()) { "Repo adresi boş yanıt döndürdü." }

        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrElse {
            throw IllegalStateException("Geçersiz repo JSON formatı. Doğru bir CloudStream repo URL'si veya kısa kodu girin.")
        }

        when (element) {
            is JsonArray -> {
                val plugins = parsePluginArray(trimmed, resolvedRepoUrl, enforceHttps)
                val fallbackName = deriveRepoNameFromUrl(resolvedRepoUrl)
                FetchedCloudStreamRepo(
                    resolvedRepoUrl = resolvedRepoUrl,
                    name = fallbackName,
                    description = "${plugins.size} eklenti içeren doğrudan katalog listesi",
                    manifestVersion = 1,
                    pluginLists = listOf(resolvedRepoUrl),
                    plugins = plugins
                )
            }
            is JsonObject -> {
                val manifest = json.decodeFromString<CloudStreamRepoManifestDto>(trimmed)
                val listUrls = manifest.pluginLists
                    .map { resolveRelativeUrl(resolvedRepoUrl, it) }
                    .filter { it.isNotBlank() }
                    .onEach { validateUrlScheme(it, enforceHttps) }
                    .distinct()
                require(listUrls.isNotEmpty()) {
                    "Repo manifesti içinde hiç eklenti listesi (pluginLists) bulunamadı."
                }
                val fetchedLists = coroutineScope {
                    listUrls.map { listUrl ->
                        async {
                            runCatching {
                                val listBody = fetchText(listUrl, enforceHttps = enforceHttps)
                                    .trim()
                                    .removePrefix("\uFEFF")
                                parsePluginArray(listBody, listUrl, enforceHttps)
                            }.getOrDefault(emptyList())
                        }
                    }.awaitAll()
                }
                val mergedPlugins = fetchedLists
                    .flatten()
                    .distinctBy { it.id.lowercase() }
                require(mergedPlugins.isNotEmpty()) {
                    "Repo listesindeki eklentiler okunamadı veya liste boş."
                }
                FetchedCloudStreamRepo(
                    resolvedRepoUrl = resolvedRepoUrl,
                    name = manifest.name.trim().ifBlank { deriveRepoNameFromUrl(resolvedRepoUrl) },
                    description = manifest.description.trim(),
                    manifestVersion = manifest.manifestVersion.coerceAtLeast(1),
                    pluginLists = listUrls,
                    plugins = mergedPlugins
                )
            }
            else -> throw IllegalStateException("Desteklenmeyen repo JSON yapısı.")
        }
    }

    suspend fun downloadVerifiedPackageBytes(
        url: String,
        maxBytes: Long = PluginApiConstants.MAX_PLUGIN_PACKAGE_BYTES,
        timeoutMs: Long = PluginApiConstants.DEFAULT_DOWNLOAD_TIMEOUT_MS,
        enforceHttps: Boolean = true
    ): ByteArray = withTimeout(timeoutMs) {
        val normalizedUrl = normalizeGitHubRawUrl(url.trim())
        validateUrlScheme(normalizedUrl, enforceHttps)
        val response = fetchClient.get(normalizedUrl) {
            header(HttpHeaders.UserAgent, "CinandroTV/1.0")
            header(HttpHeaders.Accept, "application/json, text/plain, */*")
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Paket sunucusu HTTP ${response.status.value} döndürdü.")
        }
        val finalUrl = response.call.request.url.toString()
        validateUrlScheme(finalUrl, enforceHttps)

        val declaredLength = response.contentLength()
        if (declaredLength != null && declaredLength > maxBytes) {
            throw IllegalStateException(
                "Eklenti paketi izin verilen maksimum boyutu (${maxBytes / 1024} KB) aşıyor."
            )
        }

        val channel = response.bodyAsChannel()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var totalRead = 0L
        while (!channel.isClosedForRead) {
            val read = channel.readAvailable(buffer, 0, buffer.size)
            if (read <= 0) break
            totalRead += read
            if (totalRead > maxBytes) {
                throw IllegalStateException(
                    "İndirilen paket boyutu güvenlik sınırını (${maxBytes / 1024} KB) aştığı için durduruldu."
                )
            }
            out.write(buffer, 0, read)
        }
        out.toByteArray()
    }

    suspend fun resolveRepoInput(rawInput: String, enforceHttps: Boolean = true): String {
        val cleaned = rawInput.trim()
        require(cleaned.isNotBlank()) { "Repo URL veya kısa kod boş bırakılamaz." }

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
            val normalized = normalizeGitHubRawUrl(normalizedScheme)
            validateUrlScheme(normalized, enforceHttps)
            return normalized
        }

        val safeCode = normalizedScheme.trim().trimStart('/')
        val resolvedRedirect = resolveCuttlyShortCode(safeCode)
            ?: throw IllegalStateException(
                "\"$safeCode\" kısa kodu çözümlenemedi. Kısa kodu kontrol edin veya doğrudan https:// repo.json URL'sini yapıştırın."
            )
        val normalized = normalizeGitHubRawUrl(resolvedRedirect)
        validateUrlScheme(normalized, enforceHttps)
        return normalized
    }

    fun validateUrlScheme(url: String, enforceHttps: Boolean = true) {
        val uri = runCatching { URI(url.trim()) }.getOrNull()
            ?: throw IllegalArgumentException("Geçersiz URL formatı: $url")
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (enforceHttps) {
            require(scheme == "https") {
                "Güvenlik politikası gereği yalnızca HTTPS bağlantılara izin verilir ($url)."
            }
        } else {
            require(scheme == "https" || scheme == "http") {
                "Desteklenmeyen bağlantı protokolü: $scheme"
            }
        }
        require(!uri.host.isNullOrBlank()) { "URL içinde geçerli bir alan adı yok: $url" }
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

    private suspend fun fetchText(
        url: String,
        maxBytes: Long = PluginApiConstants.MAX_PLUGIN_PACKAGE_BYTES,
        enforceHttps: Boolean = true
    ): String {
        val bytes = downloadVerifiedPackageBytes(
            url = url,
            maxBytes = maxBytes,
            timeoutMs = PluginApiConstants.DEFAULT_DOWNLOAD_TIMEOUT_MS,
            enforceHttps = enforceHttps
        )
        return bytes.toString(StandardCharsets.UTF_8)
    }

    private fun parsePluginArray(
        rawJson: String,
        listUrl: String,
        enforceHttps: Boolean
    ): List<ParsedCloudStreamPlugin> {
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

            val mergedAuthors = (dto.authors + listOfNotNull(dto.author))
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()

            val resolvedPluginUrl = resolveRelativeUrl(listUrl, dto.url.trim())
            val resolvedIconUrl = dto.iconUrl?.trim()?.takeIf { it.isNotBlank() }?.let { rawIcon ->
                val sized = rawIcon.replace("%size%", "64")
                if (enforceHttps && sized.startsWith("http://", ignoreCase = true)) {
                    "https://" + sized.removePrefix("http://").removePrefix("HTTP://")
                } else {
                    sized
                }
            }

            val derivedSite = derivePlayableOrSiteUrl(dto, resolvedPluginUrl, resolvedIconUrl, enforceHttps)
            val internalKey = dto.internalName.trim().ifBlank { displayName }
            val stableId = dto.id.trim().ifBlank {
                internalKey.lowercase().replace(Regex("[^a-z0-9._-]"), "_")
            }
            val resolvedHash = dto.fileHash?.trim()?.takeIf { it.isNotBlank() }
                ?: dto.sha256?.trim()?.takeIf { it.isNotBlank() }

            ParsedCloudStreamPlugin(
                id = stableId,
                internalKey = internalKey,
                name = displayName,
                version = dto.version.coerceAtLeast(1),
                apiVersion = dto.apiVersion.coerceAtLeast(1),
                description = dto.description.trim(),
                authors = mergedAuthors,
                iconUrl = resolvedIconUrl,
                languagesLabel = langs,
                tvTypesCsv = dto.tvTypes.map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(","),
                pluginUrl = resolvedPluginUrl,
                fileSize = dto.fileSize.coerceAtLeast(0L),
                fileHash = resolvedHash,
                derivedSiteUrl = derivedSite,
                statusCode = dto.status
            )
        }
    }

    private fun derivePlayableOrSiteUrl(
        dto: CloudStreamPluginDto,
        resolvedPluginUrl: String,
        resolvedIconUrl: String?,
        enforceHttps: Boolean
    ): String? {
        val explicit = listOf(dto.streamUrl, dto.embedUrl, dto.sourceUrl, dto.mainUrl, dto.siteUrl)
            .firstOrNull { !it.isNullOrBlank() }
            ?.trim()
        if (!explicit.isNullOrBlank()) {
            if (explicit.startsWith("https://", ignoreCase = true)) return explicit
            if (!enforceHttps && explicit.startsWith("http://", ignoreCase = true)) return explicit
        }

        if (resolvedPluginUrl.startsWith("https://", ignoreCase = true) ||
            (!enforceHttps && resolvedPluginUrl.startsWith("http://", ignoreCase = true))
        ) {
            val lower = resolvedPluginUrl.lowercase().substringBefore('?')
            val isBinaryOrPackage = lower.endsWith(".cs3") ||
                lower.endsWith(".jar") ||
                lower.endsWith(".dex") ||
                lower.endsWith(".apk") ||
                lower.endsWith(".zip")
            if (!isBinaryOrPackage) {
                return resolvedPluginUrl
            }
        }

        if (!resolvedIconUrl.isNullOrBlank()) {
            val domainParam = extractQueryParam(resolvedIconUrl, "domain")
                ?: extractQueryParam(resolvedIconUrl, "url")
            if (!domainParam.isNullOrBlank()) {
                val normalized = domainParam.trim().trimEnd('/')
                return when {
                    normalized.startsWith("https://", ignoreCase = true) -> normalized
                    normalized.startsWith("http://", ignoreCase = true) -> {
                        if (enforceHttps) "https://${normalized.substringAfter("://")}" else normalized
                    }
                    else -> "https://$normalized"
                }
            }
        }

        val urlRegex = Regex("""https://[^\s)\]"']+""")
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
