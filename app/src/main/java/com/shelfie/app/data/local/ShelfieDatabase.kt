package com.shelfie.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BookEntity::class,
        CachedAuthorWorkEntity::class,
        BookcaseEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class ShelfieDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

    abstract fun authorWorkCacheDao(): AuthorWorkCacheDao

    abstract fun bookcaseDao(): BookcaseDao

    companion object {
        private const val DB_NAME = "shelfie.db"

        /**
         * Preserves all existing books when upgrading from v1 to v2 while adding
         * structured bookcases and per-book bookcaseId / shelfNumber columns.
         */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `bookcases` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `code` TEXT NOT NULL,
                            `name` TEXT NOT NULL,
                            `shelfCount` INTEGER NOT NULL,
                            `sortOrder` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL("ALTER TABLE `books` ADD COLUMN `bookcaseId` INTEGER DEFAULT NULL")
                    db.execSQL("ALTER TABLE `books` ADD COLUMN `shelfNumber` INTEGER DEFAULT NULL")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_bookcaseId` ON `books` (`bookcaseId`)")
                }
            }

        /** Adds named shelves to bookcases and a cached dominant cover color to books. */
        val MIGRATION_2_3: Migration =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `bookcases` ADD COLUMN `shelfNamesJson` TEXT NOT NULL DEFAULT '{}'")
                    db.execSQL("ALTER TABLE `books` ADD COLUMN `coverColorRgb` INTEGER DEFAULT NULL")
                }
            }

        fun create(context: Context): ShelfieDatabase = Room
            .databaseBuilder(
                context.applicationContext,
                ShelfieDatabase::class.java,
                DB_NAME
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .fallbackToDestructiveMigration()
            .build()
    }
}
