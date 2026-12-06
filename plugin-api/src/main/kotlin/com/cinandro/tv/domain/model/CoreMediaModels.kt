package com.cinandro.tv.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaType(val apiValue: String, val turkishLabel: String) {
    MOVIE("movie", "Film"),
    TV("tv", "Dizi");

    companion object {
        fun fromRaw(raw: String?): MediaType =
            if (raw.equals("tv", ignoreCase = true)) TV else MOVIE
    }
}

@Serializable
enum class PersonRole(val labelTr: String) {
    DIRECTOR("Yönetmen"),
    WRITER("Senarist"),
    CREATOR("Yaratıcı"),
    ACTOR("Oyuncu");

    companion object {
        fun fromJobOrDepartment(job: String?, department: String?, isCast: Boolean): PersonRole {
            if (isCast) return ACTOR
            val normalized = (job ?: department ?: "").trim().lowercase()
            return when {
                normalized.contains("creator") || normalized.contains("showrunner") -> CREATOR
                normalized.contains("director") -> DIRECTOR
                normalized.contains("writer") ||
                    normalized.contains("screenplay") ||
                    normalized.contains("story") ||
                    normalized.contains("teleplay") -> WRITER
                else -> WRITER
            }
        }
    }
}

@Serializable
data class StreamSubtitle(
    val url: String,
    val language: String = "tr",
    val label: String = "Türkçe",
    val mimeType: String = "text/vtt"
)

@Serializable
data class StreamDrmConfig(
    val scheme: String = "widevine",
    val licenseUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val multiSession: Boolean = false
)

@Serializable
data class MediaStreamSource(
    val id: String,
    val label: String,
    val qualityLabel: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val cookies: String? = null,
    val subtitles: List<StreamSubtitle> = emptyList(),
    val drmConfig: StreamDrmConfig? = null,
    val isDirectStream: Boolean = false,
    val pluginId: String = "",
    val pluginName: String = ""
)

@Serializable
data class MediaCredit(
    val mediaId: Int,
    val mediaType: MediaType,
    val personId: Int,
    val personName: String,
    val profilePath: String?,
    val role: PersonRole,
    val jobTitle: String,
    val characterName: String? = null,
    val billingOrder: Int = 99
)

@Serializable
data class MediaItem(
    val id: Int,
    val mediaType: MediaType,
    val title: String,
    val originalTitle: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String,
    val voteAverage: Double,
    val voteCount: Int,
    val popularity: Double,
    val runtimeMinutes: Int,
    val originalLanguage: String,
    val originCountry: String,
    val genreIds: List<Int>,
    val adult: Boolean = false,
    val streamSources: List<MediaStreamSource> = emptyList(),
    val sourcePluginId: String? = null,
    val sourcePluginName: String? = null,
    val sourceDetailUrl: String? = null
) {
    val mediaKey: String get() = "${mediaType.apiValue}_$id"
    val releaseYear: Int get() = releaseDate.take(4).toIntOrNull() ?: 0
}

@Serializable
data class GenreEntry(
    val id: Int,
    val name: String
)

@Serializable
data class MediaVideoItem(
    val id: String,
    val key: String,
    val name: String,
    val site: String,
    val type: String,
    val official: Boolean
)

@Serializable
data class TvSeasonSummary(
    val id: Int,
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val airDate: String?,
    val posterPath: String?,
    val overview: String
)

@Serializable
data class TvEpisodeItem(
    val id: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String,
    val stillPath: String?,
    val airDate: String?,
    val runtimeMinutes: Int,
    val voteAverage: Double
)

@Serializable
data class MediaFullDetail(
    val media: MediaItem,
    val credits: List<MediaCredit>,
    val seasons: List<TvSeasonSummary> = emptyList(),
    val videos: List<MediaVideoItem> = emptyList(),
    val backdropImages: List<String> = emptyList(),
    val relatedMedia: List<MediaItem> = emptyList(),
    val status: String = ""
)
