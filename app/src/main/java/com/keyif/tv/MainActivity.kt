package com.keyif.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.keyif.tv.ui.navigation.TvAppShell
import com.keyif.tv.ui.theme.KeyifTvTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        val container = (application as KeyifTvApplication).container
        val repository = container.repository

        setContent {
            val snapshot by repository.engineSnapshot.collectAsStateWithLifecycle()
            KeyifTvTheme {
                TvAppShell(
                    snapshot = snapshot,
                    repository = repository,
                    pluginManager = container.cloudStreamPluginManager,
                    searchCoordinator = container.cloudStreamSearchCoordinator,
                    linkResolver = container.cloudStreamLinkResolver,
                    playbackSessionStore = container.playbackSessionStore
                )
            }
        }
    }
}
