package com.shelfie.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookEntity::class,
        CachedAuthorWorkEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ShelfieDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

    abstract fun authorWorkCacheDao(): AuthorWorkCacheDao

    companion object {
        private const val DB_NAME = "shelfie.db"

        fun create(context: Context): ShelfieDatabase = Room
            .databaseBuilder(
                context.applicationContext,
                ShelfieDatabase::class.java,
                DB_NAME
            ).fallbackToDestructiveMigration()
            .build()
    }
}
