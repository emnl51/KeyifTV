package com.cinandro.tv.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.cinandro.tv.BuildConfig
import com.cinandro.tv.domain.model.DiscoveryMode
import com.cinandro.tv.domain.model.PreferredEra
import com.cinandro.tv.domain.model.SupabaseSession
import com.cinandro.tv.domain.model.TmdbAccountSession
import com.cinandro.tv.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cinandro_tv_preferences"
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val DIRECTOR_WEIGHT = intPreferencesKey("director_weight")
        val WRITER_WEIGHT = intPreferencesKey("writer_weight")
        val ACTOR_WEIGHT = intPreferencesKey("actor_weight")
        val GENRE_WEIGHT = intPreferencesKey("genre_weight")
        val PENALTY_WEIGHT = intPreferencesKey("negative_penalty_weight")
        val DISCOVERY_MODE = stringPreferencesKey("discovery_mode")
        val MIN_DISCOVER_AFFINITY = intPreferencesKey("min_discover_affinity_percent")
        val MIN_VOTE_AVG = floatPreferencesKey("min_vote_average")
        val MIN_VOTE_COUNT = intPreferencesKey("min_vote_count")
        val PREFERRED_ERA = stringPreferencesKey("preferred_era")
        val SHOW_ANIME = booleanPreferencesKey("show_anime")
        val HIDDEN_GENRE_IDS = stringPreferencesKey("hidden_genre_ids_csv")
        val TMDB_API_KEY = stringPreferencesKey("tmdb_api_key")
        val SUPABASE_URL = stringPreferencesKey("supabase_url")
        val SUPABASE_ANON_KEY = stringPreferencesKey("supabase_anon_key")
        val CINANDRO_API_BASE_URL = stringPreferencesKey("cinandro_api_base_url")

        val AUTH_USER_ID = stringPreferencesKey("auth_user_id")
        val AUTH_EMAIL = stringPreferencesKey("auth_email")
        val AUTH_USERNAME = stringPreferencesKey("auth_username")
        val AUTH_ACCESS_TOKEN = stringPreferencesKey("auth_access_token")
        val AUTH_REFRESH_TOKEN = stringPreferencesKey("auth_refresh_token")
        val AUTH_EXPIRES_AT = longPreferencesKey("auth_expires_at")

        val TMDB_SESSION_ID = stringPreferencesKey("tmdb_session_id")
        val TMDB_ACCOUNT_ID = intPreferencesKey("tmdb_account_id")
        val TMDB_USERNAME = stringPreferencesKey("tmdb_username")
        val TMDB_AVATAR_PATH = stringPreferencesKey("tmdb_avatar_path")
    }

    private fun decodePreferences(prefs: Preferences): UserPreferences {
        val modeRaw = prefs[Keys.DISCOVERY_MODE] ?: DiscoveryMode.BALANCED.name
        val mode = runCatching { DiscoveryMode.valueOf(modeRaw) }.getOrDefault(DiscoveryMode.BALANCED)
        val eraRaw = prefs[Keys.PREFERRED_ERA] ?: PreferredEra.ALL.name
        val era = runCatching { PreferredEra.valueOf(eraRaw) }.getOrDefault(PreferredEra.ALL)
        val hiddenGenres = (prefs[Keys.HIDDEN_GENRE_IDS] ?: "")
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .toSet()

        return UserPreferences(
            directorWeight = (prefs[Keys.DIRECTOR_WEIGHT] ?: 85).coerceIn(20, 100),
            writerWeight = (prefs[Keys.WRITER_WEIGHT] ?: 75).coerceIn(20, 100),
            actorWeight = (prefs[Keys.ACTOR_WEIGHT] ?: 60).coerceIn(20, 100),
            genreWeight = (prefs[Keys.GENRE_WEIGHT] ?: 80).coerceIn(20, 100),
            negativePenaltyWeight = (prefs[Keys.PENALTY_WEIGHT] ?: 75).coerceIn(20, 100),
            discoveryMode = mode,
            minDiscoverAffinityPercent = (prefs[Keys.MIN_DISCOVER_AFFINITY] ?: 80).coerceIn(0, 95),
            minVoteAverage = prefs[Keys.MIN_VOTE_AVG] ?: 6.2f,
            minVoteCount = prefs[Keys.MIN_VOTE_COUNT] ?: 100,
            preferredEra = era,
            showAnime = prefs[Keys.SHOW_ANIME] ?: true,
            hiddenGenreIds = hiddenGenres,
            tmdbApiKey = (prefs[Keys.TMDB_API_KEY] ?: "").ifBlank { BuildConfig.TMDB_API_KEY },
            supabaseUrl = (prefs[Keys.SUPABASE_URL] ?: "").ifBlank { BuildConfig.SUPABASE_URL },
            supabaseAnonKey = (prefs[Keys.SUPABASE_ANON_KEY] ?: "").ifBlank { BuildConfig.SUPABASE_ANON_KEY },
            cinandroApiBaseUrl = (prefs[Keys.CINANDRO_API_BASE_URL] ?: "").ifBlank { BuildConfig.CINANDRO_API_BASE_URL },
            tmdbSessionId = prefs[Keys.TMDB_SESSION_ID].orEmpty(),
            tmdbAccountId = prefs[Keys.TMDB_ACCOUNT_ID] ?: 0,
            tmdbUsername = prefs[Keys.TMDB_USERNAME].orEmpty(),
            tmdbAvatarPath = prefs[Keys.TMDB_AVATAR_PATH]?.takeIf { it.isNotBlank() }
        )
    }

    val preferencesFlow: Flow<UserPreferences> = context.userPrefsDataStore.data.map(::decodePreferences)

    val sessionFlow: Flow<SupabaseSession?> = context.userPrefsDataStore.data.map { prefs ->
        val userId = prefs[Keys.AUTH_USER_ID].orEmpty()
        val accessToken = prefs[Keys.AUTH_ACCESS_TOKEN].orEmpty()
        if (userId.isBlank() || accessToken.isBlank()) {
            null
        } else {
            SupabaseSession(
                userId = userId,
                email = prefs[Keys.AUTH_EMAIL].orEmpty(),
                username = prefs[Keys.AUTH_USERNAME].orEmpty(),
                accessToken = accessToken,
                refreshToken = prefs[Keys.AUTH_REFRESH_TOKEN].orEmpty(),
                expiresAtEpochSec = prefs[Keys.AUTH_EXPIRES_AT] ?: 0L
            )
        }
    }

    suspend fun saveSession(session: SupabaseSession?) {
        context.userPrefsDataStore.edit { prefs ->
            if (session == null) {
                prefs.remove(Keys.AUTH_USER_ID)
                prefs.remove(Keys.AUTH_EMAIL)
                prefs.remove(Keys.AUTH_USERNAME)
                prefs.remove(Keys.AUTH_ACCESS_TOKEN)
                prefs.remove(Keys.AUTH_REFRESH_TOKEN)
                prefs.remove(Keys.AUTH_EXPIRES_AT)
            } else {
                prefs[Keys.AUTH_USER_ID] = session.userId
                prefs[Keys.AUTH_EMAIL] = session.email
                prefs[Keys.AUTH_USERNAME] = session.username
                prefs[Keys.AUTH_ACCESS_TOKEN] = session.accessToken
                prefs[Keys.AUTH_REFRESH_TOKEN] = session.refreshToken
                prefs[Keys.AUTH_EXPIRES_AT] = session.expiresAtEpochSec
            }
        }
    }

    suspend fun saveTmdbAccountSession(account: TmdbAccountSession?) {
        context.userPrefsDataStore.edit { prefs ->
            if (account == null) {
                prefs.remove(Keys.TMDB_SESSION_ID)
                prefs.remove(Keys.TMDB_ACCOUNT_ID)
                prefs.remove(Keys.TMDB_USERNAME)
                prefs.remove(Keys.TMDB_AVATAR_PATH)
            } else {
                prefs[Keys.TMDB_SESSION_ID] = account.sessionId
                prefs[Keys.TMDB_ACCOUNT_ID] = account.accountId
                prefs[Keys.TMDB_USERNAME] = account.username
                if (!account.avatarPath.isNullOrBlank()) {
                    prefs[Keys.TMDB_AVATAR_PATH] = account.avatarPath
                } else {
                    prefs.remove(Keys.TMDB_AVATAR_PATH)
                }
            }
        }
    }

    suspend fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        context.userPrefsDataStore.edit { prefs ->
            val current = decodePreferences(prefs)
            val updated = transform(current)
            prefs[Keys.DIRECTOR_WEIGHT] = updated.directorWeight.coerceIn(20, 100)
            prefs[Keys.WRITER_WEIGHT] = updated.writerWeight.coerceIn(20, 100)
            prefs[Keys.ACTOR_WEIGHT] = updated.actorWeight.coerceIn(20, 100)
            prefs[Keys.GENRE_WEIGHT] = updated.genreWeight.coerceIn(20, 100)
            prefs[Keys.PENALTY_WEIGHT] = updated.negativePenaltyWeight.coerceIn(20, 100)
            prefs[Keys.DISCOVERY_MODE] = updated.discoveryMode.name
            prefs[Keys.MIN_DISCOVER_AFFINITY] = updated.minDiscoverAffinityPercent.coerceIn(0, 95)
            prefs[Keys.MIN_VOTE_AVG] = updated.minVoteAverage
            prefs[Keys.MIN_VOTE_COUNT] = updated.minVoteCount
            prefs[Keys.PREFERRED_ERA] = updated.preferredEra.name
            prefs[Keys.SHOW_ANIME] = updated.showAnime
            prefs[Keys.HIDDEN_GENRE_IDS] = updated.hiddenGenreIds.sorted().joinToString(",")
            prefs[Keys.TMDB_API_KEY] = updated.tmdbApiKey.trim()
            prefs[Keys.SUPABASE_URL] = updated.supabaseUrl.trim().trimEnd('/')
            prefs[Keys.SUPABASE_ANON_KEY] = updated.supabaseAnonKey.trim()
            prefs[Keys.CINANDRO_API_BASE_URL] = updated.cinandroApiBaseUrl.trim().trimEnd('/')
        }
    }
}
