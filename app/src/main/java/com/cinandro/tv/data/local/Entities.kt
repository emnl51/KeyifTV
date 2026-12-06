package com.cinandro.tv.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.cinandro.tv.domain.model.FavoritePerson
import com.cinandro.tv.domain.model.FeedbackAction
import com.cinandro.tv.domain.model.MediaCredit
import com.cinandro.tv.domain.model.MediaItem
import com.cinandro.tv.domain.model.MediaStreamSource
import com.cinandro.tv.domain.model.MediaType
import com.cinandro.tv.domain.model.MediaWithCredits
import com.cinandro.tv.domain.model.PersonItem
import com.cinandro.tv.domain.model.PersonRole
import com.cinandro.tv.domain.model.UserMediaInteraction
import com.cinandro.tv.domain.model.InstalledPluginInfo
import com.cinandro.tv.domain.model.PluginSettings
import com.cinandro.tv.domain.model.SourceRepository
import com.cinandro.tv.domain.model.StreamDrmConfig
import com.cinandro.tv.domain.model.StreamSubtitle
import com.cinandro.tv.plugin.api.PluginCatalogEntry
import com.cinandro.tv.plugin.api.PluginApiConstants
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class StreamSourceDto(
    val id: String,
    val label: String,
    val qualityLabel: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val cookies: String? = null,
    val subtitles: List<StreamSubtitle> = emptyList(),
    val drmConfig: StreamDrmConfig? = null,
    val isDirectStream: Boolean = false,
    val pluginId: String = "",
    val pluginName: String = ""
)

private val dbJson = Json { ignoreUnknownKeys = true }

@Entity(tableName = "media_items")
data class MediaEntity(
    @PrimaryKey val mediaKey: String,
    val id: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val overview: String,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String,
    val voteAverage: Double,
    val voteCount: Int,
    val popularity: Double,
    val runtimeMinutes: Int,
    val originalLanguage: String,
    val originCountry: String,
    val genreIdsCsv: String,
    val adult: Boolean,
    val streamSourcesJson: String,
    val updatedAtMs: Long
) {
    fun toDomain(): MediaItem {
        val genreIds = genreIdsCsv
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
        val sources = runCatching {
            dbJson.decodeFromString<List<StreamSourceDto>>(streamSourcesJson)
        }.getOrDefault(emptyList()).map {
            MediaStreamSource(
                id = it.id,
                label = it.label,
                qualityLabel = it.qualityLabel,
                url = it.url,
                headers = it.headers,
                cookies = it.cookies,
                subtitles = it.subtitles,
                drmConfig = it.drmConfig,
                isDirectStream = it.isDirectStream,
                pluginId = it.pluginId,
                pluginName = it.pluginName
            )
        }
        return MediaItem(
            id = id,
            mediaType = MediaType.fromRaw(mediaType),
            title = title,
            originalTitle = originalTitle,
            overview = overview,
            posterPath = posterPath,
            backdropPath = backdropPath,
            releaseDate = releaseDate,
            voteAverage = voteAverage,
            voteCount = voteCount,
            popularity = popularity,
            runtimeMinutes = runtimeMinutes,
            originalLanguage = originalLanguage,
            originCountry = originCountry,
            genreIds = genreIds,
            adult = adult,
            streamSources = sources
        )
    }

    companion object {
        fun fromDomain(item: MediaItem, nowMs: Long = System.currentTimeMillis()): MediaEntity {
            val dtoList = item.streamSources.map {
                StreamSourceDto(
                    id = it.id,
                    label = it.label,
                    qualityLabel = it.qualityLabel,
                    url = it.url,
                    headers = it.headers,
                    cookies = it.cookies,
                    subtitles = it.subtitles,
                    drmConfig = it.drmConfig,
                    isDirectStream = it.isDirectStream,
                    pluginId = it.pluginId,
                    pluginName = it.pluginName
                )
            }
            return MediaEntity(
                mediaKey = item.mediaKey,
                id = item.id,
                mediaType = item.mediaType.apiValue,
                title = item.title,
                originalTitle = item.originalTitle,
                overview = item.overview,
                posterPath = item.posterPath,
                backdropPath = item.backdropPath,
                releaseDate = item.releaseDate,
                voteAverage = item.voteAverage,
                voteCount = item.voteCount,
                popularity = item.popularity,
                runtimeMinutes = item.runtimeMinutes,
                originalLanguage = item.originalLanguage,
                originCountry = item.originCountry,
                genreIdsCsv = item.genreIds.joinToString(","),
                adult = item.adult,
                streamSourcesJson = dbJson.encodeToString(dtoList),
                updatedAtMs = nowMs
            )
        }
    }
}

@Entity(tableName = "people")
data class PersonEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val knownForDepartment: String,
    val profilePath: String?,
    val biography: String,
    val birthDate: String?,
    val placeOfBirth: String?
) {
    fun toDomain(): PersonItem = PersonItem(
        id = id,
        name = name,
        knownForDepartment = knownForDepartment,
        profilePath = profilePath,
        biography = biography,
        birthDate = birthDate,
        placeOfBirth = placeOfBirth
    )

    companion object {
        fun fromDomain(person: PersonItem): PersonEntity = PersonEntity(
            id = person.id,
            name = person.name,
            knownForDepartment = person.knownForDepartment,
            profilePath = person.profilePath,
            biography = person.biography,
            birthDate = person.birthDate,
            placeOfBirth = person.placeOfBirth
        )
    }
}

@Entity(
    tableName = "media_person_credits",
    primaryKeys = ["mediaKey", "personId", "role"],
    indices = [Index("personId"), Index("mediaKey")]
)
data class MediaPersonCreditEntity(
    val mediaKey: String,
    val mediaId: Int,
    val mediaType: String,
    val personId: Int,
    val personName: String,
    val profilePath: String?,
    val role: String,
    val jobTitle: String,
    val characterName: String?,
    val billingOrder: Int
) {
    fun toDomain(): MediaCredit = MediaCredit(
        mediaId = mediaId,
        mediaType = MediaType.fromRaw(mediaType),
        personId = personId,
        personName = personName,
        profilePath = profilePath,
        role = runCatching { PersonRole.valueOf(role) }.getOrDefault(PersonRole.ACTOR),
        jobTitle = jobTitle,
        characterName = characterName,
        billingOrder = billingOrder
    )

    companion object {
        fun fromDomain(credit: MediaCredit): MediaPersonCreditEntity = MediaPersonCreditEntity(
            mediaKey = "${credit.mediaType.apiValue}_${credit.mediaId}",
            mediaId = credit.mediaId,
            mediaType = credit.mediaType.apiValue,
            personId = credit.personId,
            personName = credit.personName,
            profilePath = credit.profilePath,
            role = credit.role.name,
            jobTitle = credit.jobTitle,
            characterName = credit.characterName,
            billingOrder = credit.billingOrder
        )
    }
}

data class MediaWithCreditsRelation(
    @Embedded val media: MediaEntity,
    @Relation(
        parentColumn = "mediaKey",
        entityColumn = "mediaKey"
    )
    val credits: List<MediaPersonCreditEntity>
) {
    fun toDomain(): MediaWithCredits = MediaWithCredits(
        media = media.toDomain(),
        credits = credits.map { it.toDomain() }
    )
}

@Entity(tableName = "user_interactions")
data class UserInteractionEntity(
    @PrimaryKey val mediaKey: String,
    val mediaId: Int,
    val mediaType: String,
    val isWatched: Boolean,
    val inWatchlist: Boolean,
    val userRating: Float?,
    val progressPositionMs: Long,
    val progressDurationMs: Long,
    val updatedAtMs: Long
) {
    fun toDomain(): UserMediaInteraction = UserMediaInteraction(
        mediaId = mediaId,
        mediaType = MediaType.fromRaw(mediaType),
        isWatched = isWatched,
        inWatchlist = inWatchlist,
        userRating = userRating,
        progressPositionMs = progressPositionMs,
        progressDurationMs = progressDurationMs,
        updatedAtMs = updatedAtMs
    )

    companion object {
        fun fromDomain(interaction: UserMediaInteraction): UserInteractionEntity =
            UserInteractionEntity(
                mediaKey = interaction.mediaKey,
                mediaId = interaction.mediaId,
                mediaType = interaction.mediaType.apiValue,
                isWatched = interaction.isWatched,
                inWatchlist = interaction.inWatchlist,
                userRating = interaction.userRating,
                progressPositionMs = interaction.progressPositionMs,
                progressDurationMs = interaction.progressDurationMs,
                updatedAtMs = interaction.updatedAtMs
            )
    }
}

@Entity(tableName = "favorite_people")
data class FavoritePersonEntity(
    @PrimaryKey val personId: Int,
    val name: String,
    val primaryRoleLabel: String,
    val profilePath: String?,
    val addedAtMs: Long
) {
    fun toDomain(): FavoritePerson = FavoritePerson(
        personId = personId,
        name = name,
        primaryRoleLabel = primaryRoleLabel,
        profilePath = profilePath,
        addedAtMs = addedAtMs
    )

    companion object {
        fun fromDomain(fav: FavoritePerson): FavoritePersonEntity = FavoritePersonEntity(
            personId = fav.personId,
            name = fav.name,
            primaryRoleLabel = fav.primaryRoleLabel,
            profilePath = fav.profilePath,
            addedAtMs = fav.addedAtMs
        )
    }
}

@Entity(tableName = "recommendation_feedback")
data class FeedbackEntity(
    @PrimaryKey val mediaKey: String,
    val action: String,
    val updatedAtMs: Long
) {
    fun toAction(): FeedbackAction =
        runCatching { FeedbackAction.valueOf(action) }.getOrDefault(FeedbackAction.DISMISS)
}

@Entity(
    tableName = "episode_histories",
    primaryKeys = ["mediaKey", "seasonNumber", "episodeNumber"],
    indices = [Index("updatedAtMs")]
)
data class EpisodeHistoryEntity(
    val mediaKey: String,
    val mediaId: Int,
    val mediaType: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val positionMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String,
    val voteAverage: Double,
    val updatedAtMs: Long
) {
    fun toDomain(): com.cinandro.tv.domain.model.EpisodeWatchHistory =
        com.cinandro.tv.domain.model.EpisodeWatchHistory(
            mediaId = mediaId,
            mediaType = MediaType.fromRaw(mediaType),
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
            positionMs = positionMs,
            durationMs = durationMs,
            completed = completed,
            title = title,
            posterPath = posterPath,
            backdropPath = backdropPath,
            releaseDate = releaseDate,
            voteAverage = voteAverage,
            updatedAtMs = updatedAtMs
        )

    companion object {
        fun fromDomain(item: com.cinandro.tv.domain.model.EpisodeWatchHistory): EpisodeHistoryEntity =
            EpisodeHistoryEntity(
                mediaKey = item.mediaKey,
                mediaId = item.mediaId,
                mediaType = item.mediaType.apiValue,
                seasonNumber = item.seasonNumber,
                episodeNumber = item.episodeNumber,
                positionMs = item.positionMs,
                durationMs = item.durationMs,
                completed = item.completed,
                title = item.title,
                posterPath = item.posterPath,
                backdropPath = item.backdropPath,
                releaseDate = item.releaseDate,
                voteAverage = item.voteAverage,
                updatedAtMs = item.updatedAtMs
            )
    }
}

@Entity(tableName = "source_repositories")
data class SourceRepositoryEntity(
    @PrimaryKey val repoId: String,
    val inputOrShortcode: String,
    val resolvedRepoUrl: String,
    val name: String,
    val description: String,
    val lastSyncedAtMs: Long,
    val lastError: String? = null
) {
    fun toDomain(): com.cinandro.tv.domain.model.SourceRepository =
        com.cinandro.tv.domain.model.SourceRepository(
            repoId = repoId,
            inputOrShortcode = inputOrShortcode,
            resolvedRepoUrl = resolvedRepoUrl,
            name = name,
            description = description,
            lastSyncedAtMs = lastSyncedAtMs,
            lastError = lastError
        )

    companion object {
        fun fromDomain(repo: com.cinandro.tv.domain.model.SourceRepository): SourceRepositoryEntity =
            SourceRepositoryEntity(
                repoId = repo.repoId,
                inputOrShortcode = repo.inputOrShortcode,
                resolvedRepoUrl = repo.resolvedRepoUrl,
                name = repo.name,
                description = repo.description,
                lastSyncedAtMs = repo.lastSyncedAtMs,
                lastError = repo.lastError
            )
    }
}

@Entity(
    tableName = "repo_sources",
    indices = [Index("repoId"), Index("sortOrder")]
)
data class RepoSourceEntity(
    @PrimaryKey val sourceId: String,
    val repoId: String,
    val repoName: String,
    val name: String,
    val description: String,
    val iconUrl: String?,
    val languagesLabel: String,
    val tvTypesCsv: String,
    val pluginUrl: String,
    val derivedSiteUrl: String?,
    val customUrlTemplate: String,
    val statusCode: Int,
    val isEnabled: Boolean,
    val sortOrder: Int
) {
    fun toDomain(): com.cinandro.tv.domain.model.RepoSourceItem =
        com.cinandro.tv.domain.model.RepoSourceItem(
            sourceId = sourceId,
            repoId = repoId,
            repoName = repoName,
            name = name,
            description = description,
            iconUrl = iconUrl,
            languagesLabel = languagesLabel,
            tvTypesCsv = tvTypesCsv,
            pluginUrl = pluginUrl,
            derivedSiteUrl = derivedSiteUrl,
            customUrlTemplate = customUrlTemplate,
            statusCode = statusCode,
            isEnabled = isEnabled,
            sortOrder = sortOrder
        )

    companion object {
        fun fromDomain(item: com.cinandro.tv.domain.model.RepoSourceItem): RepoSourceEntity =
            RepoSourceEntity(
                sourceId = item.sourceId,
                repoId = item.repoId,
                repoName = item.repoName,
                name = item.name,
                description = item.description,
                iconUrl = item.iconUrl,
                languagesLabel = item.languagesLabel,
                tvTypesCsv = item.tvTypesCsv,
                pluginUrl = item.pluginUrl,
                derivedSiteUrl = item.derivedSiteUrl,
                customUrlTemplate = item.customUrlTemplate,
                statusCode = item.statusCode,
                isEnabled = item.isEnabled,
                sortOrder = item.sortOrder
            )
    }
}

@Entity(
    tableName = "tmdb_response_cache",
    indices = [Index("category"), Index("expiresAtMs")]
)
data class TmdbResponseCacheEntity(
    @PrimaryKey val cacheKey: String,
    val category: String,
    val payloadJson: String,
    val sizeBytes: Long,
    val createdAtMs: Long,
    val expiresAtMs: Long
)

data class CacheCategoryCount(
    val category: String,
    val count: Int
)

@Entity(tableName = "repositories")
data class RepositoryEntity(
    @PrimaryKey val repoId: String,
    val inputOrShortcode: String,
    val resolvedRepoUrl: String,
    val name: String,
    val description: String,
    val manifestVersion: Int,
    val pluginListsJson: String,
    val lastSyncedAtMs: Long,
    val lastError: String? = null,
    val isConnected: Boolean = true,
    val pluginCount: Int = 0
) {
    fun toDomain(): SourceRepository = SourceRepository(
        repoId = repoId,
        inputOrShortcode = inputOrShortcode,
        resolvedRepoUrl = resolvedRepoUrl,
        name = name,
        description = description,
        lastSyncedAtMs = lastSyncedAtMs,
        lastError = lastError,
        manifestVersion = manifestVersion,
        isConnected = isConnected,
        pluginCount = pluginCount
    )
}

@Entity(
    tableName = "repo_catalog_plugins",
    primaryKeys = ["pluginId", "repoId"],
    indices = [Index("repoId")]
)
data class RepoCatalogPluginEntity(
    val pluginId: String,
    val repoId: String,
    val repoName: String,
    val name: String,
    val version: Int,
    val description: String,
    val authorsJson: String,
    val language: String,
    val iconUrl: String?,
    val pluginUrl: String,
    val fileSize: Long,
    val fileHash: String?,
    val apiVersion: Int,
    val status: Int,
    val tvTypesCsv: String,
    val derivedSiteUrl: String?
) {
    fun toDomain(): PluginCatalogEntry {
        val authors = runCatching { dbJson.decodeFromString<List<String>>(authorsJson) }
            .getOrDefault(emptyList())
        val tvTypes = tvTypesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        return PluginCatalogEntry(
            id = pluginId,
            repoId = repoId,
            repoName = repoName,
            name = name,
            version = version,
            description = description,
            authors = authors,
            language = language,
            iconUrl = iconUrl,
            pluginUrl = pluginUrl,
            fileSize = fileSize,
            fileHash = fileHash,
            apiVersion = apiVersion,
            status = status,
            tvTypes = tvTypes,
            derivedSiteUrl = derivedSiteUrl
        )
    }

    companion object {
        fun fromDomain(entry: PluginCatalogEntry): RepoCatalogPluginEntity = RepoCatalogPluginEntity(
            pluginId = entry.id,
            repoId = entry.repoId,
            repoName = entry.repoName,
            name = entry.name,
            version = entry.version,
            description = entry.description,
            authorsJson = dbJson.encodeToString(entry.authors),
            language = entry.language,
            iconUrl = entry.iconUrl,
            pluginUrl = entry.pluginUrl,
            fileSize = entry.fileSize,
            fileHash = entry.fileHash,
            apiVersion = entry.apiVersion,
            status = entry.status,
            tvTypesCsv = entry.tvTypes.joinToString(","),
            derivedSiteUrl = entry.derivedSiteUrl
        )
    }
}

@Entity(
    tableName = "installed_plugins",
    indices = [Index("repoId"), Index("isEnabled")]
)
data class InstalledPluginEntity(
    @PrimaryKey val pluginId: String,
    val repoId: String,
    val repoName: String,
    val name: String,
    val version: Int,
    val apiVersion: Int,
    val description: String,
    val authorsLabel: String,
    val language: String,
    val iconUrl: String?,
    val pluginUrl: String,
    val fileSize: Long,
    val fileHash: String?,
    val localPackagePath: String?,
    val isBundled: Boolean,
    val isEnabled: Boolean,
    val statusCode: Int,
    val failureCount: Int,
    val autoDisabledBySafeMode: Boolean,
    val lastError: String?,
    val installedAtMs: Long,
    val updatedAtMs: Long
) {
    fun toDomain(): InstalledPluginInfo = InstalledPluginInfo(
        pluginId = pluginId,
        repoId = repoId,
        repoName = repoName,
        name = name,
        version = version,
        apiVersion = apiVersion,
        description = description,
        authorsLabel = authorsLabel,
        language = language,
        iconUrl = iconUrl,
        pluginUrl = pluginUrl,
        fileSize = fileSize,
        fileHash = fileHash,
        localPackagePath = localPackagePath,
        isBundled = isBundled,
        isEnabled = isEnabled,
        statusCode = statusCode,
        failureCount = failureCount,
        autoDisabledBySafeMode = autoDisabledBySafeMode,
        lastError = lastError,
        installedAtMs = installedAtMs,
        updatedAtMs = updatedAtMs
    )
}

@Entity(tableName = "plugin_settings")
data class PluginSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val safeModeEnabled: Boolean = false,
    val httpsOnly: Boolean = true,
    val maxPackageBytes: Long = PluginApiConstants.MAX_PLUGIN_PACKAGE_BYTES,
    val requestTimeoutMs: Long = PluginApiConstants.DEFAULT_REQUEST_TIMEOUT_MS,
    val autoDisableThreshold: Int = PluginApiConstants.SAFE_MODE_FAILURE_THRESHOLD
) {
    fun toDomain(): PluginSettings = PluginSettings(
        safeModeEnabled = safeModeEnabled,
        httpsOnly = httpsOnly,
        maxPackageBytes = maxPackageBytes,
        requestTimeoutMs = requestTimeoutMs,
        autoDisableThreshold = autoDisableThreshold
    )

    companion object {
        fun fromDomain(settings: PluginSettings): PluginSettingsEntity = PluginSettingsEntity(
            id = 1,
            safeModeEnabled = settings.safeModeEnabled,
            httpsOnly = settings.httpsOnly,
            maxPackageBytes = settings.maxPackageBytes,
            requestTimeoutMs = settings.requestTimeoutMs,
            autoDisableThreshold = settings.autoDisableThreshold
        )
    }
}


