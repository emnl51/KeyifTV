package com.cinandro.tv.data.plugin

import com.cinandro.tv.data.remote.CloudStreamRepoClient
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.StreamDrmConfig
import com.cinandro.tv.domain.model.StreamSubtitle
import com.cinandro.tv.plugin.api.DeclarativeEndpointConfig
import com.cinandro.tv.plugin.api.DeclarativeStreamTemplate
import com.cinandro.tv.plugin.api.PluginApiConstants
import com.cinandro.tv.plugin.api.PluginManifest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginSystemTest {

    @Test
    fun `validateUrlScheme enforces https when enabled`() {
        val client = CloudStreamRepoClient()
        client.validateUrlScheme("https://example.com/repo.json", enforceHttps = true)

        val httpFailed = runCatching {
            client.validateUrlScheme("http://example.com/repo.json", enforceHttps = true)
        }.isFailure
        assertTrue("HTTP URL must be rejected when HTTPS-only is enabled", httpFailed)

        val fileFailed = runCatching {
            client.validateUrlScheme("file:///sdcard/plugin.json", enforceHttps = true)
        }.isFailure
        assertTrue("file:// URL must always be rejected", fileFailed)
    }

    @Test
    fun `bundled OpenCinemaArchivePlugin returns searchable media and direct HLS streams with subtitles`() =
        runTest {
            val plugin = OpenCinemaArchivePlugin()
            val results = plugin.search("Tears")
            assertEquals(1, results.size)
            val item = results.first()
            assertEquals("Tears of Steel", item.title)
            assertEquals(plugin.id, item.sourcePluginId)

            val streams = plugin.getStreams(item.sourceDetailUrl!!)
            assertTrue(streams.isNotEmpty())
            val hls = streams.first()
            assertTrue(hls.isDirectStream)
            assertTrue(hls.url.endsWith(".m3u8"))
            assertTrue(hls.subtitles.isNotEmpty())
            assertEquals("CinandroTV/1.0", hls.headers["User-Agent"])

            val categories = plugin.getCategories()
            assertTrue(categories.any { it.name == "Bilim Kurgu" })
        }

    @Test
    fun `DeclarativeJsonPlugin resolves templates with headers cookies subtitles and DRM`() =
        runTest {
            val manifest = PluginManifest(
                id = "test.declarative",
                name = "Test Kaynak",
                version = 2,
                apiVersion = PluginApiConstants.CURRENT_API_VERSION,
                language = "TR",
                baseUrl = "https://cdn.example.org",
                declarative = DeclarativeEndpointConfig(
                    headers = mapOf("Referer" to "https://cdn.example.org/"),
                    streamTemplates = listOf(
                        DeclarativeStreamTemplate(
                            label = "Ana Akış",
                            qualityLabel = "1080p",
                            urlTemplate = "https://cdn.example.org/tv/{id}/s{season}e{episode}/master.m3u8",
                            mediaType = "tv",
                            headers = mapOf("X-Token" to "abc123"),
                            cookies = "session=xyz",
                            subtitles = listOf(
                                StreamSubtitle(
                                    url = "https://cdn.example.org/subs/tr.vtt",
                                    language = "tr",
                                    label = "Türkçe"
                                ),
                                StreamSubtitle(
                                    url = "http://insecure.example.org/bad.vtt",
                                    language = "en",
                                    label = "Insecure"
                                )
                            ),
                            drmConfig = StreamDrmConfig(
                                scheme = "widevine",
                                licenseUrl = "https://drm.example.org/license",
                                headers = mapOf("Authorization" to "Bearer demo")
                            ),
                            isDirectStream = true
                        )
                    )
                )
            )

            val plugin = DeclarativeJsonPlugin(manifest, httpsOnly = true)
            val streams = plugin.getStreamsForMedia(
                mediaId = 42,
                mediaType = MediaType.TV,
                title = "Örnek Dizi",
                season = 2,
                episode = 5
            )
            assertEquals(1, streams.size)
            val stream = streams.first()
            assertEquals("https://cdn.example.org/tv/42/s2e5/master.m3u8", stream.url)
            assertEquals("https://cdn.example.org/", stream.headers["Referer"])
            assertEquals("abc123", stream.headers["X-Token"])
            assertEquals("session=xyz", stream.cookies)
            // Insecure http subtitle must be filtered out when httpsOnly = true
            assertEquals(1, stream.subtitles.size)
            assertEquals("tr", stream.subtitles.first().language)
            assertEquals("https://drm.example.org/license", stream.drmConfig?.licenseUrl)
            assertTrue(stream.isDirectStream)
        }

    @Test
    fun `DeclarativeJsonPlugin drops http stream template when httpsOnly is true`() = runTest {
        val manifest = PluginManifest(
            id = "test.http_blocked",
            name = "Güvensiz Akış",
            version = 1,
            apiVersion = PluginApiConstants.CURRENT_API_VERSION,
            declarative = DeclarativeEndpointConfig(
                streamTemplates = listOf(
                    DeclarativeStreamTemplate(
                        label = "HTTP",
                        urlTemplate = "http://insecure.example.org/video.mp4"
                    )
                )
            )
        )
        val plugin = DeclarativeJsonPlugin(manifest, httpsOnly = true)
        val streams = plugin.getStreamsForMedia(10, MediaType.MOVIE, "Film")
        assertFalse(streams.any())
    }
}
