package com.keyif.tv.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface KeyifTvDao {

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

    @Query("SELECT * FROM tmdb_response_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getCachedResponse(cacheKey: String): TmdbResponseCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCachedResponse(entry: TmdbResponseCacheEntity)

    @Query("DELETE FROM tmdb_response_cache WHERE expiresAtMs < :nowMs")
    suspend fun deleteExpiredCachedResponses(nowMs: Long)

    @Query(
        """
        DELETE FROM tmdb_response_cache
        WHERE cacheKey NOT IN (
            SELECT cacheKey FROM tmdb_response_cache
            ORDER BY createdAtMs DESC
            LIMIT :keepCount
        )
        """
    )
    suspend fun deleteOldestCachedResponsesExcept(keepCount: Int)

    @Query("DELETE FROM tmdb_response_cache")
    suspend fun clearAllCachedResponses()

    @Query("SELECT COUNT(*) FROM tmdb_response_cache")
    suspend fun getCachedResponseCount(): Int

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM tmdb_response_cache")
    suspend fun getCachedResponseTotalBytes(): Long

    @Query("SELECT category, COUNT(*) AS count FROM tmdb_response_cache GROUP BY category")
    suspend fun getCachedResponseCategoryCounts(): List<CacheCategoryCount>

    @Query(
        """
        DELETE FROM media_items
        WHERE mediaKey NOT IN (
            SELECT mediaKey FROM user_interactions
            WHERE isWatched = 1 OR inWatchlist = 1 OR userRating IS NOT NULL OR progressPositionMs > 0
            UNION
            SELECT mediaKey FROM episode_histories
            UNION
            SELECT mediaKey FROM recommendation_feedback
        )
        AND mediaKey NOT IN (
            SELECT mediaKey FROM media_items
            WHERE mediaKey NOT IN (
                SELECT mediaKey FROM user_interactions
                WHERE isWatched = 1 OR inWatchlist = 1 OR userRating IS NOT NULL OR progressPositionMs > 0
                UNION
                SELECT mediaKey FROM episode_histories
                UNION
                SELECT mediaKey FROM recommendation_feedback
            )
            ORDER BY updatedAtMs DESC, popularity DESC
            LIMIT :keepUnpinnedCount
        )
        """
    )
    suspend fun deleteExcessUnpinnedMedia(keepUnpinnedCount: Int)

    @Query("DELETE FROM media_person_credits WHERE mediaKey NOT IN (SELECT mediaKey FROM media_items)")
    suspend fun deleteOrphanedCredits()

    @Query(
        """
        DELETE FROM people
        WHERE id NOT IN (SELECT DISTINCT personId FROM media_person_credits)
          AND id NOT IN (SELECT personId FROM favorite_people)
        """
    )
    suspend fun deleteOrphanedPeople()

    @Transaction
    suspend fun pruneUnpinnedCatalog(keepUnpinnedCount: Int) {
        deleteExcessUnpinnedMedia(keepUnpinnedCount.coerceAtLeast(0))
        deleteOrphanedCredits()
        deleteOrphanedPeople()
    }
}
