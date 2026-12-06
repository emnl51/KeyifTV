package com.keyif.tv.domain.recommendation

import com.keyif.tv.domain.model.FavoritePerson
import com.keyif.tv.domain.model.MediaCredit
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MediaWithCredits
import com.keyif.tv.domain.model.PersonRole
import com.keyif.tv.domain.model.UserMediaInteraction
import com.keyif.tv.domain.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateScorerTest {

    @Test
    fun `sorts actor billing order before evaluating credits and prevents weak cameos from beating strong leads`() {
        val now = 1_760_000_000_000L
        val watchedSeed = MediaWithCredits(
            media = MediaItem(
                id = 10,
                mediaType = MediaType.MOVIE,
                title = "Seed Lead Film",
                originalTitle = "Seed Lead Film",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = "2020-01-01",
                voteAverage = 8.4,
                voteCount = 2000,
                popularity = 90.0,
                runtimeMinutes = 130,
                originalLanguage = "en",
                originCountry = "US",
                genreIds = listOf(18)
            ),
            credits = listOf(
                MediaCredit(10, MediaType.MOVIE, 3001, "Lead Star", null, PersonRole.ACTOR, "Actor", billingOrder = 0)
            )
        )

        val leadCandidate = MediaWithCredits(
            media = MediaItem(
                id = 7999,
                mediaType = MediaType.MOVIE,
                title = "Starring Lead Work",
                originalTitle = "Starring Lead Work",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = "2022-05-01",
                voteAverage = 8.6,
                voteCount = 5000,
                popularity = 140.0,
                runtimeMinutes = 135,
                originalLanguage = "en",
                originCountry = "US",
                genreIds = listOf(18)
            ),
            credits = listOf(
                MediaCredit(7999, MediaType.MOVIE, 999, "Extra Actor", null, PersonRole.ACTOR, "Actor", billingOrder = 18),
                MediaCredit(7999, MediaType.MOVIE, 3001, "Lead Star", null, PersonRole.ACTOR, "Actor", billingOrder = 0)
            )
        )

        val weakCameo = MediaWithCredits(
            media = MediaItem(
                id = 7888,
                mediaType = MediaType.MOVIE,
                title = "Weak Two-Bit Cameo",
                originalTitle = "Weak Two-Bit Cameo",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = "2018-01-01",
                voteAverage = 6.3,
                voteCount = 220,
                popularity = 15.0,
                runtimeMinutes = 95,
                originalLanguage = "en",
                originCountry = "US",
                genreIds = listOf(35)
            ),
            credits = listOf(
                MediaCredit(7888, MediaType.MOVIE, 3002, "Cameo 1", null, PersonRole.ACTOR, "Actor", billingOrder = 10),
                MediaCredit(7888, MediaType.MOVIE, 3003, "Cameo 2", null, PersonRole.ACTOR, "Actor", billingOrder = 11)
            )
        )

        val catalog = listOf(watchedSeed, weakCameo, leadCandidate)
        val favorites = listOf(
            FavoritePerson(3002, "Cameo 1", "Oyuncu", null, now),
            FavoritePerson(3003, "Cameo 2", "Oyuncu", null, now)
        )
        val profile = TasteProfiler.buildUserProfile(
            catalog = catalog,
            interactions = listOf(
                UserMediaInteraction(10, MediaType.MOVIE, isWatched = true, inWatchlist = false, userRating = 9.5f, progressPositionMs = 0L, progressDurationMs = 0L, updatedAtMs = now)
            ),
            favorites = favorites,
            preferences = UserPreferences(),
            nowMs = now
        )

        val recs = CandidateScorer.scoreAndRankCandidates(
            catalog = catalog,
            profile = profile,
            preferences = UserPreferences(),
            excludedKeys = setOf("movie_10")
        )

        assertTrue(recs.any { it.media.id == 7999 })
        assertEquals(7999, recs.first().media.id)
    }

    @Test
    fun `rerankWithDiversityMMR preserves all items beyond MMR pool limit`() {
        val candidates = (1..180).map { idx ->
            com.keyif.tv.domain.model.AffinityRecommendation(
                media = MediaItem(
                    id = idx,
                    mediaType = if (idx % 2 == 0) MediaType.MOVIE else MediaType.TV,
                    title = "Item $idx",
                    originalTitle = "Item $idx",
                    overview = "",
                    posterPath = null,
                    backdropPath = null,
                    releaseDate = "2023-01-01",
                    voteAverage = 8.0,
                    voteCount = 500,
                    popularity = 50.0,
                    runtimeMinutes = 100,
                    originalLanguage = "en",
                    originCountry = "US",
                    genreIds = listOf(18)
                ),
                affinityPercent = 90,
                rawScore = 200.0 - idx,
                matchedCredits = emptyList(),
                reasonText = "Test"
            )
        }

        val reranked = CandidateScorer.rerankWithDiversityMMR(
            candidates = candidates,
            mode = com.keyif.tv.domain.model.DiscoveryMode.BALANCED
        )

        assertEquals(180, reranked.size)
        assertEquals(candidates.map { it.media.mediaKey }.toSet(), reranked.map { it.media.mediaKey }.toSet())
    }
}
