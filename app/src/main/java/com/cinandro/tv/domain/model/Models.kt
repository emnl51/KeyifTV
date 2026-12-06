package com.cinandro.tv.domain.model

import kotlinx.serialization.Serializable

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
        10759 to "Aksiyon & Macera",
        10751 to "Aile",
        16 to "Animasyon",
        99 to "Belgesel",
        878 to "Bilim Kurgu",
        10765 to "Bilim Kurgu & Fantazi",
        10762 to "Çocuk",
        18 to "Dram",
        14 to "Fantastik",
        53 to "Gerilim",
        9648 to "Gizem",
        10763 to "Haber",
        35 to "Komedi",
        27 to "Korku",
        12 to "Macera",
        10402 to "Müzik",
        10766 to "Pembe Dizi",
        10764 to "Reality",
        10749 to "Romantik",
        10752 to "Savaş",
        10768 to "Savaş & Politik",
        80 to "Suç",
        10767 to "Talk Show",
        36 to "Tarih",
        10770 to "TV Filmi",
        37 to "Vahşi Batı"
    )

    fun sortGenresTr(genres: Collection<Pair<Int, String>>): List<Pair<Int, String>> {
        val collator = java.text.Collator.getInstance(java.util.Locale("tr", "TR")).apply {
            strength = java.text.Collator.PRIMARY
        }
        return genres
            .distinctBy { it.first }
            .sortedWith { a, b -> collator.compare(a.second, b.second) }
    }

    val allTmdbGenres: List<Pair<Int, String>> =
        sortGenresTr(namesTr.entries.map { it.key to it.value })

    val filterableGenres: List<Pair<Int, String>> = allTmdbGenres

    fun mergeWithRemoteGenres(remoteGenres: List<GenreEntry>): List<Pair<Int, String>> {
        if (remoteGenres.isEmpty()) return allTmdbGenres
        val merged = LinkedHashMap<Int, String>(namesTr)
        for (remote in remoteGenres) {
            val trimmedName = remote.name.trim()
            if (remote.id > 0 && trimmedName.isNotEmpty() && !merged.containsKey(remote.id)) {
                merged[remote.id] = trimmedName
            }
        }
        return sortGenresTr(merged.entries.map { it.key to it.value })
    }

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
    val isSearchFallback: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val cookies: String? = null,
    val subtitles: List<StreamSubtitle> = emptyList(),
    val drmConfig: StreamDrmConfig? = null,
    val qualityLabel: String = "",
    val pluginId: String = ""
)

data class SourceRepository(
    val repoId: String,
    val inputOrShortcode: String,
    val resolvedRepoUrl: String,
    val name: String,
    val description: String,
    val lastSyncedAtMs: Long,
    val lastError: String? = null,
    val manifestVersion: Int = 1,
    val isConnected: Boolean = lastError.isNullOrBlank(),
    val pluginCount: Int = 0
)

data class InstalledPluginInfo(
    val pluginId: String,
    val repoId: String,
    val repoName: String,
    val name: String,
    val version: Int,
    val apiVersion: Int,
    val description: String,
    val authorsLabel: String,
    val language: String,
    val iconUrl: String?,
    val pluginUrl: String,
    val fileSize: Long,
    val fileHash: String?,
    val localPackagePath: String?,
    val isBundled: Boolean,
    val isEnabled: Boolean,
    val statusCode: Int,
    val failureCount: Int,
    val autoDisabledBySafeMode: Boolean,
    val lastError: String?,
    val installedAtMs: Long,
    val updatedAtMs: Long
)

data class PluginSettings(
    val safeModeEnabled: Boolean = false,
    val httpsOnly: Boolean = true,
    val maxPackageBytes: Long = 2L * 1024L * 1024L,
    val requestTimeoutMs: Long = 10_000L,
    val autoDisableThreshold: Int = 3
)

sealed interface PluginInstallState {
    data object Idle : PluginInstallState
    data class Downloading(val pluginId: String, val progressPercent: Int) : PluginInstallState
    data class Verifying(val pluginId: String) : PluginInstallState
    data class Installed(val pluginId: String) : PluginInstallState
    data class Failed(val pluginId: String, val message: String) : PluginInstallState
}

data class RepoConnectionTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val resolvedUrl: String,
    val repoName: String = "",
    val pluginCount: Int = 0,
    val errorMessage: String? = null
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
    val sourceLabel: String,
    val latestAiredSeason: Int = 0,
    val latestAiredEpisode: Int = 0
)

fun TvCalendarEntry.targetPlayableEpisode(): Pair<Int, Int> {
    return if (bucket == CalendarBucket.UPCOMING && latestAiredEpisode > 0) {
        latestAiredSeason.coerceAtLeast(1) to latestAiredEpisode.coerceAtLeast(1)
    } else {
        seasonNumber.coerceAtLeast(1) to episodeNumber.coerceAtLeast(1)
    }
}

fun formatWatchMinuteLabel(positionMs: Long): String {
    if (positionMs <= 0L) return "0. dk"
    val mins = positionMs / 60_000L
    return if (mins >= 1L) {
        "${mins}. dk"
    } else {
        "${(positionMs / 1_000L).coerceAtLeast(1L)} sn"
    }
}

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


