package com.keyif.tv.cloudstream

import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import kotlinx.serialization.Serializable

@Serializable
data class CloudStreamRepoManifest(
    val name: String = "",
    val description: String? = null,
    val manifestVersion: Int = 1,
    val pluginLists: List<String> = emptyList(),
    val iconUrl: String? = null
)

@Serializable
data class CloudStreamPluginMetadata(
    val url: String = "",
    val status: Int = 1,
    val version: Int = 1,
    val name: String = "",
    val internalName: String = "",
    val authors: List<String> = emptyList(),
    val repositoryUrl: String? = null,
    val language: String? = null,
    val description: String? = null,
    val fileSize: Long? = null,
    val tvTypes: List<String> = emptyList(),
    val iconUrl: String? = null,
    val apiVersion: Int = 1,
    val sha256: String? = null,
    val fileHash: String? = null
) {
    val effectiveId: String
        get() = internalName.ifBlank { name }.ifBlank { url }

    val effectiveSha256: String?
        get() {
            val raw = sha256?.takeIf { it.isNotBlank() } ?: fileHash?.takeIf { it.isNotBlank() } ?: return null
            return raw.trim()
                .removePrefix("sha256-")
                .removePrefix("SHA256-")
                .removePrefix("sha256:")
                .removePrefix("SHA256:")
                .trim()
                .lowercase()
                .takeIf { it.isNotEmpty() }
        }
}

@Serializable
data class CloudStreamPluginManifest(
    val name: String = "",
    val pluginClassName: String = "",
    val version: Int = 1,
    val requiresResources: Boolean = false,
    val apiVersion: Int = 1
)

@Serializable
data class CloudStreamShortCodePreset(
    val code: String,
    val repoUrl: String,
    val label: String,
    val description: String = ""
)

data class ResolvedRepoInput(
    val resolvedUrl: String,
    val shortCode: String? = null,
    val matchedPresetLabel: String? = null
)

@Serializable
data class BuiltInCloudStreamRepoSpec(
    val url: String,
    val name: String,
    val description: String = "",
    val shortCode: String? = null,
    val autoGrantConsent: Boolean = true,
    val autoEnableCompatiblePlugins: Boolean = true
)

@Serializable
data class CloudStreamRepoConfig(
    val url: String,
    val name: String = "",
    val description: String = "",
    val manifestVersion: Int = 1,
    val pluginListUrls: List<String> = emptyList(),
    val enabled: Boolean = true,
    val consentGranted: Boolean = false,
    val consentGrantedAtMs: Long = 0L,
    val lastSyncedAtMs: Long = 0L,
    val lastError: String? = null,
    val isBuiltIn: Boolean = false,
    val shortCode: String? = null
)

@Serializable
data class CloudStreamInstalledPluginConfig(
    val pluginId: String,
    val repoUrl: String,
    val name: String,
    val internalName: String,
    val downloadUrl: String,
    val version: Int,
    val apiVersion: Int = 1,
    val authors: List<String> = emptyList(),
    val language: String? = null,
    val description: String? = null,
    val tvTypes: List<String> = emptyList(),
    val status: Int = 1,
    val fileSize: Long? = null,
    val expectedSha256: String? = null,
    val actualSha256: String? = null,
    val localFilePath: String? = null,
    val enabled: Boolean = false,
    val lastUpdatedAtMs: Long = 0L,
    val lastError: String? = null
)

@Serializable
data class CloudStreamPluginPreferencesSnapshot(
    val repositories: List<CloudStreamRepoConfig> = emptyList(),
    val plugins: List<CloudStreamInstalledPluginConfig> = emptyList(),
    val seededBuiltInRepoUrls: List<String> = emptyList(),
    val removedBuiltInRepoUrls: List<String> = emptyList(),
    val autoActivatedBuiltInRepoUrls: List<String> = emptyList()
)

data class LoadedPluginInstance(
    val pluginId: String,
    val repoUrl: String,
    val manifest: CloudStreamPluginManifest,
    val filePath: String,
    val sha256: String,
    val registeredProviders: List<String>,
    val registeredExtractors: List<String>,
    val loadedAtMs: Long
)

data class TmdbSearchContext(
    val tmdbId: Int,
    val imdbId: String? = null,
    val mediaTypeRaw: String, // "movie" or "tv"
    val title: String,
    val originalTitle: String,
    val releaseYear: Int,
    val season: Int = 0,
    val episode: Int = 0
)

data class ProviderSearchResult(
    val providerId: String,
    val providerName: String,
    val providerLang: String,
    val title: String,
    val url: String,
    val posterUrl: String? = null,
    val year: Int? = null,
    val tvTypeName: String = "",
    val matchScore: Int = 0,
    val matchConfidence: MatchConfidence = MatchConfidence.CANDIDATE,
    val matchReason: String = "",
    val season: Int = 0,
    val episode: Int = 0,
    val rawResponse: SearchResponse? = null
) {
    val stableKey: String
        get() = "$providerId|$url|$season|$episode"
}

enum class MatchConfidence {
    EXACT,
    HIGH,
    CANDIDATE,
    AMBIGUOUS
}

enum class ProviderSearchStatus {
    PENDING,
    SEARCHING,
    MATCHED,
    MULTIPLE_RESULTS,
    EMPTY,
    ERROR
}

sealed interface ProviderSearchEvent {
    val searchId: String
    val providerId: String
    val providerName: String

    data class Started(
        override val searchId: String,
        override val providerId: String,
        override val providerName: String
    ) : ProviderSearchEvent

    data class ResultFound(
        override val searchId: String,
        override val providerId: String,
        override val providerName: String,
        val result: ProviderSearchResult,
        val latencyMs: Long
    ) : ProviderSearchEvent

    data class MultipleResults(
        override val searchId: String,
        override val providerId: String,
        override val providerName: String,
        val results: List<ProviderSearchResult>,
        val ambiguous: Boolean,
        val latencyMs: Long
    ) : ProviderSearchEvent

    data class Empty(
        override val searchId: String,
        override val providerId: String,
        override val providerName: String,
        val latencyMs: Long
    ) : ProviderSearchEvent

    data class Error(
        override val searchId: String,
        override val providerId: String,
        override val providerName: String,
        val errorMessage: String,
        val latencyMs: Long
    ) : ProviderSearchEvent

    data class Completed(
        override val searchId: String,
        override val providerId: String,
        override val providerName: String,
        val totalMatches: Int
    ) : ProviderSearchEvent
}

data class ResolvedSubtitleTrack(
    val url: String,
    val language: String,
    val label: String,
    val mimeType: String,
    val headers: Map<String, String> = emptyMap(),
    val referer: String = "",
    val cookies: String? = null,
    val isSupported: Boolean = true,
    val unsupportedReason: String? = null,
    val formatFromUrlKnown: Boolean = true
)

data class ResolvedDrmInfo(
    val scheme: String,
    val licenseUrl: String,
    val headers: Map<String, String> = emptyMap()
)

data class ResolvedCloudStreamLink(
    val id: String,
    val providerId: String,
    val providerName: String,
    val sourceName: String,
    val label: String,
    val url: String,
    val referer: String = "",
    val headers: Map<String, String> = emptyMap(),
    val cookies: String? = null,
    val quality: Int = 400,
    val qualityLabel: String = "Oto",
    val language: String = "",
    val streamTypeName: String = "VIDEO",
    val isDirectStream: Boolean = true,
    val subtitles: List<ResolvedSubtitleTrack> = emptyList(),
    val drmConfig: ResolvedDrmInfo? = null
)

data class LinkResolutionResult(
    val providerId: String,
    val providerName: String,
    val loadedTitle: String,
    val targetSeason: Int,
    val targetEpisode: Int,
    val links: List<ResolvedCloudStreamLink>,
    val subtitles: List<ResolvedSubtitleTrack>,
    val loadResponse: LoadResponse? = null,
    val warnings: List<String> = emptyList()
)

internal class LinkCollectionCallbacks(
    val onSubtitle: (SubtitleFile) -> Unit,
    val onLink: (ExtractorLink) -> Unit
)
