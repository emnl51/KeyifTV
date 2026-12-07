package com.keyif.tv.domain.recommendation

import com.keyif.tv.domain.model.DiscoverEvaluationResult
import com.keyif.tv.domain.model.DiscoverRankedItem
import com.keyif.tv.domain.model.DiscoverSortOption
import com.keyif.tv.domain.model.FavoritePerson
import com.keyif.tv.domain.model.MediaCredit
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MediaWithCredits
import com.keyif.tv.domain.model.PeopleFilterMode
import com.keyif.tv.domain.model.PersonRole
import com.keyif.tv.domain.model.UserMediaInteraction
import com.keyif.tv.domain.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverRankerTest {

    @Test
    fun `enforces strict 80 percent threshold while boosting person matches and supporting AND vs OR modes`() {
        val now = 1_760_000_000_000L
        val watched = MediaWithCredits(
            media = MediaItem(
                id = 1,
                mediaType = MediaType.MOVIE,
                title = "Watched Sci-Fi",
                originalTitle = "Watched Sci-Fi",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = "2020-01-01",
                voteAverage = 8.4,
                voteCount = 5000,
                popularity = 100.0,
                runtimeMinutes = 140,
                originalLanguage = "en",
                originCountry = "US",
                genreIds = listOf(878, 18)
            ),
            credits = listOf(
                MediaCredit(1, MediaType.MOVIE, 525, "Christopher Nolan", null, PersonRole.DIRECTOR, "Director")
            )
        )

        val jointWork = MediaWithCredits(
            media = MediaItem(
                id = 2,
                mediaType = MediaType.MOVIE,
                title = "Nolan & Murphy Film",
                originalTitle = "Nolan & Murphy Film",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = "2023-07-21",
                voteAverage = 8.2,
                voteCount = 9000,
                popularity = 150.0,
                runtimeMinutes = 180,
                originalLanguage = "en",
                originCountry = "US",
                genreIds = listOf(18, 36)
            ),
            credits = listOf(
                MediaCredit(2, MediaType.MOVIE, 525, "Christopher Nolan", null, PersonRole.DIRECTOR, "Director"),
                MediaCredit(2, MediaType.MOVIE, 2037, "Cillian Murphy", null, PersonRole.ACTOR, "Actor", billingOrder = 0)
            )
        )

        val murphyOnlyWeak = MediaWithCredits(
            media = MediaItem(
                id = 3,
                mediaType = MediaType.MOVIE,
                title = "Weak Documentary",
                originalTitle = "Weak Documentary",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = "1995-01-01",
                voteAverage = 5.1,
                voteCount = 140,
                popularity = 12.0,
                runtimeMinutes = 80,
                originalLanguage = "fr",
                originCountry = "FR",
                genreIds = listOf(99)
            ),
            credits = listOf(
                MediaCredit(3, MediaType.MOVIE, 2037, "Cillian Murphy", null, PersonRole.ACTOR, "Actor", billingOrder = 0)
            )
        )

        val catalog = listOf(watched, jointWork, murphyOnlyWeak)
        val profile = TasteProfiler.buildUserProfile(
            catalog = catalog,
            interactions = listOf(
                UserMediaInteraction(1, MediaType.MOVIE, isWatched = true, inWatchlist = false, userRating = 9.5f, progressPositionMs = 0L, progressDurationMs = 0L, updatedAtMs = now)
            ),
            favorites = listOf(FavoritePerson(2037, "Cillian Murphy", "Oyuncu", null, now)),
            preferences = UserPreferences(),
            nowMs = now
        )
        val personIndex = DiscoverRanker.buildPersonMediaIndex(catalog, profile)

        // AND mode requires both Nolan (525) & Murphy (2037)
        val andResult = DiscoverRanker.rankAndFilterDiscover(
            catalog = catalog,
            profile = profile,
            personMediaIndex = personIndex,
            selectedPeopleIds = setOf(525, 2037),
            peopleFilterMode = PeopleFilterMode.AND,
            sortOption = DiscoverSortOption.TASTE_DESC,
            minAffinityPercent = 80,
            excludedKeys = setOf("movie_1")
        )
        assertEquals(listOf(2), andResult.items.map { it.media.id })
        assertTrue(andResult.items.all { it.tasteMatchPercent >= 80 })

        // OR mode with threshold 80 still filters out weak film #3
        val orResult = DiscoverRanker.rankAndFilterDiscover(
            catalog = catalog,
            profile = profile,
            personMediaIndex = personIndex,
            selectedPeopleIds = setOf(525, 2037),
            peopleFilterMode = PeopleFilterMode.OR,
            sortOption = DiscoverSortOption.TASTE_DESC,
            minAffinityPercent = 80,
            excludedKeys = setOf("movie_1")
        )
        assertFalse(orResult.items.any { it.media.id == 3 })
    }

    @Test
    fun `paginateEvaluation caps each page at 25 items and slices cleanly across pages`() {
        val ranked = (1..53).map { idx ->
            DiscoverRankedItem(
                media = MediaItem(
                    id = idx,
                    mediaType = MediaType.MOVIE,
                    title = "Item $idx",
                    originalTitle = "Item $idx",
                    overview = "",
                    posterPath = null,
                    backdropPath = null,
                    releaseDate = "2024-01-01",
                    voteAverage = 8.0,
                    voteCount = 1000,
                    popularity = 100.0 - idx,
                    runtimeMinutes = 120,
                    originalLanguage = "en",
                    originCountry = "US",
                    genreIds = listOf(18)
                ),
                tasteMatchPercent = 90,
                tasteScore = 10.0
            )
        }
        val fullEval = DiscoverEvaluationResult(
            items = ranked,
            belowThresholdCount = 0,
            peakBelowThresholdPercent = 0
        )

        val page1 = DiscoverRanker.paginateEvaluation(fullEval, page = 1)
        assertEquals(25, page1.pageItems.size)
        assertEquals(1, page1.pageItems.first().media.id)
        assertEquals(25, page1.pageItems.last().media.id)
        assertEquals(3, page1.totalLocalPages)
        assertTrue(page1.hasNextLocalPage)

        val page2 = DiscoverRanker.paginateEvaluation(fullEval, page = 2)
        assertEquals(25, page2.pageItems.size)
        assertEquals(26, page2.pageItems.first().media.id)
        assertEquals(50, page2.pageItems.last().media.id)
        assertTrue(page2.hasNextLocalPage)

        val page3 = DiscoverRanker.paginateEvaluation(fullEval, page = 3)
        assertEquals(3, page3.pageItems.size)
        assertEquals(51, page3.pageItems.first().media.id)
        assertEquals(53, page3.pageItems.last().media.id)
        assertFalse(page3.hasNextLocalPage)

        // Requesting beyond max page clamps safely to page 3
        val clamped = DiscoverRanker.paginateEvaluation(fullEval, page = 99)
        assertEquals(3, clamped.page)
        assertEquals(3, clamped.pageItems.size)
    }
}
