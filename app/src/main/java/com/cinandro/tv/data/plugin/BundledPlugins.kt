package com.cinandro.tv.data.plugin

import com.cinandro.tv.domain.model.GenreEntry
import com.cinandro.tv.domain.model.MediaFullDetail
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaStreamSource
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.StreamSubtitle
import com.cinandro.tv.plugin.api.Category
import com.cinandro.tv.plugin.api.ContentDetails
import com.cinandro.tv.plugin.api.ContentItem
import com.cinandro.tv.plugin.api.ContentSourcePlugin
import com.cinandro.tv.plugin.api.PluginApiConstants
import com.cinandro.tv.plugin.api.StreamResult

/**
 * Bundled in-app plugin providing verified open-access HLS/MP4 Cinema streams
 * (Blender Foundation Open Movies & public-access showcase streams) with WebVTT subtitles
 * and multi-quality direct Media3 playback URLs.
 */
class OpenCinemaArchivePlugin : ContentSourcePlugin {
    override val id: String = "builtin.open_cinema_archive"
    override val name: String = "Açık Sinema Arşivi"
    override val version: Int = 1
    override val apiVersion: Int = PluginApiConstants.CURRENT_API_VERSION
    override val language: String = "EN / TR"
    override val description: String =
        "Doğrudan Media3 HLS/MP4 akışları ve altyazı desteği sunan yerleşik açık sinema modülü."
    override val authors: List<String> = listOf("Cinandro")
    override val isBundled: Boolean = true

    private val entries: List<MediaItem> = listOf(
        MediaItem(
            id = 910_001,
            mediaType = MediaType.MOVIE,
            title = "Tears of Steel",
            originalTitle = "Tears of Steel",
            overview = "Amsterdam'da bir grup savaşçı ve bilim insanının robotlara karşı hayatta kalma mücadelesini konu alan açık kaynaklı bilim kurgu kısa filmi.",
            posterPath = null,
            backdropPath = null,
            releaseDate = "2012-09-26",
            voteAverage = 7.3,
            voteCount = 180,
            popularity = 72.0,
            runtimeMinutes = 12,
            originalLanguage = "en",
            originCountry = "NL",
            genreIds = listOf(878, 28),
            streamSources = listOf(
                MediaStreamSource(
                    id = "${id}_tos_hls",
                    label = "Açık Sinema · Tears of Steel (HLS)",
                    qualityLabel = "1080p",
                    url = "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8",
                    headers = mapOf("User-Agent" to "CinandroTV/1.0"),
                    subtitles = listOf(
                        StreamSubtitle(
                            url = "https://raw.githubusercontent.com/videojs/video.js/main/docs/examples/shared/example-captions.vtt",
                            language = "en",
                            label = "English (VTT)",
                            mimeType = "text/vtt"
                        )
                    ),
                    isDirectStream = true,
                    pluginId = id,
                    pluginName = name
                ),
                MediaStreamSource(
                    id = "${id}_tos_mp4",
                    label = "Açık Sinema · Tears of Steel (MP4)",
                    qualityLabel = "720p",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                    isDirectStream = true,
                    pluginId = id,
                    pluginName = name
                )
            ),
            sourcePluginId = id,
            sourcePluginName = name,
            sourceDetailUrl = "plugin://$id/media/910001"
        ),
        MediaItem(
            id = 910_002,
            mediaType = MediaType.MOVIE,
            title = "Sintel",
            originalTitle = "Sintel",
            overview = "Yavru ejderhasını bulmak için tehlikeli bir yolculuğa çıkan genç bir savaşçının öyküsü.",
            posterPath = null,
            backdropPath = null,
            releaseDate = "2010-09-27",
            voteAverage = 7.8,
            voteCount = 240,
            popularity = 78.0,
            runtimeMinutes = 15,
            originalLanguage = "en",
            originCountry = "NL",
            genreIds = listOf(16, 14, 12),
            streamSources = listOf(
                MediaStreamSource(
                    id = "${id}_sintel_mp4",
                    label = "Açık Sinema · Sintel (MP4)",
                    qualityLabel = "1080p",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                    isDirectStream = true,
                    pluginId = id,
                    pluginName = name
                )
            ),
            sourcePluginId = id,
            sourcePluginName = name,
            sourceDetailUrl = "plugin://$id/media/910002"
        ),
        MediaItem(
            id = 910_003,
            mediaType = MediaType.MOVIE,
            title = "Big Buck Bunny",
            originalTitle = "Big Buck Bunny",
            overview = "Ormandaki huzuru bozan kemirgenlere dersini veren dev tavşanın animasyon macerası.",
            posterPath = null,
            backdropPath = null,
            releaseDate = "2008-04-10",
            voteAverage = 7.1,
            voteCount = 310,
            popularity = 69.0,
            runtimeMinutes = 10,
            originalLanguage = "en",
            originCountry = "NL",
            genreIds = listOf(16, 35),
            streamSources = listOf(
                MediaStreamSource(
                    id = "${id}_bbb_mp4",
                    label = "Açık Sinema · Big Buck Bunny (MP4)",
                    qualityLabel = "1080p",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    isDirectStream = true,
                    pluginId = id,
                    pluginName = name
                )
            ),
            sourcePluginId = id,
            sourcePluginName = name,
            sourceDetailUrl = "plugin://$id/media/910003"
        ),
        MediaItem(
            id = 910_004,
            mediaType = MediaType.MOVIE,
            title = "Elephants Dream",
            originalTitle = "Elephants Dream",
            overview = "Sonsuz bir mekanik yapının içinde sıkışmış iki yolcunun gerçeküstü yolculuğu.",
            posterPath = null,
            backdropPath = null,
            releaseDate = "2006-03-24",
            voteAverage = 6.8,
            voteCount = 140,
            popularity = 60.0,
            runtimeMinutes = 11,
            originalLanguage = "en",
            originCountry = "NL",
            genreIds = listOf(16, 878),
            streamSources = listOf(
                MediaStreamSource(
                    id = "${id}_ed_mp4",
                    label = "Açık Sinema · Elephants Dream (MP4)",
                    qualityLabel = "720p",
                    url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    isDirectStream = true,
                    pluginId = id,
                    pluginName = name
                )
            ),
            sourcePluginId = id,
            sourcePluginName = name,
            sourceDetailUrl = "plugin://$id/media/910004"
        )
    )

    override suspend fun search(query: String): List<ContentItem> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return entries
        return entries.filter { item ->
            item.title.lowercase().contains(q) ||
                item.originalTitle.lowercase().contains(q) ||
                item.overview.lowercase().contains(q)
        }
    }

    override suspend fun getCategories(): List<Category> = listOf(
        GenreEntry(878, "Bilim Kurgu"),
        GenreEntry(16, "Animasyon"),
        GenreEntry(12, "Macera"),
        GenreEntry(14, "Fantastik")
    )

    override suspend fun getDetails(url: String): ContentDetails {
        val idPart = url.substringAfterLast("/").toIntOrNull()
        val item = entries.firstOrNull { it.id == idPart || it.sourceDetailUrl == url }
            ?: entries.first()
        return MediaFullDetail(
            media = item,
            credits = emptyList(),
            relatedMedia = entries.filter { it.id != item.id }
        )
    }

    override suspend fun getStreams(url: String): List<StreamResult> {
        val idPart = url.substringAfterLast("/").toIntOrNull()
        val item = entries.firstOrNull { it.id == idPart || it.sourceDetailUrl == url }
        return item?.streamSources.orEmpty()
    }

    override suspend fun getStreamsForMedia(
        mediaId: Int,
        mediaType: MediaType,
        title: String,
        season: Int,
        episode: Int
    ): List<StreamResult> {
        val normalized = title.trim().lowercase()
        val matched = entries.firstOrNull { entry ->
            entry.id == mediaId ||
                (normalized.isNotBlank() && entry.title.lowercase() == normalized)
        }
        return matched?.streamSources.orEmpty()
    }
}

object BundledPluginCatalog {
    fun createAll(): List<ContentSourcePlugin> = listOf(
        OpenCinemaArchivePlugin()
    )
}
