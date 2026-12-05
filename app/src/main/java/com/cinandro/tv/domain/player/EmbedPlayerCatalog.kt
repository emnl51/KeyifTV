package com.cinandro.tv.domain.player

import com.cinandro.tv.domain.model.EmbedPlayerSource

/**
 * Generates the full 16-source web embed player catalog for any TMDB Movie ID
 * or TV Show (id, season, episode), mirroring Cinandro's web player matrix,
 * plus official YouTube trailer embed URLs from TMDB /videos.
 */
object EmbedPlayerCatalog {

    fun getMoviePlayers(id: Int, startAtSec: Int = 0): List<EmbedPlayerSource> {
        val safeStart = if (startAtSec > 0) startAtSec.toString() else ""
        return listOf(
            EmbedPlayerSource(
                id = "vidlink_1",
                title = "VidLink",
                sourceUrl = "https://vidlink.pro/movie/$id?player=jw&primaryColor=f59e0b&secondaryColor=a2a2a2&iconColor=eefdec&autoplay=true&startAt=$safeStart",
                recommended = true,
                fast = true,
                ads = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "vidlink_2",
                title = "VidLink 2",
                sourceUrl = "https://vidlink.pro/movie/$id?primaryColor=f59e0b&autoplay=true&startAt=$safeStart",
                recommended = true,
                fast = true,
                ads = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "vidking",
                title = "VidKing",
                sourceUrl = "https://www.vidking.net/embed/movie/$id?color=f59e0b&autoplay=true",
                recommended = true,
                fast = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "embed_su",
                title = "<Embed>",
                sourceUrl = "https://embed.su/embed/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "superembed",
                title = "SuperEmbed",
                sourceUrl = "https://multiembed.mov/directstream.php?video_id=$id&tmdb=1",
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "filmku",
                title = "FilmKu",
                sourceUrl = "https://filmku.stream/embed/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "nontongo",
                title = "NontonGo",
                sourceUrl = "https://www.NontonGo.win/embed/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "autoembed_1",
                title = "AutoEmbed 1",
                sourceUrl = "https://autoembed.co/movie/tmdb/$id",
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "autoembed_2",
                title = "AutoEmbed 2",
                sourceUrl = "https://player.autoembed.cc/embed/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "2embed",
                title = "2Embed",
                sourceUrl = "https://www.2embed.cc/embed/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_1",
                title = "VidSrc 1",
                sourceUrl = "https://vidsrc.xyz/embed/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_2",
                title = "VidSrc 2",
                sourceUrl = "https://vidsrc.to/embed/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_3",
                title = "VidSrc 3",
                sourceUrl = "https://vidsrc.icu/embed/movie/$id",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_4",
                title = "VidSrc 4",
                sourceUrl = "https://vidsrc.cc/v2/embed/movie/$id?autoPlay=true",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_5",
                title = "VidSrc 5",
                sourceUrl = "https://vidsrc.cc/v3/embed/movie/$id?autoPlay=true",
                recommended = true,
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "moviesapi",
                title = "MoviesAPI",
                sourceUrl = "https://moviesapi.club/movie/$id",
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
                sourceUrl = "https://vidlink.pro/tv/$id/$safeSeason/$safeEpisode?player=jw&primaryColor=f59e0b&secondaryColor=a2a2a2&iconColor=eefdec&autoplay=true&startAt=$safeStart",
                recommended = true,
                fast = true,
                ads = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "vidlink_2",
                title = "VidLink 2",
                sourceUrl = "https://vidlink.pro/tv/$id/$safeSeason/$safeEpisode?primaryColor=f59e0b&autoplay=true&startAt=$safeStart",
                recommended = true,
                fast = true,
                ads = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "vidking",
                title = "VidKing",
                sourceUrl = "https://www.vidking.net/embed/tv/$id/$safeSeason/$safeEpisode?color=f59e0b&autoplay=true",
                recommended = true,
                fast = true,
                resumable = true
            ),
            EmbedPlayerSource(
                id = "embed_su",
                title = "<Embed>",
                sourceUrl = "https://embed.su/embed/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "superembed",
                title = "SuperEmbed",
                sourceUrl = "https://multiembed.mov/directstream.php?video_id=$id&tmdb=1&s=$safeSeason&e=$safeEpisode",
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "filmku",
                title = "FilmKu",
                sourceUrl = "https://filmku.stream/embed/series?tmdb=$id&sea=$safeSeason&epi=$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "nontongo",
                title = "NontonGo",
                sourceUrl = "https://www.NontonGo.win/embed/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "autoembed_1",
                title = "AutoEmbed 1",
                sourceUrl = "https://autoembed.co/tv/tmdb/$id-$safeSeason-$safeEpisode",
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "autoembed_2",
                title = "AutoEmbed 2",
                sourceUrl = "https://player.autoembed.cc/embed/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "2embed",
                title = "2Embed",
                sourceUrl = "https://www.2embed.cc/embedtv/$id&s=$safeSeason&e=$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_1",
                title = "VidSrc 1",
                sourceUrl = "https://vidsrc.xyz/embed/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_2",
                title = "VidSrc 2",
                sourceUrl = "https://vidsrc.to/embed/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_3",
                title = "VidSrc 3",
                sourceUrl = "https://vidsrc.icu/embed/tv/$id/$safeSeason/$safeEpisode",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_4",
                title = "VidSrc 4",
                sourceUrl = "https://vidsrc.cc/v2/embed/tv/$id/$safeSeason/$safeEpisode?autoPlay=true",
                ads = true
            ),
            EmbedPlayerSource(
                id = "vidsrc_5",
                title = "VidSrc 5",
                sourceUrl = "https://vidsrc.cc/v3/embed/tv/$id/$safeSeason/$safeEpisode?autoPlay=true",
                recommended = true,
                fast = true,
                ads = true
            ),
            EmbedPlayerSource(
                id = "moviesapi",
                title = "MoviesAPI",
                sourceUrl = "https://moviesapi.club/tv/$id-$safeSeason-$safeEpisode",
                ads = true
            )
        )
    }

    fun getYouTubeTrailerEmbedUrl(videoKey: String): String {
        val safeKey = videoKey.trim()
        return "https://www.youtube.com/embed/$safeKey?autoplay=1&rel=0&modestbranding=1&playsinline=1"
    }
}
