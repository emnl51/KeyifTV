package com.keyif.tv.cloudstream

import java.io.IOException
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

data class PluginListFetchOutcome(
    val listUrl: String,
    val plugins: List<CloudStreamPluginMetadata>,
    val errorMessage: String? = null
)

data class RepoSyncResult(
    val repoUrl: String,
    val manifest: CloudStreamRepoManifest,
    val listOutcomes: List<PluginListFetchOutcome>,
    val aggregatedPlugins: List<CloudStreamPluginMetadata>
) {
    val errors: List<String>
        get() = listOutcomes.mapNotNull { outcome ->
            outcome.errorMessage?.let { "${outcome.listUrl}: $it" }
        }
}

/**
 * Fetches and validates CloudStream `repo.json` and `plugins.json` documents over HTTPS,
 * and resolves short codes via built-in presets or standard `cutt.ly` HTTPS redirects.
 */
class RepositoryManifestClient(
    private val okHttpClient: OkHttpClient = CloudStreamRuntimeHost.okHttpClient,
    private val hostApiVersion: Int = CloudStreamRuntimeHost.HOST_API_VERSION,
    private val shortCodePresets: List<CloudStreamShortCodePreset> = emptyList(),
    private val shortLinkBaseUrl: String = DEFAULT_SHORT_LINK_BASE_URL
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    fun getShortCodePresets(): List<CloudStreamShortCodePreset> = shortCodePresets

    fun looksLikeShortCode(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        return trimmed.isNotEmpty() && !trimmed.contains("://")
    }

    suspend fun resolveRepositoryInput(rawInput: String): Result<ResolvedRepoInput> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = rawInput.trim()
                require(trimmed.isNotEmpty()) {
                    "Lütfen bir HTTPS repo.json adresi veya kısa kod girin"
                }

                if (trimmed.contains("://")) {
                    val normalizedUrl = normalizeHttpsUrl(trimmed)
                    val presetMatch = shortCodePresets.firstOrNull {
                        it.repoUrl.equals(normalizedUrl, ignoreCase = true)
                    }
                    return@runCatching ResolvedRepoInput(
                        resolvedUrl = normalizedUrl,
                        shortCode = presetMatch?.code,
                        matchedPresetLabel = presetMatch?.label
                    )
                }

                require(!trimmed.contains('/')) {
                    "Tam adres giriyorsanız https:// ile başlamalıdır; kısa kodlarda '/' kullanılamaz"
                }
                require(SHORT_CODE_REGEX.matches(trimmed)) {
                    "Geçersiz kısa kod biçimi. Yalnızca harf, rakam, '.', '_' veya '-' kullanın"
                }

                val preset = shortCodePresets.firstOrNull {
                    it.code.equals(trimmed, ignoreCase = true)
                }
                if (preset != null) {
                    val presetUrl = normalizeHttpsUrl(preset.repoUrl)
                    return@runCatching ResolvedRepoInput(
                        resolvedUrl = presetUrl,
                        shortCode = preset.code,
                        matchedPresetLabel = preset.label
                    )
                }

                val resolvedViaRedirect = resolveShortCodeViaRedirect(trimmed)
                ResolvedRepoInput(
                    resolvedUrl = resolvedViaRedirect,
                    shortCode = trimmed
                )
            }
        }

    suspend fun fetchRepositoryManifest(repoUrl: String): Result<CloudStreamRepoManifest> =
        withContext(Dispatchers.IO) {
            runCatching {
                val normalizedUrl = normalizeHttpsUrl(repoUrl)
                val bodyText = executeBoundedGet(normalizedUrl, MAX_MANIFEST_BYTES)
                val manifest = json.decodeFromString<CloudStreamRepoManifest>(bodyText)
                val cleanLists = manifest.pluginLists
                    .mapNotNull { resolveHttpsRelative(normalizedUrl, it) }
                    .distinct()
                require(cleanLists.isNotEmpty()) {
                    "repo.json içinde geçerli HTTPS pluginLists girdisi bulunamadı"
                }
                manifest.copy(
                    name = manifest.name.ifBlank { URI(normalizedUrl).host ?: "CloudStream Repo" },
                    pluginLists = cleanLists
                )
            }
        }

    suspend fun fetchPluginList(
        listUrl: String,
        repoBaseUrl: String
    ): PluginListFetchOutcome = withContext(Dispatchers.IO) {
        val resolvedListUrl = resolveHttpsRelative(repoBaseUrl, listUrl)
            ?: return@withContext PluginListFetchOutcome(
                listUrl = listUrl,
                plugins = emptyList(),
                errorMessage = "Yalnızca HTTPS eklenti listesi URL'leri desteklenir"
            )

        runCatching {
            val bodyText = executeBoundedGet(resolvedListUrl, MAX_PLUGIN_LIST_BYTES)
            val parsed = json.decodeFromString<List<CloudStreamPluginMetadata>>(bodyText)
            val normalizedPlugins = parsed.mapNotNull { item ->
                val resolvedPluginUrl = resolveHttpsRelative(resolvedListUrl, item.url) ?: return@mapNotNull null
                val cleanName = item.name.ifBlank { item.internalName }
                if (cleanName.isBlank()) return@mapNotNull null
                item.copy(
                    url = resolvedPluginUrl,
                    name = cleanName,
                    internalName = item.internalName.ifBlank { cleanName },
                    repositoryUrl = item.repositoryUrl?.takeIf { it.isNotBlank() } ?: repoBaseUrl
                )
            }
            PluginListFetchOutcome(
                listUrl = resolvedListUrl,
                plugins = normalizedPlugins
            )
        }.getOrElse { err ->
            PluginListFetchOutcome(
                listUrl = resolvedListUrl,
                plugins = emptyList(),
                errorMessage = err.message ?: "Eklenti listesi okunamadı"
            )
        }
    }

    suspend fun syncRepository(repoUrl: String): Result<RepoSyncResult> =
        runCatching {
            val normalizedRepoUrl = normalizeHttpsUrl(repoUrl)
            val manifest = fetchRepositoryManifest(normalizedRepoUrl).getOrThrow()
            val outcomes = manifest.pluginLists.map { listUrl ->
                fetchPluginList(listUrl = listUrl, repoBaseUrl = normalizedRepoUrl)
            }
            val merged = outcomes
                .flatMap { it.plugins }
                .distinctBy { it.effectiveId.lowercase() }
            if (merged.isEmpty() && outcomes.all { it.errorMessage != null }) {
                throw IOException(outcomes.firstNotNullOfOrNull { it.errorMessage } ?: "Hiçbir eklenti listesi indirilemedi")
            }
            RepoSyncResult(
                repoUrl = normalizedRepoUrl,
                manifest = manifest,
                listOutcomes = outcomes,
                aggregatedPlugins = merged
            )
        }

    fun isPluginApiCompatible(metadata: CloudStreamPluginMetadata): Boolean =
        metadata.apiVersion <= 0 || metadata.apiVersion <= hostApiVersion

    private fun resolveShortCodeViaRedirect(shortCode: String): String {
        val noRedirectClient = okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        var currentUrl = "${shortLinkBaseUrl.trimEnd('/')}/$shortCode"
        require(CloudStreamRuntimeHost.isSafeHttpsUrl(currentUrl)) {
            "Geçersiz kısa kod yönlendirme servisi adresi"
        }

        var redirected = false
        for (hop in 0 until MAX_REDIRECT_HOPS) {
            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "application/json, text/plain, */*")
                .get()
                .build()

            noRedirectClient.newCall(request).execute().use { response ->
                if (response.code in REDIRECT_STATUS_CODES) {
                    val location = response.header("Location")?.trim().orEmpty()
                    if (location.isBlank()) {
                        throw IOException("Kısa kod '$shortCode' için boş yönlendirme hedefi döndü")
                    }
                    val nextUrl = runCatching { URI(currentUrl).resolve(location).toString() }
                        .getOrNull()
                        ?: throw IOException("Kısa kod yönlendirme adresi çözümlenemedi")
                    require(CloudStreamRuntimeHost.isSafeHttpsUrl(nextUrl)) {
                        "Kısa kod güvensiz (HTTPS olmayan) bir adrese yönlendiriyor: $nextUrl"
                    }
                    currentUrl = nextUrl
                    redirected = true
                } else if (response.isSuccessful) {
                    if (redirected) {
                        return currentUrl
                    }
                    val contentType = response.header("Content-Type").orEmpty()
                    val bodyPreview = response.body?.string()?.trimStart().orEmpty()
                    val looksLikeJson = contentType.contains("json", ignoreCase = true) || bodyPreview.startsWith("{")
                    if (looksLikeJson) {
                        return currentUrl
                    }
                    throw IOException("Kısa kod '$shortCode' geçerli bir CloudStream deposuna yönlendirmedi")
                } else {
                    throw IOException("Kısa kod '$shortCode' çözümlenemedi (HTTP ${response.code})")
                }
            }
        }
        throw IOException("Kısa kod '$shortCode' çok fazla yönlendirme içeriyor")
    }

    private fun executeBoundedGet(url: String, maxBytes: Long): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val finalUrl = response.request.url.toString()
            require(CloudStreamRuntimeHost.isSafeHttpsUrl(finalUrl)) {
                "Yalnızca güvenli HTTPS depo yönlendirmeleri kabul edilir: $finalUrl"
            }
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IOException("Boş yanıt gövdesi")
            val contentLength = body.contentLength()
            if (contentLength > maxBytes) {
                throw IOException("JSON yanıt boyutu sınırı aştı ($contentLength bayt)")
            }
            body.byteStream().buffered().use { input ->
                val buffer = ByteArray(8 * 1024)
                val out = java.io.ByteArrayOutputStream()
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IOException("JSON yanıt boyutu $maxBytes bayt sınırını aştı")
                    }
                    out.write(buffer, 0, read)
                }
                return out.toByteArray().decodeToString()
            }
        }
    }

    companion object {
        const val DEFAULT_SHORT_LINK_BASE_URL = "https://cutt.ly"
        private const val MAX_MANIFEST_BYTES = 1L * 1024L * 1024L
        private const val MAX_PLUGIN_LIST_BYTES = 10L * 1024L * 1024L
        private const val MAX_REDIRECT_HOPS = 5
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        private val SHORT_CODE_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{1,63}$")

        fun normalizeHttpsUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            require(CloudStreamRuntimeHost.isSafeHttpsUrl(trimmed)) {
                "Yalnızca geçerli HTTPS depo adresleri kabul edilir"
            }
            return trimmed
        }

        fun resolveHttpsRelative(baseUrl: String, candidateUrl: String): String? {
            val cleanCandidate = candidateUrl.trim()
            if (cleanCandidate.isEmpty()) return null
            val resolved = runCatching {
                URI(baseUrl.trim()).resolve(cleanCandidate).toString()
            }.getOrNull() ?: return null
            return resolved.takeIf { CloudStreamRuntimeHost.isSafeHttpsUrl(it) }
        }
    }
}
