package com.cinandro.tv.domain

import com.cinandro.tv.data.repository.CinandroEngineSnapshot
import com.cinandro.tv.domain.model.CalendarBucket
import com.cinandro.tv.domain.model.EpisodeWatchHistory
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.TvCalendarEntry
import com.cinandro.tv.domain.model.formatWatchMinuteLabel
import com.cinandro.tv.domain.model.targetPlayableEpisode
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarAndResumeTest {

    @Test
    fun `targetPlayableEpisode selects aired episode when UPCOMING`() {
        val upcoming = TvCalendarEntry(
            showId = 100,
            showTitle = "Test Show",
            posterPath = null,
            backdropPath = null,
            seasonNumber = 3,
            episodeNumber = 9,
            episodeName = "Gelecek Bölüm",
            airDate = "2026-12-10",
            bucket = CalendarBucket.UPCOMING,
            sourceLabel = "İzleniyor",
            latestAiredSeason = 3,
            latestAiredEpisode = 8
        )
        assertEquals(3 to 8, upcoming.targetPlayableEpisode())
    }

    @Test
    fun `targetPlayableEpisode selects card episode when TODAY or AIRED_OR_RECENT`() {
        val today = TvCalendarEntry(
            showId = 101,
            showTitle = "Today Show",
            posterPath = null,
            backdropPath = null,
            seasonNumber = 2,
            episodeNumber = 5,
            episodeName = "Bugünkü Bölüm",
            airDate = "2026-12-06",
            bucket = CalendarBucket.TODAY,
            sourceLabel = "İzleniyor",
            latestAiredSeason = 2,
            latestAiredEpisode = 4
        )
        assertEquals(2 to 5, today.targetPlayableEpisode())
    }

    @Test
    fun `formatWatchMinuteLabel formats seconds and minutes cleanly`() {
        assertEquals("0. dk", formatWatchMinuteLabel(0L))
        assertEquals("45 sn", formatWatchMinuteLabel(45_000L))
        assertEquals("1. dk", formatWatchMinuteLabel(60_000L))
        assertEquals("18. dk", formatWatchMinuteLabel(18 * 60_000L + 30_000L))
    }

    @Test
    fun `continueWatching includes non-catalog episodes and deduplicates per show`() {
        val snapshot = CinandroEngineSnapshot(
            episodeHistories = listOf(
                EpisodeWatchHistory(
                    mediaId = 999,
                    mediaType = MediaType.TV,
                    seasonNumber = 1,
                    episodeNumber = 2,
                    positionMs = 600_000L,
                    durationMs = 2_700_000L,
                    completed = false,
                    title = "Harici Dizi",
                    posterPath = "/poster.jpg",
                    backdropPath = "/backdrop.jpg",
                    releaseDate = "2025-01-01",
                    voteAverage = 8.4,
                    updatedAtMs = 1_000L
                ),
                EpisodeWatchHistory(
                    mediaId = 999,
                    mediaType = MediaType.TV,
                    seasonNumber = 2,
                    episodeNumber = 4,
                    positionMs = 1_080_000L,
                    durationMs = 2_700_000L,
                    completed = false,
                    title = "Harici Dizi",
                    posterPath = "/poster.jpg",
                    backdropPath = "/backdrop.jpg",
                    releaseDate = "2025-01-01",
                    voteAverage = 8.4,
                    updatedAtMs = 2_000L
                )
            )
        )

        val items = snapshot.continueWatching
        assertEquals(1, items.size)
        assertEquals("Harici Dizi", items.first().media.title)
        assertEquals(2, items.first().seasonNumber)
        assertEquals(4, items.first().episodeNumber)
        assertEquals(1_080_000L, items.first().positionMs)
    }
}
