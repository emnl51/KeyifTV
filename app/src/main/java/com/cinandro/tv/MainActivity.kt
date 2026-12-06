package com.cinandro.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cinandro.tv.ui.navigation.TvAppShell
import com.cinandro.tv.ui.theme.CinandroTvTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        val repository = (application as CinandroTvApplication).container.repository

        setContent {
            val snapshot by repository.engineSnapshot.collectAsStateWithLifecycle()
            CinandroTvTheme {
                TvAppShell(
                    snapshot = snapshot,
                    repository = repository
                )
            }
        }
    }
}
