package com.cinandro.tv.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MediaEntity::class,
        PersonEntity::class,
        MediaPersonCreditEntity::class,
        UserInteractionEntity::class,
        FavoritePersonEntity::class,
        FeedbackEntity::class,
        EpisodeHistoryEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class CinandroDatabase : RoomDatabase() {
    abstract fun dao(): CinandroDao

    companion object {
        @Volatile
        private var instance: CinandroDatabase? = null

        fun getInstance(context: Context): CinandroDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CinandroDatabase::class.java,
                    "cinandro_tv_offline.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
