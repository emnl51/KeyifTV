package com.keyif.tv.cloudstream

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lagradost.cloudstream3.LoadResponse.Companion.getImdbId
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import java.io.File
import java.net.URLClassLoader
import java.util.zip.ZipFile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RealCs3PluginLifecycleTest {

    @After
    fun tearDown() {
        CloudStreamProviderRegistry.clearAll()
        CloudStreamExtractorRegistry.clearAll()
        CloudStreamRuntimeHost.clearCookies()
    }

    @Test
    fun `real compiled cs3 archive validates manifest dex and executes BasePlugin MainAPI ExtractorApi lifecycle`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cs3Path = System.getProperty("keyiftv.test.cs3.path")
        val jvmJarPath = System.getProperty("keyiftv.test.jar.path")
        assertNotNull("Expected cs3 test path property", cs3Path)
        assertNotNull("Expected jvm jar test path property", jvmJarPath)

        val cs3File = File(cs3Path!!)
        val jarFile = File(jvmJarPath!!)
        assertTrue("Compiled .cs3 fixture missing: $cs3Path", cs3File.exists())
        assertTrue("Compiled plugin jar missing: $jvmJarPath", jarFile.exists())

        // Verify test plugin class is genuinely NOT on host classpath (isolated ClassLoader test)
        val isolatedClassCheck = runCatching {
            Class.forName("com.test.plugin.SampleCs3Plugin")
        }
        assertTrue(
            "SampleCs3Plugin must not leak onto host test classpath",
            isolatedClassCheck.isFailure
        )

        // Verify genuine .cs3 archive contents: manifest.json + real Dalvik classes.dex header
        ZipFile(cs3File).use { zip ->
            assertNotNull("manifest.json missing in .cs3", zip.getEntry("manifest.json"))
            val dexEntry = zip.getEntry("classes.dex")
            assertNotNull("classes.dex missing in .cs3", dexEntry)
            val dexBytes = zip.getInputStream(dexEntry).readBytes()
            val magic = dexBytes.copyOfRange(0, 4).decodeToString()
            assertEquals("dex\n", magic)
            assertTrue("classes.dex should contain compiled SampleCs3Plugin descriptor",
                dexBytes.decodeToString().contains("SampleCs3Plugin")
            )
        }

        val writableCopy = File(context.cacheDir, "SampleTestPlugin.cs3").apply {
            cs3File.copyTo(this, overwrite = true)
            setWritable(true)
        }
        val expectedSha = CloudStreamPluginLoader.computeSha256(writableCopy)

        val openedLoaders = mutableListOf<URLClassLoader>()
        val loader = CloudStreamPluginLoader(
            context = context,
            classLoaderFactory = { _, parent ->
                URLClassLoader(arrayOf(jarFile.toURI().toURL()), parent).also {
                    openedLoaders += it
                }
            }
        )

        val outcome = loader.loadPlugin(
            pluginId = "sample_test_plugin",
            repoUrl = "https://example.com/repo.json",
            archiveFile = writableCopy,
            expectedSha256 = expectedSha
        )

        assertTrue("Expected PluginLoadOutcome.Success but got $outcome", outcome is PluginLoadOutcome.Success)
        val instance = (outcome as PluginLoadOutcome.Success).instance
        val posixPerms = java.nio.file.Files.getPosixFilePermissions(writableCopy.toPath())
        assertFalse(
            "Android 14+ requires .cs3 owner write bit to be cleared before loading",
            java.nio.file.attribute.PosixFilePermission.OWNER_WRITE in posixPerms
        )
        assertEquals(listOf("SampleProvider"), instance.registeredProviders)
        assertEquals(listOf("SampleHost"), instance.registeredExtractors)

        val provider = CloudStreamProviderRegistry.getApiByName("SampleProvider")
        assertNotNull("Provider should be registered", provider)

        // Verify Kotlin suspend MainAPI calls + Jsoup parsing + Score.from10
        val searchResults = provider!!.search("Interstellar", 1)?.items.orEmpty()
        assertEquals(2, searchResults.size)
        assertEquals("Interstellar", searchResults[0].name)

        // Verify load() & addImdbId & addTrailer & addActors & ExtractorApi resolution via loadExtractor()
        val loadedMovie = provider.load(searchResults[0].url) as MovieLoadResponse
        assertEquals("tt7654321", loadedMovie.getImdbId())
        assertTrue(loadedMovie.trailers.isNotEmpty())
        assertEquals("Matthew McConaughey", loadedMovie.actors?.firstOrNull()?.actor?.name)

        val subtitles = mutableListOf<SubtitleFile>()
        val links = mutableListOf<ExtractorLink>()
        val ok = provider.loadLinks(
            data = loadedMovie.dataUrl,
            isCasting = false,
            subtitleCallback = { subtitles += it },
            callback = { links += it }
        )
        assertTrue(ok)
        assertEquals(1, links.size)
        assertEquals(ExtractorLinkType.M3U8, links[0].type)
        assertEquals("https://cdn.example.com/hls/master.m3u8", links[0].url)
        assertEquals(1080, links[0].quality)
        assertEquals(1, subtitles.size)
        assertEquals("Türkçe", subtitles[0].lang)

        // Verify TV series episode data preservation, Pair<Actor, String?> addActors, and Jackson + JsUnpacker path
        val loadedSeries = provider.load(searchResults[1].url) as TvSeriesLoadResponse
        assertEquals("Bryan Cranston", loadedSeries.actors?.firstOrNull()?.actor?.name)
        assertEquals("Walter White", loadedSeries.actors?.firstOrNull()?.roleString)
        assertEquals(1, loadedSeries.episodes.size)
        assertEquals(1, loadedSeries.episodes[0].season)
        assertEquals(2, loadedSeries.episodes[0].episode)

        val epLinks = mutableListOf<ExtractorLink>()
        val epOk = provider.loadLinks(
            data = loadedSeries.episodes[0].data,
            isCasting = false,
            subtitleCallback = {},
            callback = { epLinks += it }
        )
        assertTrue(epOk)
        assertEquals(1, epLinks.size)
        assertEquals("Direct MP4", epLinks[0].name)
        assertTrue(epLinks[0].url.endsWith("ep:s1:e2.mp4"))

        // Verify v2 search(query, page) provider & top-level app client + CookieJar persistence through real OkHttp BridgeInterceptor
        val observedCookieHeaders = mutableListOf<String?>()
        val observedUserAgents = mutableListOf<String?>()
        val serverSocket = java.net.ServerSocket(0, 4, java.net.InetAddress.getLoopbackAddress())
        val serverThread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val client = serverSocket.accept()
                    client.use { sock ->
                        val reader = sock.getInputStream().bufferedReader()
                        val requestLine = reader.readLine().orEmpty()
                        var cookieHeader: String? = null
                        var uaHeader: String? = null
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            when {
                                line.startsWith("Cookie:", ignoreCase = true) ->
                                    cookieHeader = line.substringAfter(':').trim()
                                line.startsWith("User-Agent:", ignoreCase = true) ->
                                    uaHeader = line.substringAfter(':').trim()
                            }
                        }
                        observedCookieHeaders += cookieHeader
                        observedUserAgents += uaHeader

                        val isLogin = requestLine.startsWith("GET /login")
                        val body = if (isLogin) "cookie-set" else "authed-ok"
                        val setCookie = if (isLogin) "Set-Cookie: cf_clearance=verified_token; Path=/\r\n" else ""
                        val httpResp = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: ${body.length}\r\nConnection: close\r\n$setCookie\r\n$body"
                        sock.getOutputStream().write(httpResp.toByteArray(Charsets.UTF_8))
                        sock.getOutputStream().flush()
                    }
                }
            } catch (_: Throwable) {
            }
        }.apply { isDaemon = true; start() }

        try {
            CloudStreamRuntimeHost.clearCookies()
            CloudStreamRuntimeHost.initialize(OkHttpClient())
            assertTrue(CloudStreamRuntimeHost.niceHttpClient.baseClient.cookieJar !== okhttp3.CookieJar.NO_COOKIES)

            val pagedProviderClass = openedLoaders.first().loadClass("com.test.plugin.PagedSearchAbiProvider")
            val pagedProvider = pagedProviderClass.getDeclaredConstructor().newInstance() as MainAPI
            val fetchMethod = pagedProviderClass.getMethod("fetchWithAppClient", String::class.java, kotlin.coroutines.Continuation::class.java)
            assertNotNull(fetchMethod)

            val baseLoopback = "http://127.0.0.1:${serverSocket.localPort}"
            val resp1 = com.lagradost.cloudstream3.app.get("$baseLoopback/login").text
            val resp2 = com.lagradost.cloudstream3.app.get("$baseLoopback/search").text
            assertEquals("cookie-set", resp1)
            assertEquals("authed-ok", resp2)
            assertEquals(null, observedCookieHeaders[0])
            assertEquals("cf_clearance=verified_token", observedCookieHeaders[1])
            assertTrue(observedUserAgents.all { !it.isNullOrBlank() && it.contains("Mozilla") })

            val coordinator = CloudStreamSearchCoordinator(providersSupplier = { listOf(pagedProvider) })
            val events = coordinator.searchProgressively(
                searchId = "abi_v2",
                context = TmdbSearchContext(
                    tmdbId = 999,
                    mediaTypeRaw = "movie",
                    title = "Avatar",
                    originalTitle = "Avatar",
                    releaseYear = 2025
                )
            ).toList()
            val matched = events.filterIsInstance<ProviderSearchEvent.ResultFound>().first()
            assertEquals("Avatar (1)", matched.result.title)
        } finally {
            runCatching { serverSocket.close() }
            serverThread.join(1_000L)
        }

        // Verify __filename and AcraApplication storage + BasePlugin.openSettings compatibility
        assertEquals(
            writableCopy.absolutePath,
            com.lagradost.cloudstream3.AcraApplication.getKey<String>("sample_plugin_loaded_file")
        )
        val loadedPluginClass = openedLoaders.first().loadClass("com.test.plugin.SampleCs3Plugin")
        val setterMethod = loadedPluginClass.getMethod(
            "setOpenSettings",
            kotlin.jvm.functions.Function1::class.java
        )
        assertNotNull(setterMethod)

        // Verify clean unload clears registries completely
        assertTrue(loader.unloadPlugin("sample_test_plugin"))
        assertTrue(CloudStreamProviderRegistry.allApis().isEmpty())
        assertTrue(CloudStreamExtractorRegistry.allExtractors().isEmpty())

        // Verify SHA-256 mismatch rejects plugin before loading
        val badShaOutcome = loader.loadPlugin(
            pluginId = "sample_test_plugin_bad_sha",
            repoUrl = "https://example.com/repo.json",
            archiveFile = writableCopy,
            expectedSha256 = "0".repeat(64)
        )
        assertTrue(badShaOutcome is PluginLoadOutcome.Failure)
        assertTrue(CloudStreamProviderRegistry.allApis().isEmpty())

        openedLoaders.forEach { runCatching { it.close() } }
    }
}
