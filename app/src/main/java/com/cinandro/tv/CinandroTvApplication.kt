package com.cinandro.tv

import android.app.Application
import com.cinandro.tv.data.local.CinandroDatabase
import com.cinandro.tv.data.local.UserPreferencesRepository
import com.cinandro.tv.data.remote.CinandroAiClient
import com.cinandro.tv.data.remote.SupabaseTvClient
import com.cinandro.tv.data.remote.TmdbTvClient
import com.cinandro.tv.data.repository.CinandroRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    private val database by lazy { CinandroDatabase.getInstance(application) }
    private val preferencesRepo by lazy { UserPreferencesRepository(application) }
    private val tmdbClient by lazy { TmdbTvClient() }
    private val supabaseClient by lazy { SupabaseTvClient() }
    private val aiClient by lazy { CinandroAiClient() }

    val repository: CinandroRepository by lazy {
        CinandroRepository(
            dao = database.dao(),
            prefsRepo = preferencesRepo,
            tmdbClient = tmdbClient,
            supabaseClient = supabaseClient,
            aiClient = aiClient
        )
    }
}

class CinandroTvApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.repository.ensureSeeded()
            container.repository.syncWithTmdbIfConfigured()
            container.repository.syncFromSupabaseIfSignedIn()
        }
    }
}
