package com.keyif.tv.data.remote

import android.util.Log
import com.keyif.tv.domain.model.AiReviewSummary
import com.keyif.tv.domain.model.BuiltUserProfile
import com.keyif.tv.domain.model.CinephilePersona
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.MediaCredit
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.PersonRole
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import com.keyif.tv.domain.cache.BoundedLruCache
import java.util.Locale

private const val TAG = "KeyifTvAiClient"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

/**
 * Embedded Firebase AI Logic (Gemini) client for Keyif TV.
 * Uses App Check attestation instead of client-side API keys, with streaming structured JSON
 * output and split-timeout failover from gemini-4-hydrogen to gemini-3.5-flash-lite.
 */
class KeyifTvAiClient {

    private val reviewSummaryCache = BoundedLruCache<String, AiReviewSummary>(maxEntries = 48)

    fun clearCache() {
        reviewSummaryCache.clear()
    }

    fun trimCache() {
        reviewSummaryCache.trimTo(16)
    }

    private val reviewSummarySchema = Schema.obj(
        properties = mapOf(
            "overallSummary" to Schema.string(
                description = "Yapımın eleştirel ve seyirci tepkilerini özetleyen 2-3 cümlelik akıcı Türkçe değerlendirme"
            ),
            "sentimentLabel" to Schema.string(
                description = "Kısa Türkçe duygu durumu etiketi (ör. Çok Olumlu, Olumlu, Karışık, Tartışmalı)"
            ),
            "pros" to Schema.array(
                items = Schema.string(),
                description = "Öne çıkan 3 güçlü yön (her biri kısa ve net Türkçe cümle)"
            ),
            "cons" to Schema.array(
                items = Schema.string(),
                description = "Eleştirilen 2-3 zayıf veya tartışmalı yön (her biri kısa Türkçe cümle)"
            ),
            "audienceFit" to Schema.string(
                description = "Bu yapımın hangi sinema/dizi zevkine hitap ettiğini anlatan 1-2 cümlelik Türkçe tavsiye"
            )
        )
    )

    private val personaSchema = Schema.obj(
        properties = mapOf(
            "archetypeTitle" to Schema.string(
                description = "2-5 kelimelik yaratıcı Türkçe sinefil arketip başlığı"
            ),
            "summary" to Schema.string(
                description = "Kullanıcının izleme geçmişi, puanları ve favori yönetmen/oyuncularını analiz eden 2-3 cümlelik Türkçe özet"
            ),
            "signatureStyle" to Schema.string(
                description = "Kullanıcının sinema/dizi seçki tarzını özetleyen 1 Türkçe cümle"
            ),
            "strengths" to Schema.array(
                items = Schema.string(),
                description = "Kullanıcının beğeni profilindeki 3 belirgin güçlü yön (Türkçe)"
            ),
            "blindSpots" to Schema.array(
                items = Schema.string(),
                description = "Keşfedebileceği 2 kör nokta veya yeni alan önerisi (Türkçe)"
            )
        )
    )

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        instructionText: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(instructionText) }
    )

    private val reviewSystemPrompt =
        "Sen deneyimli bir Türkçe sinema ve dizi eleştirmeni editörüsün. Sana verilen yapım künyesini ve izleyici/eleştirmen incelemelerini analiz ederek tarafsız, net ve bilgilendirici Türkçe özet JSON çıktısı üret."

    private val personaSystemPrompt =
        "Sen derinlikli film ve dizi kürasyonu yapan bir Sinefil DNA analistisin. Kullanıcının izlediği yapımları, verdiği yüksek/düşük puanları ve künye yakınlıklarını inceleyerek kişiselleştirilmiş, keskin gözlemler içeren Türkçe sinefil profili JSON çıktısı üret."

    private val primaryReviewModel by lazy {
        createStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, reviewSummarySchema, reviewSystemPrompt)
    }

    private val fallbackReviewModel by lazy {
        createStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, reviewSummarySchema, reviewSystemPrompt)
    }

    private val primaryPersonaModel by lazy {
        createStructuredModel(PRIMARY_MODEL, ThinkingLevel.LOW, personaSchema, personaSystemPrompt)
    }

    private val fallbackPersonaModel by lazy {
        createStructuredModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, personaSchema, personaSystemPrompt)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase(Locale.US)
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun streamJsonWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        prompt: String
    ): String {
        suspend fun collectStream(model: GenerativeModel): String {
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            return buffer.toString()
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { collectStream(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($PRIMARY_MODEL) hit transient error; failing over to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { collectStream(fallback) }
    }

    suspend fun fetchReviewSummary(
        media: MediaItem,
        credits: List<MediaCredit>,
        reviews: List<TmdbReviewEntry>,
        forceRefresh: Boolean = false
    ): Result<AiReviewSummary> {
        val cacheKey = media.mediaKey
        if (!forceRefresh) {
            reviewSummaryCache[cacheKey]?.let { cached ->
                return Result.success(cached.copy(fromCache = true))
            }
        }

        val prompt = buildReviewPrompt(media, credits, reviews)
        return try {
            val rawJson = streamJsonWithFallback(
                primary = primaryReviewModel,
                fallback = fallbackReviewModel,
                prompt = prompt
            )
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini modeli boş yanıt döndürdü."))
            }

            val obj = JSONObject(rawJson)
            val summary = AiReviewSummary(
                overallSummary = obj.optString("overallSummary").trim(),
                sentimentLabel = obj.optString("sentimentLabel", "Dengeli").trim(),
                pros = extractStringList(obj, "pros"),
                cons = extractStringList(obj, "cons"),
                audienceFit = obj.optString("audienceFit").trim(),
                fromCache = false
            )
            if (summary.overallSummary.isBlank()) {
                return Result.failure(IllegalStateException("AI özet metni oluşturulamadı."))
            }
            reviewSummaryCache.put(cacheKey, summary)
            Result.success(summary)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Review summary timed out after fallback attempt", e)
            Result.failure(IllegalStateException("AI özet isteği zaman aşımına uğradı. Lütfen tekrar deneyin."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate AI review summary", e)
            Result.failure(IllegalStateException(formatUserAiError(e, "AI yorum özeti oluşturulamadı.")))
        }
    }

    suspend fun fetchCinephilePersona(
        profile: BuiltUserProfile,
        positiveMediaTitles: List<Pair<String, Float?>>,
        negativeMediaTitles: List<Pair<String, Float?>>
    ): Result<CinephilePersona> {
        val prompt = buildPersonaPrompt(profile, positiveMediaTitles, negativeMediaTitles)
        return try {
            val rawJson = streamJsonWithFallback(
                primary = primaryPersonaModel,
                fallback = fallbackPersonaModel,
                prompt = prompt
            )
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Gemini modeli boş yanıt döndürdü."))
            }

            val obj = JSONObject(rawJson)
            val persona = CinephilePersona(
                archetypeTitle = obj.optString("archetypeTitle").trim(),
                summary = obj.optString("summary").trim(),
                signatureStyle = obj.optString("signatureStyle").trim(),
                strengths = extractStringList(obj, "strengths"),
                blindSpots = extractStringList(obj, "blindSpots"),
                source = "gemini"
            )
            if (persona.archetypeTitle.isBlank() || persona.summary.isBlank()) {
                return Result.failure(IllegalStateException("Sinefil DNA profili eksik üretildi."))
            }
            Result.success(persona)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Cinephile persona timed out after fallback attempt", e)
            Result.failure(IllegalStateException("Sinefil DNA analizi zaman aşımına uğradı. Lütfen tekrar deneyin."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate Cinephile DNA via Gemini", e)
            Result.failure(IllegalStateException(formatUserAiError(e, "Sinefil DNA analizi alınamadı.")))
        }
    }

    private fun buildReviewPrompt(
        media: MediaItem,
        credits: List<MediaCredit>,
        reviews: List<TmdbReviewEntry>
    ): String = buildString {
        val genres = media.genreIds.joinToString(", ") { GenreCatalog.genreName(it) }
        val directors = credits
            .filter { it.role == PersonRole.DIRECTOR || it.role == PersonRole.CREATOR }
            .distinctBy { it.personId }
            .take(3)
            .joinToString(", ") { it.personName }
        val cast = credits
            .filter { it.role == PersonRole.ACTOR }
            .sortedBy { it.billingOrder }
            .take(5)
            .joinToString(", ") { it.personName }

        appendLine("Aşağıdaki ${media.mediaType.turkishLabel} için Türkçe eleştiri ve seyirci özeti hazırla:")
        appendLine("Başlık: ${media.title}")
        if (media.originalTitle.isNotBlank() && !media.originalTitle.equals(media.title, ignoreCase = true)) {
            appendLine("Orijinal Başlık: ${media.originalTitle}")
        }
        if (media.releaseYear > 1900) appendLine("Yıl: ${media.releaseYear}")
        if (genres.isNotBlank()) appendLine("Türler: $genres")
        if (directors.isNotBlank()) appendLine("Yönetmen/Yaratıcı: $directors")
        if (cast.isNotBlank()) appendLine("Başlıca Oyuncular: $cast")
        appendLine(
            "TMDB Puanı: ${String.format(Locale.US, "%.1f", media.voteAverage)}/10 (${media.voteCount} oy)"
        )
        if (media.overview.isNotBlank()) {
            appendLine("Özet: ${media.overview.take(600)}")
        }
        appendLine()
        if (reviews.isNotEmpty()) {
            appendLine("TMDB İncelemeleri (${reviews.size} yorum):")
            reviews.forEachIndexed { idx, rev ->
                val ratingStr = rev.rating?.let { " [Puan: $it/10]" }.orEmpty()
                appendLine("${idx + 1}. ${rev.author}$ratingStr: ${rev.content}")
            }
        } else {
            appendLine("Not: TMDB üzerinde yazılı kullanıcı incelemesi bulunamadı. Yapımın konusu, türü, yaratıcı ekibi ve puan profili üzerinden genel eleştirel beklentiyi ve izleyici uyumunu değerlendir.")
        }
    }

    private fun buildPersonaPrompt(
        profile: BuiltUserProfile,
        positiveMediaTitles: List<Pair<String, Float?>>,
        negativeMediaTitles: List<Pair<String, Float?>>
    ): String = buildString {
        val analytics = profile.analytics
        val avgStr = analytics.averageRating?.let { String.format(Locale.US, "%.1f/10", it) } ?: "Belirgin değil"

        appendLine("Aşağıdaki kişisel izleme ve puanlama verilerine dayanarak bu kullanıcının Türkçe Sinefil DNA profilini çıkar:")
        appendLine("- Toplam İzlenen Yapım: ${analytics.totalWatchedCount} (${analytics.ratedCount} puanlı, Ortalama: $avgStr)")
        appendLine("- Baskın Künye Ekseni: ${analytics.roleInfluence.dominantAxisLabel} (Yönetmen %${analytics.roleInfluence.directorPercent}, Senarist %${analytics.roleInfluence.writerPercent}, Oyuncu %${analytics.roleInfluence.actorPercent})")

        val genres = analytics.genreBreakdown.filter { !it.isPenalized }.take(6)
            .joinToString(", ") { "${it.name} (${it.count})" }
        if (genres.isNotBlank()) appendLine("- Baskın Türler: $genres")

        if (analytics.penalizedGenres.isNotEmpty()) {
            appendLine("- Düşük Puan Alan / Cezalı Türler: ${analytics.penalizedGenres.joinToString(", ")}")
        }

        val decades = analytics.decadeBreakdown.take(4)
            .joinToString(", ") { "${it.decade} (${it.count})" }
        if (decades.isNotBlank()) appendLine("- Dönem Dağılımı: $decades")

        val people = profile.personalAffinityPeople.take(10)
            .joinToString(", ") { "${it.name} [${it.primaryRole.labelTr}, ${it.watchedCount} yapım, %${it.affinityPercent}]" }
        if (people.isNotBlank()) appendLine("- Öne Çıkan Favori Kişiler: $people")

        if (positiveMediaTitles.isNotEmpty()) {
            val posStr = positiveMediaTitles.take(14).joinToString(", ") { (title, rating) ->
                if (rating != null) "$title (${rating.toInt()}/10)" else title
            }
            appendLine("- Sevdiği / Yüksek Puanladığı Yapımlar: $posStr")
        }

        if (negativeMediaTitles.isNotEmpty()) {
            val negStr = negativeMediaTitles.take(6).joinToString(", ") { (title, rating) ->
                if (rating != null) "$title (${rating.toInt()}/10)" else title
            }
            appendLine("- Düşük Puanladığı Yapımlar: $negStr")
        }
    }

    private fun extractStringList(obj: JSONObject, key: String): List<String> {
        val arr = obj.optJSONArray(key) ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i).trim()
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private fun formatUserAiError(e: Exception, defaultMsg: String): String {
        val msg = e.message.orEmpty()
        return when {
            "app check" in msg.lowercase(Locale.US) || "403" in msg ->
                "Firebase App Check doğrulaması başarısız oldu (403). Uygulama yapılandırmasını kontrol edin."
            e is QuotaExceededException || "429" in msg ->
                "Gemini kullanım kotası geçici olarak doldu. Kısa süre sonra tekrar deneyin."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: defaultMsg
        }
    }
}
