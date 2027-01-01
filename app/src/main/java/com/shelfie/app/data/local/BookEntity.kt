package com.shelfie.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["normalizedAuthor"]),
        Index(value = ["status"]),
        Index(value = ["bookcaseId"])
    ]
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val author: String,
    val normalizedAuthor: String,
    val authorKey: String? = null,
    val workKey: String? = null,
    val isbn: String? = null,
    val publishedYear: Int? = null,
    val coverUrl: String? = null,
    val description: String? = null,
    val bookcaseId: Long? = null,
    val shelfNumber: Int? = null,
    val shelfLabel: String? = null,
    val coverColorRgb: Int? = null,
    val notes: String? = null,
    val status: String = BookStatus.OWNED.name,
    val addedAtEpochMillis: Long = System.currentTimeMillis()
) {
    fun toDomain(): Book = Book(
        id = id,
        title = title,
        author = author,
        authorKey = authorKey,
        workKey = workKey,
        isbn = isbn,
        publishedYear = publishedYear,
        coverUrl = coverUrl,
        description = description,
        bookcaseId = bookcaseId,
        shelfNumber = shelfNumber,
        shelfLabel = shelfLabel,
        coverColorRgb = coverColorRgb,
        notes = notes,
        status = runCatching { BookStatus.valueOf(status) }.getOrDefault(BookStatus.OWNED),
        addedAtEpochMillis = addedAtEpochMillis
    )

    companion object {
        fun fromDomain(book: Book): BookEntity = BookEntity(
            id = book.id,
            title = book.title.trim(),
            author = book.author.trim(),
            normalizedAuthor = TextNormalizer.normalizeAuthor(book.author),
            authorKey = book.authorKey?.takeIf { it.isNotBlank() },
            workKey = book.workKey?.takeIf { it.isNotBlank() },
            isbn = TextNormalizer.normalizeIsbn(book.isbn),
            publishedYear = book.publishedYear,
            coverUrl = book.coverUrl?.takeIf { it.isNotBlank() },
            description = book.description?.takeIf { it.isNotBlank() },
            bookcaseId = book.bookcaseId,
            shelfNumber = book.shelfNumber?.takeIf { it >= 1 },
            shelfLabel = book.shelfLabel?.trim()?.takeIf { it.isNotBlank() },
            coverColorRgb = book.coverColorRgb,
            notes = book.notes?.trim()?.takeIf { it.isNotBlank() },
            status = book.status.name,
            addedAtEpochMillis = book.addedAtEpochMillis
        )
    }
}
