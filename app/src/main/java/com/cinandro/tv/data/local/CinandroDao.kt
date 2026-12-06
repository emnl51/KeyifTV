package com.cinandro.tv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface CinandroDao {

    @Transaction
    @Query("SELECT * FROM media_items ORDER BY popularity DESC")
    fun observeAllMediaWithCredits(): Flow<List<MediaWithCreditsRelation>>

    @Transaction
    @Query("SELECT * FROM media_items WHERE mediaKey = :mediaKey LIMIT 1")
    fun observeMediaWithCredits(mediaKey: String): Flow<MediaWithCreditsRelation?>

    @Query("SELECT * FROM people ORDER BY name ASC")
    fun observeAllPeople(): Flow<List<PersonEntity>>

    @Query("SELECT * FROM people WHERE id = :personId LIMIT 1")
    fun observePersonById(personId: Int): Flow<PersonEntity?>

    @Query("SELECT * FROM user_interactions ORDER BY updatedAtMs DESC")
    fun observeAllInteractions(): Flow<List<UserInteractionEntity>>

    @Query("SELECT * FROM user_interactions WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getInteraction(mediaKey: String): UserInteractionEntity?

    @Query("SELECT * FROM favorite_people ORDER BY addedAtMs DESC")
    fun observeFavoritePeople(): Flow<List<FavoritePersonEntity>>

    @Query("SELECT * FROM recommendation_feedback")
    fun observeAllFeedback(): Flow<List<FeedbackEntity>>

    @Query("SELECT COUNT(*) FROM media_items")
    suspend fun getMediaCount(): Int

    @Query("SELECT COUNT(*) FROM people")
    suspend fun getPeopleCount(): Int

    @Query("SELECT COUNT(*) FROM episode_histories")
    suspend fun getEpisodeHistoryCount(): Int

    @Query("SELECT COUNT(*) FROM favorite_people")
    suspend fun getFavoritesCount(): Int

    @Query("SELECT COUNT(*) FROM user_interactions WHERE isWatched = 1")
    suspend fun getWatchedCount(): Int

    @Query("SELECT COUNT(*) FROM user_interactions WHERE inWatchlist = 1")
    suspend fun getWatchlistCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaItems(items: List<MediaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPeople(people: List<PersonEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCredits(credits: List<MediaPersonCreditEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInteraction(interaction: UserInteractionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInteractions(interactions: List<UserInteractionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavoritePerson(person: FavoritePersonEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavoritePeople(people: List<FavoritePersonEntity>)

    @Query("DELETE FROM favorite_people WHERE personId = :personId")
    suspend fun deleteFavoritePerson(personId: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeedback(feedback: FeedbackEntity)

    @Query("DELETE FROM recommendation_feedback WHERE mediaKey = :mediaKey")
    suspend fun deleteFeedback(mediaKey: String)

    @Query("DELETE FROM user_interactions")
    suspend fun clearAllInteractions()

    @Query("DELETE FROM favorite_people")
    suspend fun clearAllFavorites()

    @Query("DELETE FROM recommendation_feedback")
    suspend fun clearAllFeedback()

    @Query(
        """
        SELECT * FROM media_items
        WHERE title LIKE '%' || :query || '%'
           OR originalTitle LIKE '%' || :query || '%'
        ORDER BY popularity DESC
        LIMIT 30
        """
    )
    suspend fun searchMedia(query: String): List<MediaEntity>

    @Query(
        """
        SELECT * FROM people
        WHERE name LIKE '%' || :query || '%'
        ORDER BY name ASC
        LIMIT 30
        """
    )
    suspend fun searchPeople(query: String): List<PersonEntity>

    @Query("SELECT * FROM episode_histories ORDER BY updatedAtMs DESC")
    fun observeAllEpisodeHistories(): Flow<List<EpisodeHistoryEntity>>

    @Query("SELECT * FROM episode_histories WHERE mediaKey = :mediaKey ORDER BY seasonNumber ASC, episodeNumber ASC")
    fun observeEpisodeHistoriesForMedia(mediaKey: String): Flow<List<EpisodeHistoryEntity>>

    @Query("SELECT * FROM episode_histories WHERE mediaKey = :mediaKey AND seasonNumber = :season AND episodeNumber = :episode LIMIT 1")
    suspend fun getEpisodeHistory(mediaKey: String, season: Int, episode: Int): EpisodeHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodeHistory(entry: EpisodeHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEpisodeHistories(entries: List<EpisodeHistoryEntity>)

    @Query("DELETE FROM episode_histories")
    suspend fun clearAllEpisodeHistories()

    @Query("SELECT * FROM source_repositories ORDER BY lastSyncedAtMs DESC")
    fun observeSourceRepositories(): Flow<List<SourceRepositoryEntity>>

    @Query("SELECT * FROM source_repositories WHERE repoId = :repoId LIMIT 1")
    suspend fun getSourceRepositoryById(repoId: String): SourceRepositoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSourceRepository(repo: SourceRepositoryEntity)

    @Query("DELETE FROM source_repositories WHERE repoId = :repoId")
    suspend fun deleteSourceRepository(repoId: String)

    @Query("SELECT * FROM repo_sources ORDER BY sortOrder ASC, name ASC")
    fun observeAllRepoSources(): Flow<List<RepoSourceEntity>>

    @Query("SELECT * FROM repo_sources ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllRepoSourcesOnce(): List<RepoSourceEntity>

    @Query("SELECT * FROM repo_sources WHERE repoId = :repoId ORDER BY sortOrder ASC, name ASC")
    suspend fun getRepoSourcesForRepoOnce(repoId: String): List<RepoSourceEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM repo_sources")
    suspend fun getMaxRepoSourceSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRepoSources(sources: List<RepoSourceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRepoSource(source: RepoSourceEntity)

    @Query("DELETE FROM repo_sources WHERE repoId = :repoId")
    suspend fun deleteRepoSourcesByRepo(repoId: String)

    @Query("UPDATE repo_sources SET isEnabled = :enabled WHERE sourceId = :sourceId")
    suspend fun updateRepoSourceEnabled(sourceId: String, enabled: Boolean)

    @Query("UPDATE repo_sources SET isEnabled = :enabled WHERE repoId = :repoId")
    suspend fun updateAllRepoSourcesEnabledForRepo(repoId: String, enabled: Boolean)

    @Query("UPDATE repo_sources SET sortOrder = :sortOrder WHERE sourceId = :sourceId")
    suspend fun updateRepoSourceSortOrder(sourceId: String, sortOrder: Int)

    @Query("UPDATE repo_sources SET customUrlTemplate = :template WHERE sourceId = :sourceId")
    suspend fun updateRepoSourceTemplate(sourceId: String, template: String)

    @Query("SELECT * FROM tmdb_response_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getCachedResponse(cacheKey: String): TmdbResponseCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedResponse(entry: TmdbResponseCacheEntity)

    @Query("DELETE FROM tmdb_response_cache WHERE expiresAtMs < :nowMs")
    suspend fun deleteExpiredCachedResponses(nowMs: Long)

    @Query("DELETE FROM tmdb_response_cache")
    suspend fun clearAllCachedResponses()

    @Query("SELECT COUNT(*) FROM tmdb_response_cache")
    suspend fun getCachedResponseCount(): Int

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM tmdb_response_cache")
    suspend fun getCachedResponseTotalBytes(): Long

    @Query("SELECT category, COUNT(*) AS count FROM tmdb_response_cache GROUP BY category")
    suspend fun getCachedResponseCategoryCounts(): List<CacheCategoryCount>

    // Plugin Repository Management
    @Query("SELECT * FROM repositories ORDER BY lastSyncedAtMs DESC")
    fun observeRepositories(): Flow<List<RepositoryEntity>>

    @Query("SELECT * FROM repositories ORDER BY lastSyncedAtMs DESC")
    suspend fun getRepositoriesOnce(): List<RepositoryEntity>

    @Query("SELECT * FROM repositories WHERE repoId = :repoId LIMIT 1")
    suspend fun getRepositoryById(repoId: String): RepositoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRepository(repo: RepositoryEntity)

    @Query("DELETE FROM repositories WHERE repoId = :repoId")
    suspend fun deleteRepository(repoId: String)

    // Repository Plugin Catalog
    @Query("SELECT * FROM repo_catalog_plugins ORDER BY name ASC")
    fun observeAllCatalogPlugins(): Flow<List<RepoCatalogPluginEntity>>

    @Query("SELECT * FROM repo_catalog_plugins WHERE repoId = :repoId ORDER BY name ASC")
    suspend fun getCatalogPluginsForRepoOnce(repoId: String): List<RepoCatalogPluginEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCatalogPlugins(plugins: List<RepoCatalogPluginEntity>)

    @Query("DELETE FROM repo_catalog_plugins WHERE repoId = :repoId")
    suspend fun deleteCatalogPluginsByRepo(repoId: String)

    // Installed Plugins
    @Query("SELECT * FROM installed_plugins ORDER BY isBundled DESC, name ASC")
    fun observeInstalledPlugins(): Flow<List<InstalledPluginEntity>>

    @Query("SELECT * FROM installed_plugins ORDER BY isBundled DESC, name ASC")
    suspend fun getInstalledPluginsOnce(): List<InstalledPluginEntity>

    @Query("SELECT * FROM installed_plugins WHERE pluginId = :pluginId LIMIT 1")
    suspend fun getInstalledPluginById(pluginId: String): InstalledPluginEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInstalledPlugin(plugin: InstalledPluginEntity)

    @Query("DELETE FROM installed_plugins WHERE pluginId = :pluginId")
    suspend fun deleteInstalledPlugin(pluginId: String)

    @Query("UPDATE installed_plugins SET isEnabled = :enabled, updatedAtMs = :updatedAtMs WHERE pluginId = :pluginId")
    suspend fun updateInstalledPluginEnabled(pluginId: String, enabled: Boolean, updatedAtMs: Long)

    @Query("UPDATE installed_plugins SET failureCount = :failureCount, autoDisabledBySafeMode = :autoDisabled, isEnabled = :enabled, lastError = :lastError, updatedAtMs = :updatedAtMs WHERE pluginId = :pluginId")
    suspend fun updateInstalledPluginHealth(
        pluginId: String,
        failureCount: Int,
        autoDisabled: Boolean,
        enabled: Boolean,
        lastError: String?,
        updatedAtMs: Long
    )

    // Plugin Security & Safe Mode Settings
    @Query("SELECT * FROM plugin_settings WHERE id = 1 LIMIT 1")
    fun observePluginSettings(): Flow<PluginSettingsEntity?>

    @Query("SELECT * FROM plugin_settings WHERE id = 1 LIMIT 1")
    suspend fun getPluginSettingsOnce(): PluginSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPluginSettings(settings: PluginSettingsEntity)
}
