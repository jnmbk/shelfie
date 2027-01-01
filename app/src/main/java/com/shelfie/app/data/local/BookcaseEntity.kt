package com.shelfie.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.shelfie.app.domain.model.Bookcase
import com.shelfie.app.domain.model.BookcaseNaming

@Entity(tableName = "bookcases")
data class BookcaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val code: String,
    val name: String = "",
    val shelfCount: Int = BookcaseNaming.DEFAULT_SHELF_COUNT,
    val sortOrder: Int = 0,
    val shelfNamesJson: String = "{}"
) {
    fun toDomain(): Bookcase = Bookcase(
        id = id,
        code = code,
        name = name,
        shelfCount = shelfCount.coerceIn(BookcaseNaming.MIN_SHELF_COUNT, BookcaseNaming.MAX_SHELF_COUNT),
        sortOrder = sortOrder,
        shelfNames = BookcaseNaming.decodeShelfNames(shelfNamesJson)
    )

    companion object {
        fun fromDomain(bookcase: Bookcase): BookcaseEntity = BookcaseEntity(
            id = bookcase.id,
            code = bookcase.code.trim().uppercase(),
            name = bookcase.name.trim(),
            shelfCount = bookcase.shelfCount.coerceIn(BookcaseNaming.MIN_SHELF_COUNT, BookcaseNaming.MAX_SHELF_COUNT),
            sortOrder = bookcase.sortOrder,
            shelfNamesJson = BookcaseNaming.encodeShelfNames(
                BookcaseNaming.sanitizeShelfNames(
                    bookcase.shelfNames,
                    bookcase.shelfCount.coerceIn(BookcaseNaming.MIN_SHELF_COUNT, BookcaseNaming.MAX_SHELF_COUNT)
                )
            )
        )
    }
}
