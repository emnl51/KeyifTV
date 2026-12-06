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

enum class InteractionSource {
    WATCHED,
    RATING,
    PROGRESS,
    WATCHLIST
}

enum class DiscoveryMode(val labelTr: String) {
    FOCUSED("Odaklı (Güvenli)"),
    BALANCED("Dengeli"),
    ADVENTUROUS("Keşifçi")
}

enum class PeopleFilterMode(val labelTr: String) {
    AND("Ortak (VE)"),
    OR("Herhangi Biri (VEYA)")
}

enum class DiscoverSortOption(val labelTr: String) {
    TASTE_DESC("Zevkime Göre (Kişisel Uyum)"),
    POPULARITY_DESC("Popülerliğe Göre"),
    VOTE_AVERAGE_DESC("En Yüksek Puanlılar (TMDB)"),
    NEWEST_DESC("En Yeni Yapımlar")
}

enum class FeedbackAction {
    DISMISS,
    BOOST
}

enum class PreferredEra(val labelTr: String) {
    ALL("Tüm Dönemler"),
    MODERN("Modern (2015+)"),
    NINETIES_00S("90'lar & 2000'ler"),
    CLASSIC("Klasikler (<1990)")
}

enum class DiscoverEraOption(val labelTr: String, val yearFrom: Int?, val yearTo: Int?) {
    ALL("Tüm Yıllar", null, null),
    ERA_2020S("2020'ler", 2020, 2026),
    ERA_2010S("2010'lar", 2010, 2019),
    ERA_2000S("2000'ler", 2000, 2009),
    ERA_1990S("90'lar", 1990, 1999),
    CLASSIC("Klasikler (<1990)", null, 1989)
}

enum class RecommendationPreset(val labelTr: String, val descriptionTr: String) {
    BALANCED("Dengeli", "Yönetmen, senarist, oyuncu ve tür dengesini korur."),
    AUTEUR("Auteur Odaklı", "Yönetmen ve senarist imzasını en üst sıraya taşır."),
    HIDDEN_GEMS("Gizli Cevherler", "Yüksek uyumlu ancak daha az bilinen özgün yapımları öne çıkarır."),
    ACCLAIMED("Eleştirmen Seçkisi", "Yüksek oy ortalaması ve geniş izleyici onayına odaklanır.")
}

@Serializable
data class MediaStreamSource(
    val id: String,
    val label: String,
    val qualityLabel: String,
    val url: String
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
data class PersonItem(
    val id: Int,
    val name: String,
    val knownForDepartment: String,
    val profilePath: String?,
    val biography: String,
    val birthDate: String? = null,
    val placeOfBirth: String? = null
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
    val streamSources: List<MediaStreamSource> = emptyList()
) {
    val mediaKey: String get() = "${mediaType.apiValue}_$id"
    val releaseYear: Int get() = releaseDate.take(4).toIntOrNull() ?: 0
}

@Serializable
data class MediaWithCredits(
    val media: MediaItem,
    val credits: List<MediaCredit>
)

data class UserMediaInteraction(
    val mediaId: Int,
    val mediaType: MediaType,
    val isWatched: Boolean,
    val inWatchlist: Boolean,
    val userRating: Float?,
    val progressPositionMs: Long,
    val progressDurationMs: Long,
    val updatedAtMs: Long
) {
    val mediaKey: String get() = "${mediaType.apiValue}_$mediaId"
    val progressRatio: Float
        get() = if (progressDurationMs > 0L) {
            (progressPositionMs.toFloat() / progressDurationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    fun resolveSource(): InteractionSource? = when {
        userRating != null -> InteractionSource.RATING
        isWatched -> InteractionSource.WATCHED
        progressPositionMs > 0L && progressDurationMs > 0L -> InteractionSource.PROGRESS
        inWatchlist -> InteractionSource.WATCHLIST
        else -> null
    }
}

data class FavoritePerson(
    val personId: Int,
    val name: String,
    val primaryRoleLabel: String,
    val profilePath: String?,
    val addedAtMs: Long
)

data class UserPreferences(
    val directorWeight: Int = 85,
    val writerWeight: Int = 75,
    val actorWeight: Int = 60,
    val genreWeight: Int = 80,
    val negativePenaltyWeight: Int = 75,
    val discoveryMode: DiscoveryMode = DiscoveryMode.BALANCED,
    val minDiscoverAffinityPercent: Int = 80,
    val minVoteAverage: Float = 6.2f,
    val minVoteCount: Int = 100,
    val preferredEra: PreferredEra = PreferredEra.ALL,
    val showAnime: Boolean = true,
    val hiddenGenreIds: Set<Int> = emptySet(),
    val tmdbApiKey: String = "",
    val tmdbSessionId: String = "",
    val tmdbAccountId: Int = 0,
    val tmdbUsername: String = "",
    val tmdbAvatarPath: String? = null
)

data class AffinityPersonScore(
    val id: Int,
    val name: String,
    val profilePath: String?,
    val primaryRole: PersonRole,
    val roles: List<PersonRole>,
    val score: Double,
    val confidence: Int,
    val affinityPercent: Int,
    val watchedCount: Int,
    val averageUserRating: Double?,
    val isFavorite: Boolean,
    val sampleTitles: List<String>
)

data class MatchedCreditReason(
    val personId: Int,
    val name: String,
    val roleLabel: String,
    val profilePath: String?
)

data class GenreStat(
    val id: Int,
    val name: String,
    val count: Int,
    val avgRating: Double?,
    val affinityPercent: Int,
    val isPenalized: Boolean
)

data class DecadeStat(
    val decade: String,
    val decadeStart: Int,
    val count: Int,
    val avgRating: Double?,
    val percent: Int
)

data class LanguageStat(
    val code: String,
    val label: String,
    val count: Int,
    val percent: Int
)

data class RoleInfluence(
    val directorPercent: Int,
    val writerPercent: Int,
    val actorPercent: Int,
    val dominantAxisLabel: String
)

data class TasteAnalytics(
    val totalWatchedCount: Int,
    val ratedCount: Int,
    val averageRating: Double?,
    val totalWatchHours: Int,
    val watchlistCount: Int,
    val genreBreakdown: List<GenreStat>,
    val penalizedGenres: List<String>,
    val decadeBreakdown: List<DecadeStat>,
    val languageBreakdown: List<LanguageStat>,
    val roleInfluence: RoleInfluence,
    val topDirectors: List<AffinityPersonScore>,
    val topWriters: List<AffinityPersonScore>,
    val topActors: List<AffinityPersonScore>,
    val watchedMediaKeys: Set<String>
)

data class BuiltUserProfile(
    val isColdStart: Boolean,
    val allPeopleScores: List<AffinityPersonScore>,
    val personalAffinityPeople: List<AffinityPersonScore>,
    val discoverySeedPeople: List<AffinityPersonScore>,
    val watchlistGenreSignals: Map<Int, Double>,
    val genreAffinities: Map<Int, Double>,
    val penalizedGenreIds: Set<Int>,
    val penalizedPersonIds: Set<Int>,
    val languageAffinities: Map<String, Double>,
    val penalizedLanguages: Set<String>,
    val decadeAffinities: Map<Int, Double>,
    val analytics: TasteAnalytics
)

data class AffinityRecommendation(
    val media: MediaItem,
    val affinityPercent: Int,
    val rawScore: Double,
    val matchedCredits: List<MatchedCreditReason>,
    val reasonText: String,
    val isSerendipity: Boolean = false
)

data class DiscoverRankedItem(
    val media: MediaItem,
    val tasteMatchPercent: Int,
    val tasteScore: Double,
    val matchedCredits: List<MatchedCreditReason> = emptyList()
)

data class DiscoverEvaluationResult(
    val items: List<DiscoverRankedItem>,
    val belowThresholdCount: Int,
    val peakBelowThresholdPercent: Int
)

object GenreCatalog {
    val namesTr: Map<Int, String> = mapOf(
        28 to "Aksiyon",
        12 to "Macera",
        16 to "Animasyon",
        35 to "Komedi",
        80 to "Suç",
        99 to "Belgesel",
        18 to "Dram",
        10751 to "Aile",
        14 to "Fantastik",
        36 to "Tarih",
        27 to "Korku",
        10402 to "Müzik",
        9648 to "Gizem",
        10749 to "Romantik",
        878 to "Bilim Kurgu",
        53 to "Gerilim",
        10752 to "Savaş",
        37 to "Vahşi Batı",
        10759 to "Aksiyon & Macera",
        10765 to "Bilim Kurgu & Fantazi",
        10768 to "Savaş & Politik",
        10767 to "Talk Show"
    )

    val filterableGenres: List<Pair<Int, String>> = listOf(
        878 to "Bilim Kurgu",
        18 to "Dram",
        53 to "Gerilim",
        80 to "Suç",
        9648 to "Gizem",
        28 to "Aksiyon",
        35 to "Komedi",
        14 to "Fantastik",
        36 to "Tarih",
        27 to "Korku",
        10765 to "Bilim Kurgu & Fantazi"
    )

    val languageLabelsTr: Map<String, String> = mapOf(
        "en" to "İngilizce",
        "tr" to "Türkçe",
        "ko" to "Korece",
        "ja" to "Japonca",
        "fr" to "Fransızca",
        "de" to "Almanca",
        "es" to "İspanyolca",
        "it" to "İtalyanca",
        "sv" to "İsveççe",
        "da" to "Danca"
    )

    fun genreName(id: Int): String = namesTr[id] ?: "Tür #$id"
}

data class EmbedPlayerSource(
    val id: String,
    val title: String,
    val sourceUrl: String,
    val recommended: Boolean = false,
    val fast: Boolean = false,
    val ads: Boolean = false,
    val resumable: Boolean = false,
    val isFromRepo: Boolean = false,
    val repoName: String = "",
    val languagesLabel: String = "",
    val isDirectStream: Boolean = false,
    val requiresTemplateSetup: Boolean = false,
    val isSearchFallback: Boolean = false
)

data class SourceRepository(
    val repoId: String,
    val inputOrShortcode: String,
    val resolvedRepoUrl: String,
    val name: String,
    val description: String,
    val lastSyncedAtMs: Long,
    val lastError: String? = null
)

data class RepoSourceItem(
    val sourceId: String,
    val repoId: String,
    val repoName: String,
    val name: String,
    val description: String,
    val iconUrl: String?,
    val languagesLabel: String,
    val tvTypesCsv: String,
    val pluginUrl: String,
    val derivedSiteUrl: String?,
    val customUrlTemplate: String,
    val statusCode: Int,
    val isEnabled: Boolean,
    val sortOrder: Int
) {
    val effectiveTemplate: String
        get() {
            val custom = customUrlTemplate.trim()
            if (custom.isNotBlank()) return custom
            val derived = derivedSiteUrl?.trim()?.trimEnd('/').orEmpty()
            return when {
                derived.isBlank() -> ""
                derived.contains("{id}") ||
                    derived.contains("{title}") ||
                    derived.contains("{query}") ||
                    derived.contains("{season}") ||
                    derived.contains("{episode}") -> derived
                derived.endsWith(".m3u8", ignoreCase = true) ||
                    derived.endsWith(".mp4", ignoreCase = true) ||
                    derived.endsWith(".mkv", ignoreCase = true) ||
                    derived.endsWith(".webm", ignoreCase = true) -> derived
                else -> "$derived/?s={title}"
            }
        }

    val hasExplicitTemplate: Boolean
        get() {
            val custom = customUrlTemplate.trim()
            if (custom.isNotBlank()) return true
            val derived = derivedSiteUrl?.trim().orEmpty()
            return derived.contains("{id}") ||
                derived.contains("{title}") ||
                derived.contains("{query}") ||
                derived.contains("{season}") ||
                derived.contains("{episode}") ||
                derived.endsWith(".m3u8", ignoreCase = true) ||
                derived.endsWith(".mp4", ignoreCase = true)
        }

    val isSearchFallbackTemplate: Boolean
        get() = !hasExplicitTemplate && !derivedSiteUrl.isNullOrBlank()

    val isPlayableNow: Boolean
        get() = effectiveTemplate.isNotBlank()
}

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

@Serializable
data class PersonCreditWork(
    val media: MediaItem,
    val rolesLabel: String,
    val characterOrJob: String
)

@Serializable
data class PersonFullDetail(
    val person: PersonItem,
    val works: List<PersonCreditWork>
)

data class EpisodeWatchHistory(
    val mediaId: Int,
    val mediaType: MediaType,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String,
    val voteAverage: Double,
    val updatedAtMs: Long
) {
    val mediaKey: String get() = "${mediaType.apiValue}_$mediaId"
    val progressRatio: Float
        get() = if (durationMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class AiReviewSummary(
    val overallSummary: String,
    val sentimentLabel: String,
    val pros: List<String>,
    val cons: List<String>,
    val audienceFit: String,
    val fromCache: Boolean = false
)

@Serializable
enum class CalendarBucket {
    TODAY,
    UPCOMING,
    AIRED_OR_RECENT
}

@Serializable
data class TvCalendarEntry(
    val showId: Int,
    val showTitle: String,
    val posterPath: String?,
    val backdropPath: String?,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeName: String,
    val airDate: String,
    val bucket: CalendarBucket,
    val sourceLabel: String
)

@Serializable
data class MovieCalendarEntry(
    val movieId: Int,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String,
    val genresLabel: String,
    val bucket: CalendarBucket
)

@Serializable
data class HomeRailsBundle(
    val mediaType: MediaType,
    val trendingDay: List<MediaItem>,
    val trendingWeek: List<MediaItem>,
    val popular: List<MediaItem>,
    val onAirOrNowPlaying: List<MediaItem>,
    val topRated: List<MediaItem>,
    val upcomingMovies: List<MediaItem> = emptyList(),
    val isLive: Boolean = false
)

data class DiscoverFilterState(
    val mediaTypeFilter: MediaType? = null,
    val selectedGenreId: Int? = null,
    val selectedPeopleIds: Set<Int> = emptySet(),
    val extraSelectedPeople: Map<Int, PersonItem> = emptyMap(),
    val peopleFilterMode: PeopleFilterMode = PeopleFilterMode.OR,
    val eraOption: DiscoverEraOption = DiscoverEraOption.ALL,
    val minRating: Float = 0f,
    val minVotes: Int = 0,
    val languageCode: String? = null,
    val sortOption: DiscoverSortOption = DiscoverSortOption.TASTE_DESC,
    val onlyUnwatched: Boolean = false
)

data class RottenTomatoesScores(
    val found: Boolean,
    val criticsScore: Int? = null,
    val criticsState: String? = null,
    val audienceScore: Int? = null,
    val consensus: String? = null,
    val url: String? = null
)

data class CinephilePersona(
    val archetypeTitle: String,
    val summary: String,
    val signatureStyle: String,
    val strengths: List<String>,
    val blindSpots: List<String>,
    val source: String = "baseline"
)

data class TmdbAccountSession(
    val sessionId: String,
    val accountId: Int,
    val username: String,
    val name: String = "",
    val avatarPath: String? = null
)

data class TmdbAccountSyncSummary(
    val pulledWatchedCount: Int,
    val pulledWatchlistCount: Int,
    val pulledRatedCount: Int,
    val pushedCount: Int,
    val syncedAtMs: Long
)

data class LocalDatabaseStats(
    val mediaCount: Int,
    val peopleCount: Int,
    val episodeHistoryCount: Int,
    val favoritePeopleCount: Int,
    val watchedCount: Int,
    val watchlistCount: Int
)

data class ImageCacheStats(
    val usedBytes: Long = 0L,
    val maxBytes: Long = 512L * 1024L * 1024L,
    val fileCount: Int = 0
)

data class TmdbDataCacheStats(
    val totalRecords: Int = 0,
    val totalBytes: Long = 0L,
    val detailCount: Int = 0,
    val personCount: Int = 0,
    val seasonCount: Int = 0,
    val homeAndCalendarCount: Int = 0,
    val queryCount: Int = 0
)

data class AppCacheStats(
    val imageCache: ImageCacheStats = ImageCacheStats(),
    val tmdbDataCache: TmdbDataCacheStats = TmdbDataCacheStats()
)


