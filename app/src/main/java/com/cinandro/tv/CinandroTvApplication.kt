package com.cinandro.tv

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.cinandro.tv.data.local.CinandroDatabase
import com.cinandro.tv.data.local.ImageCacheManager
import com.cinandro.tv.data.local.UserPreferencesRepository
import com.cinandro.tv.data.remote.CinandroAiClient
import com.cinandro.tv.data.remote.RottenTomatoesClient
import com.cinandro.tv.data.remote.TmdbTvClient
import com.cinandro.tv.data.repository.CinandroRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    private val database by lazy { CinandroDatabase.getInstance(application) }
    private val preferencesRepo by lazy { UserPreferencesRepository(application) }
    private val tmdbClient by lazy { TmdbTvClient() }
    private val aiClient by lazy { CinandroAiClient() }
    private val rottenTomatoesClient by lazy { RottenTomatoesClient() }

    val repository: CinandroRepository by lazy {
        CinandroRepository(
            dao = database.dao(),
            prefsRepo = preferencesRepo,
            tmdbClient = tmdbClient,
            aiClient = aiClient,
            rottenTomatoesClient = rottenTomatoesClient
        )
    }
}

class CinandroTvApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageCacheManager.buildImageLoader(context)
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            delay(1_500L)
            container.repository.pruneExpiredCache()
            container.repository.syncWithTmdbIfConfigured()
            container.repository.syncTmdbAccountData()
        }
    }
}
