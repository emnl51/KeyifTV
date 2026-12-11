package com.keyif.tv.data.local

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
import com.keyif.tv.cloudstream.CloudStreamPluginPreferencesSnapshot
import com.keyif.tv.cloudstream.CloudStreamPreferencesStore
import com.keyif.tv.config.ProjectApiConfig
import com.keyif.tv.domain.model.DiscoveryMode
import com.keyif.tv.domain.model.PreferredEra
import com.keyif.tv.domain.model.TmdbAccountSession
import com.keyif.tv.domain.model.UserPreferences
import com.keyif.tv.domain.player.AudioMetadataResolver
import com.keyif.tv.domain.player.PlaybackQualityFilter
import com.keyif.tv.domain.player.PlaybackSpeedPreset
import com.keyif.tv.domain.player.PlayerMode
import com.keyif.tv.domain.player.PlayerResizeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.userPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "keyif_tv_preferences"
)

class UserPreferencesRepository(private val context: Context) : CloudStreamPreferencesStore {

    private val cloudStreamJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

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

        val TMDB_SESSION_ID = stringPreferencesKey("tmdb_session_id")
        val TMDB_ACCOUNT_ID = intPreferencesKey("tmdb_account_id")
        val TMDB_USERNAME = stringPreferencesKey("tmdb_username")
        val TMDB_AVATAR_PATH = stringPreferencesKey("tmdb_avatar_path")

        val CLOUDSTREAM_SNAPSHOT_JSON = stringPreferencesKey("cloudstream_plugins_snapshot_json")
        val SUBTITLE_TEXT_SIZE = stringPreferencesKey("subtitle_text_size")
        val SUBTITLE_STYLE = stringPreferencesKey("subtitle_style")
        val SUBTITLE_BG_OPACITY = stringPreferencesKey("subtitle_bg_opacity")
        val MIN_PLAYBACK_QUALITY = intPreferencesKey("min_playback_quality")
        val MAX_PLAYBACK_QUALITY = intPreferencesKey("max_playback_quality")
        val PREFERRED_AUDIO_LANGUAGE = stringPreferencesKey("preferred_audio_language")
        val PLAYER_MODE = stringPreferencesKey("player_mode")
        val PREFERRED_EXTERNAL_PLAYER_PACKAGE = stringPreferencesKey("preferred_external_player_package")
        val PREFERRED_SUBTITLE_LANGUAGE = stringPreferencesKey("preferred_subtitle_language")
        val DEFAULT_PLAYBACK_SPEED = floatPreferencesKey("default_playback_speed")
        val DEFAULT_RESIZE_MODE = stringPreferencesKey("default_resize_mode")
        val DEFAULT_SUBTITLE_OFFSET_MS = longPreferencesKey("default_subtitle_offset_ms")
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

        val customApiKey = ProjectApiConfig.sanitizeSecret(prefs[Keys.TMDB_API_KEY].orEmpty())
        val activeApiKey = ProjectApiConfig.resolveActiveTmdbApiKey(customApiKey)
        val isCustomOverride = customApiKey.isNotBlank() && customApiKey != ProjectApiConfig.defaultTmdbApiKey

        val qualityRange = PlaybackQualityFilter.normalizeRange(
            minQuality = prefs[Keys.MIN_PLAYBACK_QUALITY] ?: PlaybackQualityFilter.DEFAULT_MIN_QUALITY,
            maxQuality = prefs[Keys.MAX_PLAYBACK_QUALITY] ?: PlaybackQualityFilter.DEFAULT_MAX_QUALITY
        )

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
            tmdbApiKey = activeApiKey,
            isUsingCustomApiKeyOverride = isCustomOverride,
            tmdbSessionId = prefs[Keys.TMDB_SESSION_ID].orEmpty(),
            tmdbAccountId = prefs[Keys.TMDB_ACCOUNT_ID] ?: 0,
            tmdbUsername = prefs[Keys.TMDB_USERNAME].orEmpty(),
            tmdbAvatarPath = prefs[Keys.TMDB_AVATAR_PATH]?.takeIf { it.isNotBlank() },
            subtitleTextSize = prefs[Keys.SUBTITLE_TEXT_SIZE] ?: "NORMAL",
            subtitleStyle = prefs[Keys.SUBTITLE_STYLE] ?: "WHITE_OUTLINE",
            subtitleBgOpacity = prefs[Keys.SUBTITLE_BG_OPACITY] ?: "SOFT",
            minPlaybackQuality = qualityRange.minQuality,
            maxPlaybackQuality = qualityRange.maxQuality,
            preferredAudioLanguage = AudioMetadataResolver.normalizeLanguageCode(prefs[Keys.PREFERRED_AUDIO_LANGUAGE]),
            playerMode = PlayerMode.fromName(prefs[Keys.PLAYER_MODE]).name,
            preferredExternalPlayerPackage = prefs[Keys.PREFERRED_EXTERNAL_PLAYER_PACKAGE]?.trim().orEmpty(),
            preferredSubtitleLanguage = decodePreferredSubtitleLanguage(prefs[Keys.PREFERRED_SUBTITLE_LANGUAGE]),
            defaultPlaybackSpeed = PlaybackSpeedPreset.normalizeSpeed(prefs[Keys.DEFAULT_PLAYBACK_SPEED] ?: 1.0f),
            defaultResizeMode = PlayerResizeMode.fromName(prefs[Keys.DEFAULT_RESIZE_MODE]).name,
            defaultSubtitleOffsetMs = (prefs[Keys.DEFAULT_SUBTITLE_OFFSET_MS] ?: 0L).coerceIn(-30_000L, 30_000L)
        )
    }

    private fun decodePreferredSubtitleLanguage(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.equals("off", ignoreCase = true)) return "off"
        return AudioMetadataResolver.normalizeLanguageCode(trimmed)
    }

    val preferencesFlow: Flow<UserPreferences> = context.userPrefsDataStore.data.map(::decodePreferences)

    override suspend fun loadSnapshot(): CloudStreamPluginPreferencesSnapshot {
        val raw = context.userPrefsDataStore.data.first()[Keys.CLOUDSTREAM_SNAPSHOT_JSON].orEmpty()
        if (raw.isBlank()) return CloudStreamPluginPreferencesSnapshot()
        return runCatching {
            cloudStreamJson.decodeFromString<CloudStreamPluginPreferencesSnapshot>(raw)
        }.getOrDefault(CloudStreamPluginPreferencesSnapshot())
    }

    override suspend fun saveSnapshot(snapshot: CloudStreamPluginPreferencesSnapshot) {
        val encoded = cloudStreamJson.encodeToString(snapshot)
        context.userPrefsDataStore.edit { prefs ->
            prefs[Keys.CLOUDSTREAM_SNAPSHOT_JSON] = encoded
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
            val sanitizedKey = ProjectApiConfig.sanitizeSecret(updated.tmdbApiKey)
            if (sanitizedKey.isBlank() || sanitizedKey == ProjectApiConfig.defaultTmdbApiKey) {
                prefs.remove(Keys.TMDB_API_KEY)
            } else {
                prefs[Keys.TMDB_API_KEY] = sanitizedKey
            }
            prefs[Keys.SUBTITLE_TEXT_SIZE] = updated.subtitleTextSize
            prefs[Keys.SUBTITLE_STYLE] = updated.subtitleStyle
            prefs[Keys.SUBTITLE_BG_OPACITY] = updated.subtitleBgOpacity
            val normalizedQuality = PlaybackQualityFilter.normalizeRange(
                minQuality = updated.minPlaybackQuality,
                maxQuality = updated.maxPlaybackQuality
            )
            prefs[Keys.MIN_PLAYBACK_QUALITY] = normalizedQuality.minQuality
            prefs[Keys.MAX_PLAYBACK_QUALITY] = normalizedQuality.maxQuality
            val normalizedAudioLang = AudioMetadataResolver.normalizeLanguageCode(updated.preferredAudioLanguage)
            if (normalizedAudioLang.isBlank()) {
                prefs.remove(Keys.PREFERRED_AUDIO_LANGUAGE)
            } else {
                prefs[Keys.PREFERRED_AUDIO_LANGUAGE] = normalizedAudioLang
            }
            prefs[Keys.PLAYER_MODE] = PlayerMode.fromName(updated.playerMode).name
            val cleanExtPkg = updated.preferredExternalPlayerPackage.trim()
            if (cleanExtPkg.isBlank()) {
                prefs.remove(Keys.PREFERRED_EXTERNAL_PLAYER_PACKAGE)
            } else {
                prefs[Keys.PREFERRED_EXTERNAL_PLAYER_PACKAGE] = cleanExtPkg
            }
            val cleanSubPref = decodePreferredSubtitleLanguage(updated.preferredSubtitleLanguage)
            if (cleanSubPref.isBlank()) {
                prefs.remove(Keys.PREFERRED_SUBTITLE_LANGUAGE)
            } else {
                prefs[Keys.PREFERRED_SUBTITLE_LANGUAGE] = cleanSubPref
            }
            prefs[Keys.DEFAULT_PLAYBACK_SPEED] = PlaybackSpeedPreset.normalizeSpeed(updated.defaultPlaybackSpeed)
            prefs[Keys.DEFAULT_RESIZE_MODE] = PlayerResizeMode.fromName(updated.defaultResizeMode).name
            prefs[Keys.DEFAULT_SUBTITLE_OFFSET_MS] = updated.defaultSubtitleOffsetMs.coerceIn(-30_000L, 30_000L)
        }
    }
}
