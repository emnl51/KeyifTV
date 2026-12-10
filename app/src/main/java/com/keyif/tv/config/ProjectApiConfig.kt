package com.keyif.tv.config

import com.keyif.tv.BuildConfig
import com.keyif.tv.cloudstream.CloudStreamShortCodePreset

/**
 * Merkezi proje API yapılandırması.
 *
 * Tüm harici servis temel adresleri ve WebView oynatıcı uç noktaları tek noktadan yönetilir.
 * Gizli TMDB v3 API anahtarı varsayılan olarak proje kökündeki `.env` / AI Studio Secrets
 * paneli üzerinden `BuildConfig.TMDB_API_KEY` aracılığıyla otomatik yüklenir ve istenirse
 * Ayarlar > API sekmesinden geçersiz kılınabilir.
 */
object ProjectApiConfig {

    // --- TMDB ---
    const val TMDB_API_BASE_URL = "https://api.themoviedb.org/3"
    const val TMDB_IMAGE_BASE_URL = "https://image.tmdb.org/t/p"

    // --- Rotten Tomatoes & YouTube ---
    const val ROTTEN_TOMATOES_BASE_URL = "https://www.rottentomatoes.com"
    const val YOUTUBE_EMBED_BASE_URL = "https://www.youtube.com/embed"
    const val YOUTUBE_THUMBNAIL_BASE_URL = "https://img.youtube.com/vi"

    // --- Yerleşik WebView Oynatıcı Sağlayıcı Adresleri ---
    const val VIDLINK_BASE_URL = "https://vidlink.pro"
    const val VIDKING_EMBED_BASE_URL = "https://www.vidking.net/embed"
    const val EMBED_SU_BASE_URL = "https://embed.su/embed"
    const val SUPEREMBED_DIRECT_URL = "https://multiembed.mov/directstream.php"
    const val FILMKU_EMBED_BASE_URL = "https://filmku.stream/embed"
    const val NONTONGO_EMBED_BASE_URL = "https://www.NontonGo.win/embed"
    const val AUTOEMBED_CO_BASE_URL = "https://autoembed.co"
    const val AUTOEMBED_CC_EMBED_BASE_URL = "https://player.autoembed.cc/embed"
    const val TWO_EMBED_BASE_URL = "https://www.2embed.cc"
    const val VIDSRC_XYZ_EMBED_BASE_URL = "https://vidsrc.xyz/embed"
    const val VIDSRC_TO_EMBED_BASE_URL = "https://vidsrc.to/embed"
    const val VIDSRC_ICU_EMBED_BASE_URL = "https://vidsrc.icu/embed"
    const val VIDSRC_CC_V2_EMBED_BASE_URL = "https://vidsrc.cc/v2/embed"
    const val VIDSRC_CC_V3_EMBED_BASE_URL = "https://vidsrc.cc/v3/embed"
    const val MOVIESAPI_BASE_URL = "https://moviesapi.club"

    val defaultTmdbApiKey: String
        get() = sanitizeSecret(BuildConfig.TMDB_API_KEY)

    val hasProjectDefaultTmdbKey: Boolean
        get() = defaultTmdbApiKey.isNotBlank()

    fun resolveActiveTmdbApiKey(customOverride: String?): String {
        val cleanedOverride = sanitizeSecret(customOverride.orEmpty())
        return cleanedOverride.ifBlank { defaultTmdbApiKey }
    }

    fun sanitizeSecret(raw: String): String {
        val trimmed = raw.trim()
        val isPlaceholder = (trimmed.startsWith("your_") && trimmed.endsWith("_here")) ||
            trimmed.endsWith("_DEFAULT_VALUE")
        return if (isPlaceholder) "" else trimmed
    }

    fun tmdbImageUrl(path: String?, size: String = "w500"): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val normalized = if (path.startsWith("/")) path else "/$path"
        return "$TMDB_IMAGE_BASE_URL/$size$normalized"
    }

    fun youtubeThumbnailUrl(videoKey: String, quality: String = "hqdefault"): String {
        val safeKey = videoKey.trim()
        return "$YOUTUBE_THUMBNAIL_BASE_URL/$safeKey/$quality.jpg"
    }

    fun youtubeEmbedUrl(videoKey: String): String {
        val safeKey = videoKey.trim()
        return "$YOUTUBE_EMBED_BASE_URL/$safeKey?autoplay=1&mute=0&rel=0&modestbranding=1&playsinline=1"
    }

    // --- Varsayılan Gömülü CloudStream Deposu & Kısa Kod Sözlüğü ---
    const val DEFAULT_CLOUDSTREAM_REPO_URL = "https://repo.bigbullapp.com/repo.json"
    const val DEFAULT_CLOUDSTREAM_REPO_NAME = "BigBull App"
    const val DEFAULT_CLOUDSTREAM_REPO_DESCRIPTION = "KeyifTV varsayılan gömülü CloudStream kaynak deposu"
    const val DEFAULT_CLOUDSTREAM_REPO_SHORT_CODE = "bigbull"

    val defaultCloudStreamShortCodePresets: List<CloudStreamShortCodePreset> = listOf(
        CloudStreamShortCodePreset(
            code = DEFAULT_CLOUDSTREAM_REPO_SHORT_CODE,
            repoUrl = DEFAULT_CLOUDSTREAM_REPO_URL,
            label = DEFAULT_CLOUDSTREAM_REPO_NAME,
            description = DEFAULT_CLOUDSTREAM_REPO_DESCRIPTION
        )
    )

    val coreEndpointsSummary: List<Pair<String, String>> = listOf(
        "TMDB v3 API" to TMDB_API_BASE_URL,
        "TMDB Görsel CDN" to TMDB_IMAGE_BASE_URL,
        "Rotten Tomatoes" to ROTTEN_TOMATOES_BASE_URL,
        "YouTube Fragman & Kapak" to YOUTUBE_EMBED_BASE_URL,
        "Varsayılan CloudStream Deposu" to DEFAULT_CLOUDSTREAM_REPO_URL,
        "Gömülü Oynatıcı Havuzu" to "16 yerleşik sağlayıcı merkezi yapılandırmada tanımlı"
    )
}
