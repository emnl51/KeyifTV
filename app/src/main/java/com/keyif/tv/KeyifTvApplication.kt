package com.keyif.tv

import android.app.Application
import android.content.ComponentCallbacks2
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.keyif.tv.cloudstream.BuiltInCloudStreamRepoSpec
import com.keyif.tv.cloudstream.CloudStreamLinkResolver
import com.keyif.tv.cloudstream.CloudStreamPluginLoader
import com.keyif.tv.cloudstream.CloudStreamPluginManager
import com.keyif.tv.cloudstream.CloudStreamRuntimeHost
import com.keyif.tv.cloudstream.CloudStreamSearchCoordinator
import com.keyif.tv.cloudstream.PluginDownloadManager
import com.keyif.tv.cloudstream.RepositoryManifestClient
import com.keyif.tv.config.ProjectApiConfig
import com.keyif.tv.data.local.ImageCacheManager
import com.keyif.tv.data.local.KeyifTvDatabase
import com.keyif.tv.data.local.UserPreferencesRepository
import com.keyif.tv.data.remote.KeyifTvAiClient
import com.keyif.tv.data.remote.NetworkClientProvider
import com.keyif.tv.data.remote.RottenTomatoesClient
import com.keyif.tv.data.remote.TmdbTvClient
import com.keyif.tv.data.repository.KeyifTvRepository
import com.keyif.tv.domain.player.PlaybackSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    private val appContext = application.applicationContext
    private val database by lazy { KeyifTvDatabase.getInstance(appContext) }
    private val preferencesRepo by lazy { UserPreferencesRepository(appContext) }
    private val connectivityCheck: () -> Boolean = {
        NetworkClientProvider.isNetworkAvailable(appContext)
    }
    private val tmdbClient by lazy {
        TmdbTvClient(
            sharedClient = NetworkClientProvider.sharedKtorClient,
            isOnline = connectivityCheck
        )
    }
    private val aiClient by lazy { KeyifTvAiClient() }
    private val rottenTomatoesClient by lazy {
        RottenTomatoesClient(sharedClient = NetworkClientProvider.sharedKtorClient)
    }

    val repository: KeyifTvRepository by lazy {
        KeyifTvRepository(
            dao = database.dao(),
            prefsRepo = preferencesRepo,
            tmdbClient = tmdbClient,
            aiClient = aiClient,
            rottenTomatoesClient = rottenTomatoesClient,
            isOnline = connectivityCheck
        )
    }

    val cloudStreamPluginLoader: CloudStreamPluginLoader by lazy {
        CloudStreamPluginLoader(context = appContext)
    }

    private val repositoryManifestClient: RepositoryManifestClient by lazy {
        CloudStreamRuntimeHost.initialize(NetworkClientProvider.sharedOkHttp)
        RepositoryManifestClient(
            okHttpClient = NetworkClientProvider.sharedOkHttp,
            shortCodePresets = ProjectApiConfig.defaultCloudStreamShortCodePresets
        )
    }

    private val pluginDownloadManager: PluginDownloadManager by lazy {
        PluginDownloadManager(
            context = appContext,
            okHttpClient = NetworkClientProvider.sharedOkHttp,
            pluginLoader = cloudStreamPluginLoader
        )
    }

    val cloudStreamPluginManager: CloudStreamPluginManager by lazy {
        CloudStreamPluginManager(
            manifestClient = repositoryManifestClient,
            downloadManager = pluginDownloadManager,
            pluginLoader = cloudStreamPluginLoader,
            preferencesStore = preferencesRepo,
            defaultBuiltInRepos = listOf(
                BuiltInCloudStreamRepoSpec(
                    url = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_URL,
                    name = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_NAME,
                    description = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_DESCRIPTION,
                    shortCode = ProjectApiConfig.DEFAULT_CLOUDSTREAM_REPO_SHORT_CODE,
                    autoGrantConsent = true,
                    autoEnableCompatiblePlugins = false
                )
            )
        )
    }

    val cloudStreamSearchCoordinator: CloudStreamSearchCoordinator by lazy {
        CloudStreamSearchCoordinator()
    }

    val cloudStreamLinkResolver: CloudStreamLinkResolver by lazy {
        CloudStreamLinkResolver()
    }

    val playbackSessionStore: PlaybackSessionStore by lazy {
        PlaybackSessionStore()
    }
}

class KeyifTvApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageCacheManager.buildImageLoader(context)
    }

    override fun onCreate() {
        super.onCreate()
        CloudStreamRuntimeHost.initialize(NetworkClientProvider.sharedOkHttp)
        container = AppContainer(this)

        appScope.launch {
            runCatching {
                container.cloudStreamPluginManager.initializeFromStorage()
                container.cloudStreamPluginManager.syncAndActivateBuiltInRepositoriesIfNeeded()
            }
        }

        // Staggered cold-start sync so initial TV UI and Home rails render smoothly on 2 GB RAM / H726
        appScope.launch {
            delay(1_600L)
            container.repository.pruneExpiredCache()
            val stats = container.repository.getLocalDatabaseStats()
            if (stats.mediaCount < 16) {
                container.repository.syncWithTmdbIfConfigured()
                delay(650L)
            }
            container.repository.syncTmdbAccountData()
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        val loader = runCatching { SingletonImageLoader.get(this) }.getOrNull()
        val memCache = loader?.memoryCache
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                runCatching { memCache?.clear() }
                container.repository.trimMemoryCaches(aggressive = true)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                if (memCache != null) {
                    runCatching { memCache.trimToSize(memCache.maxSize / 2L) }
                }
                container.repository.trimMemoryCaches(aggressive = false)
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (!::container.isInitialized) return
        runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
        container.repository.trimMemoryCaches(aggressive = true)
    }
}
