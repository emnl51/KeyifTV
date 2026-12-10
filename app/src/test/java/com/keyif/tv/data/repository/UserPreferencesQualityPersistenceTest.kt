package com.keyif.tv.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.keyif.tv.data.local.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UserPreferencesQualityPersistenceTest {

    @Test
    fun `quality preferences default to 360p-2160p and persist normalized updates`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = UserPreferencesRepository(context)

        val initial = repo.preferencesFlow.first()
        assertEquals(360, initial.minPlaybackQuality)
        assertEquals(2160, initial.maxPlaybackQuality)

        repo.updatePreferences { prefs ->
            prefs.copy(minPlaybackQuality = 720, maxPlaybackQuality = 1080)
        }

        val saved = repo.preferencesFlow.first()
        assertEquals(720, saved.minPlaybackQuality)
        assertEquals(1080, saved.maxPlaybackQuality)

        // Inverted values must normalize safely so min <= max
        repo.updatePreferences { prefs ->
            prefs.copy(minPlaybackQuality = 1440, maxPlaybackQuality = 480)
        }
        val clamped = repo.preferencesFlow.first()
        assertEquals(480, clamped.minPlaybackQuality)
        assertEquals(480, clamped.maxPlaybackQuality)
    }

    @Test
    fun `preferredAudioLanguage defaults to blank, normalizes codes, and persists across updates`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = UserPreferencesRepository(context)

        val initial = repo.preferencesFlow.first()
        assertEquals("", initial.preferredAudioLanguage)

        repo.updatePreferences { prefs ->
            prefs.copy(preferredAudioLanguage = "TUR")
        }
        assertEquals("tr", repo.preferencesFlow.first().preferredAudioLanguage)

        repo.updatePreferences { prefs ->
            prefs.copy(preferredAudioLanguage = "eng_us")
        }
        assertEquals("en-US", repo.preferencesFlow.first().preferredAudioLanguage)

        repo.updatePreferences { prefs ->
            prefs.copy(preferredAudioLanguage = "und")
        }
        assertEquals("", repo.preferencesFlow.first().preferredAudioLanguage)
    }
}
