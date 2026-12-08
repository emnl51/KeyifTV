package com.keyif.tv.domain

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.keyif.tv.cloudstream.ResolvedCloudStreamLink
import com.keyif.tv.data.local.KeyifTvDatabase
import com.keyif.tv.data.local.MediaEntity
import com.keyif.tv.data.local.TmdbResponseCacheEntity
import com.keyif.tv.data.remote.TmdbTvClient
import com.keyif.tv.domain.model.MediaItem
import com.keyif.tv.domain.model.MediaType
import com.keyif.tv.domain.player.PlaybackSessionStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackSessionAndRoomTest {

    private lateinit var db: KeyifTvDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, KeyifTvDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun sampleLink(index: Int) = ResolvedCloudStreamLink(
        id = "link_$index",
        providerId = "SampleProvider",
        providerName = "SampleProvider",
        sourceName = "CDN-$index",
        label = "1080p HLS",
        url = "https://cdn.example.com/stream_$index.m3u8",
        referer = "https://provider.example.com/",
        headers = mapOf("X-Secret-Session" to "ephemeral_token_$index"),
        cookies = "session=ephemeral_$index",
        quality = 1080,
        qualityLabel = "1080p",
        language = "TR",
        streamTypeName = "HLS (M3U8)",
        isDirectStream = true
    )

    @Test
    fun `PlaybackSessionStore bounds capacity via LRU eviction and removes sessions cleanly`() {
        val store = PlaybackSessionStore(maxEntries = 3)
        val s1 = store.createSession(1, MediaType.MOVIE, 0, 0, "P1", "M1", listOf(sampleLink(1), sampleLink(2)))
        val s2 = store.createSession(2, MediaType.MOVIE, 0, 0, "P1", "M2", listOf(sampleLink(3)))
        val s3 = store.createSession(3, MediaType.MOVIE, 0, 0, "P1", "M3", listOf(sampleLink(4)))

        assertEquals(3, store.size())
        assertNotNull(store.getSession(s1.sessionId))

        val s4 = store.createSession(4, MediaType.MOVIE, 0, 0, "P1", "M4", listOf(sampleLink(5)))
        assertEquals(3, store.size())
        assertNotNull(store.getSession(s1.sessionId))
        assertNull("Oldest unused session s2 should be evicted", store.getSession(s2.sessionId))
        assertNotNull(store.getSession(s3.sessionId))
        assertNotNull(store.getSession(s4.sessionId))

        val updated = store.updateActiveLinkIndex(s1.sessionId, 1)
        assertEquals(1, updated?.activeLinkIndex)

        store.removeSession(s1.sessionId)
        assertNull(store.getSession(s1.sessionId))
    }

    @Test
    fun `Room MediaEntity persistence does not store transient CloudStream session URLs or headers`() = runTest {
        val domainItem = MediaItem(
            id = 550,
            mediaType = MediaType.MOVIE,
            title = "Fight Club",
            originalTitle = "Fight Club",
            overview = "Test overview",
            posterPath = "/poster.jpg",
            backdropPath = "/backdrop.jpg",
            releaseDate = "1999-10-15",
            voteAverage = 8.4,
            voteCount = 28000,
            popularity = 90.0,
            runtimeMinutes = 139,
            originalLanguage = "en",
            originCountry = "US",
            genreIds = listOf(18)
        )

        val store = PlaybackSessionStore()
        val session = store.createSession(
            mediaId = 550,
            mediaType = MediaType.MOVIE,
            season = 0,
            episode = 0,
            providerName = "SampleProvider",
            loadedTitle = "Fight Club",
            links = listOf(sampleLink(99))
        )

        val entity = MediaEntity.fromDomain(domainItem)
        db.dao().insertMediaItems(listOf(entity))

        val loaded = db.dao().searchMedia("Fight Club").firstOrNull()
        assertNotNull(loaded)
        assertEquals("[]", loaded?.streamSourcesJson)
        assertTrue(!loaded!!.streamSourcesJson.contains("ephemeral_token_99"))
        assertTrue(!loaded.streamSourcesJson.contains(session.links.first().url))

        db.dao().upsertCachedResponse(
            TmdbResponseCacheEntity(
                cacheKey = "external_ids:movie:550",
                category = "external_ids",
                payloadJson = "tt0137523",
                sizeBytes = 9L,
                createdAtMs = 1_000L,
                expiresAtMs = 9_999_999_999_999L
            )
        )
        val cachedImdb = db.dao().getCachedResponse("external_ids:movie:550")
        assertEquals("tt0137523", cachedImdb?.payloadJson)
    }

    @Test
    fun `TmdbTvClient fetchImdbExternalId parses imdb_id cleanly from Ktor mock interceptor`() = runTest {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "application/json")
                .body("""{"id":550,"imdb_id":"tt0137523"}""".toResponseBody("application/json".toMediaType()))
                .build()
        }
        val fakeHttp = HttpClient(OkHttp) {
            engine {
                preconfigured = OkHttpClient.Builder().addInterceptor(interceptor).build()
            }
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; coerceInputValues = true })
            }
        }
        val client = TmdbTvClient(sharedClient = fakeHttp, isOnline = { true })
        val imdb = client.fetchImdbExternalId(
            apiKey = "test_key",
            mediaId = 550,
            mediaType = MediaType.MOVIE
        )
        assertEquals("tt0137523", imdb)
    }
}
