package com.shelfie.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY addedAtEpochMillis DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBookById(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE normalizedAuthor = :normalizedAuthor ORDER BY title COLLATE NOCASE ASC")
    fun observeBooksByNormalizedAuthor(normalizedAuthor: String): Flow<List<BookEntity>>

    @Query("SELECT * FROM books ORDER BY addedAtEpochMillis DESC")
    suspend fun getAllBooksOnce(): List<BookEntity>

    @Query("SELECT * FROM books WHERE normalizedAuthor = :normalizedAuthor")
    suspend fun getBooksByNormalizedAuthorOnce(normalizedAuthor: String): List<BookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(books: List<BookEntity>): List<Long>

    @Query("UPDATE books SET coverColorRgb = :rgb WHERE id = :bookId")
    suspend fun updateCoverColor(bookId: Long, rgb: Int)

    @Query("UPDATE books SET status = :status WHERE id = :bookId")
    suspend fun updateStatus(bookId: Long, status: String)

    @Query(
        "UPDATE books SET authorKey = :authorKey WHERE normalizedAuthor = :normalizedAuthor AND (authorKey IS NULL OR authorKey = '')"
    )
    suspend fun backfillAuthorKey(normalizedAuthor: String, authorKey: String)

    @Query(
        "UPDATE books SET bookcaseId = :bookcaseId, shelfNumber = :shelfNumber, shelfLabel = :shelfLabel WHERE id IN (:bookIds)"
    )
    suspend fun assignShelfToBooks(bookIds: List<Long>, bookcaseId: Long?, shelfNumber: Int?, shelfLabel: String?)

    @Query(
        "UPDATE books SET bookcaseId = NULL, shelfNumber = NULL, shelfLabel = NULL WHERE bookcaseId = :bookcaseId"
    )
    suspend fun clearBookcaseAssignments(bookcaseId: Long)

    @Query(
        "UPDATE books SET bookcaseId = NULL, shelfNumber = NULL, shelfLabel = NULL WHERE bookcaseId = :bookcaseId AND shelfNumber > :maxShelfNumber"
    )
    suspend fun clearShelvesAbove(bookcaseId: Long, maxShelfNumber: Int)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteById(bookId: Long)

    @Query("DELETE FROM books WHERE id IN (:bookIds)")
    suspend fun deleteByIds(bookIds: List<Long>)
}
