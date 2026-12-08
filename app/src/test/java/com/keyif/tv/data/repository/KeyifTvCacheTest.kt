package com.keyif.tv.data.repository

import com.keyif.tv.data.local.ImageCacheManager
import com.keyif.tv.data.local.TmdbResponseCacheEntity
import com.keyif.tv.domain.model.AppCacheStats
import com.keyif.tv.domain.model.HomeRailsBundle
import com.keyif.tv.domain.model.ImageCacheStats
import com.keyif.tv.domain.model.MediaCredit
import com.keyif.tv.domain.model.MediaFullDetail
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.model.MediaVideoItem
import com.keyif.tv.domain.model.PersonCreditWork
import com.keyif.tv.domain.model.PersonFullDetail
import com.keyif.tv.domain.model.PersonItem
import com.keyif.tv.domain.model.PersonRole
import com.keyif.tv.domain.model.TvEpisodeItem
import com.keyif.tv.domain.model.TvSeasonSummary
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyifTvCacheTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun sampleMedia(id: Int = 101, type: MediaType = MediaType.MOVIE) = MediaItem(
        id = id,
        mediaType = type,
        title = "Sample Title",
        originalTitle = "Sample Original",
        overview = "Overview",
        posterPath = "/poster.jpg",
        backdropPath = "/backdrop.jpg",
        releaseDate = "2024-05-01",
        voteAverage = 8.4,
        voteCount = 2100,
        popularity = 95.0,
        runtimeMinutes = 128,
        originalLanguage = "en",
        originCountry = "US",
        genreIds = listOf(18, 878)
    )

    @Test
    fun `96 MB image cache quota constant matches default ImageCacheStats`() {
        val expectedBytes = 96L * 1024L * 1024L
        assertEquals(expectedBytes, ImageCacheManager.IMAGE_DISK_CACHE_MAX_BYTES)
        assertEquals(expectedBytes, ImageCacheStats().maxBytes)
        assertEquals(expectedBytes, AppCacheStats().imageCache.maxBytes)
    }

    @Test
    fun `cache payload models round trip cleanly through kotlinx serialization`() {
        val media = sampleMedia()
        val detail = MediaFullDetail(
            media = media,
            credits = listOf(
                MediaCredit(
                    mediaId = 101,
                    mediaType = MediaType.MOVIE,
                    personId = 901,
                    personName = "Director Name",
                    profilePath = "/person.jpg",
                    role = PersonRole.DIRECTOR,
                    jobTitle = "Director"
                )
            ),
            seasons = listOf(
                TvSeasonSummary(
                    id = 11,
                    seasonNumber = 1,
                    name = "Season 1",
                    episodeCount = 8,
                    airDate = "2024-01-01",
                    posterPath = "/s1.jpg",
                    overview = "First season"
                )
            ),
            videos = listOf(
                MediaVideoItem(
                    id = "v1",
                    key = "abc123",
                    name = "Trailer",
                    site = "YouTube",
                    type = "Trailer",
                    official = true
                )
            ),
            backdropImages = listOf("/b1.jpg"),
            relatedMedia = listOf(sampleMedia(102)),
            status = "Released"
        )

        val encodedDetail = json.encodeToString(detail)
        val decodedDetail = json.decodeFromString<MediaFullDetail>(encodedDetail)
        assertEquals(detail, decodedDetail)

        val rails = HomeRailsBundle(
            mediaType = MediaType.MOVIE,
            trendingDay = listOf(media),
            trendingWeek = listOf(media),
            popular = listOf(media),
            onAirOrNowPlaying = listOf(media),
            topRated = listOf(media),
            upcomingMovies = listOf(sampleMedia(102)),
            isLive = true
        )
        val decodedRails = json.decodeFromString<HomeRailsBundle>(json.encodeToString(rails))
        assertEquals(rails, decodedRails)

        val personDetail = PersonFullDetail(
            person = PersonItem(
                id = 901,
                name = "Director Name",
                knownForDepartment = "Directing",
                profilePath = "/person.jpg",
                biography = "Bio",
                birthDate = "1975-02-02",
                placeOfBirth = "Istanbul"
            ),
            works = listOf(PersonCreditWork(media = media, rolesLabel = "Yönetmen", characterOrJob = "Director"))
        )
        val decodedPerson = json.decodeFromString<PersonFullDetail>(json.encodeToString(personDetail))
        assertEquals(personDetail, decodedPerson)

        val episodes = listOf(
            TvEpisodeItem(
                id = 1001,
                seasonNumber = 1,
                episodeNumber = 1,
                name = "Pilot",
                overview = "First episode",
                stillPath = "/still.jpg",
                airDate = "2024-01-01",
                runtimeMinutes = 48,
                voteAverage = 8.6
            )
        )
        val decodedEpisodes = json.decodeFromString<List<TvEpisodeItem>>(json.encodeToString(episodes))
        assertEquals(episodes, decodedEpisodes)
    }

    @Test
    fun `cache entity stores exact byte size and expiration window`() {
        val now = 1_760_000_000_000L
        val ttl = 6L * 60L * 60L * 1000L
        val payload = json.encodeToString(sampleMedia())
        val entity = TmdbResponseCacheEntity(
            cacheKey = "detail:movie:101",
            category = "detail",
            payloadJson = payload,
            sizeBytes = payload.toByteArray(Charsets.UTF_8).size.toLong(),
            createdAtMs = now,
            expiresAtMs = now + ttl
        )

        assertTrue(entity.sizeBytes > 0L)
        assertEquals(now + ttl, entity.expiresAtMs)
    }

    @Test
    fun `concurrent callers share single in-flight fetch result`() = runTest {
        val executions = AtomicInteger(0)
        val inFlight = ConcurrentHashMap<String, Deferred<Int>>()

        suspend fun fetchCoalesced(key: String): Int {
            while (true) {
                val existing = inFlight[key]
                if (existing != null) return existing.await()
                val created = async {
                    delay(20)
                    executions.incrementAndGet()
                }
                val prev = inFlight.putIfAbsent(key, created)
                if (prev == null) {
                    return try {
                        created.await()
                    } finally {
                        inFlight.remove(key, created)
                    }
                } else {
                    created.cancel()
                }
            }
        }

        val results = (1..5).map { async { fetchCoalesced("home_rails:movie") } }.awaitAll()
        assertEquals(1, executions.get())
        assertEquals(listOf(1, 1, 1, 1, 1), results)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `InFlightRequestCoalescer keeps shared request alive when one waiter cancels`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val coalescer = InFlightRequestCoalescer(scope = this, dispatcher = dispatcher)
        val executions = AtomicInteger(0)
        val gate = CompletableDeferred<String>()
        val started = CompletableDeferred<Unit>()

        val caller1 = async(dispatcher) {
            coalescer.getOrLaunch("detail:movie:550") {
                executions.incrementAndGet()
                started.complete(Unit)
                gate.await()
            }
        }
        started.await()

        val caller2 = async(dispatcher) {
            coalescer.getOrLaunch("detail:movie:550") {
                executions.incrementAndGet()
                "should_not_run_twice"
            }
        }

        caller1.cancel()
        gate.complete("fight_club_detail")

        assertEquals("fight_club_detail", caller2.await())
        assertEquals(1, executions.get())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `InFlightRequestCoalescer cancels underlying request when all waiters cancel`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val coalescer = InFlightRequestCoalescer(scope = this, dispatcher = dispatcher)
        val underlyingCancelled = AtomicBoolean(false)
        val started = CompletableDeferred<Unit>()
        val neverComplete = CompletableDeferred<String>()

        val caller1 = async(dispatcher) {
            coalescer.getOrLaunch("detail:tv:1396") {
                try {
                    started.complete(Unit)
                    neverComplete.await()
                } finally {
                    underlyingCancelled.set(true)
                }
            }
        }
        started.await()

        val caller2 = async(dispatcher) {
            coalescer.getOrLaunch("detail:tv:1396") { "unused" }
        }

        caller1.cancel()
        assertTrue(!underlyingCancelled.get())

        caller2.cancel()
        assertTrue(underlyingCancelled.get())
    }
}
