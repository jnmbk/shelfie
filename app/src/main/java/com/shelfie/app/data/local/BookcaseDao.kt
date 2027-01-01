package com.shelfie.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookcaseDao {
    @Query("SELECT * FROM bookcases ORDER BY sortOrder ASC, id ASC")
    fun observeAllBookcases(): Flow<List<BookcaseEntity>>

    @Query("SELECT * FROM bookcases ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllBookcasesOnce(): List<BookcaseEntity>

    @Query("SELECT * FROM bookcases WHERE id = :bookcaseId LIMIT 1")
    suspend fun getBookcaseById(bookcaseId: Long): BookcaseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookcase: BookcaseEntity): Long

    @Query("DELETE FROM bookcases WHERE id = :bookcaseId")
    suspend fun deleteById(bookcaseId: Long)
}
