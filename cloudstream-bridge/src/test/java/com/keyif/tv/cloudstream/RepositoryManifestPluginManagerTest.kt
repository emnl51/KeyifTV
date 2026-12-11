package com.keyif.tv.cloudstream

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLClassLoader
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositoryManifestPluginManagerTest {

    private lateinit var context: Context
    private lateinit var testRootDir: File
    private lateinit var cs3Bytes: ByteArray
    private lateinit var cs3Sha256: String
    private lateinit var jvmJarFile: File
    private val openedLoaders = mutableListOf<URLClassLoader>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        testRootDir = File(context.cacheDir, "repo_mgr_test_${System.nanoTime()}").apply { mkdirs() }
        val cs3File = File(requireNotNull(System.getProperty("keyiftv.test.cs3.path")))
        jvmJarFile = File(requireNotNull(System.getProperty("keyiftv.test.jar.path")))
        cs3Bytes = cs3File.readBytes()
        cs3Sha256 = sha256Hex(cs3Bytes)
    }

    @After
    fun tearDown() {
        CloudStreamProviderRegistry.clearAll()
        CloudStreamExtractorRegistry.clearAll()
        openedLoaders.forEach { runCatching { it.close() } }
        openedLoaders.clear()
        testRootDir.walkBottomUp().forEach {
            it.setWritable(true)
            it.delete()
        }
    }

    @Test
    fun `manifest client rejects HTTP URLs and isolates partial failing plugin lists`() = runTest {
        val fakeClient = buildFakeClient(
            mapOf(
                "https://repo.example.com/repo.json" to MockPayload.Json(
                    """
                    {
                      "name": "Örnek Depo",
                      "description": "Test açıklaması",
                      "manifestVersion": 1,
                      "pluginLists": [
                        "plugins-main.json",
                        "https://repo.example.com/plugins-broken.json"
                      ]
                    }
                    """.trimIndent()
                ),
                "https://repo.example.com/plugins-main.json" to MockPayload.Json(
                    """
                    [
                      {
                        "name": "SampleTestPlugin",
                        "internalName": "SampleTestPlugin",
                        "url": "sample.cs3",
                        "version": 1,
                        "apiVersion": 1,
                        "sha256": "$cs3Sha256"
                      }
                    ]
                    """.trimIndent()
                ),
                "https://repo.example.com/plugins-broken.json" to MockPayload.HttpError(503)
            )
        )

        val manifestClient = RepositoryManifestClient(okHttpClient = fakeClient)

        val httpAttempt = manifestClient.fetchRepositoryManifest("http://repo.example.com/repo.json")
        assertTrue(httpAttempt.isFailure)

        val syncResult = manifestClient.syncRepository("https://repo.example.com/repo.json").getOrThrow()
        assertEquals("Örnek Depo", syncResult.manifest.name)
        assertEquals(1, syncResult.aggregatedPlugins.size)
        assertEquals("https://repo.example.com/sample.cs3", syncResult.aggregatedPlugins.first().url)
        assertEquals(1, syncResult.errors.size)
    }

    @Test
    fun `plugin manager enforces security consent before download and cleans up on revoke or remove`() = runTest {
        val fakeClient = buildFakeClient(
            mapOf(
                "https://repo.example.com/repo.json" to MockPayload.Json(
                    """
                    {
                      "name": "TestRepo",
                      "manifestVersion": 1,
                      "pluginLists": ["https://repo.example.com/plugins.json"]
                    }
                    """.trimIndent()
                ),
                "https://repo.example.com/plugins.json" to MockPayload.Json(
                    """
                    [
                      {
                        "name": "SampleTestPlugin",
                        "internalName": "SampleTestPlugin",
                        "url": "https://cdn.example.com/SampleTestPlugin.cs3",
                        "version": 1,
                        "apiVersion": 1,
                        "sha256": "$cs3Sha256"
                      },
                      {
                        "name": "FutureApiPlugin",
                        "internalName": "FutureApiPlugin",
                        "url": "https://cdn.example.com/FutureApiPlugin.cs3",
                        "version": 1,
                        "apiVersion": 99
                      }
                    ]
                    """.trimIndent()
                ),
                "https://cdn.example.com/SampleTestPlugin.cs3" to MockPayload.Binary(cs3Bytes)
            )
        )

        val store = InMemoryPrefsStore()
        val loader = CloudStreamPluginLoader(
            context = context,
            classLoaderFactory = { _, parent ->
                URLClassLoader(arrayOf(jvmJarFile.toURI().toURL()), parent).also { openedLoaders += it }
            }
        )
        val downloadManager = PluginDownloadManager(
            context = context,
            okHttpClient = fakeClient,
            pluginLoader = loader,
            rootStorageDir = testRootDir
        )
        val manager = CloudStreamPluginManager(
            manifestClient = RepositoryManifestClient(fakeClient),
            downloadManager = downloadManager,
            pluginLoader = loader,
            preferencesStore = store
        )

        val repo = manager.addRepository("https://repo.example.com/repo.json").getOrThrow()
        assertFalse(repo.consentGranted)

        // 1. Blocked before consent is granted (archive must not even exist yet)
        val preConsentOutcome = manager.enablePlugin("SampleTestPlugin")
        assertTrue(preConsentOutcome is PluginLoadOutcome.Failure)
        assertTrue(CloudStreamProviderRegistry.allApis().isEmpty())
        assertFalse(downloadManager.targetArchiveFile(repo.url, "SampleTestPlugin").exists())

        // 2. Grant consent -> incompatible API plugin still rejected cleanly
        manager.grantRepositoryConsent(repo.url)
        val apiMismatch = manager.enablePlugin("FutureApiPlugin")
        assertTrue(apiMismatch is PluginLoadOutcome.Failure)

        // 3. Compatible plugin downloads, verifies SHA-256, and loads SampleProvider
        val enabled = manager.enablePlugin("SampleTestPlugin")
        assertTrue(enabled is PluginLoadOutcome.Success)
        assertNotNull(CloudStreamProviderRegistry.getApiByName("SampleProvider"))
        val savedArchive = downloadManager.targetArchiveFile(repo.url, "SampleTestPlugin")
        assertTrue(savedArchive.exists())

        // 4. Revoking consent unloads & disables plugins immediately
        manager.revokeRepositoryConsent(repo.url)
        assertTrue(CloudStreamProviderRegistry.allApis().isEmpty())
        assertFalse(manager.state.value.repositories.first().consentGranted)
        assertFalse(manager.state.value.plugins.first { it.pluginId == "SampleTestPlugin" }.enabled)

        // 5. Removing repository deletes files & snapshot entries
        manager.removeRepository(repo.url)
        assertFalse(savedArchive.exists())
        assertTrue(manager.state.value.repositories.isEmpty())
        assertTrue(manager.state.value.plugins.isEmpty())
    }

    @Test
    fun `download manager rejects corrupted zip, zip slip, and sha256 mismatch`() = runTest {
        val zipSlipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("../evil.dex"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
            baos.toByteArray()
        }

        val fakeClient = buildFakeClient(
            mapOf(
                "https://cdn.example.com/badsha.cs3" to MockPayload.Binary(cs3Bytes),
                "https://cdn.example.com/zipslip.cs3" to MockPayload.Binary(zipSlipBytes),
                "https://cdn.example.com/notzip.cs3" to MockPayload.Binary("plain-text-not-zip".toByteArray())
            )
        )
        val loader = CloudStreamPluginLoader(context)
        val dm = PluginDownloadManager(
            context = context,
            okHttpClient = fakeClient,
            pluginLoader = loader,
            rootStorageDir = testRootDir
        )

        val badSha = dm.downloadAndVerify(
            repoUrl = "https://repo.example.com/repo.json",
            pluginId = "bad_sha",
            downloadUrl = "https://cdn.example.com/badsha.cs3",
            expectedSha256 = "f".repeat(64)
        )
        assertTrue(badSha.isFailure)

        val zipSlip = dm.downloadAndVerify(
            repoUrl = "https://repo.example.com/repo.json",
            pluginId = "zip_slip",
            downloadUrl = "https://cdn.example.com/zipslip.cs3",
            expectedSha256 = null
        )
        assertTrue(zipSlip.isFailure)

        val notZip = dm.downloadAndVerify(
            repoUrl = "https://repo.example.com/repo.json",
            pluginId = "not_zip",
            downloadUrl = "https://cdn.example.com/notzip.cs3",
            expectedSha256 = null
        )
        assertTrue(notZip.isFailure)
    }

    @Test
    fun `initializeFromStorage loads only consented and enabled plugins on startup`() = runTest {
        val localArchive = File(testRootDir, "stored_sample.cs3").apply {
            writeBytes(cs3Bytes)
        }
        val snapshot = CloudStreamPluginPreferencesSnapshot(
            repositories = listOf(
                CloudStreamRepoConfig(
                    url = "https://trusted.example.com/repo.json",
                    name = "Trusted",
                    enabled = true,
                    consentGranted = true
                ),
                CloudStreamRepoConfig(
                    url = "https://untrusted.example.com/repo.json",
                    name = "Untrusted",
                    enabled = true,
                    consentGranted = false
                )
            ),
            plugins = listOf(
                CloudStreamInstalledPluginConfig(
                    pluginId = "SampleTestPlugin",
                    repoUrl = "https://trusted.example.com/repo.json",
                    name = "SampleTestPlugin",
                    internalName = "SampleTestPlugin",
                    downloadUrl = "https://trusted.example.com/sample.cs3",
                    version = 1,
                    apiVersion = 1,
                    expectedSha256 = cs3Sha256,
                    actualSha256 = cs3Sha256,
                    localFilePath = localArchive.absolutePath,
                    enabled = true
                ),
                CloudStreamInstalledPluginConfig(
                    pluginId = "UntrustedEnabledPlugin",
                    repoUrl = "https://untrusted.example.com/repo.json",
                    name = "UntrustedPlugin",
                    internalName = "UntrustedPlugin",
                    downloadUrl = "https://untrusted.example.com/u.cs3",
                    version = 1,
                    apiVersion = 1,
                    localFilePath = localArchive.absolutePath,
                    enabled = true
                )
            )
        )
        val store = InMemoryPrefsStore(snapshot)
        val loader = CloudStreamPluginLoader(
            context = context,
            classLoaderFactory = { _, parent ->
                URLClassLoader(arrayOf(jvmJarFile.toURI().toURL()), parent).also { openedLoaders += it }
            }
        )
        val manager = CloudStreamPluginManager(
            manifestClient = RepositoryManifestClient(buildFakeClient(emptyMap())),
            downloadManager = PluginDownloadManager(context, buildFakeClient(emptyMap()), loader, testRootDir),
            pluginLoader = loader,
            preferencesStore = store
        )

        manager.initializeFromStorage()

        assertEquals(setOf("SampleTestPlugin"), manager.state.value.loadedPluginIds)
        assertNotNull(CloudStreamProviderRegistry.getApiByName("SampleProvider"))
        val untrustedAfter = manager.state.value.plugins.first { it.pluginId == "UntrustedEnabledPlugin" }
        assertFalse(untrustedAfter.enabled)
    }

    @Test
    fun `fileHash with sha256 prefix verifies archive and ensureInitialized awaits startup loading`() = runTest {
        val fakeClient = buildFakeClient(
            mapOf(
                "https://repo.example.com/repo.json" to MockPayload.Json(
                    """
                    {
                      "name": "BigBullTestRepo",
                      "manifestVersion": 1,
                      "pluginLists": ["https://repo.example.com/plugins.json"]
                    }
                    """.trimIndent()
                ),
                "https://repo.example.com/plugins.json" to MockPayload.Json(
                    """
                    [
                      {
                        "name": "BigBullMockPlugin",
                        "internalName": "BigBullMockPlugin",
                        "url": "https://cdn.example.com/BigBullMockPlugin.cs3",
                        "version": 2,
                        "apiVersion": 1,
                        "fileHash": "sha256-$cs3Sha256"
                      }
                    ]
                    """.trimIndent()
                ),
                "https://cdn.example.com/BigBullMockPlugin.cs3" to MockPayload.Binary(cs3Bytes)
            )
        )

        val store = InMemoryPrefsStore()
        val loader = CloudStreamPluginLoader(
            context = context,
            classLoaderFactory = { _, parent ->
                URLClassLoader(arrayOf(jvmJarFile.toURI().toURL()), parent).also { openedLoaders += it }
            }
        )
        val dm = PluginDownloadManager(context, fakeClient, loader, testRootDir)
        val manager = CloudStreamPluginManager(
            manifestClient = RepositoryManifestClient(fakeClient),
            downloadManager = dm,
            pluginLoader = loader,
            preferencesStore = store
        )

        val repo = manager.addRepository("https://repo.example.com/repo.json").getOrThrow()
        manager.grantRepositoryConsent(repo.url)
        val enabled = manager.enablePlugin("BigBullMockPlugin")
        assertTrue("Expected plugin with fileHash sha256- prefix to load, got $enabled", enabled is PluginLoadOutcome.Success)

        // Simulate cold restart where preferences already persist consent + enabled plugin
        CloudStreamProviderRegistry.clearAll()
        CloudStreamExtractorRegistry.clearAll()
        val coldLoader = CloudStreamPluginLoader(
            context = context,
            classLoaderFactory = { _, parent ->
                URLClassLoader(arrayOf(jvmJarFile.toURI().toURL()), parent).also { openedLoaders += it }
            }
        )
        val coldManager = CloudStreamPluginManager(
            manifestClient = RepositoryManifestClient(fakeClient),
            downloadManager = PluginDownloadManager(context, fakeClient, coldLoader, testRootDir),
            pluginLoader = coldLoader,
            preferencesStore = store
        )
        assertFalse(coldManager.isInitialized())
        coldManager.ensureInitialized()
        assertTrue(coldManager.isInitialized())
        assertNotNull(CloudStreamProviderRegistry.getApiByName("SampleProvider"))
    }

    @Test
    fun `built-in default repo seeds on first startup, auto-activates compatible plugins, and respects user removal and restore`() = runTest {
        val bigBullUrl = "https://repo.bigbullapp.com/repo.json"
        val fakeClient = buildFakeClient(
            mapOf(
                bigBullUrl to MockPayload.Json(
                    """
                    {
                      "name": "BigBull App",
                      "description": "Gömülü Depo",
                      "manifestVersion": 1,
                      "pluginLists": ["https://repo.bigbullapp.com/plugins.json"]
                    }
                    """.trimIndent()
                ),
                "https://repo.bigbullapp.com/plugins.json" to MockPayload.Json(
                    """
                    [
                      {
                        "name": "BigBullActive",
                        "internalName": "BigBullActive",
                        "url": "https://repo.bigbullapp.com/active.cs3",
                        "version": 1,
                        "apiVersion": 1,
                        "status": 1,
                        "sha256": "$cs3Sha256"
                      },
                      {
                        "name": "BigBullDown",
                        "internalName": "BigBullDown",
                        "url": "https://repo.bigbullapp.com/down.cs3",
                        "version": 1,
                        "apiVersion": 1,
                        "status": 0
                      },
                      {
                        "name": "BigBullFuture",
                        "internalName": "BigBullFuture",
                        "url": "https://repo.bigbullapp.com/future.cs3",
                        "version": 1,
                        "apiVersion": 99,
                        "status": 1
                      }
                    ]
                    """.trimIndent()
                ),
                "https://repo.bigbullapp.com/active.cs3" to MockPayload.Binary(cs3Bytes)
            )
        )
        val spec = BuiltInCloudStreamRepoSpec(
            url = bigBullUrl,
            name = "BigBull App",
            description = "Varsayılan depo",
            autoGrantConsent = true,
            autoEnableCompatiblePlugins = true
        )
        val store = InMemoryPrefsStore()
        val loader = CloudStreamPluginLoader(
            context = context,
            classLoaderFactory = { _, parent ->
                URLClassLoader(arrayOf(jvmJarFile.toURI().toURL()), parent).also { openedLoaders += it }
            }
        )
        val manager = CloudStreamPluginManager(
            manifestClient = RepositoryManifestClient(fakeClient),
            downloadManager = PluginDownloadManager(context, fakeClient, loader, testRootDir),
            pluginLoader = loader,
            preferencesStore = store,
            defaultBuiltInRepos = listOf(spec)
        )

        manager.initializeFromStorage()
        val seededRepo = manager.state.value.repositories.single()
        assertEquals(bigBullUrl, seededRepo.url)
        assertTrue(seededRepo.isBuiltIn)
        assertTrue(seededRepo.consentGranted)
        assertTrue(seededRepo.enabled)

        manager.syncAndActivateBuiltInRepositoriesIfNeeded()
        assertEquals(setOf("BigBullActive"), manager.state.value.loadedPluginIds)
        assertNotNull(CloudStreamProviderRegistry.getApiByName("SampleProvider"))
        assertTrue(manager.state.value.restorableBuiltInRepos.isEmpty())

        // Removing built-in repo persists across cold restarts
        manager.removeRepository(bigBullUrl)
        assertTrue(manager.state.value.repositories.isEmpty())
        assertEquals(listOf(bigBullUrl), manager.state.value.restorableBuiltInRepos.map { it.url })
        assertTrue(CloudStreamProviderRegistry.allApis().isEmpty())

        CloudStreamProviderRegistry.clearAll()
        CloudStreamExtractorRegistry.clearAll()
        val coldLoader = CloudStreamPluginLoader(
            context = context,
            classLoaderFactory = { _, parent ->
                URLClassLoader(arrayOf(jvmJarFile.toURI().toURL()), parent).also { openedLoaders += it }
            }
        )
        val coldManager = CloudStreamPluginManager(
            manifestClient = RepositoryManifestClient(fakeClient),
            downloadManager = PluginDownloadManager(context, fakeClient, coldLoader, testRootDir),
            pluginLoader = coldLoader,
            preferencesStore = store,
            defaultBuiltInRepos = listOf(spec)
        )
        coldManager.initializeFromStorage()
        coldManager.syncAndActivateBuiltInRepositoriesIfNeeded()
        assertTrue(coldManager.state.value.repositories.isEmpty())
        assertEquals(listOf(bigBullUrl), coldManager.state.value.restorableBuiltInRepos.map { it.url })

        // Restoring built-in repo brings it back, syncs, and activates compatible plugins
        coldManager.restoreBuiltInRepository(bigBullUrl).getOrThrow()
        assertEquals(1, coldManager.state.value.repositories.size)
        assertEquals(setOf("BigBullActive"), coldManager.state.value.loadedPluginIds)
        assertNotNull(CloudStreamProviderRegistry.getApiByName("SampleProvider"))
        assertTrue(coldManager.state.value.restorableBuiltInRepos.isEmpty())
    }

    @Test
    fun `built-in BigBull repo with autoEnableCompatiblePlugins false syncs catalog with consent without auto-installing plugins`() = runTest {
        val bigBullUrl = "https://repo.bigbullapp.com/repo.json"
        val fakeClient = buildFakeClient(
            mapOf(
                bigBullUrl to MockPayload.Json(
                    """
                    {
                      "name": "BigBull App",
                      "description": "Varsayılan Depo",
                      "manifestVersion": 1,
                      "pluginLists": ["https://repo.bigbullapp.com/plugins.json"]
                    }
                    """.trimIndent()
                ),
                "https://repo.bigbullapp.com/plugins.json" to MockPayload.Json(
                    """
                    [
                      {
                        "name": "BigBullManualOne",
                        "internalName": "BigBullManualOne",
                        "url": "https://repo.bigbullapp.com/manual1.cs3",
                        "version": 1,
                        "apiVersion": 1,
                        "status": 1,
                        "sha256": "$cs3Sha256"
                      },
                      {
                        "name": "BigBullManualTwo",
                        "internalName": "BigBullManualTwo",
                        "url": "https://repo.bigbullapp.com/manual2.cs3",
                        "version": 1,
                        "apiVersion": 1,
                        "status": 1,
                        "sha256": "$cs3Sha256"
                      }
                    ]
                    """.trimIndent()
                ),
                "https://repo.bigbullapp.com/manual1.cs3" to MockPayload.Binary(cs3Bytes)
            )
        )
        val spec = BuiltInCloudStreamRepoSpec(
            url = bigBullUrl,
            name = "BigBull App",
            description = "Varsayılan depo",
            shortCode = "bigbull",
            autoGrantConsent = true,
            autoEnableCompatiblePlugins = false
        )
        val store = InMemoryPrefsStore()
        val loader = CloudStreamPluginLoader(
            context = context,
            classLoaderFactory = { _, parent ->
                URLClassLoader(arrayOf(jvmJarFile.toURI().toURL()), parent).also { openedLoaders += it }
            }
        )
        val manager = CloudStreamPluginManager(
            manifestClient = RepositoryManifestClient(fakeClient),
            downloadManager = PluginDownloadManager(context, fakeClient, loader, testRootDir),
            pluginLoader = loader,
            preferencesStore = store,
            defaultBuiltInRepos = listOf(spec)
        )

        manager.initializeFromStorage()
        manager.syncAndActivateBuiltInRepositoriesIfNeeded()

        val syncedRepo = manager.state.value.repositories.single()
        assertEquals(bigBullUrl, syncedRepo.url)
        assertTrue(syncedRepo.isBuiltIn)
        assertTrue(syncedRepo.consentGranted)
        assertTrue(syncedRepo.enabled)

        // Plugins are listed in the catalog, but none are auto-installed or auto-enabled
        assertEquals(2, manager.state.value.plugins.size)
        assertTrue(manager.state.value.plugins.none { it.enabled })
        assertTrue(manager.state.value.loadedPluginIds.isEmpty())
        assertTrue(CloudStreamProviderRegistry.allApis().isEmpty())

        // User can manually install and enable any listed plugin with 1 click (no consent blocker)
        val outcome = manager.enablePlugin("BigBullManualOne")
        assertTrue(outcome is PluginLoadOutcome.Success)
        assertEquals(setOf("BigBullManualOne"), manager.state.value.loadedPluginIds)
        assertNotNull(CloudStreamProviderRegistry.getApiByName("SampleProvider"))
    }

    @Test
    fun `short code resolution handles preset dictionary, cutt_ly HTTPS redirects, security blocks, and duplicates`() = runTest {
        val fakeClient = buildFakeClient(
            mapOf(
                "https://repo.bigbullapp.com/repo.json" to MockPayload.Json(
                    """
                    {
                      "name": "BigBull App",
                      "manifestVersion": 1,
                      "pluginLists": ["https://repo.bigbullapp.com/plugins.json"]
                    }
                    """.trimIndent()
                ),
                "https://repo.bigbullapp.com/plugins.json" to MockPayload.Json("[]"),
                "https://cutt.ly/customtr" to MockPayload.Redirect(
                    code = 302,
                    location = "https://customtr.example.com/repo.json"
                ),
                "https://customtr.example.com/repo.json" to MockPayload.Json(
                    """
                    {
                      "name": "CustomTR Depo",
                      "description": "Kısa kod ile eklendi",
                      "manifestVersion": 1,
                      "pluginLists": ["https://customtr.example.com/plugins.json"]
                    }
                    """.trimIndent()
                ),
                "https://customtr.example.com/plugins.json" to MockPayload.Json(
                    """
                    [
                      {
                        "name": "CustomTrPlugin",
                        "internalName": "CustomTrPlugin",
                        "url": "https://customtr.example.com/plugin.cs3",
                        "version": 1,
                        "apiVersion": 1,
                        "sha256": "$cs3Sha256"
                      }
                    ]
                    """.trimIndent()
                ),
                "https://cutt.ly/unsafe" to MockPayload.Redirect(
                    code = 302,
                    location = "http://insecure.example.com/repo.json"
                ),
                "https://cutt.ly/landing" to MockPayload.Html("<html><body>Not a repo</body></html>")
            )
        )
        val presets = listOf(
            CloudStreamShortCodePreset(
                code = "bigbull",
                repoUrl = "https://repo.bigbullapp.com/repo.json",
                label = "BigBull App"
            )
        )
        val store = InMemoryPrefsStore()
        val loader = CloudStreamPluginLoader(context)
        val manager = CloudStreamPluginManager(
            manifestClient = RepositoryManifestClient(
                okHttpClient = fakeClient,
                shortCodePresets = presets
            ),
            downloadManager = PluginDownloadManager(context, fakeClient, loader, testRootDir),
            pluginLoader = loader,
            preferencesStore = store
        )

        // 1. Curated preset short code resolves without redirect
        val presetRepo = manager.addRepository("bigbull").getOrThrow()
        assertEquals("https://repo.bigbullapp.com/repo.json", presetRepo.url)
        assertEquals("bigbull", presetRepo.shortCode)
        assertFalse(presetRepo.consentGranted)

        // 2. Arbitrary cutt.ly short code follows HTTPS redirect & requires consent
        val redirectedRepo = manager.addRepository("customtr").getOrThrow()
        assertEquals("https://customtr.example.com/repo.json", redirectedRepo.url)
        assertEquals("customtr", redirectedRepo.shortCode)
        assertEquals("CustomTR Depo", redirectedRepo.name)
        assertFalse(redirectedRepo.consentGranted)

        // 3. Adding the resolved HTTPS URL or the short code again is rejected as duplicate
        assertTrue(manager.addRepository("https://customtr.example.com/repo.json").isFailure)
        assertTrue(manager.addRepository("customtr").isFailure)

        // 4. Short code redirecting to http:// (non-HTTPS) is rejected cleanly
        val insecureResult = manager.addRepository("unsafe")
        assertTrue(insecureResult.isFailure)
        assertTrue(manager.state.value.lastError?.contains("HTTPS", ignoreCase = true) == true)

        // 5. Short code returning HTML landing page instead of redirect/JSON is rejected
        assertTrue(manager.addRepository("landing").isFailure)

        // 6. Invalid short code with slash is rejected with clear hint
        assertTrue(manager.addRepository("example.com/repo.json").isFailure)
    }

    private class InMemoryPrefsStore(
        initial: CloudStreamPluginPreferencesSnapshot = CloudStreamPluginPreferencesSnapshot()
    ) : CloudStreamPreferencesStore {
        private var current = initial
        override suspend fun loadSnapshot(): CloudStreamPluginPreferencesSnapshot = current
        override suspend fun saveSnapshot(snapshot: CloudStreamPluginPreferencesSnapshot) {
            current = snapshot
        }
    }

    private sealed interface MockPayload {
        data class Json(val body: String) : MockPayload
        data class Html(val body: String) : MockPayload
        data class Redirect(val code: Int, val location: String) : MockPayload
        data class Binary(val bytes: ByteArray) : MockPayload
        data class HttpError(val code: Int) : MockPayload
    }

    private fun buildFakeClient(routes: Map<String, MockPayload>): OkHttpClient {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            val url = request.url.toString()
            when (val payload = routes[url]) {
                null -> Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body("Not Found".toResponseBody("text/plain".toMediaType()))
                    .build()
                is MockPayload.HttpError -> Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(payload.code)
                    .message("Error ${payload.code}")
                    .body("Error".toResponseBody("text/plain".toMediaType()))
                    .build()
                is MockPayload.Json -> Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.body.toResponseBody("application/json".toMediaType()))
                    .build()
                is MockPayload.Html -> Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.body.toResponseBody("text/html".toMediaType()))
                    .build()
                is MockPayload.Redirect -> Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(payload.code)
                    .message("Found")
                    .header("Location", payload.location)
                    .body(ByteArray(0).toResponseBody(null))
                    .build()
                is MockPayload.Binary -> Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.bytes.toResponseBody("application/octet-stream".toMediaType()))
                    .build()
            }
        }
        return OkHttpClient.Builder().addInterceptor(interceptor).build()
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
