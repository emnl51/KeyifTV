package com.keyif.tv.domain.recommendation

import com.keyif.tv.domain.model.AffinityPersonScore
import com.keyif.tv.domain.model.BuiltUserProfile
import com.keyif.tv.domain.model.DecadeStat
import com.keyif.tv.domain.model.FavoritePerson
import com.keyif.tv.domain.model.GenreCatalog
import com.keyif.tv.domain.model.GenreStat
import com.keyif.tv.domain.model.InteractionSource
import com.keyif.tv.domain.model.LanguageStat
import com.keyif.tv.domain.model.MediaWithCredits
import com.keyif.tv.domain.model.PersonRole
import com.keyif.tv.domain.model.RoleInfluence
import com.keyif.tv.domain.model.TasteAnalytics
import com.keyif.tv.domain.model.UserMediaInteraction
import com.keyif.tv.domain.model.UserPreferences
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * First-Class Person & Taste Profiler.
 *
 * Strictly isolates WATCHLIST entries from watched/rated analytics (genres, languages,
 * decades, watched universe, role influence, and personal affinity leaderboards),
 * emitting only soft secondary [watchlistGenreSignals]. Explicit favorite people are
 * included in [BuiltUserProfile.discoverySeedPeople] without inflating watched leaderboards.
 */
object TasteProfiler {

    private const val HALF_LIFE_DAYS = 180.0
    private const val TALK_SHOW_GENRE_ID = 10767

    fun getRoleWeight(role: PersonRole, preferences: UserPreferences): Double = when (role) {
        PersonRole.DIRECTOR -> preferences.directorWeight / 20.0
        PersonRole.WRITER, PersonRole.CREATOR -> preferences.writerWeight / 22.0
        PersonRole.ACTOR -> preferences.actorWeight / 26.0
    }

    fun buildUserProfile(
        catalog: List<MediaWithCredits>,
        interactions: List<UserMediaInteraction>,
        favorites: List<FavoritePerson>,
        preferences: UserPreferences,
        nowMs: Long = System.currentTimeMillis()
    ): BuiltUserProfile {
        val catalogByKey = catalog.associateBy { it.media.mediaKey }
        val favoriteMap = favorites.associateBy { it.personId }

        val personAcc = mutableMapOf<Int, PersonAccumulator>()
        val personalPersonAcc = mutableMapOf<Int, PersonAccumulator>()
        val genreAcc = mutableMapOf<Int, GenreAccumulator>()
        val watchlistGenreSignals = mutableMapOf<Int, Double>()
        val languageCounts = mutableMapOf<String, Int>()
        val languageNetSignal = mutableMapOf<String, Double>()
        val decadeAcc = mutableMapOf<Int, DecadeAccumulator>()
        val watchedMediaKeys = mutableSetOf<String>()

        var watchedCount = 0
        var ratedCount = 0
        var ratingsSum = 0.0
        var totalWatchMinutes = 0
        var watchlistCount = 0

        for (interaction in interactions) {
            val source = interaction.resolveSource() ?: continue
            val entry = catalogByKey[interaction.mediaKey] ?: continue
            val media = entry.media
            if (media.adult || media.genreIds.contains(TALK_SHOW_GENRE_ID)) continue

            if (source == InteractionSource.WATCHLIST) {
                watchlistCount += 1
                for (gid in media.genreIds) {
                    watchlistGenreSignals[gid] = (watchlistGenreSignals[gid] ?: 0.0) + 0.72
                }
                continue
            }

            if (source == InteractionSource.PROGRESS && interaction.progressRatio < 0.70f) {
                // Unfinished partial progress gives only soft genre boost, not watched credit
                for (gid in media.genreIds) {
                    val g = genreAcc.getOrPut(gid) { GenreAccumulator(gid) }
                    g.netAffinity += 0.35 * interaction.progressRatio
                }
                continue
            }

            // Confirmed watched / rated / >=70% progress signal
            watchedMediaKeys.add(media.mediaKey)
            watchedCount += 1
            totalWatchMinutes += media.runtimeMinutes.coerceAtLeast(30)

            val rating = interaction.userRating?.toDouble()
            if (rating != null && rating > 0.0) {
                ratedCount += 1
                ratingsSum += rating
            }

            val (ratingMultiplier, isNegative) = computeRatingSignal(
                rating = rating,
                source = source,
                negativePenaltyWeight = preferences.negativePenaltyWeight
            )
            val decay = computeRecencyDecay(interaction.updatedAtMs, nowMs)
            val signalStrength = ratingMultiplier * decay

            val lang = media.originalLanguage.lowercase().ifBlank { "en" }
            languageCounts[lang] = (languageCounts[lang] ?: 0) + 1
            languageNetSignal[lang] = (languageNetSignal[lang] ?: 0.0) + signalStrength

            val year = media.releaseYear
            if (year >= 1920) {
                val decStart = if (year < 1980) 1970 else (year / 10) * 10
                val d = decadeAcc.getOrPut(decStart) { DecadeAccumulator(decStart) }
                d.count += 1
                d.netSignal += signalStrength
                if (rating != null && rating > 0.0) {
                    d.ratingsSum += rating
                    d.ratingsCount += 1
                }
            }

            for (gid in media.genreIds) {
                val g = genreAcc.getOrPut(gid) { GenreAccumulator(gid) }
                g.count += 1
                g.netAffinity += signalStrength * (preferences.genreWeight / 80.0)
                if (rating != null && rating > 0.0) {
                    g.ratingsSum += rating
                    g.ratingsCount += 1
                }
            }

            // First-class Person attribution (deduplicated per mediaKey + person + role)
            val seenRolesForMedia = mutableSetOf<Long>()
            for (credit in entry.credits) {
                if (credit.role == PersonRole.ACTOR && credit.billingOrder > 14) continue
                val roleKey = (credit.personId.toLong() shl 4) or credit.role.ordinal.toLong()
                if (!seenRolesForMedia.add(roleKey)) continue

                val billingMultiplier = if (credit.role == PersonRole.ACTOR) {
                    when {
                        credit.billingOrder <= 1 -> 1.15
                        credit.billingOrder <= 5 -> 0.85
                        else -> 0.55
                    }
                } else {
                    1.0
                }
                val points = signalStrength * getRoleWeight(credit.role, preferences) * billingMultiplier
                val isFavorite = favoriteMap.containsKey(credit.personId)

                accumulatePersonCredit(
                    target = personAcc,
                    personId = credit.personId,
                    personName = credit.personName,
                    profilePath = credit.profilePath,
                    isFavorite = isFavorite,
                    role = credit.role,
                    points = points,
                    mediaKey = media.mediaKey,
                    mediaTitle = media.title,
                    isNegative = isNegative,
                    rating = rating
                )
                accumulatePersonCredit(
                    target = personalPersonAcc,
                    personId = credit.personId,
                    personName = credit.personName,
                    profilePath = credit.profilePath,
                    isFavorite = isFavorite,
                    role = credit.role,
                    points = points,
                    mediaKey = media.mediaKey,
                    mediaTitle = media.title,
                    isNegative = isNegative,
                    rating = rating
                )
            }
        }

        // Inject explicit favorites into personAcc & discovery seeds without polluting personalPersonAcc
        for (fav in favorites) {
            val existing = personAcc.getOrPut(fav.personId) {
                PersonAccumulator(
                    id = fav.personId,
                    name = fav.name,
                    profilePath = fav.profilePath,
                    isFavorite = true
                )
            }
            existing.isFavorite = true
            existing.rawScore += 6.0
            if (existing.roles.isEmpty()) {
                val inferredRole = when {
                    fav.primaryRoleLabel.contains("Yönetmen", ignoreCase = true) -> PersonRole.DIRECTOR
                    fav.primaryRoleLabel.contains("Yaratıcı", ignoreCase = true) -> PersonRole.CREATOR
                    fav.primaryRoleLabel.contains("Senarist", ignoreCase = true) -> PersonRole.WRITER
                    else -> PersonRole.ACTOR
                }
                existing.roles.add(inferredRole)
                existing.roleScores[inferredRole] = (existing.roleScores[inferredRole] ?: 0.0) + 6.0
            }
        }

        val personalPeople = finalizePeople(personalPersonAcc.values, filterNegativeOnly = true)
        val allPeople = finalizePeople(personAcc.values, filterNegativeOnly = false)

        val penalizedPersonIds = personalPersonAcc.values
            .filter { it.negativeCount > 0 && it.positiveCount == 0 && it.rawScore < 0.0 }
            .map { it.id }
            .toSet()

        // Discovery seed people: explicit favorites (up to 8) + top watched/all affinity creators
        val favoriteSeeds = allPeople.filter { it.isFavorite && it.id !in penalizedPersonIds }.take(8)
        val affinityPool = personalPeople.ifEmpty { allPeople }
        val discoverySeedPeople = (favoriteSeeds + affinityPool.filter { it.id !in penalizedPersonIds })
            .distinctBy { it.id }
            .take(10)

        val penalizedGenreIds = genreAcc.values
            .filter { it.netAffinity < -0.5 || (it.ratingsCount > 0 && (it.ratingsSum / it.ratingsCount) < 5.2) }
            .map { it.id }
            .toSet()

        val genreAffinities = genreAcc.values.associate { it.id to it.netAffinity }
        val languageAffinities = languageNetSignal.toMap()
        val penalizedLanguages = languageNetSignal.filterValues { it < -0.8 }.keys
        val decadeAffinities = decadeAcc.mapValues { it.value.netSignal }

        // Analytics breakdowns (strictly watched/rated items only)
        val genreBreakdown = genreAcc.values
            .filter { it.count > 0 }
            .map { g ->
                val avg = if (g.ratingsCount > 0) (g.ratingsSum / g.ratingsCount) else null
                val rawPct = (62.0 + g.netAffinity * 4.8).roundToInt().coerceIn(35, 98)
                GenreStat(
                    id = g.id,
                    name = GenreCatalog.genreName(g.id),
                    count = g.count,
                    avgRating = avg?.let { (it * 10.0).roundToInt() / 10.0 },
                    affinityPercent = rawPct,
                    isPenalized = g.id in penalizedGenreIds
                )
            }
            .sortedByDescending { it.affinityPercent }

        val totalWatchedForDecades = decadeAcc.values.sumOf { it.count }.coerceAtLeast(1)
        val decadeBreakdown = decadeAcc.values
            .sortedByDescending { it.decadeStart }
            .map { d ->
                DecadeStat(
                    decade = if (d.decadeStart < 1980) "1970 ve Öncesi" else "${d.decadeStart}'lar",
                    decadeStart = d.decadeStart,
                    count = d.count,
                    avgRating = if (d.ratingsCount > 0) ((d.ratingsSum / d.ratingsCount) * 10.0).roundToInt() / 10.0 else null,
                    percent = ((d.count.toDouble() / totalWatchedForDecades) * 100.0).roundToInt()
                )
            }

        val totalLangCount = languageCounts.values.sum().coerceAtLeast(1)
        val languageBreakdown = languageCounts.entries
            .sortedByDescending { it.value }
            .map { (code, count) ->
                LanguageStat(
                    code = code,
                    label = GenreCatalog.languageLabelsTr[code] ?: code.uppercase(),
                    count = count,
                    percent = ((count.toDouble() / totalLangCount) * 100.0).roundToInt()
                )
            }

        val roleSource = personalPeople.ifEmpty { allPeople }
        val directorTotal = roleSource.sumOf { if (PersonRole.DIRECTOR in it.roles) it.watchedCount.coerceAtLeast(1) else 0 }
        val writerTotal = roleSource.sumOf {
            if (PersonRole.WRITER in it.roles || PersonRole.CREATOR in it.roles) it.watchedCount.coerceAtLeast(1) else 0
        }
        val actorTotal = roleSource.sumOf { if (PersonRole.ACTOR in it.roles) it.watchedCount.coerceAtLeast(1) else 0 }
        val roleSum = (directorTotal + writerTotal + actorTotal).coerceAtLeast(1)
        val dirPct = ((directorTotal.toDouble() / roleSum) * 100.0).roundToInt()
        val wriPct = ((writerTotal.toDouble() / roleSum) * 100.0).roundToInt()
        val actPct = (100 - dirPct - wriPct).coerceAtLeast(0)
        val dominantAxis = when {
            dirPct >= wriPct && dirPct >= actPct -> "Yönetmen Odaklı İzleyici"
            wriPct >= dirPct && wriPct >= actPct -> "Senarist & Yaratıcı Odaklı"
            else -> "Oyuncu & Performans Odaklı"
        }

        val analytics = TasteAnalytics(
            totalWatchedCount = watchedCount,
            ratedCount = ratedCount,
            averageRating = if (ratedCount > 0) ((ratingsSum / ratedCount) * 10.0).roundToInt() / 10.0 else null,
            totalWatchHours = (totalWatchMinutes / 60.0).roundToInt(),
            watchlistCount = watchlistCount,
            genreBreakdown = genreBreakdown,
            penalizedGenres = genreBreakdown.filter { it.isPenalized }.map { it.name },
            decadeBreakdown = decadeBreakdown,
            languageBreakdown = languageBreakdown,
            roleInfluence = RoleInfluence(
                directorPercent = dirPct,
                writerPercent = wriPct,
                actorPercent = actPct,
                dominantAxisLabel = dominantAxis
            ),
            topDirectors = personalPeople.filter { it.primaryRole == PersonRole.DIRECTOR }.take(8),
            topWriters = personalPeople.filter {
                it.primaryRole == PersonRole.WRITER || it.primaryRole == PersonRole.CREATOR
            }.take(8),
            topActors = personalPeople.filter { it.primaryRole == PersonRole.ACTOR }.take(8),
            watchedMediaKeys = watchedMediaKeys
        )

        return BuiltUserProfile(
            isColdStart = watchedCount == 0 && favorites.isEmpty(),
            allPeopleScores = allPeople,
            personalAffinityPeople = personalPeople,
            discoverySeedPeople = discoverySeedPeople,
            watchlistGenreSignals = watchlistGenreSignals,
            genreAffinities = genreAffinities,
            penalizedGenreIds = penalizedGenreIds,
            penalizedPersonIds = penalizedPersonIds,
            languageAffinities = languageAffinities,
            penalizedLanguages = penalizedLanguages,
            decadeAffinities = decadeAffinities,
            analytics = analytics
        )
    }

    private fun accumulatePersonCredit(
        target: MutableMap<Int, PersonAccumulator>,
        personId: Int,
        personName: String,
        profilePath: String?,
        isFavorite: Boolean,
        role: PersonRole,
        points: Double,
        mediaKey: String,
        mediaTitle: String,
        isNegative: Boolean,
        rating: Double?
    ) {
        val p = target.getOrPut(personId) {
            PersonAccumulator(
                id = personId,
                name = personName,
                profilePath = profilePath,
                isFavorite = isFavorite
            )
        }
        p.roles.add(role)
        p.rawScore += points
        p.roleScores[role] = (p.roleScores[role] ?: 0.0) + points
        p.watchedMediaKeys.add(mediaKey)
        p.sampleTitles.add(mediaTitle)
        if (isNegative) p.negativeCount += 1 else p.positiveCount += 1
        if (rating != null && rating > 0.0) {
            p.ratingsSum += rating
            p.ratingsCount += 1
        }
    }

    private fun finalizePeople(
        accumulators: Collection<PersonAccumulator>,
        filterNegativeOnly: Boolean
    ): List<AffinityPersonScore> {
        return accumulators
            .filter { acc ->
                if (filterNegativeOnly) {
                    acc.watchedMediaKeys.isNotEmpty() && acc.rawScore > 0.0
                } else {
                    acc.rawScore > 0.0
                }
            }
            .map { acc ->
                val primaryRole = acc.roleScores.maxByOrNull { it.value }?.key
                    ?: acc.roles.firstOrNull()
                    ?: PersonRole.DIRECTOR
                val avgRating = if (acc.ratingsCount > 0) {
                    ((acc.ratingsSum / acc.ratingsCount) * 10.0).roundToInt() / 10.0
                } else {
                    null
                }
                val watchedCount = acc.watchedMediaKeys.size
                val affinityPercent = (58.0 + ln(1.0 + acc.rawScore.coerceAtLeast(0.0)) * 9.5)
                    .roundToInt()
                    .coerceIn(60, 98)
                val confidence = (40 + watchedCount * 16 + if (acc.isFavorite) 18 else 0)
                    .coerceIn(35, 98)
                AffinityPersonScore(
                    id = acc.id,
                    name = acc.name,
                    profilePath = acc.profilePath,
                    primaryRole = primaryRole,
                    roles = acc.roles.toList(),
                    score = (acc.rawScore * 100.0).roundToInt() / 100.0,
                    confidence = confidence,
                    affinityPercent = affinityPercent,
                    watchedCount = watchedCount,
                    averageUserRating = avgRating,
                    isFavorite = acc.isFavorite,
                    sampleTitles = acc.sampleTitles.take(3)
                )
            }
            .sortedByDescending { it.score }
    }

    private fun computeRatingSignal(
        rating: Double?,
        source: InteractionSource,
        negativePenaltyWeight: Int
    ): Pair<Double, Boolean> {
        if (rating != null && rating > 0.0) {
            return when {
                rating >= 9.0 -> 2.15 to false
                rating >= 8.0 -> 1.65 to false
                rating >= 7.0 -> 1.15 to false
                rating >= 6.0 -> 0.55 to false
                rating >= 5.0 -> (-0.55 * (negativePenaltyWeight / 75.0)) to true
                else -> (-1.65 * (negativePenaltyWeight / 75.0)) to true
            }
        }
        return when (source) {
            InteractionSource.WATCHED -> 0.90 to false
            InteractionSource.PROGRESS -> 0.45 to false
            InteractionSource.RATING -> 0.90 to false
            InteractionSource.WATCHLIST -> 0.0 to false
        }
    }

    private fun computeRecencyDecay(updatedAtMs: Long, nowMs: Long): Double {
        if (updatedAtMs <= 0L || nowMs <= updatedAtMs) return 1.0
        val days = (nowMs - updatedAtMs) / 86_400_000.0
        return (0.55 + 0.45 * exp(-ln(2.0) * days / HALF_LIFE_DAYS)).coerceIn(0.55, 1.0)
    }

    private class PersonAccumulator(
        val id: Int,
        val name: String,
        val profilePath: String?,
        var isFavorite: Boolean
    ) {
        val roles = linkedSetOf<PersonRole>()
        val roleScores = mutableMapOf<PersonRole, Double>()
        val watchedMediaKeys = linkedSetOf<String>()
        val sampleTitles = linkedSetOf<String>()
        var rawScore: Double = 0.0
        var positiveCount: Int = 0
        var negativeCount: Int = 0
        var ratingsSum: Double = 0.0
        var ratingsCount: Int = 0
    }

    private class GenreAccumulator(val id: Int) {
        var count: Int = 0
        var ratingsSum: Double = 0.0
        var ratingsCount: Int = 0
        var netAffinity: Double = 0.0
    }

    private class DecadeAccumulator(val decadeStart: Int) {
        var count: Int = 0
        var netSignal: Double = 0.0
        var ratingsSum: Double = 0.0
        var ratingsCount: Int = 0
    }
}
