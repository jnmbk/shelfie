package com.shelfie.app.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.TableRows
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelfie.app.R
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.Bookcase
import com.shelfie.app.domain.model.BookcaseNaming
import com.shelfie.app.domain.model.ShelfViewStyle
import com.shelfie.app.ui.components.BookCoverThumbnail

fun LazyListScope.libraryShelvesItems(
    bookcases: List<Bookcase>,
    selectedBookcaseId: Long?,
    books: List<Book>,
    onSelectBookcase: (Long) -> Unit,
    onAddBookcase: () -> Unit,
    onEditBookcase: (Bookcase) -> Unit,
    onDeleteBookcase: (Bookcase) -> Unit,
    onAddBooksToShelf: (Bookcase, Int) -> Unit,
    onBookClick: (Long) -> Unit,
    shelfStyle: ShelfViewStyle,
    onShelfStyleChange: (ShelfViewStyle) -> Unit,
    onRenameShelf: (Bookcase, Int) -> Unit,
    onAssignUnassignedBook: (Book) -> Unit
) {
    val activeBookcase =
        bookcases.firstOrNull { it.id == selectedBookcaseId } ?: bookcases.firstOrNull()

    item(key = "bookcase_selector_bar") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = shelfStyle == ShelfViewStyle.SPINE_3D,
                    onClick = { onShelfStyleChange(ShelfViewStyle.SPINE_3D) },
                    label = { Text(stringResource(R.string.shelf_style_spine), maxLines = 1, softWrap = false) }
                )
                FilterChip(
                    selected = shelfStyle == ShelfViewStyle.FLAT_COVERS,
                    onClick = { onShelfStyleChange(ShelfViewStyle.FLAT_COVERS) },
                    label = { Text(stringResource(R.string.shelf_style_flat), maxLines = 1, softWrap = false) }
                )
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(bookcases, key = { it.id }) { bookcase ->
                    FilterChip(
                        selected = bookcase.id == activeBookcase?.id,
                        onClick = { onSelectBookcase(bookcase.id) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.TableRows,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = bookcase.displayLabel,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
                item(key = "add_bookcase_chip") {
                    AssistChip(
                        onClick = onAddBookcase,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.bookcase_add_short),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }

            if (activeBookcase != null) {
                val countInBookcase = books.count { it.bookcaseId == activeBookcase.id }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.bookcase_header_title, activeBookcase.displayLabel),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text =
                                stringResource(
                                    R.string.bookcase_header_subtitle,
                                    activeBookcase.shelfCount,
                                    countInBookcase
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onEditBookcase(activeBookcase) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = stringResource(R.string.bookcase_edit_title),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (bookcases.size > 1) {
                            IconButton(
                                onClick = { onDeleteBookcase(activeBookcase) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = stringResource(R.string.bookcase_delete_title),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (activeBookcase != null) {
        val shelvesTopToBottom = BookcaseNaming.shelfNumbersTopToBottom(activeBookcase.shelfCount)
        items(shelvesTopToBottom, key = { shelfNum -> "shelf_${activeBookcase.id}_$shelfNum" }) { shelfNum ->
            val shelfBooks =
                books.filter { it.bookcaseId == activeBookcase.id && it.shelfNumber == shelfNum }
            ShelfRowCard(
                bookcase = activeBookcase,
                shelfNumber = shelfNum,
                books = shelfBooks,
                shelfStyle = shelfStyle,
                onRename = { onRenameShelf(activeBookcase, shelfNum) },
                onAddBooks = { onAddBooksToShelf(activeBookcase, shelfNum) },
                onBookClick = onBookClick
            )
        }
    }

    val unassignedBooks = books.filter { it.bookcaseId == null || it.shelfNumber == null }
    if (unassignedBooks.isNotEmpty()) {
        item(key = "unassigned_books_section") {
            UnassignedBooksShelfCard(
                books = unassignedBooks,
                onBookClick = onBookClick,
                onQuickAssign = onAssignUnassignedBook
            )
        }
    }
}

@Composable
private fun ShelfRowCard(
    bookcase: Bookcase,
    shelfNumber: Int,
    books: List<Book>,
    shelfStyle: ShelfViewStyle,
    onRename: () -> Unit,
    onAddBooks: () -> Unit,
    onBookClick: (Long) -> Unit
) {
    val isEmpty = books.isEmpty()
    Card(
        shape = RoundedCornerShape(14.dp),
        colors =
        CardDefaults.cardColors(
            containerColor =
            if (isEmpty) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            }
        ),
        border =
        if (isEmpty) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        } else {
            null
        }
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (isEmpty) 8.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.clickable(onClick = onRename)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = BookcaseNaming.formatShelfTitle(
                                bookcase,
                                shelfNumber,
                                stringResource(R.string.shelf_word)
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.shelf_name_edit_cd),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isEmpty) stringResource(R.string.shelf_row_empty) else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onAddBooks,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(
                            R.string.shelf_add_books_cd,
                            bookcase.code,
                            shelfNumber
                        ),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.action_add),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (!isEmpty && shelfStyle == ShelfViewStyle.SPINE_3D) {
                SpineShelfRow(books = books, onBookClick = onBookClick)
            } else if (!isEmpty) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(books, key = { it.id }) { book ->
                        ShelfHorizontalBookTile(
                            book = book,
                            onClick = { onBookClick(book.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UnassignedBooksShelfCard(books: List<Book>, onBookClick: (Long) -> Unit, onQuickAssign: (Book) -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors =
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.shelf_unassigned_section_title, books.size),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = stringResource(R.string.shelf_unassigned_section_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(books, key = { it.id }) { book ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(74.dp)
                    ) {
                        ShelfHorizontalBookTile(
                            book = book,
                            onClick = { onBookClick(book.id) }
                        )
                        TextButton(
                            onClick = { onQuickAssign(book) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            modifier = Modifier.height(26.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.shelf_assign_short),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfHorizontalBookTile(book: Book, onClick: () -> Unit) {
    Column(
        modifier =
        Modifier
            .width(72.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            BookCoverThumbnail(
                title = book.title,
                coverUrl = book.coverUrl,
                width = 72.dp,
                height = 106.dp,
                cornerRadius = 8.dp
            )
            if (book.status == BookStatus.WISHLIST) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(20.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Bookmark,
                            contentDescription = stringResource(R.string.library_filter_wishlist),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = book.title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
