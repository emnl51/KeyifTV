package com.cinandro.tv.data.remote

import com.cinandro.tv.domain.model.EpisodeWatchHistory
import com.cinandro.tv.domain.model.FavoritePerson
import com.cinandro.tv.domain.model.FeedbackAction
import com.cinandro.tv.domain.model.MediaComment
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.SupabaseSession
import com.cinandro.tv.domain.model.UserMediaInteraction
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import java.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class SupabaseAuthUserDto(
    val id: String = "",
    val email: String? = null,
    @SerialName("user_metadata") val userMetadata: Map<String, String>? = null
)

@Serializable
private data class SupabaseAuthResponseDto(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    val user: SupabaseAuthUserDto? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null
)

@Serializable
private data class SupabaseProfileRow(
    val id: String = "",
    val username: String = ""
)

@Serializable
data class SupabaseWatchlistRow(
    @SerialName("user_id") val userId: String,
    val id: Int,
    val type: String,
    val adult: Boolean = false,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("release_date") val releaseDate: String = "2000-01-01",
    val title: String = "",
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("user_rating") val userRating: Double? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class SupabaseHistoryRow(
    @SerialName("user_id") val userId: String,
    @SerialName("media_id") val mediaId: Int,
    val type: String,
    val season: Int = 0,
    val episode: Int = 0,
    val duration: Double = 0.0,
    @SerialName("last_position") val lastPosition: Double = 0.0,
    val completed: Boolean = false,
    val adult: Boolean = false,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("release_date") val releaseDate: String = "2000-01-01",
    val title: String = "",
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("updated_at") val updatedAt: String? = null
)

@Serializable
data class SupabaseRatingRow(
    @SerialName("user_id") val userId: String,
    @SerialName("media_id") val mediaId: Int,
    val type: String,
    val rating: Double,
    val review: String? = null,
    val title: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String = "2000-01-01",
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val adult: Boolean = false,
    @SerialName("updated_at") val updatedAt: String? = null
)

@Serializable
data class SupabaseFavoritePersonRow(
    @SerialName("user_id") val userId: String,
    @SerialName("person_id") val personId: Int,
    val name: String,
    val role: String = "Yönetmen / Oyuncu",
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("added_at") val addedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null
)

@Serializable
data class SupabaseFeedbackRow(
    @SerialName("user_id") val userId: String,
    @SerialName("media_key") val mediaKey: String,
    @SerialName("media_id") val mediaId: Int,
    @SerialName("media_type") val mediaType: String,
    val title: String,
    val action: String,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null
)

@Serializable
data class SupabaseCommentRow(
    val id: String = "",
    @SerialName("user_id") val userId: String = "",
    @SerialName("author_name") val authorName: String = "Kullanıcı",
    @SerialName("media_id") val mediaId: Int = 0,
    val type: String = "movie",
    val body: String = "",
    @SerialName("is_spoiler") val isSpoiler: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = ""
)

data class CloudSyncPayload(
    val cloudMediaItems: List<MediaItem>,
    val interactions: List<UserMediaInteraction>,
    val episodeHistories: List<EpisodeWatchHistory>,
    val favorites: List<FavoritePerson>,
    val feedbackMap: Map<String, FeedbackAction>
)

/**
 * Direct Supabase GoTrue Auth + PostgREST client matching the exact schema in
 * src/utils/supabase/setup-sql.ts so Android TV and the web app share identical user data.
 */
class SupabaseTvClient {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
        }
    }

    suspend fun signInWithPassword(
        supabaseUrl: String,
        anonKey: String,
        email: String,
        password: String
    ): Result<SupabaseSession> = runCatching {
        require(supabaseUrl.isNotBlank() && anonKey.isNotBlank()) {
            "Supabase URL ve Anon Key Ayarlar veya Hesap ekranından tanımlanmalıdır."
        }
        val response = client.post("$supabaseUrl/auth/v1/token?grant_type=password") {
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("email", email.trim())
                    put("password", password)
                }
            )
        }
        val bodyText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            val err = runCatching { json.decodeFromString<SupabaseAuthResponseDto>(bodyText) }.getOrNull()
            throw IllegalStateException(err?.errorDescription ?: err?.msg ?: "Giriş başarısız (${response.status.value})")
        }
        val dto = json.decodeFromString<SupabaseAuthResponseDto>(bodyText)
        val userId = dto.user?.id.orEmpty()
        require(userId.isNotBlank() && dto.accessToken.isNotBlank()) { "Geçersiz oturum yanıtı." }
        val profileName = fetchProfileUsername(supabaseUrl, anonKey, userId, dto.accessToken)
            ?: dto.user?.email?.substringBefore("@")
            ?: "Sinefil"

        SupabaseSession(
            userId = userId,
            email = dto.user?.email ?: email.trim(),
            username = profileName,
            accessToken = dto.accessToken,
            refreshToken = dto.refreshToken,
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + dto.expiresIn
        )
    }

    suspend fun signUp(
        supabaseUrl: String,
        anonKey: String,
        email: String,
        password: String,
        username: String
    ): Result<SupabaseSession?> = runCatching {
        require(supabaseUrl.isNotBlank() && anonKey.isNotBlank()) {
            "Supabase URL ve Anon Key tanımlı değil."
        }
        val cleanName = username.trim().ifBlank { email.trim().substringBefore("@") }
        val response = client.post("$supabaseUrl/auth/v1/signup") {
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("email", email.trim())
                    put("password", password)
                    put("data", buildJsonObject { put("username", cleanName) })
                }
            )
        }
        val bodyText = response.bodyAsText()
        if (!response.status.isSuccess()) {
            val err = runCatching { json.decodeFromString<SupabaseAuthResponseDto>(bodyText) }.getOrNull()
            throw IllegalStateException(err?.errorDescription ?: err?.msg ?: "Kayıt başarısız (${response.status.value})")
        }
        val dto = json.decodeFromString<SupabaseAuthResponseDto>(bodyText)
        val userId = dto.user?.id.orEmpty()
        if (dto.accessToken.isBlank() || userId.isBlank()) {
            return@runCatching null // Email confirmation required
        }
        runCatching {
            client.post("$supabaseUrl/rest/v1/profiles") {
                header("apikey", anonKey)
                header(HttpHeaders.Authorization, "Bearer ${dto.accessToken}")
                header("Prefer", "resolution=merge-duplicates")
                contentType(ContentType.Application.Json)
                setBody(
                    buildJsonObject {
                        put("id", userId)
                        put("username", cleanName)
                    }
                )
            }
        }
        SupabaseSession(
            userId = userId,
            email = dto.user?.email ?: email.trim(),
            username = cleanName,
            accessToken = dto.accessToken,
            refreshToken = dto.refreshToken,
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + dto.expiresIn
        )
    }

    suspend fun sendPasswordResetEmail(
        supabaseUrl: String,
        anonKey: String,
        email: String
    ): Result<Unit> = runCatching {
        require(supabaseUrl.isNotBlank() && anonKey.isNotBlank()) {
            "Supabase URL ve Anon Key tanımlı değil."
        }
        val trimmed = email.trim()
        require(trimmed.contains("@")) { "Geçerli bir e-posta adresi girin." }
        val response = client.post("$supabaseUrl/auth/v1/recover") {
            header("apikey", anonKey)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("email", trimmed) })
        }
        if (!response.status.isSuccess()) {
            val bodyText = response.bodyAsText()
            val err = runCatching { json.decodeFromString<SupabaseAuthResponseDto>(bodyText) }.getOrNull()
            throw IllegalStateException(
                err?.errorDescription ?: err?.msg ?: "Şifre sıfırlama bağlantısı gönderilemedi (${response.status.value})."
            )
        }
        Unit
    }

    private suspend fun fetchProfileUsername(
        supabaseUrl: String,
        anonKey: String,
        userId: String,
        token: String
    ): String? = runCatching {
        val rows = client.get("$supabaseUrl/rest/v1/profiles") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("id", "eq.$userId")
            parameter("select", "id,username")
            parameter("limit", 1)
        }.body<List<SupabaseProfileRow>>()
        rows.firstOrNull()?.username?.takeIf { it.isNotBlank() }
    }.getOrNull()

    suspend fun fetchCloudState(
        supabaseUrl: String,
        anonKey: String,
        session: SupabaseSession
    ): Result<CloudSyncPayload> = runCatching {
        require(supabaseUrl.isNotBlank() && anonKey.isNotBlank()) { "Supabase yapılandırılmamış." }
        val authHeader = "Bearer ${session.accessToken}"

        val watchlist = client.get("$supabaseUrl/rest/v1/watchlist") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, authHeader)
            parameter("user_id", "eq.${session.userId}")
            parameter("limit", 500)
        }.body<List<SupabaseWatchlistRow>>()

        val histories = client.get("$supabaseUrl/rest/v1/histories") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, authHeader)
            parameter("user_id", "eq.${session.userId}")
            parameter("limit", 500)
        }.body<List<SupabaseHistoryRow>>()

        val ratings = client.get("$supabaseUrl/rest/v1/ratings") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, authHeader)
            parameter("user_id", "eq.${session.userId}")
            parameter("limit", 500)
        }.body<List<SupabaseRatingRow>>()

        val favorites = client.get("$supabaseUrl/rest/v1/favorite_people") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, authHeader)
            parameter("user_id", "eq.${session.userId}")
            parameter("deleted_at", "is.null")
            parameter("limit", 500)
        }.body<List<SupabaseFavoritePersonRow>>()

        val feedbackRows = client.get("$supabaseUrl/rest/v1/recommendation_feedback") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, authHeader)
            parameter("user_id", "eq.${session.userId}")
            parameter("deleted_at", "is.null")
            parameter("limit", 500)
        }.body<List<SupabaseFeedbackRow>>()

        val cloudMedia = linkedMapOf<String, MediaItem>()
        val interactionsMap = linkedMapOf<String, UserMediaInteraction>()
        val episodeHistories = mutableListOf<EpisodeWatchHistory>()

        fun ensureMedia(
            id: Int,
            typeRaw: String,
            title: String,
            poster: String?,
            backdrop: String?,
            releaseDate: String,
            voteAvg: Double,
            adult: Boolean
        ) {
            val mType = MediaType.fromRaw(typeRaw)
            val key = "${mType.apiValue}_$id"
            if (!cloudMedia.containsKey(key)) {
                cloudMedia[key] = MediaItem(
                    id = id,
                    mediaType = mType,
                    title = title.ifBlank { "#$id" },
                    originalTitle = "",
                    overview = "",
                    posterPath = poster,
                    backdropPath = backdrop,
                    releaseDate = releaseDate,
                    voteAverage = voteAvg,
                    voteCount = 150,
                    popularity = 40.0,
                    runtimeMinutes = if (mType == MediaType.MOVIE) 120 else 48,
                    originalLanguage = "en",
                    originCountry = "US",
                    genreIds = emptyList(),
                    adult = adult
                )
            }
        }

        for (wl in watchlist) {
            val mType = MediaType.fromRaw(wl.type)
            val key = "${mType.apiValue}_${wl.id}"
            ensureMedia(wl.id, wl.type, wl.title, wl.posterPath, wl.backdropPath, wl.releaseDate, wl.voteAverage, wl.adult)
            interactionsMap[key] = UserMediaInteraction(
                mediaId = wl.id,
                mediaType = mType,
                isWatched = false,
                inWatchlist = true,
                userRating = wl.userRating?.toFloat(),
                progressPositionMs = 0L,
                progressDurationMs = 0L,
                updatedAtMs = parseIsoMillis(wl.createdAt)
            )
        }

        for (h in histories) {
            val mType = MediaType.fromRaw(h.type)
            val key = "${mType.apiValue}_${h.mediaId}"
            ensureMedia(h.mediaId, h.type, h.title, h.posterPath, h.backdropPath, h.releaseDate, h.voteAverage, h.adult)
            val updatedAt = parseIsoMillis(h.updatedAt)
            val posMs = (h.lastPosition * 1000.0).toLong().coerceAtLeast(0L)
            val durMs = (h.duration * 1000.0).toLong().coerceAtLeast(0L)

            if (mType == MediaType.TV && h.season > 0 && h.episode > 0) {
                episodeHistories.add(
                    EpisodeWatchHistory(
                        mediaId = h.mediaId,
                        mediaType = mType,
                        seasonNumber = h.season,
                        episodeNumber = h.episode,
                        positionMs = posMs,
                        durationMs = durMs,
                        completed = h.completed,
                        title = h.title,
                        posterPath = h.posterPath,
                        backdropPath = h.backdropPath,
                        releaseDate = h.releaseDate,
                        voteAverage = h.voteAverage,
                        updatedAtMs = updatedAt
                    )
                )
            }

            val prev = interactionsMap[key]
            interactionsMap[key] = UserMediaInteraction(
                mediaId = h.mediaId,
                mediaType = mType,
                isWatched = h.completed || (prev?.isWatched == true),
                inWatchlist = if (h.completed) false else (prev?.inWatchlist == true),
                userRating = prev?.userRating,
                progressPositionMs = if (h.completed) 0L else posMs,
                progressDurationMs = durMs,
                updatedAtMs = maxOf(updatedAt, prev?.updatedAtMs ?: 0L)
            )
        }

        for (r in ratings) {
            val mType = MediaType.fromRaw(r.type)
            val key = "${mType.apiValue}_${r.mediaId}"
            ensureMedia(r.mediaId, r.type, r.title, r.posterPath, r.backdropPath, r.releaseDate, r.voteAverage, r.adult)
            val prev = interactionsMap[key]
            val updatedAt = parseIsoMillis(r.updatedAt)
            interactionsMap[key] = UserMediaInteraction(
                mediaId = r.mediaId,
                mediaType = mType,
                isWatched = true,
                inWatchlist = false,
                userRating = r.rating.toFloat(),
                userReview = r.review?.takeIf { it.isNotBlank() } ?: prev?.userReview,
                progressPositionMs = prev?.progressPositionMs ?: 0L,
                progressDurationMs = prev?.progressDurationMs ?: 0L,
                updatedAtMs = maxOf(updatedAt, prev?.updatedAtMs ?: 0L)
            )
        }

        val favPeople = favorites.map {
            FavoritePerson(
                personId = it.personId,
                name = it.name,
                primaryRoleLabel = it.role,
                profilePath = it.profilePath,
                addedAtMs = parseIsoMillis(it.addedAt)
            )
        }

        val fbMap = feedbackRows.associate {
            val action = if (it.action.equals("boost", ignoreCase = true)) FeedbackAction.BOOST else FeedbackAction.DISMISS
            it.mediaKey to action
        }

        CloudSyncPayload(
            cloudMediaItems = cloudMedia.values.toList(),
            interactions = interactionsMap.values.toList(),
            episodeHistories = episodeHistories,
            favorites = favPeople,
            feedbackMap = fbMap
        )
    }

    suspend fun upsertWatchlist(
        supabaseUrl: String,
        anonKey: String,
        session: SupabaseSession,
        media: MediaItem,
        add: Boolean
    ) {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return
        runCatching {
            if (add) {
                client.post("$supabaseUrl/rest/v1/watchlist") {
                    header("apikey", anonKey)
                    header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                    header("Prefer", "resolution=merge-duplicates")
                    contentType(ContentType.Application.Json)
                    setBody(
                        buildJsonObject {
                            put("user_id", session.userId)
                            put("id", media.id)
                            put("type", media.mediaType.apiValue)
                            put("adult", media.adult)
                            put("backdrop_path", media.backdropPath)
                            put("poster_path", media.posterPath)
                            put("release_date", normalizeSqlDate(media.releaseDate))
                            put("title", media.title)
                            put("vote_average", media.voteAverage)
                            put("source", "android-tv")
                        }
                    )
                }
            } else {
                client.delete("$supabaseUrl/rest/v1/watchlist") {
                    header("apikey", anonKey)
                    header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                    parameter("user_id", "eq.${session.userId}")
                    parameter("id", "eq.${media.id}")
                    parameter("type", "eq.${media.mediaType.apiValue}")
                }
            }
        }
    }

    suspend fun upsertHistory(
        supabaseUrl: String,
        anonKey: String,
        session: SupabaseSession,
        media: MediaItem,
        season: Int,
        episode: Int,
        positionMs: Long,
        durationMs: Long,
        completed: Boolean
    ) {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return
        runCatching {
            client.post("$supabaseUrl/rest/v1/histories?on_conflict=user_id,media_id,type,season,episode") {
                header("apikey", anonKey)
                header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                header("Prefer", "resolution=merge-duplicates")
                contentType(ContentType.Application.Json)
                setBody(
                    buildJsonObject {
                        put("user_id", session.userId)
                        put("media_id", media.id)
                        put("type", media.mediaType.apiValue)
                        put("season", season)
                        put("episode", episode)
                        put("duration", durationMs / 1000.0)
                        put("last_position", positionMs / 1000.0)
                        put("completed", completed)
                        put("adult", media.adult)
                        put("backdrop_path", media.backdropPath)
                        put("poster_path", media.posterPath)
                        put("release_date", normalizeSqlDate(media.releaseDate))
                        put("title", media.title)
                        put("vote_average", media.voteAverage)
                    }
                )
            }
        }
    }

    suspend fun upsertRating(
        supabaseUrl: String,
        anonKey: String,
        session: SupabaseSession,
        media: MediaItem,
        rating: Float,
        review: String? = null
    ) {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return
        runCatching {
            client.post("$supabaseUrl/rest/v1/ratings") {
                header("apikey", anonKey)
                header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                header("Prefer", "resolution=merge-duplicates")
                contentType(ContentType.Application.Json)
                setBody(
                    buildJsonObject {
                        put("user_id", session.userId)
                        put("media_id", media.id)
                        put("type", media.mediaType.apiValue)
                        put("rating", rating.toDouble())
                        if (!review.isNullOrBlank()) {
                            put("review", review.trim())
                        }
                        put("title", media.title)
                        put("poster_path", media.posterPath)
                        put("backdrop_path", media.backdropPath)
                        put("release_date", normalizeSqlDate(media.releaseDate))
                        put("vote_average", media.voteAverage)
                        put("adult", media.adult)
                    }
                )
            }
        }
    }

    suspend fun upsertFavoritePerson(
        supabaseUrl: String,
        anonKey: String,
        session: SupabaseSession,
        personId: Int,
        name: String,
        roleLabel: String,
        profilePath: String?,
        add: Boolean
    ) {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return
        runCatching {
            if (add) {
                client.post("$supabaseUrl/rest/v1/favorite_people") {
                    header("apikey", anonKey)
                    header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                    header("Prefer", "resolution=merge-duplicates")
                    contentType(ContentType.Application.Json)
                    setBody(
                        buildJsonObject {
                            put("user_id", session.userId)
                            put("person_id", personId)
                            put("name", name)
                            put("role", roleLabel)
                            put("profile_path", profilePath)
                        }
                    )
                }
            } else {
                client.delete("$supabaseUrl/rest/v1/favorite_people") {
                    header("apikey", anonKey)
                    header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                    parameter("user_id", "eq.${session.userId}")
                    parameter("person_id", "eq.$personId")
                }
            }
        }
    }

    suspend fun fetchComments(
        supabaseUrl: String,
        anonKey: String,
        mediaId: Int,
        mediaType: MediaType
    ): Result<List<MediaComment>> = runCatching {
        require(supabaseUrl.isNotBlank() && anonKey.isNotBlank()) { "Topluluk yorumları için Supabase ayarlı değil." }
        val rows = client.get("$supabaseUrl/rest/v1/comments") {
            header("apikey", anonKey)
            parameter("media_id", "eq.$mediaId")
            parameter("type", "eq.${mediaType.apiValue}")
            parameter("order", "created_at.desc")
            parameter("limit", 50)
        }.body<List<SupabaseCommentRow>>()

        rows.map {
            MediaComment(
                id = it.id,
                userId = it.userId,
                authorName = it.authorName,
                mediaId = it.mediaId,
                mediaType = MediaType.fromRaw(it.type),
                body = it.body,
                isSpoiler = it.isSpoiler,
                createdAtIso = it.createdAt,
                updatedAtIso = it.updatedAt
            )
        }
    }

    suspend fun postComment(
        supabaseUrl: String,
        anonKey: String,
        session: SupabaseSession,
        mediaId: Int,
        mediaType: MediaType,
        body: String,
        isSpoiler: Boolean
    ): Result<MediaComment> = runCatching {
        require(supabaseUrl.isNotBlank() && anonKey.isNotBlank()) { "Supabase yapılandırılmamış." }
        val response = client.post("$supabaseUrl/rest/v1/comments") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
            header("Prefer", "return=representation")
            contentType(ContentType.Application.Json)
            setBody(
                buildJsonObject {
                    put("user_id", session.userId)
                    put("author_name", session.username.ifBlank { "Kullanıcı" })
                    put("media_id", mediaId)
                    put("type", mediaType.apiValue)
                    put("body", body.trim())
                    put("is_spoiler", isSpoiler)
                }
            )
        }
        val rows = response.body<List<SupabaseCommentRow>>()
        val created = rows.firstOrNull() ?: throw IllegalStateException("Yorum kaydedilemedi.")
        MediaComment(
            id = created.id,
            userId = created.userId,
            authorName = created.authorName,
            mediaId = created.mediaId,
            mediaType = MediaType.fromRaw(created.type),
            body = created.body,
            isSpoiler = created.isSpoiler,
            createdAtIso = created.createdAt,
            updatedAtIso = created.updatedAt
        )
    }

    suspend fun deleteComment(
        supabaseUrl: String,
        anonKey: String,
        session: SupabaseSession,
        commentId: String
    ): Result<Unit> = runCatching {
        client.delete("$supabaseUrl/rest/v1/comments") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
            parameter("id", "eq.$commentId")
            parameter("user_id", "eq.${session.userId}")
        }
        Unit
    }

    private fun parseIsoMillis(raw: String?): Long {
        if (raw.isNullOrBlank()) return System.currentTimeMillis()
        return runCatching { Instant.parse(raw).toEpochMilli() }
            .getOrElse { System.currentTimeMillis() }
    }

    private fun normalizeSqlDate(raw: String): String {
        val trimmed = raw.trim()
        return if (Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(trimmed)) trimmed else "2000-01-01"
    }
}
