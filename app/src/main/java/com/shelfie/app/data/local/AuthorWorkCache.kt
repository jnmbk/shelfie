package com.shelfie.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.shelfie.app.domain.model.RemoteAuthorWork

@Entity(
    tableName = "cached_author_works",
    primaryKeys = ["normalizedAuthorKey", "workId"]
)
data class CachedAuthorWorkEntity(
    val normalizedAuthorKey: String,
    val workId: String,
    val authorName: String,
    val authorKey: String? = null,
    val title: String,
    val firstPublishYear: Int? = null,
    val coverUrl: String? = null,
    val isbn: String? = null,
    val language: String? = null,
    val description: String? = null,
    val cachedAtEpochMillis: Long = System.currentTimeMillis()
) {
    fun toRemoteWork(): RemoteAuthorWork = RemoteAuthorWork(
        workId = workId,
        authorName = authorName,
        authorKey = authorKey,
        title = title,
        firstPublishYear = firstPublishYear,
        coverUrl = coverUrl,
        isbn = isbn,
        language = language,
        description = description
    )

    companion object {
        fun fromRemoteWork(
            normalizedAuthorKey: String,
            work: RemoteAuthorWork,
            cachedAtEpochMillis: Long = System.currentTimeMillis()
        ): CachedAuthorWorkEntity = CachedAuthorWorkEntity(
            normalizedAuthorKey = normalizedAuthorKey,
            workId = work.workId,
            authorName = work.authorName,
            authorKey = work.authorKey,
            title = work.title,
            firstPublishYear = work.firstPublishYear,
            coverUrl = work.coverUrl,
            isbn = work.isbn,
            language = work.language,
            description = work.description,
            cachedAtEpochMillis = cachedAtEpochMillis
        )
    }
}

@Dao
interface AuthorWorkCacheDao {
    @Query("SELECT * FROM cached_author_works WHERE normalizedAuthorKey = :normalizedAuthorKey")
    suspend fun getWorksForAuthor(normalizedAuthorKey: String): List<CachedAuthorWorkEntity>

    @Query("DELETE FROM cached_author_works WHERE normalizedAuthorKey = :normalizedAuthorKey")
    suspend fun clearAuthor(normalizedAuthorKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(works: List<CachedAuthorWorkEntity>)
}
