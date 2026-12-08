package com.keyif.tv.cloudstream

import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

data class MatchedProviderBatch(
    val results: List<ProviderSearchResult>,
    val isAmbiguous: Boolean
)

/**
 * Normalizes titles and matches CloudStream provider `SearchResponse` items against
 * KeyifTV's TMDB `TmdbSearchContext` with explicit ambiguity flagging and TV episode preservation.
 */
object ProviderResultMatcher {

    private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val yearRegex = Regex("(19\\d{2}|20\\d{2})")
    private val noiseTokens = setOf(
        "1080p", "720p", "480p", "2160p", "4k", "uhd", "fhd", "hd",
        "dublaj", "altyazi", "turkce", "tr", "sub", "dub", "izle", "full"
    )

    fun isProviderCompatible(api: MainAPI, mediaTypeRaw: String): Boolean {
        val types = api.supportedTypes
        if (types.isEmpty()) return true
        return if (mediaTypeRaw.equals("tv", ignoreCase = true)) {
            types.any {
                it == TvType.TvSeries ||
                    it == TvType.Anime ||
                    it == TvType.Cartoon ||
                    it == TvType.AsianDrama ||
                    it == TvType.OVA ||
                    it == TvType.Documentary ||
                    it == TvType.Others ||
                    it == TvType.CustomMedia
            }
        } else {
            types.any {
                it == TvType.Movie ||
                    it == TvType.AnimeMovie ||
                    it == TvType.Documentary ||
                    it == TvType.Cartoon ||
                    it == TvType.Others ||
                    it == TvType.CustomMedia
            }
        }
    }

    fun matchAndRank(
        provider: MainAPI,
        context: TmdbSearchContext,
        rawResponses: List<SearchResponse>
    ): MatchedProviderBatch {
        if (rawResponses.isEmpty()) {
            return MatchedProviderBatch(results = emptyList(), isAmbiguous = false)
        }

        val normTitle = normalizeTitle(context.title)
        val normOriginal = normalizeTitle(context.originalTitle)
        val expectTv = context.mediaTypeRaw.equals("tv", ignoreCase = true)

        val scored = rawResponses
            .asSequence()
            .filter { it.url.isNotBlank() && it.name.isNotBlank() }
            .distinctBy { "${it.url.trim().lowercase(Locale.ROOT)}|${normalizeTitle(it.name)}" }
            .mapNotNull { resp ->
                scoreCandidate(
                    provider = provider,
                    context = context,
                    resp = resp,
                    normTitle = normTitle,
                    normOriginal = normOriginal,
                    expectTv = expectTv
                )
            }
            .sortedWith(
                compareByDescending<ProviderSearchResult> { it.matchScore }
                    .thenBy { it.title.length }
            )
            .toList()

        if (scored.isEmpty()) {
            return MatchedProviderBatch(results = emptyList(), isAmbiguous = false)
        }

        val top = scored.first()
        val second = scored.getOrNull(1)
        val closeSecondExists = second != null &&
            (top.matchScore - second.matchScore) <= 12 &&
            second.matchScore >= 55

        val ambiguous = closeSecondExists || (scored.size > 1 && top.matchScore < 72)

        val finalized = scored.take(6).mapIndexed { index, item ->
            val adjustedConfidence = when {
                ambiguous && (index == 0 || (top.matchScore - item.matchScore) <= 15) -> MatchConfidence.AMBIGUOUS
                else -> item.matchConfidence
            }
            item.copy(matchConfidence = adjustedConfidence)
        }

        return MatchedProviderBatch(results = finalized, isAmbiguous = ambiguous)
    }

    private fun scoreCandidate(
        provider: MainAPI,
        context: TmdbSearchContext,
        resp: SearchResponse,
        normTitle: String,
        normOriginal: String,
        expectTv: Boolean
    ): ProviderSearchResult? {
        var score = 0
        val reasons = mutableListOf<String>()

        val imdb = context.imdbId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (imdb != null && resp.url.lowercase(Locale.ROOT).contains(imdb)) {
            score += 120
            reasons += "IMDb eşleşmesi"
        }

        val candidateNames = buildList {
            add(normalizeTitle(resp.name))
            if (resp is AnimeSearchResponse && !resp.otherName.isNullOrBlank()) {
                add(normalizeTitle(resp.otherName!!))
            }
        }.filter { it.isNotEmpty() }.distinct()

        val titleScore = candidateNames.maxOfOrNull { cand ->
            computeTitleSimilarityScore(cand = cand, normTitle = normTitle, normOriginal = normOriginal)
        } ?: 0
        score += titleScore
        when {
            titleScore >= 75 -> reasons += "Tam başlık eşleşmesi"
            titleScore >= 45 -> reasons += "Yüksek başlık benzerliği"
            titleScore >= 25 -> reasons += "Kısmi başlık eşleşmesi"
        }

        val candType = resp.type
        val typeMatches = when {
            candType == null -> true
            expectTv -> candType in setOf(
                TvType.TvSeries,
                TvType.Anime,
                TvType.Cartoon,
                TvType.AsianDrama,
                TvType.OVA,
                TvType.Documentary
            )
            else -> candType in setOf(
                TvType.Movie,
                TvType.AnimeMovie,
                TvType.Documentary,
                TvType.Cartoon
            )
        }
        if (candType != null) {
            if (typeMatches) {
                score += 20
                reasons += if (expectTv) "Dizi türü" else "Film türü"
            } else {
                score -= 35
            }
        }

        val candYear = extractYear(resp)
        if (candYear != null && context.releaseYear > 0) {
            val diff = abs(candYear - context.releaseYear)
            when {
                diff == 0 -> {
                    score += 20
                    reasons += "Yıl ($candYear)"
                }
                diff == 1 -> {
                    score += 10
                    reasons += "Yakın yıl ($candYear)"
                }
                diff > 2 -> {
                    score -= 22
                }
            }
        }

        if (score < 35 || titleScore < 15) {
            return null
        }

        val confidence = when {
            score >= 95 -> MatchConfidence.EXACT
            score >= 72 -> MatchConfidence.HIGH
            else -> MatchConfidence.CANDIDATE
        }

        return ProviderSearchResult(
            providerId = provider.name,
            providerName = provider.name,
            providerLang = provider.lang,
            title = resp.name.trim(),
            url = resp.url.trim(),
            posterUrl = resp.posterUrl,
            year = candYear,
            tvTypeName = candType?.name ?: if (expectTv) "TvSeries" else "Movie",
            matchScore = score,
            matchConfidence = confidence,
            matchReason = reasons.joinToString(" · "),
            season = if (expectTv) context.season else 0,
            episode = if (expectTv) context.episode else 0,
            rawResponse = resp
        )
    }

    private fun computeTitleSimilarityScore(
        cand: String,
        normTitle: String,
        normOriginal: String
    ): Int {
        val targets = listOf(normTitle, normOriginal).filter { it.isNotEmpty() }.distinct()
        if (targets.isEmpty() || cand.isEmpty()) return 0

        var best = 0
        for (target in targets) {
            val score = when {
                cand == target -> 75
                cand.startsWith("$target ") || target.startsWith("$cand ") -> 52
                cand.contains(target) || target.contains(cand) -> 42
                else -> {
                    val candTokens = cand.split(' ').filter { it.isNotEmpty() }.toSet()
                    val targetTokens = target.split(' ').filter { it.isNotEmpty() }.toSet()
                    if (candTokens.isEmpty() || targetTokens.isEmpty()) {
                        0
                    } else {
                        val intersection = candTokens.intersect(targetTokens).size
                        val union = candTokens.union(targetTokens).size
                        val jaccard = intersection.toDouble() / union.toDouble()
                        (jaccard * 58).toInt()
                    }
                }
            }
            if (score > best) best = score
        }
        return best
    }

    fun normalizeTitle(raw: String): String {
        if (raw.isBlank()) return ""
        val trMapped = raw
            .replace('İ', 'i')
            .replace('I', 'i')
            .replace('ı', 'i')
            .replace('Ş', 's')
            .replace('ş', 's')
            .replace('Ğ', 'g')
            .replace('ğ', 'g')
            .replace('Ü', 'u')
            .replace('ü', 'u')
            .replace('Ö', 'o')
            .replace('ö', 'o')
            .replace('Ç', 'c')
            .replace('ç', 'c')
            .lowercase(Locale.ROOT)

        val noAccents = diacriticsRegex.replace(
            Normalizer.normalize(trMapped, Normalizer.Form.NFD),
            ""
        )
        val noParensYear = noAccents.replace(Regex("\\(\\s*(19\\d{2}|20\\d{2})\\s*\\)"), " ")
        val alphanumeric = noParensYear.replace(Regex("[^a-z0-9\\s]"), " ")
        return alphanumeric
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in noiseTokens }
            .joinToString(" ")
    }

    private fun extractYear(resp: SearchResponse): Int? {
        val explicit = when (resp) {
            is MovieSearchResponse -> resp.year
            is TvSeriesSearchResponse -> resp.year
            is AnimeSearchResponse -> resp.year
            else -> null
        }
        if (explicit != null && explicit in 1900..2100) return explicit
        return yearRegex.findAll(resp.name).lastOrNull()?.value?.toIntOrNull()
    }
}
