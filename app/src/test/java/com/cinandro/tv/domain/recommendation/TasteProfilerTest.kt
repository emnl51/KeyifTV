package com.cinandro.tv.domain.recommendation

import com.cinandro.tv.domain.model.FavoritePerson
import com.cinandro.tv.domain.model.MediaCredit
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.MediaWithCredits
import com.cinandro.tv.domain.model.PersonRole
import com.cinandro.tv.domain.model.UserMediaInteraction
import com.cinandro.tv.domain.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteProfilerTest {

    @Test
    fun `explicit favorite person enters discoverySeedPeople while keeping personalAffinityPeople pure`() {
        val watchedFilm = MediaWithCredits(
            media = MediaItem(
                id = 401,
                mediaType = MediaType.MOVIE,
                title = "Watched Sci-Fi",
                originalTitle = "Watched Sci-Fi",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = "2018-05-01",
                voteAverage = 8.2,
                voteCount = 1200,
                popularity = 60.0,
                runtimeMinutes = 120,
                originalLanguage = "en",
                originCountry = "US",
                genreIds = listOf(878)
            ),
            credits = listOf(
                MediaCredit(401, MediaType.MOVIE, 137427, "Denis Villeneuve", null, PersonRole.DIRECTOR, "Director")
            )
        )
        val watchlistFilm = MediaWithCredits(
            media = MediaItem(
                id = 402,
                mediaType = MediaType.MOVIE,
                title = "Watchlist Western",
                originalTitle = "Watchlist Western",
                overview = "",
                posterPath = null,
                backdropPath = null,
                releaseDate = "1966-12-23",
                voteAverage = 8.8,
                voteCount = 4000,
                popularity = 80.0,
                runtimeMinutes = 161,
                originalLanguage = "it",
                originCountry = "IT",
                genreIds = listOf(37)
            ),
            credits = listOf(
                MediaCredit(402, MediaType.MOVIE, 9001, "Sergio Leone", null, PersonRole.DIRECTOR, "Director")
            )
        )

        val now = 1_760_000_000_000L
        val profile = TasteProfiler.buildUserProfile(
            catalog = listOf(watchedFilm, watchlistFilm),
            interactions = listOf(
                UserMediaInteraction(401, MediaType.MOVIE, isWatched = true, inWatchlist = false, userRating = 9.0f, progressPositionMs = 0L, progressDurationMs = 0L, updatedAtMs = now),
                UserMediaInteraction(402, MediaType.MOVIE, isWatched = false, inWatchlist = true, userRating = null, progressPositionMs = 0L, progressDurationMs = 0L, updatedAtMs = now)
            ),
            favorites = listOf(
                FavoritePerson(7777, "Unwatched Favorite Auteur", "Yönetmen", null, now)
            ),
            preferences = UserPreferences(),
            nowMs = now
        )

        // Favorite person with 0 watched films enters discoverySeedPeople, NOT personalAffinityPeople
        assertTrue(profile.discoverySeedPeople.any { it.id == 7777 })
        assertFalse(profile.personalAffinityPeople.any { it.id == 7777 })
        assertFalse(profile.analytics.topDirectors.any { it.id == 7777 })

        // Watchlist item isolated from watched breakdowns, only produces soft watchlistGenreSignals
        assertFalse(profile.analytics.genreBreakdown.any { it.id == 37 })
        assertFalse(profile.analytics.languageBreakdown.any { it.code == "it" })
        assertFalse(profile.analytics.decadeBreakdown.any { it.decade == "1970 ve Öncesi" })
        assertFalse("movie_402" in profile.analytics.watchedMediaKeys)
        assertTrue((profile.watchlistGenreSignals[37] ?: 0.0) > 0.0)
        assertEquals(1, profile.analytics.watchlistCount)
    }
}
