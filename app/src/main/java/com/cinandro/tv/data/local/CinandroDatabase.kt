package com.cinandro.tv.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaEntity::class,
        PersonEntity::class,
        MediaPersonCreditEntity::class,
        UserInteractionEntity::class,
        FavoritePersonEntity::class,
        FeedbackEntity::class,
        EpisodeHistoryEntity::class,
        SourceRepositoryEntity::class,
        RepoSourceEntity::class,
        TmdbResponseCacheEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class CinandroDatabase : RoomDatabase() {
    abstract fun dao(): CinandroDao

    companion object {
        @Volatile
        private var instance: CinandroDatabase? = null

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `source_repositories` (
                        `repoId` TEXT NOT NULL,
                        `inputOrShortcode` TEXT NOT NULL,
                        `resolvedRepoUrl` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `lastSyncedAtMs` INTEGER NOT NULL,
                        `lastError` TEXT,
                        PRIMARY KEY(`repoId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `repo_sources` (
                        `sourceId` TEXT NOT NULL,
                        `repoId` TEXT NOT NULL,
                        `repoName` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `iconUrl` TEXT,
                        `languagesLabel` TEXT NOT NULL,
                        `tvTypesCsv` TEXT NOT NULL,
                        `pluginUrl` TEXT NOT NULL,
                        `derivedSiteUrl` TEXT,
                        `customUrlTemplate` TEXT NOT NULL,
                        `statusCode` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`sourceId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repo_sources_repoId` ON `repo_sources` (`repoId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_repo_sources_sortOrder` ON `repo_sources` (`sortOrder`)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_interactions_new` (
                        `mediaKey` TEXT NOT NULL,
                        `mediaId` INTEGER NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `isWatched` INTEGER NOT NULL,
                        `inWatchlist` INTEGER NOT NULL,
                        `userRating` REAL,
                        `progressPositionMs` INTEGER NOT NULL,
                        `progressDurationMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `user_interactions_new` (
                        `mediaKey`, `mediaId`, `mediaType`, `isWatched`, `inWatchlist`,
                        `userRating`, `progressPositionMs`, `progressDurationMs`, `updatedAtMs`
                    )
                    SELECT
                        `mediaKey`, `mediaId`, `mediaType`, `isWatched`, `inWatchlist`,
                        `userRating`, `progressPositionMs`, `progressDurationMs`, `updatedAtMs`
                    FROM `user_interactions`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `user_interactions`")
                db.execSQL("ALTER TABLE `user_interactions_new` RENAME TO `user_interactions`")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tmdb_response_cache` (
                        `cacheKey` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `expiresAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tmdb_response_cache_category` ON `tmdb_response_cache` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tmdb_response_cache_expiresAtMs` ON `tmdb_response_cache` (`expiresAtMs`)")
            }
        }

        fun getInstance(context: Context): CinandroDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CinandroDatabase::class.java,
                    "cinandro_tv_offline.db"
                )
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
