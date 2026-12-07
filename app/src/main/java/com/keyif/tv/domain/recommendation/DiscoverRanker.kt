package com.keyif.tv.domain.recommendation

import com.keyif.tv.domain.model.BuiltUserProfile
import com.keyif.tv.domain.model.DiscoverEvaluationResult
import com.keyif.tv.domain.model.DiscoverRankedItem
import com.keyif.tv.domain.model.DiscoverSortOption
import com.keyif.tv.domain.model.MatchedCreditReason
import com.keyif.tv.domain.model.MediaWithCredits
import com.keyif.tv.domain.model.PeopleFilterMode
import com.keyif.tv.domain.model.PersonRole
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Person-aware Discover Ranker & Multi-Person (AND / OR) Filter.
 *
 * Enforces the user's strict minimum affinity threshold (default 80%) across ALL
 * sort modes and reports below-threshold diagnostics for informative empty states.
 */
object DiscoverRanker {

    private const val TALK_SHOW_GENRE_ID = 10767

    private val CREDIT_INDEX_COMPARATOR = compareBy<com.keyif.tv.domain.model.MediaCredit> {
        if (it.role == PersonRole.ACTOR) it.billingOrder else -1
    }

    fun buildPersonMediaIndex(
        catalog: List<MediaWithCredits>,
        profile: BuiltUserProfile
    ): Map<String, List<MatchedCreditReason>> {
        if (profile.discoverySeedPeople.isEmpty()) return emptyMap()
        val seedIds = profile.discoverySeedPeople.map { it.id }.toSet()
        val index = mutableMapOf<String, MutableList<MatchedCreditReason>>()

        for (entry in catalog) {
            val matchedRaw = entry.credits.filter { credit ->
                credit.personId in seedIds && !(credit.role == PersonRole.ACTOR && credit.billingOrder > 14)
            }
            if (matchedRaw.isEmpty()) continue
            val ordered = if (matchedRaw.size > 1) matchedRaw.sortedWith(CREDIT_INDEX_COMPARATOR) else matchedRaw
            val list = ArrayList<MatchedCreditReason>(ordered.size)
            for (credit in ordered) {
                if (list.none { it.personId == credit.personId }) {
                    list.add(
                        MatchedCreditReason(
                            personId = credit.personId,
                            name = credit.personName,
                            roleLabel = credit.role.labelTr,
                            profilePath = credit.profilePath
                        )
                    )
                }
            }
            if (list.isNotEmpty()) {
                index[entry.media.mediaKey] = list
            }
        }
        return index
    }

    fun rankAndFilterDiscover(
        catalog: List<MediaWithCredits>,
        profile: BuiltUserProfile,
        personMediaIndex: Map<String, List<MatchedCreditReason>>,
        selectedGenreIds: Set<Int> = emptySet(),
        selectedPeopleIds: Set<Int> = emptySet(),
        peopleFilterMode: PeopleFilterMode = PeopleFilterMode.AND,
        sortOption: DiscoverSortOption = DiscoverSortOption.TASTE_DESC,
        minAffinityPercent: Int = 80,
        excludedKeys: Set<String> = emptySet(),
        minVoteAverage: Float = 0f,
        minVoteCount: Int = 0,
        yearFrom: Int? = null,
        yearTo: Int? = null,
        languageCode: String? = null,
        showAnime: Boolean = true,
        hiddenGenreIds: Set<Int> = emptySet()
    ): DiscoverEvaluationResult {
        val genreStatMap = profile.analytics.genreBreakdown.associateBy { it.id }
        val langMap = profile.analytics.languageBreakdown.associate { it.code.lowercase() to it.percent }
        val decadeMap = profile.analytics.decadeBreakdown.associateBy { it.decade }

        // Apply hard metadata & multi-person (AND vs OR) filtering first
        val filtered = catalog.filter { entry ->
            val media = entry.media
            if (media.adult) return@filter false
            if (media.genreIds.contains(TALK_SHOW_GENRE_ID) && TALK_SHOW_GENRE_ID !in selectedGenreIds) return@filter false
            if (!showAnime && 16 in media.genreIds && media.originalLanguage.equals("ja", ignoreCase = true)) {
                return@filter false
            }
            if (hiddenGenreIds.isNotEmpty() && hiddenGenreIds.any { it in media.genreIds } && selectedGenreIds.none { it in hiddenGenreIds }) {
                return@filter false
            }
            if (media.mediaKey in excludedKeys) return@filter false
            if (minVoteAverage > 0f && media.voteAverage < minVoteAverage) return@filter false
            if (minVoteCount > 0 && media.voteCount < minVoteCount) return@filter false
            if (yearFrom != null && (media.releaseYear in 1 until yearFrom || media.releaseYear == 0)) return@filter false
            if (yearTo != null && (media.releaseYear > yearTo || media.releaseYear == 0)) return@filter false
            if (!languageCode.isNullOrBlank() && !media.originalLanguage.equals(languageCode, ignoreCase = true)) {
                return@filter false
            }
            if (selectedGenreIds.isNotEmpty() && selectedGenreIds.none { it in media.genreIds }) {
                return@filter false
            }
            if (selectedPeopleIds.isNotEmpty()) {
                val matchesPeople = when (peopleFilterMode) {
                    PeopleFilterMode.AND -> selectedPeopleIds.all { pid ->
                        entry.credits.any { it.personId == pid }
                    }
                    PeopleFilterMode.OR -> entry.credits.any { it.personId in selectedPeopleIds }
                }
                if (!matchesPeople) return@filter false
            }
            true
        }

        // Preserve base sort order before applying threshold unless sortOption is TASTE_DESC
        val baseOrdered = when (sortOption) {
            DiscoverSortOption.TASTE_DESC -> filtered
            DiscoverSortOption.POPULARITY_DESC -> filtered.sortedByDescending { it.media.popularity }
            DiscoverSortOption.VOTE_AVERAGE_DESC -> filtered.sortedByDescending { it.media.voteAverage }
            DiscoverSortOption.NEWEST_DESC -> filtered.sortedByDescending { it.media.releaseDate }
        }

        val allScored = baseOrdered.map { entry ->
            val media = entry.media
            var genreScore = 0.0
            for (gid in media.genreIds) {
                val stat = genreStatMap[gid]
                if (stat != null) {
                    if (stat.isPenalized) {
                        genreScore -= 3.6
                    } else if (stat.affinityPercent >= 58) {
                        genreScore += ((stat.affinityPercent - 55) / 14.0).coerceIn(0.2, 2.5)
                    }
                } else {
                    val wlBonus = profile.watchlistGenreSignals[gid] ?: 0.0
                    if (wlBonus > 0.0) genreScore += min(0.8, wlBonus * 0.4)
                }
            }

            val langPct = langMap[media.originalLanguage.lowercase()] ?: 0
            val languageScore = if (langPct > 0) ((langPct / 50.0) * 1.35).coerceIn(0.1, 1.5) else 0.0

            val year = media.releaseYear
            val decadeLabel = when {
                year < 1920 -> null
                year < 1980 -> "1970 ve Öncesi"
                else -> "${(year / 10) * 10}'lar"
            }
            val decadeEntry = decadeLabel?.let { decadeMap[it] }
            val decadeScore = when {
                decadeEntry == null -> 0.0
                decadeEntry.avgRating != null && decadeEntry.avgRating < 5.5 -> -0.7
                else -> ((decadeEntry.percent / 45.0) * 1.0).coerceIn(0.1, 1.1)
            }

            val matchedCredits = personMediaIndex[media.mediaKey].orEmpty()
            val personScore = when {
                matchedCredits.isNotEmpty() ->
                    2.3 + min(2.1, (matchedCredits.size - 1).coerceAtLeast(0) * 1.1)
                selectedPeopleIds.isNotEmpty() -> 1.9
                else -> 0.0
            }

            val bayesianAvg = (media.voteAverage * media.voteCount + 6.4 * 160.0) / (media.voteCount + 160.0)
            val qualityScore = (bayesianAvg - 5.4) * 1.15

            val tasteScore = genreScore + languageScore + decadeScore + personScore + qualityScore
            val tasteMatchPercent = (58.0 + tasteScore * 3.1).roundToInt().coerceIn(55, 97)

            DiscoverRankedItem(
                media = media,
                tasteMatchPercent = tasteMatchPercent,
                tasteScore = (tasteScore * 1000.0).roundToInt() / 1000.0,
                matchedCredits = matchedCredits
            )
        }

        val sortedIfTaste = if (sortOption == DiscoverSortOption.TASTE_DESC) {
            allScored.sortedByDescending { it.tasteScore }
        } else {
            allScored
        }

        val thresholdPassed = if (minAffinityPercent > 0) {
            sortedIfTaste.filter { it.tasteMatchPercent >= minAffinityPercent }
        } else {
            sortedIfTaste
        }

        val belowThreshold = if (thresholdPassed.isEmpty() && minAffinityPercent > 0) {
            sortedIfTaste
        } else {
            emptyList()
        }

        return DiscoverEvaluationResult(
            items = thresholdPassed,
            belowThresholdCount = belowThreshold.size,
            peakBelowThresholdPercent = belowThreshold.maxOfOrNull { it.tasteMatchPercent } ?: 0
        )
    }

    const val DEFAULT_PAGE_SIZE = 25

    fun paginateEvaluation(
        evaluation: DiscoverEvaluationResult,
        page: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): com.keyif.tv.domain.model.DiscoverPagedResult {
        val safePageSize = pageSize.coerceIn(1, DEFAULT_PAGE_SIZE)
        val total = evaluation.items.size
        val totalPages = if (total == 0) 1 else ((total + safePageSize - 1) / safePageSize)
        val safePage = page.coerceIn(1, totalPages)
        val startIndex = (safePage - 1) * safePageSize
        val endIndex = min(startIndex + safePageSize, total)
        val sliced = if (startIndex < endIndex) {
            evaluation.items.subList(startIndex, endIndex)
        } else {
            emptyList()
        }
        return com.keyif.tv.domain.model.DiscoverPagedResult(
            pageItems = sliced,
            page = safePage,
            pageSize = safePageSize,
            totalMatchedCount = total,
            totalLocalPages = totalPages,
            hasNextLocalPage = safePage < totalPages,
            belowThresholdCount = evaluation.belowThresholdCount,
            peakBelowThresholdPercent = evaluation.peakBelowThresholdPercent
        )
    }
}
