package com.cinandro.tv.data.plugin

import com.cinandro.tv.domain.model.EmbedPlayerSource
import com.cinandro.tv.domain.model.GenreEntry
import com.cinandro.tv.domain.model.MediaFullDetail
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaStreamSource
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.player.EmbedPlayerCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Parallel plugin query coordinator integrating enabled ContentSourcePlugins into
 * Search, Categories, Content Details, and Media3 ExoPlayer stream playback with
 * per-plugin timeout isolation so failing plugins never crash or block the host app.
 */
class SourceRegistry(
    private val pluginManager: PluginManager
) {
    suspend fun searchAllEnabledPlugins(query: String): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty()) return@withContext emptyList()
            val plugins = pluginManager.getActivePlugins()
            if (plugins.isEmpty()) return@withContext emptyList()
            val timeoutMs = pluginManager.getPluginSettings().requestTimeoutMs.coerceIn(3_000L, 20_000L)

            supervisorScope {
                plugins.map { plugin ->
                    async {
                        runCatching {
                            withTimeout(timeoutMs) {
                                plugin.search(q)
                            }
                        }.fold(
                            onSuccess = { results ->
                                pluginManager.recordPluginSuccess(plugin.id)
                                results.map { item ->
                                    item.copy(
                                        sourcePluginId = item.sourcePluginId ?: plugin.id,
                                        sourcePluginName = item.sourcePluginName ?: plugin.name
                                    )
                                }
                            },
                            onFailure = { err ->
                                pluginManager.recordPluginFailure(plugin.id, err)
                                emptyList()
                            }
                        )
                    }
                }.awaitAll()
                    .flatten()
                    .distinctBy { "${it.sourcePluginId.orEmpty()}_${it.mediaKey}" }
            }
        }

    suspend fun getPluginCategories(): List<GenreEntry> = withContext(Dispatchers.IO) {
        val plugins = pluginManager.getActivePlugins()
        if (plugins.isEmpty()) return@withContext emptyList()
        val timeoutMs = pluginManager.getPluginSettings().requestTimeoutMs.coerceIn(3_000L, 15_000L)
        supervisorScope {
            plugins.map { plugin ->
                async {
                    runCatching {
                        withTimeout(timeoutMs) { plugin.getCategories() }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll()
                .flatten()
                .distinctBy { it.id }
        }
    }

    suspend fun getPluginDetails(pluginId: String, detailUrl: String): MediaFullDetail? =
        withContext(Dispatchers.IO) {
            val plugin = pluginManager.getLoadedPluginById(pluginId)
                ?: pluginManager.getActivePlugins().firstOrNull { it.id == pluginId }
                ?: return@withContext null
            val timeoutMs = pluginManager.getPluginSettings().requestTimeoutMs.coerceIn(3_000L, 20_000L)
            runCatching {
                withTimeout(timeoutMs) { plugin.getDetails(detailUrl) }
            }.fold(
                onSuccess = { detail ->
                    pluginManager.recordPluginSuccess(plugin.id)
                    detail
                },
                onFailure = { err ->
                    pluginManager.recordPluginFailure(plugin.id, err)
                    null
                }
            )
        }

    suspend fun resolvePluginStreamsForMedia(
        mediaId: Int,
        mediaType: MediaType,
        title: String,
        season: Int = 0,
        episode: Int = 0,
        sourcePluginId: String? = null,
        sourceDetailUrl: String? = null
    ): List<EmbedPlayerSource> = withContext(Dispatchers.IO) {
        val plugins = pluginManager.getActivePlugins()
        if (plugins.isEmpty()) return@withContext emptyList()
        val timeoutMs = pluginManager.getPluginSettings().requestTimeoutMs.coerceIn(3_000L, 20_000L)

        val streamResults: List<MediaStreamSource> = supervisorScope {
            plugins.map { plugin ->
                async {
                    runCatching {
                        withTimeout(timeoutMs) {
                            if (plugin.id == sourcePluginId && !sourceDetailUrl.isNullOrBlank()) {
                                val direct = plugin.getStreams(sourceDetailUrl)
                                if (direct.isNotEmpty()) direct
                                else plugin.getStreamsForMedia(mediaId, mediaType, title, season, episode)
                            } else {
                                plugin.getStreamsForMedia(mediaId, mediaType, title, season, episode)
                            }
                        }
                    }.fold(
                        onSuccess = { streams ->
                            pluginManager.recordPluginSuccess(plugin.id)
                            streams
                        },
                        onFailure = { err ->
                            pluginManager.recordPluginFailure(plugin.id, err)
                            emptyList()
                        }
                    )
                }
            }.awaitAll().flatten()
        }

        streamResults
            .distinctBy { "${it.pluginId}_${it.url}" }
            .map { stream ->
                val directStream = stream.isDirectStream || EmbedPlayerCatalog.isDirectStreamUrl(stream.url)
                EmbedPlayerSource(
                    id = "plugin_${stream.pluginId}_${stream.id}",
                    title = if (stream.qualityLabel.isNotBlank()) {
                        "${stream.label} (${stream.qualityLabel})"
                    } else {
                        stream.label
                    },
                    sourceUrl = stream.url,
                    recommended = directStream,
                    fast = directStream,
                    ads = false,
                    resumable = directStream,
                    isFromRepo = true,
                    repoName = stream.pluginName.ifBlank { "Eklenti" },
                    languagesLabel = stream.subtitles.joinToString(", ") { it.language.uppercase() },
                    isDirectStream = directStream,
                    headers = stream.headers,
                    cookies = stream.cookies,
                    subtitles = stream.subtitles,
                    drmConfig = stream.drmConfig,
                    qualityLabel = stream.qualityLabel,
                    pluginId = stream.pluginId
                )
            }
    }
}
