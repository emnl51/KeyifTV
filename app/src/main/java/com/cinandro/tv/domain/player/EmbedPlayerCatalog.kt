package com.cinandro.tv.domain.player

import com.cinandro.tv.config.ProjectApiConfig
import com.cinandro.tv.domain.model.EmbedPlayerSource

/**
 * Generates the built-in 16-source web embed player catalog for any TMDB Movie ID
 * or TV Show (id, season, episode), and provides official YouTube trailer embed URLs
 * using centralized endpoints from [ProjectApiConfig].
 */
object EmbedPlayerCatalog {

    fun getMoviePlayers(id: Int, startAtSec: Int = 0): List<EmbedPlayerSource> {
        val safeStart = if (startAtSec > 0) startAtSec.toString() else ""
        return listOf(
            EmbedPlayerSource(
                id = "vidlink_1",
                title = "VidLink",
                sourceUrl = "${ProjectApiConfig.VIDLINK_BASE_URL}/movie/$id?player=jw&primaryColor=f59e0b&secondaryColor=a2a2a2&iconColor=eefdec&autoplay=true&startAt=$safeStart",
                recommended = true,
                fast = true,
                ads = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "vidlink_2",
                title = "VidLink 2",
                sourceUrl = "${ProjectApiConfig.VIDLINK_BASE_URL}/movie/$id?primaryColor=f59e0b&autoplay=true&startAt=$safeStart",
                recommended = true,
                fast = true,
                ads = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "vidking",
                title = "VidKing",
                sourceUrl = "${ProjectApiConfig.VIDKING_EMBED_BASE_URL}/movie/$id?color=f59e0b&autoplay=true",
                recommended = true,
                fast = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "embed_su",
                title = "<Embed>",
                sourceUrl = "${ProjectApiConfig.EMBED_SU_BASE_URL}/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "superembed",
                title = "SuperEmbed",
                sourceUrl = "${ProjectApiConfig.SUPEREMBED_DIRECT_URL}?video_id=$id&tmdb=1",
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "filmku",
                title = "FilmKu",
                sourceUrl = "${ProjectApiConfig.FILMKU_EMBED_BASE_URL}/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "nontongo",
                title = "NontonGo",
                sourceUrl = "${ProjectApiConfig.NONTONGO_EMBED_BASE_URL}/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "autoembed_1",
                title = "AutoEmbed 1",
                sourceUrl = "${ProjectApiConfig.AUTOEMBED_CO_BASE_URL}/movie/tmdb/$id",
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "autoembed_2",
                title = "AutoEmbed 2",
                sourceUrl = "${ProjectApiConfig.AUTOEMBED_CC_EMBED_BASE_URL}/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "2embed",
                title = "2Embed",
                sourceUrl = "${ProjectApiConfig.TWO_EMBED_BASE_URL}/embed/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_1",
                title = "VidSrc 1",
                sourceUrl = "${ProjectApiConfig.VIDSRC_XYZ_EMBED_BASE_URL}/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_2",
                title = "VidSrc 2",
                sourceUrl = "${ProjectApiConfig.VIDSRC_TO_EMBED_BASE_URL}/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_3",
                title = "VidSrc 3",
                sourceUrl = "${ProjectApiConfig.VIDSRC_ICU_EMBED_BASE_URL}/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_4",
                title = "VidSrc 4",
                sourceUrl = "${ProjectApiConfig.VIDSRC_CC_V2_EMBED_BASE_URL}/movie/$id?autoPlay=true",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_5",
                title = "VidSrc 5",
                sourceUrl = "${ProjectApiConfig.VIDSRC_CC_V3_EMBED_BASE_URL}/movie/$id?autoPlay=true",
                recommended = true,
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "moviesapi",
                title = "MoviesAPI",
                sourceUrl = "${ProjectApiConfig.MOVIESAPI_BASE_URL}/movie/$id",
                ads = true
            )
        )
    }

    fun getTvShowPlayers(
        id: Int,
        season: Int,
        episode: Int,
        startAtSec: Int = 0
    ): List<EmbedPlayerSource> {
        val safeSeason = season.coerceAtLeast(1)
        val safeEpisode = episode.coerceAtLeast(1)
        val safeStart = if (startAtSec > 0) startAtSec.toString() else ""
        return listOf(
            EmbedPlayerSource(
                id = "vidlink_1",
                title = "VidLink",
                sourceUrl = "${ProjectApiConfig.VIDLINK_BASE_URL}/tv/$id/$safeSeason/$safeEpisode?player=jw&primaryColor=f59e0b&secondaryColor=a2a2a2&iconColor=eefdec&autoplay=true&startAt=$safeStart",
                recommended = true,
                fast = true,
                ads = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "vidlink_2",
                title = "VidLink 2",
                sourceUrl = "${ProjectApiConfig.VIDLINK_BASE_URL}/tv/$id/$safeSeason/$safeEpisode?primaryColor=f59e0b&autoplay=true&startAt=$safeStart",
                recommended = true,
                fast = true,
                ads = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "vidking",
                title = "VidKing",
                sourceUrl = "${ProjectApiConfig.VIDKING_EMBED_BASE_URL}/tv/$id/$safeSeason/$safeEpisode?color=f59e0b&autoplay=true",
                recommended = true,
                fast = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "embed_su",
                title = "<Embed>",
                sourceUrl = "${ProjectApiConfig.EMBED_SU_BASE_URL}/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "superembed",
                title = "SuperEmbed",
                sourceUrl = "${ProjectApiConfig.SUPEREMBED_DIRECT_URL}?video_id=$id&tmdb=1&s=$safeSeason&e=$safeEpisode",
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "filmku",
                title = "FilmKu",
                sourceUrl = "${ProjectApiConfig.FILMKU_EMBED_BASE_URL}/series?tmdb=$id&sea=$safeSeason&epi=$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "nontongo",
                title = "NontonGo",
                sourceUrl = "${ProjectApiConfig.NONTONGO_EMBED_BASE_URL}/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "autoembed_1",
                title = "AutoEmbed 1",
                sourceUrl = "${ProjectApiConfig.AUTOEMBED_CO_BASE_URL}/tv/tmdb/$id-$safeSeason-$safeEpisode",
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "autoembed_2",
                title = "AutoEmbed 2",
                sourceUrl = "${ProjectApiConfig.AUTOEMBED_CC_EMBED_BASE_URL}/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "2embed",
                title = "2Embed",
                sourceUrl = "${ProjectApiConfig.TWO_EMBED_BASE_URL}/embedtv/$id&s=$safeSeason&e=$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_1",
                title = "VidSrc 1",
                sourceUrl = "${ProjectApiConfig.VIDSRC_XYZ_EMBED_BASE_URL}/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_2",
                title = "VidSrc 2",
                sourceUrl = "${ProjectApiConfig.VIDSRC_TO_EMBED_BASE_URL}/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_3",
                title = "VidSrc 3",
                sourceUrl = "${ProjectApiConfig.VIDSRC_ICU_EMBED_BASE_URL}/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_4",
                title = "VidSrc 4",
                sourceUrl = "${ProjectApiConfig.VIDSRC_CC_V2_EMBED_BASE_URL}/tv/$id/$safeSeason/$safeEpisode?autoPlay=true",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_5",
                title = "VidSrc 5",
                sourceUrl = "${ProjectApiConfig.VIDSRC_CC_V3_EMBED_BASE_URL}/tv/$id/$safeSeason/$safeEpisode?autoPlay=true",
                recommended = true,
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "moviesapi",
                title = "MoviesAPI",
                sourceUrl = "${ProjectApiConfig.MOVIESAPI_BASE_URL}/tv/$id-$safeSeason-$safeEpisode",
                ads = true
            )
        )
    }

    fun getYouTubeTrailerEmbedUrl(videoKey: String): String =
        ProjectApiConfig.youtubeEmbedUrl(videoKey)
}
