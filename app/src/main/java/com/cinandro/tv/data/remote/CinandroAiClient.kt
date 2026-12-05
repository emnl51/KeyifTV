package com.cinandro.tv.data.remote

import com.cinandro.tv.domain.model.AiReviewSummary
import com.cinandro.tv.domain.model.BuiltUserProfile
import com.cinandro.tv.domain.model.CinephilePersona
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.RottenTomatoesScores
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private data class AiReviewSummaryDto(
    val overallSummary: String = "",
    val sentimentLabel: String = "",
    val pros: List<String> = emptyList(),
    val cons: List<String> = emptyList(),
    val audienceFit: String = "",
    val fromCache: Boolean = false
)

@Serializable
private data class AiReviewSummaryResponseDto(
    val success: Boolean = false,
    val summary: AiReviewSummaryDto? = null,
    val error: String? = null
)

@Serializable
private data class RottenTomatoesScoresDto(
    val found: Boolean = false,
    val criticsScore: Int? = null,
    val criticsState: String? = null,
    val audienceScore: Int? = null,
    val consensus: String? = null,
    val url: String? = null
)

@Serializable
private data class RottenTomatoesResponseDto(
    val success: Boolean = false,
    val scores: RottenTomatoesScoresDto? = null,
    val error: String? = null
)

@Serializable
private data class CinephilePersonaDto(
    val archetypeTitle: String = "",
    val summary: String = "",
    val signatureStyle: String = "",
    val strengths: List<String> = emptyList(),
    val blindSpots: List<String> = emptyList()
)

@Serializable
private data class CinephilePersonaResponseDto(
    val success: Boolean = false,
    val source: String = "heuristic",
    val persona: CinephilePersonaDto? = null,
    val error: String? = null
)

/**
 * Calls Cinandro's server-side endpoints (/api/ai/review-summary, /api/ai/recommendations,
 * /api/ratings/rotten-tomatoes) so GEMINI_API_KEY never resides in the Android APK.
 */
class CinandroAiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            requestTimeoutMillis = 25_000
            connectTimeoutMillis = 10_000
        }
    }

    suspend fun fetchReviewSummary(
        apiBaseUrl: String,
        mediaId: Int,
        mediaType: MediaType,
        title: String,
        originalTitle: String,
        releaseYear: Int,
        accessToken: String? = null
    ): Result<AiReviewSummary> = runCatching {
        val base = apiBaseUrl.trim().trimEnd('/')
        require(base.startsWith("http://") || base.startsWith("https://")) {
            "AI Yorum Özeti için Ayarlar'dan Cinandro sunucu adresini tanımlayın."
        }
        val response = client.post("$base/api/ai/review-summary") {
            contentType(ContentType.Application.Json)
            if (!accessToken.isNullOrBlank()) {
                header(HttpHeaders.Authorization, "Bearer $accessToken")
            }
            setBody(
                buildJsonObject {
                    put("mediaId", mediaId)
                    put("mediaType", mediaType.apiValue)
                    put("title", title)
                    if (originalTitle.isNotBlank()) put("originalTitle", originalTitle)
                    if (releaseYear > 1900) put("releaseYear", releaseYear)
                }
            )
        }
        val body = response.bodyAsText()
        val parsed = json.decodeFromString<AiReviewSummaryResponseDto>(body)
        if (!response.status.isSuccess() || !parsed.success || parsed.summary == null) {
            throw IllegalStateException(parsed.error ?: "AI yorum özeti alınamadı.")
        }
        val s = parsed.summary
        AiReviewSummary(
            overallSummary = s.overallSummary,
            sentimentLabel = s.sentimentLabel,
            pros = s.pros,
            cons = s.cons,
            audienceFit = s.audienceFit,
            fromCache = s.fromCache
        )
    }

    suspend fun fetchRottenTomatoesScores(
        apiBaseUrl: String,
        mediaId: Int,
        mediaType: MediaType,
        title: String,
        originalTitle: String,
        releaseYear: Int
    ): Result<RottenTomatoesScores> = runCatching {
        val base = apiBaseUrl.trim().trimEnd('/')
        require(base.startsWith("http://") || base.startsWith("https://")) {
            "Rotten Tomatoes verisi için Cinandro sunucu adresi gerekli."
        }
        val response = client.get("$base/api/ratings/rotten-tomatoes") {
            parameter("mediaId", mediaId)
            parameter("mediaType", mediaType.apiValue)
            parameter("title", title)
            if (originalTitle.isNotBlank()) parameter("originalTitle", originalTitle)
            if (releaseYear > 1900) parameter("year", releaseYear.toString())
        }
        val parsed = json.decodeFromString<RottenTomatoesResponseDto>(response.bodyAsText())
        if (!response.status.isSuccess() || !parsed.success || parsed.scores == null) {
            throw IllegalStateException(parsed.error ?: "Rotten Tomatoes verisi bulunamadı.")
        }
        val sc = parsed.scores
        RottenTomatoesScores(
            found = sc.found,
            criticsScore = sc.criticsScore,
            criticsState = sc.criticsState,
            audienceScore = sc.audienceScore,
            consensus = sc.consensus,
            url = sc.url
        )
    }

    suspend fun fetchCinephilePersona(
        apiBaseUrl: String,
        profile: BuiltUserProfile,
        positiveMediaTitles: List<Pair<String, Float?>>,
        negativeMediaTitles: List<Pair<String, Float?>>,
        accessToken: String? = null
    ): Result<CinephilePersona> = runCatching {
        val base = apiBaseUrl.trim().trimEnd('/')
        require(base.startsWith("http://") || base.startsWith("https://")) {
            "Sunucu adresi tanımlı değil."
        }
        val diversity = ((profile.analytics.genreBreakdown.size.coerceAtMost(8) / 8.0) * 100.0).toInt().coerceIn(25, 98)
        val confidence = ((profile.analytics.totalWatchedCount.coerceAtMost(30) / 30.0) * 100.0).toInt().coerceIn(20, 98)

        val response = client.post("$base/api/ai/recommendations") {
            contentType(ContentType.Application.Json)
            if (!accessToken.isNullOrBlank()) {
                header(HttpHeaders.Authorization, "Bearer $accessToken")
            }
            setBody(
                buildJsonObject {
                    put("action", "cinephile_persona")
                    put(
                        "taste",
                        buildJsonObject {
                            put("totalWatched", profile.analytics.totalWatchedCount)
                            profile.analytics.averageRating?.let { put("averageRating", it) }
                            put("diversityIndex", diversity)
                            put("confidenceScore", confidence)
                            put(
                                "positiveTitles",
                                buildJsonArray {
                                    positiveMediaTitles.take(12).forEach { (title, rating) ->
                                        addJsonObject {
                                            put("title", title)
                                            if (rating != null) put("rating", rating.toDouble())
                                        }
                                    }
                                }
                            )
                            put(
                                "negativeTitles",
                                buildJsonArray {
                                    negativeMediaTitles.take(6).forEach { (title, rating) ->
                                        addJsonObject {
                                            put("title", title)
                                            if (rating != null) put("rating", rating.toDouble())
                                        }
                                    }
                                }
                            )
                            put(
                                "topPeople",
                                buildJsonArray {
                                    profile.personalAffinityPeople.take(8).forEach { p ->
                                        addJsonObject {
                                            put("name", p.name)
                                            put("role", p.primaryRole.labelTr)
                                            put("count", p.watchedCount)
                                        }
                                    }
                                }
                            )
                            put(
                                "topGenres",
                                buildJsonArray {
                                    profile.analytics.genreBreakdown.take(5).forEach { g ->
                                        addJsonObject {
                                            put("name", g.name)
                                            put("count", g.count)
                                        }
                                    }
                                }
                            )
                            put(
                                "topDecades",
                                buildJsonArray {
                                    profile.analytics.decadeBreakdown.take(4).forEach { d ->
                                        addJsonObject {
                                            put("decade", d.decade)
                                            put("count", d.count)
                                        }
                                    }
                                }
                            )
                        }
                    )
                }
            )
        }
        val parsed = json.decodeFromString<CinephilePersonaResponseDto>(response.bodyAsText())
        val persona = parsed.persona
        if (!response.status.isSuccess() || !parsed.success || persona == null) {
            throw IllegalStateException(parsed.error ?: "Sinefil DNA analizi alınamadı.")
        }
        CinephilePersona(
            archetypeTitle = persona.archetypeTitle,
            summary = persona.summary,
            signatureStyle = persona.signatureStyle,
            strengths = persona.strengths,
            blindSpots = persona.blindSpots,
            source = parsed.source
        )
    }
}
