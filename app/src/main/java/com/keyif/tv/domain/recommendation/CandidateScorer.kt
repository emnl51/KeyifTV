package com.keyif.tv.domain.recommendation

import com.keyif.tv.domain.model.AffinityRecommendation
import com.keyif.tv.domain.model.BuiltUserProfile
import com.keyif.tv.domain.model.DiscoveryMode
import com.keyif.tv.domain.model.FeedbackAction
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.MatchedCreditReason
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MediaWithCredits
import com.keyif.tv.domain.model.PersonRole
import com.keyif.tv.domain.model.PreferredEra
import com.keyif.tv.domain.model.UserPreferences
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Scores & ranks candidate movies and series using:
 * 1. First-Class Person Affinity (favorites + watched creators/lead actors)
 * 2. Cast billing-order sorting prior to candidate evaluation
 * 3. Watchlist soft genre signals (on non-penalized genres)
 * 4. Serendipity discovery bridge for non-seed acclaimed titles
 * 5. Blended multi-credit sorting and MMR diversity reranking
 */
object CandidateScorer {

    private const val TALK_SHOW_GENRE_ID = 10767
    private const val MAX_MMR_POOL_SIZE = 140

    private val CREDIT_BILLING_COMPARATOR =
        compareBy<com.keyif.tv.domain.model.MediaCredit> {
            if (it.role == PersonRole.ACTOR) it.billingOrder else -1
        }.thenBy { it.personId }

    fun scoreAndRankCandidates(
        catalog: List<MediaWithCredits>,
        profile: BuiltUserProfile,
        preferences: UserPreferences,
        excludedKeys: Set<String>,
        feedbackMap: Map<String, FeedbackAction> = emptyMap()
    ): List<AffinityRecommendation> {
        val seedPeopleMap = profile.discoverySeedPeople.associateBy { it.id }
        val allPeopleMap = profile.allPeopleScores.associateBy { it.id }
        val scored = mutableListOf<AffinityRecommendation>()

        for (entry in catalog) {
            val media = entry.media
            val key = media.mediaKey
            if (media.adult || media.genreIds.contains(TALK_SHOW_GENRE_ID)) continue
            if (!preferences.showAnime && 16 in media.genreIds && media.originalLanguage.equals("ja", ignoreCase = true)) continue
            if (preferences.hiddenGenreIds.isNotEmpty() && preferences.hiddenGenreIds.any { it in media.genreIds }) continue
            if (key in excludedKeys || key in profile.analytics.watchedMediaKeys) continue
            if (feedbackMap[key] == FeedbackAction.DISMISS) continue
            if (media.voteAverage < preferences.minVoteAverage && media.voteCount < preferences.minVoteCount) continue
            if (media.voteCount < (preferences.minVoteCount / 2)) continue

            // Sort actor credits by billing order ascending BEFORE evaluating top-billed roles
            val sortedCredits = if (entry.credits.size > 1) {
                entry.credits.sortedWith(CREDIT_BILLING_COMPARATOR)
            } else {
                entry.credits
            }

            var creditScore = 0.0
            val matchedReasons = mutableListOf<MatchedCreditReason>()
            val seenPersonIds = mutableSetOf<Int>()

            for (credit in sortedCredits) {
                if (credit.personId in profile.penalizedPersonIds) continue
                if (credit.role == PersonRole.ACTOR && credit.billingOrder > 14) continue

                val personAffinity = seedPeopleMap[credit.personId] ?: allPeopleMap[credit.personId]
                if (personAffinity != null && seenPersonIds.add(credit.personId)) {
                    val roleFactor = when (credit.role) {
                        PersonRole.DIRECTOR -> 1.15
                        PersonRole.CREATOR, PersonRole.WRITER -> 1.0
                        PersonRole.ACTOR -> if (credit.billingOrder <= 1) 0.95 else 0.65
                    }
                    creditScore += (personAffinity.score.coerceAtLeast(3.5) * 0.68) * roleFactor
                    matchedReasons.add(
                        MatchedCreditReason(
                            personId = credit.personId,
                            name = credit.personName,
                            roleLabel = credit.role.labelTr,
                            profilePath = credit.profilePath
                        )
                    )
                }
            }

            // Context bonuses (genre affinity + soft watchlist genre signal + language + decade + quality)
            var contextBonus = 0.0
            for (gid in media.genreIds) {
                if (gid in profile.penalizedGenreIds) {
                    contextBonus -= 3.2
                } else {
                    val gAff = profile.genreAffinities[gid] ?: 0.0
                    if (gAff > 0.0) contextBonus += (gAff * 0.55).coerceAtMost(3.2)

                    val wlSignal = profile.watchlistGenreSignals[gid] ?: 0.0
                    if (wlSignal > 0.0) contextBonus += (wlSignal * 0.45).coerceAtMost(1.2)
                }
            }

            val lang = media.originalLanguage.lowercase()
            if (lang in profile.penalizedLanguages) {
                contextBonus -= 2.0
            } else {
                val langBonus = profile.languageAffinities[lang] ?: 0.0
                if (langBonus > 0.0) contextBonus += (langBonus * 0.35).coerceAtMost(1.3)
            }

            val year = media.releaseYear
            if (year >= 1920) {
                val decStart = if (year < 1980) 1970 else (year / 10) * 10
                val decBonus = profile.decadeAffinities[decStart] ?: 0.0
                if (decBonus > 0.0) contextBonus += (decBonus * 0.28).coerceAtMost(1.0)
                when (preferences.preferredEra) {
                    PreferredEra.ALL -> Unit
                    PreferredEra.MODERN -> contextBonus += if (year >= 2015) 1.35 else -0.75
                    PreferredEra.NINETIES_00S -> contextBonus += if (year in 1990..2014) 1.35 else -0.75
                    PreferredEra.CLASSIC -> contextBonus += if (year < 1990) 1.55 else -0.85
                }
            }

            val bayesianVote = (media.voteAverage * media.voteCount + 6.5 * 180.0) / (media.voteCount + 180.0)
            val qualityBonus = ((bayesianVote - 5.8) * 1.45).coerceAtLeast(0.0)
            val feedbackBoost = if (feedbackMap[key] == FeedbackAction.BOOST) 4.0 else 0.0

            val isSerendipity = matchedReasons.isEmpty()
            if (isSerendipity && contextBonus < 0.8 && qualityBonus < 2.2) continue

            val rawScore = creditScore + contextBonus + qualityBonus + feedbackBoost
            val baseOffset = if (isSerendipity) 52.0 else 54.0
            val affinityPercent = (baseOffset + ln(1.0 + rawScore.coerceAtLeast(0.0)) * 6.0)
                .roundToInt()
                .coerceIn(60, 98)

            val reasonText = buildTurkishReason(
                matchedReasons = matchedReasons,
                genreIds = media.genreIds,
                isSerendipity = isSerendipity,
                voteAverage = media.voteAverage
            )

            scored.add(
                AffinityRecommendation(
                    media = media,
                    affinityPercent = affinityPercent,
                    rawScore = (rawScore * 100.0).roundToInt() / 100.0,
                    matchedCredits = matchedReasons,
                    reasonText = reasonText,
                    isSerendipity = isSerendipity
                )
            )
        }

        // Blended sorting prevents weak 2-credit cameos from outranking strong auteur works
        val blendedSorted = scored.sortedByDescending { rec ->
            val multiCreditBonus = min(3.5, (rec.matchedCredits.size - 1).coerceAtLeast(0) * 2.0)
            rec.rawScore + multiCreditBonus
        }

        return rerankWithDiversityMMR(blendedSorted, preferences.discoveryMode)
    }

    fun rerankWithDiversityMMR(
        candidates: List<AffinityRecommendation>,
        mode: DiscoveryMode
    ): List<AffinityRecommendation> {
        if (candidates.size <= 2) return candidates
        val headLimit = min(candidates.size, MAX_MMR_POOL_SIZE)
        val remaining = candidates.subList(0, headLimit).toMutableList()
        val result = ArrayList<AffinityRecommendation>(candidates.size)

        val creatorPenaltyWeight = when (mode) {
            DiscoveryMode.FOCUSED -> 1.1
            DiscoveryMode.BALANCED -> 2.1
            DiscoveryMode.ADVENTUROUS -> 3.2
        }

        val selectedPersonCounts = mutableMapOf<Int, Int>()
        var consecutiveMovies = 0
        var consecutiveTv = 0

        while (remaining.isNotEmpty()) {
            var bestIdx = 0
            var bestMmrScore = Double.NEGATIVE_INFINITY

            for (i in remaining.indices) {
                val cand = remaining[i]
                var diversityPenalty = 0.0
                for (credit in cand.matchedCredits) {
                    val count = selectedPersonCounts[credit.personId] ?: 0
                    diversityPenalty += count * creatorPenaltyWeight
                }
                if (cand.media.mediaType == MediaType.MOVIE && consecutiveMovies >= 2) {
                    diversityPenalty += 2.6
                } else if (cand.media.mediaType == MediaType.TV && consecutiveTv >= 2) {
                    diversityPenalty += 2.6
                }

                val mmrScore = cand.rawScore - diversityPenalty
                if (mmrScore > bestMmrScore) {
                    bestMmrScore = mmrScore
                    bestIdx = i
                }
            }

            val chosen = remaining.removeAt(bestIdx)
            result.add(chosen)
            for (credit in chosen.matchedCredits) {
                selectedPersonCounts[credit.personId] = (selectedPersonCounts[credit.personId] ?: 0) + 1
            }
            if (chosen.media.mediaType == MediaType.MOVIE) {
                consecutiveMovies += 1
                consecutiveTv = 0
            } else {
                consecutiveTv += 1
                consecutiveMovies = 0
            }
        }
        if (headLimit < candidates.size) {
            result.addAll(candidates.subList(headLimit, candidates.size))
        }
        return result
    }

    private fun buildTurkishReason(
        matchedReasons: List<MatchedCreditReason>,
        genreIds: List<Int>,
        isSerendipity: Boolean,
        voteAverage: Double
    ): String {
        if (matchedReasons.isNotEmpty()) {
            val topCredit = matchedReasons.first()
            return if (matchedReasons.size > 1) {
                "${topCredit.name} (${topCredit.roleLabel}) ve +${matchedReasons.size - 1} künye eşleşmesi"
            } else {
                "${topCredit.name} · ${topCredit.roleLabel} imzasıyla yüksek uyum"
            }
        }
        val topGenre = genreIds.firstOrNull()?.let { GenreCatalog.genreName(it) }
        return if (isSerendipity && topGenre != null) {
            "$topGenre zevk profilinize uygun · ★ ${String.format("%.1f", voteAverage)} keşif"
        } else {
            "Beğeni profilinizle uyumlu yüksek puanlı yapım"
        }
    }
}
