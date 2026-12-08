package com.keyif.tv.data.remote

import com.keyif.tv.config.ProjectApiConfig
import com.keyif.tv.domain.model.CalendarBucket
import com.keyif.tv.domain.model.DiscoverSortOption
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.GenreEntry
import com.keyif.tv.domain.model.HomeRailsBundle
import com.keyif.tv.domain.model.MediaCredit
import com.keyif.tv.domain.model.MediaFullDetail
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MediaVideoItem
import com.keyif.tv.domain.model.MediaWithCredits
import com.keyif.tv.domain.model.MovieCalendarEntry
import com.keyif.tv.domain.model.PersonCreditWork
import com.keyif.tv.domain.model.PersonFullDetail
import com.keyif.tv.domain.model.PersonItem
import com.keyif.tv.domain.model.PersonRole
import com.keyif.tv.domain.model.TmdbAccountSession
import com.keyif.tv.domain.model.TvCalendarEntry
import com.keyif.tv.domain.model.TvEpisodeItem
import com.keyif.tv.domain.model.TvSeasonSummary
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class TmdbPagedResponse(
    val results: List<TmdbMediaDto> = emptyList()
)

@Serializable
private data class TmdbMultiSearchResponse(
    val results: List<TmdbMultiDto> = emptyList()
)

@Serializable
private data class TmdbMultiDto(
    val id: Int,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val popularity: Double = 0.0,
    @SerialName("original_language") val originalLanguage: String = "en",
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    val adult: Boolean = false
)

@Serializable
private data class TmdbMediaDto(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val popularity: Double = 0.0,
    @SerialName("original_language") val originalLanguage: String = "en",
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    val adult: Boolean = false
)

@Serializable
private data class TmdbGenreDto(
    val id: Int,
    val name: String = ""
)

@Serializable
private data class TmdbGenresListResponse(
    val genres: List<TmdbGenreDto> = emptyList()
)

@Serializable
private data class TmdbExternalIdsDto(
    val id: Int = 0,
    @SerialName("imdb_id") val imdbId: String? = null
)

@Serializable
private data class TmdbCreatorDto(
    val id: Int,
    val name: String,
    @SerialName("profile_path") val profilePath: String? = null
)

@Serializable
private data class TmdbSeasonDto(
    val id: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    val name: String = "",
    @SerialName("episode_count") val episodeCount: Int = 0,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    val overview: String = ""
)

@Serializable
private data class TmdbVideoDto(
    val id: String = "",
    val key: String = "",
    val name: String = "",
    val site: String = "",
    val type: String = "",
    val official: Boolean = false
)

@Serializable
private data class TmdbVideosContainerDto(
    val results: List<TmdbVideoDto> = emptyList()
)

@Serializable
private data class TmdbImageDto(
    @SerialName("file_path") val filePath: String = ""
)

@Serializable
private data class TmdbImagesContainerDto(
    val backdrops: List<TmdbImageDto> = emptyList()
)

@Serializable
private data class TmdbCreditsResponse(
    val cast: List<TmdbCastDto> = emptyList(),
    val crew: List<TmdbCrewDto> = emptyList()
)

@Serializable
private data class TmdbCastDto(
    val id: Int,
    val name: String,
    @SerialName("profile_path") val profilePath: String? = null,
    val character: String? = null,
    val order: Int = 99
)

@Serializable
private data class TmdbCrewDto(
    val id: Int,
    val name: String,
    @SerialName("profile_path") val profilePath: String? = null,
    val job: String? = null,
    val department: String? = null
)

@Serializable
private data class TmdbEpisodeDto(
    val id: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val name: String = "",
    val overview: String = "",
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0
)

@Serializable
private data class TmdbDetailDto(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val popularity: Double = 0.0,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @SerialName("original_language") val originalLanguage: String = "en",
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    val genres: List<TmdbGenreDto> = emptyList(),
    val adult: Boolean = false,
    val status: String = "",
    @SerialName("created_by") val createdBy: List<TmdbCreatorDto> = emptyList(),
    val seasons: List<TmdbSeasonDto> = emptyList(),
    val credits: TmdbCreditsResponse? = null,
    val videos: TmdbVideosContainerDto? = null,
    val images: TmdbImagesContainerDto? = null,
    val recommendations: TmdbPagedResponse? = null,
    val similar: TmdbPagedResponse? = null,
    @SerialName("next_episode_to_air") val nextEpisodeToAir: TmdbEpisodeDto? = null,
    @SerialName("last_episode_to_air") val lastEpisodeToAir: TmdbEpisodeDto? = null
)

@Serializable
private data class TmdbSeasonDetailDto(
    val id: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    val episodes: List<TmdbEpisodeDto> = emptyList()
)

@Serializable
private data class TmdbPersonCreditItemDto(
    val id: Int,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val popularity: Double = 0.0,
    @SerialName("original_language") val originalLanguage: String = "en",
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    val adult: Boolean = false,
    val character: String? = null,
    val job: String? = null,
    val department: String? = null
)

@Serializable
private data class TmdbPersonCombinedCreditsDto(
    val cast: List<TmdbPersonCreditItemDto> = emptyList(),
    val crew: List<TmdbPersonCreditItemDto> = emptyList()
)

@Serializable
private data class TmdbPersonDetailDto(
    val id: Int,
    val name: String = "",
    @SerialName("known_for_department") val knownForDepartment: String = "",
    @SerialName("profile_path") val profilePath: String? = null,
    val biography: String = "",
    val birthday: String? = null,
    @SerialName("place_of_birth") val placeOfBirth: String? = null,
    @SerialName("combined_credits") val combinedCredits: TmdbPersonCombinedCreditsDto? = null
)

@Serializable
private data class TmdbPersonSearchResultDto(
    val id: Int,
    val name: String = "",
    @SerialName("known_for_department") val knownForDepartment: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    val popularity: Double = 0.0
)

@Serializable
private data class TmdbPersonSearchResponse(
    val results: List<TmdbPersonSearchResultDto> = emptyList()
)

@Serializable
private data class TmdbTokenResponseDto(
    val success: Boolean = false,
    @SerialName("request_token") val requestToken: String? = null,
    @SerialName("status_message") val statusMessage: String? = null
)

@Serializable
private data class TmdbSessionResponseDto(
    val success: Boolean = false,
    @SerialName("session_id") val sessionId: String? = null,
    @SerialName("status_message") val statusMessage: String? = null
)

@Serializable
private data class TmdbAvatarTmdbDto(
    @SerialName("avatar_path") val avatarPath: String? = null
)

@Serializable
private data class TmdbAvatarDto(
    val tmdb: TmdbAvatarTmdbDto? = null
)

@Serializable
private data class TmdbAccountDto(
    val id: Int = 0,
    val username: String = "",
    val name: String = "",
    val avatar: TmdbAvatarDto? = null
)

@Serializable
private data class TmdbAccountRatedDto(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val popularity: Double = 0.0,
    @SerialName("original_language") val originalLanguage: String = "en",
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    val adult: Boolean = false,
    val rating: Double? = null
)

@Serializable
private data class TmdbAccountListResponse(
    @SerialName("total_pages") val totalPages: Int = 1,
    val results: List<TmdbAccountRatedDto> = emptyList()
)

@Serializable
private data class TmdbAccountListSummaryDto(
    val id: Int = 0,
    val name: String = ""
)

@Serializable
private data class TmdbAccountListsOverviewResponse(
    @SerialName("total_pages") val totalPages: Int = 1,
    val results: List<TmdbAccountListSummaryDto> = emptyList()
)

@Serializable
private data class TmdbCreateListResponseDto(
    val success: Boolean = false,
    @SerialName("list_id") val listId: Int = 0
)

@Serializable
private data class TmdbListDetailResponseDto(
    val id: Int = 0,
    @SerialName("total_pages") val totalPages: Int = 1,
    val items: List<TmdbAccountRatedDto> = emptyList()
)

@Serializable
private data class TmdbRatedEpisodeDto(
    @SerialName("show_id") val showId: Int = 0,
    @SerialName("season_number") val seasonNumber: Int = 0,
    @SerialName("episode_number") val episodeNumber: Int = 0,
    val name: String = "",
    val rating: Double? = null
)

@Serializable
private data class TmdbRatedEpisodesResponse(
    @SerialName("total_pages") val totalPages: Int = 1,
    val results: List<TmdbRatedEpisodeDto> = emptyList()
)

@Serializable
private data class TmdbReviewAuthorDetailsDto(
    val rating: Double? = null
)

@Serializable
private data class TmdbReviewDto(
    val id: String = "",
    val author: String = "",
    val content: String = "",
    @SerialName("author_details") val authorDetails: TmdbReviewAuthorDetailsDto? = null
)

@Serializable
private data class TmdbReviewsResponse(
    val results: List<TmdbReviewDto> = emptyList()
)

@Serializable
data class TmdbReviewEntry(
    val author: String,
    val rating: Double?,
    val content: String
)

data class TmdbRatedMediaEntry(
    val media: MediaItem,
    val userRating: Float
)

data class TmdbRatedEpisodeEntry(
    val tvId: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val rating: Float
)

data class TmdbAccountSyncPayload(
    val watchlist: List<MediaItem>,
    val ratedMovies: List<TmdbRatedMediaEntry>,
    val ratedTv: List<TmdbRatedMediaEntry>,
    val watchedMovies: List<MediaItem>,
    val favorites: List<MediaItem>,
    val ratedEpisodes: List<TmdbRatedEpisodeEntry>
)

/**
 * Full live TMDB v3 client directly from Android TV:
 * - Trending / Popular / Top Rated / Now Playing / On The Air hydration
 * - Live Discover with genre, people, sort, and page parameters
 * - Live Multi Search (Movies, TV Shows, People)
 * - Full Movie & TV Show Detail (credits, videos/trailers, images, seasons, related)
 * - TV Season Episode list
 * - Person full bio + combined_credits filmography
 * - Live TV & Movie Calendar lookups
 */
class TmdbTvClient(
    sharedClient: HttpClient? = null,
    private val isOnline: () -> Boolean = { true }
) {

    private val client = sharedClient ?: HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(
                Json {
                    ignoreUnknownKeys = true
                    coerceInputValues = true
                }
            )
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
        }
    }

    private val requestSemaphore = Semaphore(permits = 4)
    private val lenientJson = Json { ignoreUnknownKeys = true }

    private inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }

    private suspend fun <T> guardedRequest(
        retries: Int = 1,
        block: suspend () -> T
    ): T {
        if (!isOnline()) {
            throw IOException("İnternet bağlantısı yok")
        }
        return requestSemaphore.withPermit {
            var lastError: Throwable? = null
            for (attempt in 0..retries) {
                try {
                    return@withPermit block()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    lastError = t
                    if (attempt >= retries || t !is IOException) {
                        throw t
                    }
                    delay(260L * (attempt + 1))
                }
            }
            throw (lastError ?: IOException("İstek tamamlanamadı"))
        }
    }

    suspend fun fetchPopularCatalogWithCredits(
        apiKey: String,
        limitPerType: Int = 10
    ): Pair<List<MediaWithCredits>, List<PersonItem>> = coroutineScope {
        if (apiKey.isBlank() || !isOnline()) return@coroutineScope emptyList<MediaWithCredits>() to emptyList()

        val trendingMoviesDef = async {
            runCatchingCancellable {
                guardedRequest {
                    client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/trending/movie/week") {
                        parameter("api_key", apiKey)
                        parameter("language", "tr-TR")
                    }.body<TmdbPagedResponse>().results
                }
            }.getOrDefault(emptyList())
        }
        val topMoviesDef = async {
            runCatchingCancellable {
                guardedRequest {
                    client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/movie/top_rated") {
                        parameter("api_key", apiKey)
                        parameter("language", "tr-TR")
                    }.body<TmdbPagedResponse>().results
                }
            }.getOrDefault(emptyList())
        }
        val trendingTvDef = async {
            runCatchingCancellable {
                guardedRequest {
                    client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/trending/tv/week") {
                        parameter("api_key", apiKey)
                        parameter("language", "tr-TR")
                    }.body<TmdbPagedResponse>().results
                }
            }.getOrDefault(emptyList())
        }
        val onTheAirTvDef = async {
            runCatchingCancellable {
                guardedRequest {
                    client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/tv/on_the_air") {
                        parameter("api_key", apiKey)
                        parameter("language", "tr-TR")
                    }.body<TmdbPagedResponse>().results
                }
            }.getOrDefault(emptyList())
        }

        val movies = (trendingMoviesDef.await() + topMoviesDef.await())
            .distinctBy { it.id }
            .take(limitPerType)
        val tvShows = (trendingTvDef.await() + onTheAirTvDef.await())
            .distinctBy { it.id }
            .take(limitPerType)

        val peopleMap = mutableMapOf<Int, PersonItem>()
        val mediaList = mutableListOf<MediaWithCredits>()
        val targets = movies.map { it to MediaType.MOVIE } + tvShows.map { it to MediaType.TV }

        for ((idx, chunk) in targets.chunked(4).withIndex()) {
            val chunkCombined = chunk.map { (dto, type) ->
                async { hydrateWithCredits(apiKey, dto, type) }
            }.awaitAll()
            chunkCombined.forEach { (mwc, people) ->
                people.forEach { p -> peopleMap.putIfAbsent(p.id, p) }
                mediaList.add(mwc)
            }
            if (idx < (targets.size - 1) / 4) {
                delay(40L)
            }
        }
        mediaList to peopleMap.values.toList()
    }

    private suspend fun hydrateWithCredits(
        apiKey: String,
        dto: TmdbMediaDto,
        type: MediaType
    ): Pair<MediaWithCredits, List<PersonItem>> {
        val creditsResp = runCatchingCancellable {
            guardedRequest {
                client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/${type.apiValue}/${dto.id}/credits") {
                    parameter("api_key", apiKey)
                    parameter("language", "tr-TR")
                }.body<TmdbCreditsResponse>()
            }
        }.getOrNull()

        val (credits, people) = mapCreditsResponse(dto.id, type, emptyList(), creditsResp)
        val media = mapMediaDto(dto, type)
        return MediaWithCredits(media = media, credits = credits) to people
    }

    suspend fun fetchHomeRails(
        apiKey: String,
        mediaType: MediaType
    ): HomeRailsBundle = coroutineScope {
        if (apiKey.isBlank() || !isOnline()) {
            return@coroutineScope HomeRailsBundle(
                mediaType = mediaType,
                trendingDay = emptyList(),
                trendingWeek = emptyList(),
                popular = emptyList(),
                onAirOrNowPlaying = emptyList(),
                topRated = emptyList(),
                upcomingMovies = emptyList(),
                isLive = false
            )
        }
        suspend fun fetchEndpoint(path: String): List<MediaItem> = runCatchingCancellable {
            guardedRequest {
                client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/$path") {
                    parameter("api_key", apiKey)
                    parameter("language", "tr-TR")
                }.body<TmdbPagedResponse>().results.take(15).map { mapMediaDto(it, mediaType) }
            }
        }.getOrDefault(emptyList())

        val dayDef = async { fetchEndpoint("trending/${mediaType.apiValue}/day") }
        val weekDef = async { fetchEndpoint("trending/${mediaType.apiValue}/week") }
        val popDef = async { fetchEndpoint("${mediaType.apiValue}/popular") }
        val onAirDef = async {
            fetchEndpoint(if (mediaType == MediaType.MOVIE) "movie/now_playing" else "tv/on_the_air")
        }
        val topDef = async { fetchEndpoint("${mediaType.apiValue}/top_rated") }
        val upcomingDef = async {
            if (mediaType == MediaType.MOVIE) fetchEndpoint("movie/upcoming") else emptyList()
        }

        val day = dayDef.await()
        val week = weekDef.await()
        val pop = popDef.await()
        val onAir = onAirDef.await()
        val top = topDef.await()
        val upcoming = upcomingDef.await()

        HomeRailsBundle(
            mediaType = mediaType,
            trendingDay = day,
            trendingWeek = week,
            popular = pop,
            onAirOrNowPlaying = onAir,
            topRated = top,
            upcomingMovies = upcoming,
            isLive = day.isNotEmpty() || week.isNotEmpty() || pop.isNotEmpty()
        )
    }

    suspend fun searchPeopleOnly(
        apiKey: String,
        query: String
    ): List<PersonItem> {
        if (apiKey.isBlank() || query.trim().length < 2) return emptyList()
        return runCatchingCancellable {
            client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/search/person") {
                parameter("api_key", apiKey)
                parameter("language", "tr-TR")
                parameter("query", query.trim())
                parameter("include_adult", false)
            }.body<TmdbPersonSearchResponse>().results
                .sortedByDescending { it.popularity }
                .take(16)
                .map {
                    PersonItem(
                        id = it.id,
                        name = it.name,
                        knownForDepartment = it.knownForDepartment ?: "Acting",
                        profilePath = it.profilePath,
                        biography = ""
                    )
                }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchDiscover(
        apiKey: String,
        mediaType: MediaType,
        genreIds: Set<Int>,
        personIds: Set<Int>,
        sortOption: DiscoverSortOption,
        page: Int = 1,
        yearFrom: Int? = null,
        yearTo: Int? = null,
        minRating: Float = 0f,
        minVotes: Int = 50,
        languageCode: String? = null
    ): List<MediaWithCredits> = coroutineScope {
        if (apiKey.isBlank()) return@coroutineScope emptyList()
        val tmdbSort = when (sortOption) {
            DiscoverSortOption.TASTE_DESC -> "vote_average.desc"
            DiscoverSortOption.POPULARITY_DESC -> "popularity.desc"
            DiscoverSortOption.VOTE_AVERAGE_DESC -> "vote_average.desc"
            DiscoverSortOption.NEWEST_DESC ->
                if (mediaType == MediaType.MOVIE) "primary_release_date.desc" else "first_air_date.desc"
        }

        // Note: TMDB /discover/tv does not support with_people natively; handle via combined_credits when TV+personIds selected
        if (mediaType == MediaType.TV && personIds.isNotEmpty()) {
            val personWorks = personIds.take(3).map { pid ->
                async {
                    runCatchingCancellable {
                        fetchPersonFullDetail(apiKey, pid)?.works.orEmpty()
                            .map { it.media }
                            .filter { it.mediaType == MediaType.TV }
                    }.getOrDefault(emptyList())
                }
            }.awaitAll().flatten().distinctBy { it.id }
                .filter { item ->
                    (genreIds.isEmpty() || genreIds.any { it in item.genreIds }) &&
                        (yearFrom == null || item.releaseYear >= yearFrom) &&
                        (yearTo == null || (item.releaseYear in 1..yearTo)) &&
                        (minRating <= 0f || item.voteAverage >= minRating) &&
                        (minVotes <= 0 || item.voteCount >= minVotes) &&
                        (languageCode.isNullOrBlank() || item.originalLanguage.equals(languageCode, ignoreCase = true))
                }
                .take(16)

            return@coroutineScope personWorks.map { tvMedia ->
                async {
                    val creditsResp = runCatchingCancellable {
                        client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/tv/${tvMedia.id}/credits") {
                            parameter("api_key", apiKey)
                            parameter("language", "tr-TR")
                        }.body<TmdbCreditsResponse>()
                    }.getOrNull()
                    val (credits, _) = mapCreditsResponse(tvMedia.id, MediaType.TV, emptyList(), creditsResp)
                    MediaWithCredits(media = tvMedia, credits = credits)
                }
            }.awaitAll()
        }

        val effectiveMinVotes = maxOf(50, minVotes)
        val dateGteParam = if (mediaType == MediaType.MOVIE) "primary_release_date.gte" else "first_air_date.gte"
        val dateLteParam = if (mediaType == MediaType.MOVIE) "primary_release_date.lte" else "first_air_date.lte"

        val paged = client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/discover/${mediaType.apiValue}") {
            parameter("api_key", apiKey)
            parameter("language", "tr-TR")
            parameter("sort_by", tmdbSort)
            parameter("page", page.coerceAtLeast(1))
            parameter("vote_count.gte", effectiveMinVotes)
            if (minRating > 0f) {
                parameter("vote_average.gte", minRating)
            }
            if (yearFrom != null) {
                parameter(dateGteParam, "$yearFrom-01-01")
            }
            if (yearTo != null) {
                parameter(dateLteParam, "$yearTo-12-31")
            }
            if (!languageCode.isNullOrBlank()) {
                parameter("with_original_language", languageCode)
            }
            if (genreIds.isNotEmpty()) {
                parameter("with_genres", genreIds.joinToString(","))
            }
            if (personIds.isNotEmpty() && mediaType == MediaType.MOVIE) {
                parameter("with_people", personIds.joinToString("|"))
            }
        }.body<TmdbPagedResponse>()

        paged.results.take(16).map { dto ->
            async { hydrateWithCredits(apiKey, dto, mediaType).first }
        }.awaitAll()
    }

    suspend fun searchMulti(
        apiKey: String,
        query: String
    ): Pair<List<MediaItem>, List<PersonItem>> {
        if (apiKey.isBlank() || query.isBlank()) return emptyList<MediaItem>() to emptyList()
        val resp = client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/search/multi") {
            parameter("api_key", apiKey)
            parameter("language", "tr-TR")
            parameter("query", query.trim())
            parameter("include_adult", false)
        }.body<TmdbMultiSearchResponse>()

        val mediaItems = mutableListOf<MediaItem>()
        val people = mutableListOf<PersonItem>()
        for (item in resp.results) {
            when (item.mediaType) {
                "movie", "tv" -> {
                    val mType = MediaType.fromRaw(item.mediaType)
                    mediaItems.add(
                        MediaItem(
                            id = item.id,
                            mediaType = mType,
                            title = item.title ?: item.name ?: item.originalTitle ?: item.originalName ?: "İsimsiz",
                            originalTitle = item.originalTitle ?: item.originalName ?: "",
                            overview = item.overview,
                            posterPath = item.posterPath,
                            backdropPath = item.backdropPath,
                            releaseDate = item.releaseDate ?: item.firstAirDate ?: "",
                            voteAverage = item.voteAverage,
                            voteCount = item.voteCount,
                            popularity = item.popularity,
                            runtimeMinutes = if (mType == MediaType.MOVIE) 120 else 48,
                            originalLanguage = item.originalLanguage,
                            originCountry = "US",
                            genreIds = item.genreIds,
                            adult = item.adult
                        )
                    )
                }
                "person" -> {
                    people.add(
                        PersonItem(
                            id = item.id,
                            name = item.name ?: item.title ?: "Sanatçı",
                            knownForDepartment = item.knownForDepartment ?: "Acting",
                            profilePath = item.profilePath,
                            biography = ""
                        )
                    )
                }
            }
        }
        return mediaItems to people
    }

    suspend fun fetchMediaFullDetail(
        apiKey: String,
        mediaId: Int,
        mediaType: MediaType
    ): MediaFullDetail? {
        if (apiKey.isBlank()) return null
        val dto = client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/${mediaType.apiValue}/$mediaId") {
            parameter("api_key", apiKey)
            parameter("language", "tr-TR")
            parameter("append_to_response", "credits,videos,images,recommendations,similar")
            parameter("include_video_language", "tr,en,null")
            parameter("include_image_language", "null,tr,en")
        }.body<TmdbDetailDto>()

        // Fallback to English videos if Turkish videos came back empty
        val rawVideos = dto.videos?.results.orEmpty().ifEmpty {
            runCatchingCancellable {
                client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/${mediaType.apiValue}/$mediaId/videos") {
                    parameter("api_key", apiKey)
                    parameter("language", "en-US")
                }.body<TmdbVideosContainerDto>().results
            }.getOrDefault(emptyList())
        }

        val mappedVideos = rawVideos
            .filter { it.site.equals("YouTube", ignoreCase = true) && it.key.isNotBlank() }
            .sortedByDescending {
                val typeWeight = when (it.type) {
                    "Trailer" -> 3
                    "Teaser" -> 2
                    else -> 1
                }
                typeWeight * 10 + if (it.official) 5 else 0
            }
            .map {
                MediaVideoItem(
                    id = it.id,
                    key = it.key,
                    name = it.name,
                    site = it.site,
                    type = it.type,
                    official = it.official
                )
            }

        val (credits, _) = mapCreditsResponse(mediaId, mediaType, dto.createdBy, dto.credits)
        val runtime = dto.runtime ?: dto.episodeRunTime.firstOrNull() ?: if (mediaType == MediaType.MOVIE) 120 else 48
        val media = MediaItem(
            id = dto.id,
            mediaType = mediaType,
            title = dto.title ?: dto.name ?: dto.originalTitle ?: dto.originalName ?: "İsimsiz",
            originalTitle = dto.originalTitle ?: dto.originalName ?: "",
            overview = dto.overview,
            posterPath = dto.posterPath,
            backdropPath = dto.backdropPath,
            releaseDate = dto.releaseDate ?: dto.firstAirDate ?: "",
            voteAverage = dto.voteAverage,
            voteCount = dto.voteCount,
            popularity = dto.popularity,
            runtimeMinutes = runtime,
            originalLanguage = dto.originalLanguage,
            originCountry = dto.originCountry.firstOrNull() ?: "US",
            genreIds = dto.genres.map { it.id },
            adult = dto.adult
        )

        val seasons = dto.seasons
            .filter { it.seasonNumber > 0 || dto.seasons.size == 1 }
            .sortedBy { it.seasonNumber }
            .map {
                TvSeasonSummary(
                    id = it.id,
                    seasonNumber = it.seasonNumber,
                    name = it.name.ifBlank { "${it.seasonNumber}. Sezon" },
                    episodeCount = it.episodeCount,
                    airDate = it.airDate,
                    posterPath = it.posterPath,
                    overview = it.overview
                )
            }

        val related = ((dto.recommendations?.results.orEmpty()) + (dto.similar?.results.orEmpty()))
            .distinctBy { it.id }
            .filter { it.id != mediaId }
            .take(14)
            .map { mapMediaDto(it, mediaType) }

        val backdrops = dto.images?.backdrops.orEmpty()
            .mapNotNull { it.filePath.takeIf { p -> p.isNotBlank() } }
            .take(12)

        return MediaFullDetail(
            media = media,
            credits = credits,
            seasons = seasons,
            videos = mappedVideos,
            backdropImages = backdrops,
            relatedMedia = related,
            status = dto.status
        )
    }

    suspend fun fetchTvSeasonEpisodes(
        apiKey: String,
        tvId: Int,
        seasonNumber: Int
    ): List<TvEpisodeItem> {
        if (apiKey.isBlank()) return emptyList()
        val detail = client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/tv/$tvId/season/$seasonNumber") {
            parameter("api_key", apiKey)
            parameter("language", "tr-TR")
        }.body<TmdbSeasonDetailDto>()

        return detail.episodes.map { ep ->
            TvEpisodeItem(
                id = ep.id,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                name = ep.name.ifBlank { "${ep.episodeNumber}. Bölüm" },
                overview = ep.overview,
                stillPath = ep.stillPath,
                airDate = ep.airDate,
                runtimeMinutes = ep.runtime ?: 45,
                voteAverage = ep.voteAverage
            )
        }
    }

    suspend fun fetchPersonFullDetail(
        apiKey: String,
        personId: Int
    ): PersonFullDetail? {
        if (apiKey.isBlank()) return null
        val dto = client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/person/$personId") {
            parameter("api_key", apiKey)
            parameter("language", "tr-TR")
            parameter("append_to_response", "combined_credits")
        }.body<TmdbPersonDetailDto>()

        val bio = dto.biography.ifBlank {
            runCatchingCancellable {
                client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/person/$personId") {
                    parameter("api_key", apiKey)
                    parameter("language", "en-US")
                }.body<TmdbPersonDetailDto>().biography
            }.getOrDefault("")
        }

        val person = PersonItem(
            id = dto.id,
            name = dto.name,
            knownForDepartment = dto.knownForDepartment.ifBlank { "Acting" },
            profilePath = dto.profilePath,
            biography = bio,
            birthDate = dto.birthday,
            placeOfBirth = dto.placeOfBirth
        )

        val worksMap = linkedMapOf<String, PersonCreditWork>()
        val allCrew = dto.combinedCredits?.crew.orEmpty()
        val allCast = dto.combinedCredits?.cast.orEmpty()

        for (c in allCrew) {
            if (c.adult || c.genreIds.contains(10767)) continue
            val mType = if (c.mediaType.equals("tv", ignoreCase = true)) MediaType.TV else MediaType.MOVIE
            val role = PersonRole.fromJobOrDepartment(c.job, c.department, isCast = false)
            val key = "${mType.apiValue}_${c.id}"
            val media = MediaItem(
                id = c.id,
                mediaType = mType,
                title = c.title ?: c.name ?: c.originalTitle ?: c.originalName ?: "İsimsiz",
                originalTitle = c.originalTitle ?: c.originalName ?: "",
                overview = c.overview,
                posterPath = c.posterPath,
                backdropPath = c.backdropPath,
                releaseDate = c.releaseDate ?: c.firstAirDate ?: "",
                voteAverage = c.voteAverage,
                voteCount = c.voteCount,
                popularity = c.popularity,
                runtimeMinutes = if (mType == MediaType.MOVIE) 120 else 48,
                originalLanguage = c.originalLanguage,
                originCountry = "US",
                genreIds = c.genreIds,
                adult = c.adult
            )
            val existing = worksMap[key]
            worksMap[key] = if (existing == null) {
                PersonCreditWork(media = media, rolesLabel = role.labelTr, characterOrJob = c.job ?: role.labelTr)
            } else {
                val combinedRoles = (existing.rolesLabel.split(" & ") + role.labelTr).distinct().joinToString(" & ")
                existing.copy(rolesLabel = combinedRoles)
            }
        }

        for (c in allCast) {
            if (c.adult || c.genreIds.contains(10767)) continue
            val mType = if (c.mediaType.equals("tv", ignoreCase = true)) MediaType.TV else MediaType.MOVIE
            val key = "${mType.apiValue}_${c.id}"
            val media = MediaItem(
                id = c.id,
                mediaType = mType,
                title = c.title ?: c.name ?: c.originalTitle ?: c.originalName ?: "İsimsiz",
                originalTitle = c.originalTitle ?: c.originalName ?: "",
                overview = c.overview,
                posterPath = c.posterPath,
                backdropPath = c.backdropPath,
                releaseDate = c.releaseDate ?: c.firstAirDate ?: "",
                voteAverage = c.voteAverage,
                voteCount = c.voteCount,
                popularity = c.popularity,
                runtimeMinutes = if (mType == MediaType.MOVIE) 120 else 48,
                originalLanguage = c.originalLanguage,
                originCountry = "US",
                genreIds = c.genreIds,
                adult = c.adult
            )
            val existing = worksMap[key]
            worksMap[key] = if (existing == null) {
                PersonCreditWork(
                    media = media,
                    rolesLabel = PersonRole.ACTOR.labelTr,
                    characterOrJob = c.character ?: PersonRole.ACTOR.labelTr
                )
            } else {
                val combinedRoles = (existing.rolesLabel.split(" & ") + PersonRole.ACTOR.labelTr).distinct().joinToString(" & ")
                existing.copy(rolesLabel = combinedRoles)
            }
        }

        val sortedWorks = worksMap.values
            .sortedWith(compareByDescending<PersonCreditWork> { it.media.releaseYear }.thenByDescending { it.media.popularity })
            .take(60)

        return PersonFullDetail(person = person, works = sortedWorks)
    }

    suspend fun fetchCalendarEntries(
        apiKey: String,
        trackedTvSources: Map<Int, String>,
        trackedMovieIds: List<Int>
    ): Pair<List<TvCalendarEntry>, List<MovieCalendarEntry>> = coroutineScope {
        if (apiKey.isBlank() || !isOnline()) return@coroutineScope emptyList<TvCalendarEntry>() to emptyList()

        val today = LocalDate.now()
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))

        val tvDefs = trackedTvSources.keys.take(20).map { tvId ->
            async {
                runCatchingCancellable {
                    val dto = guardedRequest {
                        client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/tv/$tvId") {
                            parameter("api_key", apiKey)
                            parameter("language", "tr-TR")
                        }.body<TmdbDetailDto>()
                    }

                    val isOngoing = dto.status in setOf("Returning Series", "In Production", "Planned")
                    if (!isOngoing) return@runCatchingCancellable null

                    val candidates = listOfNotNull(dto.nextEpisodeToAir, dto.lastEpisodeToAir)
                    val ep = candidates.firstOrNull { cand ->
                        val date = runCatchingCancellable { LocalDate.parse(cand.airDate.orEmpty()) }.getOrNull()
                        date != null && !date.isBefore(weekStart) && !date.isAfter(weekEnd)
                    } ?: return@runCatchingCancellable null

                    val epDate = LocalDate.parse(ep.airDate!!)
                    val bucket = when {
                        epDate == today -> CalendarBucket.TODAY
                        epDate.isAfter(today) -> CalendarBucket.UPCOMING
                        else -> CalendarBucket.AIRED_OR_RECENT
                    }
                    val latestAired = dto.lastEpisodeToAir?.takeIf { it.episodeNumber > 0 }
                    val latestAiredSeason = latestAired?.seasonNumber
                        ?: if (bucket != CalendarBucket.UPCOMING) ep.seasonNumber else 0
                    val latestAiredEpisode = latestAired?.episodeNumber
                        ?: if (bucket != CalendarBucket.UPCOMING) ep.episodeNumber else 0
                    TvCalendarEntry(
                        showId = dto.id,
                        showTitle = dto.name ?: dto.originalName ?: "Dizi #$tvId",
                        posterPath = dto.posterPath,
                        backdropPath = dto.backdropPath,
                        seasonNumber = ep.seasonNumber,
                        episodeNumber = ep.episodeNumber,
                        episodeName = ep.name,
                        airDate = ep.airDate,
                        bucket = bucket,
                        sourceLabel = trackedTvSources[tvId] ?: "İzleniyor",
                        latestAiredSeason = latestAiredSeason,
                        latestAiredEpisode = latestAiredEpisode
                    )
                }.getOrNull()
            }
        }

        val movieDefs = trackedMovieIds.take(20).map { movieId ->
            async {
                runCatchingCancellable {
                    val dto = guardedRequest {
                        client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/movie/$movieId") {
                            parameter("api_key", apiKey)
                            parameter("language", "tr-TR")
                        }.body<TmdbDetailDto>()
                    }
                    val rel = dto.releaseDate.orEmpty()
                    val date = runCatchingCancellable { LocalDate.parse(rel) }.getOrNull() ?: return@runCatchingCancellable null
                    val recentThreshold = today.minusDays(30)
                    if (date.isBefore(recentThreshold)) return@runCatchingCancellable null
                    val bucket = when {
                        date == today -> CalendarBucket.TODAY
                        date.isAfter(today) -> CalendarBucket.UPCOMING
                        else -> CalendarBucket.AIRED_OR_RECENT
                    }
                    MovieCalendarEntry(
                        movieId = dto.id,
                        title = dto.title ?: dto.originalTitle ?: "Film #$movieId",
                        posterPath = dto.posterPath,
                        backdropPath = dto.backdropPath,
                        releaseDate = rel,
                        genresLabel = dto.genres.take(2).joinToString(" · ") {
                            GenreCatalog.genreName(it.id)
                        },
                        bucket = bucket
                    )
                }.getOrNull()
            }
        }

        val tvEntries = tvDefs.awaitAll().filterNotNull().sortedBy { it.airDate }
        val movieEntries = movieDefs.awaitAll().filterNotNull().sortedBy { it.releaseDate }
        tvEntries to movieEntries
    }

    suspend fun fetchDetailCreditRecommendations(
        apiKey: String,
        mediaId: Int,
        mediaType: MediaType,
        credits: List<MediaCredit>
    ): List<MediaItem> = coroutineScope {
        if (apiKey.isBlank() || credits.isEmpty()) return@coroutineScope emptyList()
        val seedDirectors = credits.filter {
            it.role == PersonRole.DIRECTOR || it.role == PersonRole.CREATOR || it.role == PersonRole.WRITER
        }.distinctBy { it.personId }.take(2)
        val seedCast = credits.filter { it.role == PersonRole.ACTOR }
            .sortedBy { it.billingOrder }
            .distinctBy { it.personId }
            .take(3)
        val seeds = (seedDirectors + seedCast).distinctBy { it.personId }.take(4)
        if (seeds.isEmpty()) return@coroutineScope emptyList()

        val collected = seeds.map { seed ->
            async {
                runCatchingCancellable {
                    fetchPersonFullDetail(apiKey, seed.personId)?.works.orEmpty()
                        .map { it.media }
                        .filter { !(it.id == mediaId && it.mediaType == mediaType) }
                        .take(8)
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()

        collected
            .distinctBy { it.mediaKey }
            .sortedWith(compareByDescending<MediaItem> { it.voteAverage }.thenByDescending { it.popularity })
            .take(14)
    }

    suspend fun loginTmdbAccount(
        apiKey: String,
        username: String,
        password: String
    ): Result<TmdbAccountSession> = runCatchingCancellable {
        require(apiKey.isNotBlank()) { "TMDB hesabı bağlamak için TMDB API anahtarı gerekli." }
        require(username.isNotBlank() && password.isNotBlank()) { "Kullanıcı adı ve şifre boş bırakılamaz." }

        val tokenResp = client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/authentication/token/new") {
            parameter("api_key", apiKey)
        }.body<TmdbTokenResponseDto>()
        val reqToken = tokenResp.requestToken
            ?: throw IllegalStateException(tokenResp.statusMessage ?: "TMDB istek anahtarı alınamadı.")

        val validateRes = client.post("${ProjectApiConfig.TMDB_API_BASE_URL}/authentication/token/validate_with_login") {
            parameter("api_key", apiKey)
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("username", username.trim())
                    put("password", password)
                    put("request_token", reqToken)
                }
            )
        }
        val validateBody = validateRes.bodyAsText()
        val validated = runCatchingCancellable { lenientJson.decodeFromString<TmdbTokenResponseDto>(validateBody) }.getOrNull()
        if (!validateRes.status.isSuccess() || validated?.success != true || validated.requestToken.isNullOrBlank()) {
            throw IllegalStateException(validated?.statusMessage ?: "TMDB kullanıcı adı veya şifre hatalı.")
        }

        val sessionRes = client.post("${ProjectApiConfig.TMDB_API_BASE_URL}/authentication/session/new") {
            parameter("api_key", apiKey)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("request_token", validated.requestToken) })
        }.body<TmdbSessionResponseDto>()

        val sessionId = sessionRes.sessionId
            ?: throw IllegalStateException(sessionRes.statusMessage ?: "TMDB oturumu başlatılamadı.")

        val account = client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/account") {
            parameter("api_key", apiKey)
            parameter("session_id", sessionId)
        }.body<TmdbAccountDto>()

        TmdbAccountSession(
            sessionId = sessionId,
            accountId = account.id,
            username = account.username.ifBlank { username.trim() },
            name = account.name,
            avatarPath = account.avatar?.tmdb?.avatarPath
        )
    }

    suspend fun logoutTmdbSession(apiKey: String, sessionId: String) {
        if (apiKey.isBlank() || sessionId.isBlank()) return
        runCatchingCancellable {
            client.delete("${ProjectApiConfig.TMDB_API_BASE_URL}/authentication/session") {
                parameter("api_key", apiKey)
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("session_id", sessionId) })
            }
        }
    }

    private val watchedListIdCache = ConcurrentHashMap<Int, Int>()

    private suspend fun resolveWatchedListId(
        apiKey: String,
        accountId: Int,
        sessionId: String,
        createIfMissing: Boolean
    ): Int? {
        watchedListIdCache[accountId]?.let { return it }
        val listsResp = runCatchingCancellable {
            client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/account/$accountId/lists") {
                parameter("api_key", apiKey)
                parameter("session_id", sessionId)
                parameter("page", 1)
            }.body<TmdbAccountListsOverviewResponse>()
        }.getOrNull()
        val existing = listsResp?.results?.firstOrNull {
            it.name.equals("Keyif TV Watched", ignoreCase = true) ||
                it.name.equals("Keyif TV İzlendi", ignoreCase = true) ||
                it.name.equals("Cinandro Watched", ignoreCase = true) ||
                it.name.equals("Cinandro İzlendi", ignoreCase = true)
        }
        if (existing != null && existing.id > 0) {
            watchedListIdCache[accountId] = existing.id
            return existing.id
        }
        if (!createIfMissing) return null
        val created = runCatchingCancellable {
            client.post("${ProjectApiConfig.TMDB_API_BASE_URL}/list") {
                parameter("api_key", apiKey)
                parameter("session_id", sessionId)
                contentType(ContentType.Application.Json)
                setBody(
                    buildJsonObject {
                        put("name", "Keyif TV Watched")
                        put("description", "Keyif TV otomatik izlenen filmler listesi")
                        put("language", "tr")
                    }
                )
            }.body<TmdbCreateListResponseDto>()
        }.getOrNull()
        val newId = created?.listId?.takeIf { created.success && it > 0 } ?: return null
        watchedListIdCache[accountId] = newId
        return newId
    }

    suspend fun fetchTmdbAccountLists(
        apiKey: String,
        accountId: Int,
        sessionId: String
    ): Result<TmdbAccountSyncPayload> = runCatchingCancellable {
        require(apiKey.isNotBlank() && sessionId.isNotBlank() && accountId > 0) {
            "TMDB hesap oturumu eksik."
        }
        coroutineScope {
            suspend fun <T> withRetry(block: suspend () -> T): T? {
                for (attempt in 0 until 3) {
                    val res = runCatchingCancellable { block() }
                    if (res.isSuccess) return res.getOrNull()
                    if (attempt < 2) delay(350L * (attempt + 1))
                }
                return null
            }

            suspend fun fetchPagedList(subpath: String): List<TmdbAccountRatedDto> {
                val first = withRetry {
                    client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/account/$accountId/$subpath") {
                        parameter("api_key", apiKey)
                        parameter("session_id", sessionId)
                        parameter("language", "tr-TR")
                        parameter("page", 1)
                        parameter("sort_by", "created_at.desc")
                    }.body<TmdbAccountListResponse>()
                } ?: return emptyList()
                val totalPages = first.totalPages.coerceAtLeast(1)
                if (totalPages == 1) return first.results
                val all = ArrayList<TmdbAccountRatedDto>(first.results.size * totalPages)
                all.addAll(first.results)
                val chunks = (2..totalPages).chunked(6)
                for ((idx, chunk) in chunks.withIndex()) {
                    val pageResults = chunk.map { p ->
                        async {
                            withRetry {
                                client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/account/$accountId/$subpath") {
                                    parameter("api_key", apiKey)
                                    parameter("session_id", sessionId)
                                    parameter("language", "tr-TR")
                                    parameter("page", p)
                                    parameter("sort_by", "created_at.desc")
                                }.body<TmdbAccountListResponse>().results
                            }.orEmpty()
                        }
                    }.awaitAll().flatten()
                    all.addAll(pageResults)
                    if (idx < chunks.lastIndex) delay(80L)
                }
                return all
            }

            suspend fun fetchWatchedListMovies(): List<TmdbAccountRatedDto> {
                val listId = resolveWatchedListId(apiKey, accountId, sessionId, createIfMissing = false)
                    ?: return emptyList()
                val first = withRetry {
                    client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/list/$listId") {
                        parameter("api_key", apiKey)
                        parameter("language", "tr-TR")
                        parameter("page", 1)
                    }.body<TmdbListDetailResponseDto>()
                } ?: return emptyList()
                val totalPages = first.totalPages.coerceAtLeast(1)
                if (totalPages == 1) return first.items
                val all = ArrayList<TmdbAccountRatedDto>(first.items.size * totalPages)
                all.addAll(first.items)
                val chunks = (2..totalPages).chunked(6)
                for ((idx, chunk) in chunks.withIndex()) {
                    val pageResults = chunk.map { p ->
                        async {
                            withRetry {
                                client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/list/$listId") {
                                    parameter("api_key", apiKey)
                                    parameter("language", "tr-TR")
                                    parameter("page", p)
                                }.body<TmdbListDetailResponseDto>().items
                            }.orEmpty()
                        }
                    }.awaitAll().flatten()
                    all.addAll(pageResults)
                    if (idx < chunks.lastIndex) delay(80L)
                }
                return all
            }

            suspend fun fetchRatedEpisodes(): List<TmdbRatedEpisodeEntry> {
                val first = withRetry {
                    client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/account/$accountId/rated/tv/episodes") {
                        parameter("api_key", apiKey)
                        parameter("session_id", sessionId)
                        parameter("language", "tr-TR")
                        parameter("page", 1)
                        parameter("sort_by", "created_at.desc")
                    }.body<TmdbRatedEpisodesResponse>()
                } ?: return emptyList()
                val totalPages = first.totalPages.coerceAtLeast(1)
                val allDtos = if (totalPages == 1) {
                    first.results
                } else {
                    val collected = ArrayList<TmdbRatedEpisodeDto>(first.results.size * totalPages)
                    collected.addAll(first.results)
                    val chunks = (2..totalPages).chunked(6)
                    for ((idx, chunk) in chunks.withIndex()) {
                        val pageResults = chunk.map { p ->
                            async {
                                withRetry {
                                    client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/account/$accountId/rated/tv/episodes") {
                                        parameter("api_key", apiKey)
                                        parameter("session_id", sessionId)
                                        parameter("language", "tr-TR")
                                        parameter("page", p)
                                        parameter("sort_by", "created_at.desc")
                                    }.body<TmdbRatedEpisodesResponse>().results
                                }.orEmpty()
                            }
                        }.awaitAll().flatten()
                        collected.addAll(pageResults)
                        if (idx < chunks.lastIndex) delay(80L)
                    }
                    collected
                }
                return allDtos.mapNotNull { ep ->
                    val score = ep.rating?.toFloat() ?: return@mapNotNull null
                    if (ep.showId <= 0 || ep.seasonNumber <= 0 || ep.episodeNumber <= 0) return@mapNotNull null
                    TmdbRatedEpisodeEntry(
                        tvId = ep.showId,
                        seasonNumber = ep.seasonNumber,
                        episodeNumber = ep.episodeNumber,
                        rating = score
                    )
                }
            }

            fun TmdbAccountRatedDto.toMedia(type: MediaType): MediaItem = MediaItem(
                id = id,
                mediaType = type,
                title = title ?: name ?: originalTitle ?: originalName ?: "#$id",
                originalTitle = originalTitle ?: originalName ?: "",
                overview = overview,
                posterPath = posterPath,
                backdropPath = backdropPath,
                releaseDate = releaseDate ?: firstAirDate ?: "",
                voteAverage = voteAverage,
                voteCount = voteCount,
                popularity = popularity,
                runtimeMinutes = if (type == MediaType.MOVIE) 120 else 48,
                originalLanguage = originalLanguage,
                originCountry = "US",
                genreIds = genreIds,
                adult = adult
            )

            val wlMoviesDef = async { fetchPagedList("watchlist/movies") }
            val wlTvDef = async { fetchPagedList("watchlist/tv") }
            val ratedMoviesDef = async { fetchPagedList("rated/movies") }
            val ratedTvDef = async { fetchPagedList("rated/tv") }
            val favMoviesDef = async { fetchPagedList("favorite/movies") }
            val favTvDef = async { fetchPagedList("favorite/tv") }
            val watchedMoviesDef = async { fetchWatchedListMovies() }
            val ratedEpisodesDef = async { fetchRatedEpisodes() }

            val watchlist = wlMoviesDef.await().map { it.toMedia(MediaType.MOVIE) } +
                wlTvDef.await().map { it.toMedia(MediaType.TV) }
            val ratedMovies = ratedMoviesDef.await().mapNotNull { dto ->
                val score = dto.rating?.toFloat() ?: return@mapNotNull null
                TmdbRatedMediaEntry(media = dto.toMedia(MediaType.MOVIE), userRating = score)
            }
            val ratedTv = ratedTvDef.await().mapNotNull { dto ->
                val score = dto.rating?.toFloat() ?: return@mapNotNull null
                TmdbRatedMediaEntry(media = dto.toMedia(MediaType.TV), userRating = score)
            }
            val watchedMovies = watchedMoviesDef.await().map { it.toMedia(MediaType.MOVIE) }
            val favorites = favMoviesDef.await().map { it.toMedia(MediaType.MOVIE) } +
                favTvDef.await().map { it.toMedia(MediaType.TV) }
            val ratedEpisodes = ratedEpisodesDef.await()

            TmdbAccountSyncPayload(
                watchlist = watchlist,
                ratedMovies = ratedMovies,
                ratedTv = ratedTv,
                watchedMovies = watchedMovies,
                favorites = favorites,
                ratedEpisodes = ratedEpisodes
            )
        }
    }

    suspend fun pushTmdbWatchlist(
        apiKey: String,
        accountId: Int,
        sessionId: String,
        mediaId: Int,
        mediaType: MediaType,
        inWatchlist: Boolean
    ): Boolean = runCatchingCancellable {
        if (apiKey.isBlank() || sessionId.isBlank() || accountId <= 0) return false
        val res = client.post("${ProjectApiConfig.TMDB_API_BASE_URL}/account/$accountId/watchlist") {
            parameter("api_key", apiKey)
            parameter("session_id", sessionId)
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("media_type", mediaType.apiValue)
                    put("media_id", mediaId)
                    put("watchlist", inWatchlist)
                }
            )
        }
        res.status.isSuccess()
    }.getOrDefault(false)

    suspend fun pushTmdbWatchedMovie(
        apiKey: String,
        accountId: Int,
        sessionId: String,
        mediaId: Int,
        watched: Boolean
    ): Boolean = runCatchingCancellable {
        if (apiKey.isBlank() || sessionId.isBlank() || accountId <= 0) return false
        val listId = resolveWatchedListId(
            apiKey = apiKey,
            accountId = accountId,
            sessionId = sessionId,
            createIfMissing = watched
        ) ?: return false
        val action = if (watched) "add_item" else "remove_item"
        val res = client.post("${ProjectApiConfig.TMDB_API_BASE_URL}/list/$listId/$action") {
            parameter("api_key", apiKey)
            parameter("session_id", sessionId)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("media_id", mediaId) })
        }
        res.status.isSuccess() || res.status.value == 403
    }.getOrDefault(false)

    suspend fun pushTmdbRating(
        apiKey: String,
        sessionId: String,
        mediaId: Int,
        mediaType: MediaType,
        rating: Float
    ): Boolean = runCatchingCancellable {
        if (apiKey.isBlank() || sessionId.isBlank()) return false
        val res = client.post("${ProjectApiConfig.TMDB_API_BASE_URL}/${mediaType.apiValue}/$mediaId/rating") {
            parameter("api_key", apiKey)
            parameter("session_id", sessionId)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("value", rating.toDouble()) })
        }
        res.status.isSuccess()
    }.getOrDefault(false)

    suspend fun deleteTmdbRating(
        apiKey: String,
        sessionId: String,
        mediaId: Int,
        mediaType: MediaType
    ): Boolean = runCatchingCancellable {
        if (apiKey.isBlank() || sessionId.isBlank()) return false
        val res = client.delete("${ProjectApiConfig.TMDB_API_BASE_URL}/${mediaType.apiValue}/$mediaId/rating") {
            parameter("api_key", apiKey)
            parameter("session_id", sessionId)
        }
        res.status.isSuccess()
    }.getOrDefault(false)

    suspend fun fetchMediaCreditsAndPeople(
        apiKey: String,
        mediaId: Int,
        mediaType: MediaType
    ): Pair<List<MediaCredit>, List<PersonItem>> = runCatchingCancellable {
        if (apiKey.isBlank()) return emptyList<MediaCredit>() to emptyList()
        val creditsResp = client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/${mediaType.apiValue}/$mediaId/credits") {
            parameter("api_key", apiKey)
            parameter("language", "tr-TR")
        }.body<TmdbCreditsResponse>()
        mapCreditsResponse(mediaId, mediaType, emptyList(), creditsResp)
    }.getOrDefault(emptyList<MediaCredit>() to emptyList())

    suspend fun fetchMediaReviews(
        apiKey: String,
        mediaId: Int,
        mediaType: MediaType
    ): List<TmdbReviewEntry> = coroutineScope {
        if (apiKey.isBlank()) return@coroutineScope emptyList()

        suspend fun loadForLanguage(lang: String): List<TmdbReviewDto> = runCatchingCancellable {
            client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/${mediaType.apiValue}/$mediaId/reviews") {
                parameter("api_key", apiKey)
                parameter("language", lang)
                parameter("page", 1)
            }.body<TmdbReviewsResponse>().results
        }.getOrDefault(emptyList())

        val trDef = async { loadForLanguage("tr-TR") }
        val enDef = async { loadForLanguage("en-US") }
        val combined = (trDef.await() + enDef.await())
            .distinctBy { it.id.ifBlank { it.author + it.content.take(40) } }
            .filter { it.content.isNotBlank() }
            .take(8)

        combined.map { dto ->
            val cleaned = dto.content
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(480)
            TmdbReviewEntry(
                author = dto.author.ifBlank { "İzleyici" },
                rating = dto.authorDetails?.rating,
                content = cleaned
            )
        }
    }

    suspend fun fetchAllTmdbGenres(apiKey: String): List<GenreEntry> = coroutineScope {
        if (apiKey.isBlank()) return@coroutineScope emptyList()

        suspend fun fetchForType(pathType: String): List<TmdbGenreDto> = runCatchingCancellable {
            client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/genre/$pathType/list") {
                parameter("api_key", apiKey)
                parameter("language", "tr-TR")
            }.body<TmdbGenresListResponse>().genres
        }.getOrDefault(emptyList())

        val movieDef = async { fetchForType("movie") }
        val tvDef = async { fetchForType("tv") }
        (movieDef.await() + tvDef.await())
            .asSequence()
            .filter { it.id > 0 && it.name.isNotBlank() }
            .distinctBy { it.id }
            .map { GenreEntry(id = it.id, name = it.name.trim()) }
            .toList()
    }

    suspend fun fetchImdbExternalId(
        apiKey: String,
        mediaId: Int,
        mediaType: MediaType
    ): String? {
        if (apiKey.isBlank() || mediaId <= 0) return null
        return runCatchingCancellable {
            guardedRequest {
                client.get("${ProjectApiConfig.TMDB_API_BASE_URL}/${mediaType.apiValue}/$mediaId/external_ids") {
                    parameter("api_key", apiKey)
                }.body<TmdbExternalIdsDto>().imdbId?.trim()?.takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private fun mapMediaDto(dto: TmdbMediaDto, type: MediaType): MediaItem = MediaItem(
        id = dto.id,
        mediaType = type,
        title = dto.title ?: dto.name ?: dto.originalTitle ?: dto.originalName ?: "İsimsiz",
        originalTitle = dto.originalTitle ?: dto.originalName ?: "",
        overview = dto.overview,
        posterPath = dto.posterPath,
        backdropPath = dto.backdropPath,
        releaseDate = dto.releaseDate ?: dto.firstAirDate ?: "",
        voteAverage = dto.voteAverage,
        voteCount = dto.voteCount,
        popularity = dto.popularity,
        runtimeMinutes = if (type == MediaType.MOVIE) 125 else 48,
        originalLanguage = dto.originalLanguage,
        originCountry = "US",
        genreIds = dto.genreIds,
        adult = dto.adult
    )

    private fun mapCreditsResponse(
        mediaId: Int,
        type: MediaType,
        createdBy: List<TmdbCreatorDto>,
        creditsResp: TmdbCreditsResponse?
    ): Pair<List<MediaCredit>, List<PersonItem>> {
        val credits = mutableListOf<MediaCredit>()
        val people = mutableListOf<PersonItem>()
        val seenKeys = mutableSetOf<String>()

        for (creator in createdBy) {
            val key = "${creator.id}_${PersonRole.CREATOR.name}"
            if (seenKeys.add(key)) {
                credits.add(
                    MediaCredit(
                        mediaId = mediaId,
                        mediaType = type,
                        personId = creator.id,
                        personName = creator.name,
                        profilePath = creator.profilePath,
                        role = PersonRole.CREATOR,
                        jobTitle = "Creator",
                        billingOrder = -2
                    )
                )
                people.add(
                    PersonItem(
                        id = creator.id,
                        name = creator.name,
                        knownForDepartment = "Writing",
                        profilePath = creator.profilePath,
                        biography = ""
                    )
                )
            }
        }

        creditsResp?.crew
            ?.filter {
                val job = it.job.orEmpty()
                job in setOf("Director", "Screenplay", "Writer", "Creator", "Showrunner")
            }
            ?.take(8)
            ?.forEach { cr ->
                val role = PersonRole.fromJobOrDepartment(cr.job, cr.department, isCast = false)
                val key = "${cr.id}_${role.name}"
                if (seenKeys.add(key)) {
                    credits.add(
                        MediaCredit(
                            mediaId = mediaId,
                            mediaType = type,
                            personId = cr.id,
                            personName = cr.name,
                            profilePath = cr.profilePath,
                            role = role,
                            jobTitle = cr.job ?: role.labelTr,
                            billingOrder = 0
                        )
                    )
                    people.add(
                        PersonItem(
                            id = cr.id,
                            name = cr.name,
                            knownForDepartment = cr.department ?: "Directing",
                            profilePath = cr.profilePath,
                            biography = ""
                        )
                    )
                }
            }

        creditsResp?.cast
            ?.sortedBy { it.order }
            ?.take(12)
            ?.forEach { ca ->
                val key = "${ca.id}_${PersonRole.ACTOR.name}"
                if (seenKeys.add(key)) {
                    credits.add(
                        MediaCredit(
                            mediaId = mediaId,
                            mediaType = type,
                            personId = ca.id,
                            personName = ca.name,
                            profilePath = ca.profilePath,
                            role = PersonRole.ACTOR,
                            jobTitle = "Actor",
                            characterName = ca.character,
                            billingOrder = ca.order
                        )
                    )
                    people.add(
                        PersonItem(
                            id = ca.id,
                            name = ca.name,
                            knownForDepartment = "Acting",
                            profilePath = ca.profilePath,
                            biography = ""
                        )
                    )
                }
            }

        return credits to people
    }
}
