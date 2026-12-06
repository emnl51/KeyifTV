package com.cinandro.tv.plugin.api

import com.cinandro.tv.domain.model.GenreEntry
import com.cinandro.tv.domain.model.MediaFullDetail
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaStreamSource
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.StreamDrmConfig
import com.cinandro.tv.domain.model.StreamSubtitle
import kotlinx.serialization.Serializable

typealias ContentItem = MediaItem
typealias Category = GenreEntry
typealias ContentDetails = MediaFullDetail
typealias StreamResult = MediaStreamSource

object PluginApiConstants {
    const val CURRENT_API_VERSION = 1
    const val MIN_SUPPORTED_API_VERSION = 1
    const val MAX_PLUGIN_PACKAGE_BYTES = 2L * 1024L * 1024L
    const val DEFAULT_REQUEST_TIMEOUT_MS = 10_000L
    const val DEFAULT_DOWNLOAD_TIMEOUT_MS = 18_000L
    const val SAFE_MODE_FAILURE_THRESHOLD = 3
}

enum class PluginStatus(val code: Int, val labelTr: String) {
    DOWN(0, "Devre Dışı"),
    OK(1, "Çalışıyor"),
    SLOW(2, "Yavaş"),
    BETA(3, "Beta");

    companion object {
        fun fromCode(code: Int): PluginStatus =
            entries.firstOrNull { it.code == code } ?: OK
    }
}

@Serializable
data class DeclarativeStreamTemplate(
    val label: String = "Varsayılan Akış",
    val qualityLabel: String = "HD",
    val urlTemplate: String,
    val mediaType: String = "all",
    val headers: Map<String, String> = emptyMap(),
    val cookies: String? = null,
    val subtitles: List<StreamSubtitle> = emptyList(),
    val drmConfig: StreamDrmConfig? = null,
    val isDirectStream: Boolean = false
)

@Serializable
data class DeclarativeEndpointConfig(
    val searchEndpointTemplate: String? = null,
    val catalogJsonUrl: String? = null,
    val categories: List<GenreEntry> = emptyList(),
    val headers: Map<String, String> = emptyMap(),
    val streamTemplates: List<DeclarativeStreamTemplate> = emptyList(),
    val staticItems: List<MediaItem> = emptyList()
)

@Serializable
data class PluginManifest(
    val id: String = "",
    val name: String,
    val pluginClassName: String = "",
    val version: Int = 1,
    val apiVersion: Int = PluginApiConstants.CURRENT_API_VERSION,
    val language: String = "TR",
    val description: String = "",
    val authors: List<String> = emptyList(),
    val requiresResources: Boolean = false,
    val packageFormat: String = "declarative_json",
    val iconUrl: String? = null,
    val baseUrl: String = "",
    val declarative: DeclarativeEndpointConfig? = null
)

@Serializable
data class PluginCatalogEntry(
    val id: String,
    val repoId: String,
    val repoName: String,
    val name: String,
    val version: Int,
    val description: String,
    val authors: List<String>,
    val language: String,
    val iconUrl: String?,
    val pluginUrl: String,
    val fileSize: Long,
    val fileHash: String?,
    val apiVersion: Int,
    val status: Int,
    val tvTypes: List<String> = emptyList(),
    val derivedSiteUrl: String? = null
)

/**
 * Common plugin interface shared between the host application, bundled in-app
 * source modules, and verified declarative HTTPS JSON source packages.
 *
 * Google Play System Integrity note: arbitrary remote DEX/JAR bytecode loading is
 * intentionally unsupported; plugins run either as compiled in-app modules or via
 * validated declarative JSON endpoints.
 */
interface ContentSourcePlugin {
    val id: String
    val name: String
    val version: Int
    val apiVersion: Int get() = PluginApiConstants.CURRENT_API_VERSION
    val language: String
    val description: String get() = ""
    val authors: List<String> get() = emptyList()
    val isBundled: Boolean get() = false

    suspend fun search(query: String): List<ContentItem>

    suspend fun getCategories(): List<Category>

    suspend fun getDetails(url: String): ContentDetails

    suspend fun getStreams(url: String): List<StreamResult>

    suspend fun getStreamsForMedia(
        mediaId: Int,
        mediaType: MediaType,
        title: String,
        season: Int = 0,
        episode: Int = 0
    ): List<StreamResult> = emptyList()
}
