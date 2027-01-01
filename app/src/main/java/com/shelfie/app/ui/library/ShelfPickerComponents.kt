package com.shelfie.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelfie.app.R
import com.shelfie.app.domain.matching.TextNormalizer
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.Bookcase
import com.shelfie.app.domain.model.BookcaseNaming
import com.shelfie.app.ui.components.BookCoverThumbnail

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookcaseShelfSelector(
    bookcases: List<Bookcase>,
    selectedBookcaseId: Long?,
    selectedShelfNumber: Int?,
    onSelect: (bookcaseId: Long?, shelfNumber: Int?) -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.shelf_picker_title)
) {
    val activeBookcase = bookcases.firstOrNull { it.id == selectedBookcaseId }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = selectedBookcaseId == null,
                onClick = { onSelect(null, null) },
                label = {
                    Text(
                        text = stringResource(R.string.shelf_unassigned_short),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            )
            bookcases.forEach { bookcase ->
                FilterChip(
                    selected = bookcase.id == selectedBookcaseId,
                    onClick = {
                        val nextShelf =
                            if (bookcase.id == selectedBookcaseId) {
                                selectedShelfNumber ?: 1
                            } else {
                                (selectedShelfNumber ?: 1).coerceIn(1, bookcase.shelfCount)
                            }
                        onSelect(bookcase.id, nextShelf)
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
        }

        if (activeBookcase != null) {
            Text(
                text = stringResource(R.string.shelf_picker_number_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                (1..activeBookcase.shelfCount).forEach { shelfNum ->
                    FilterChip(
                        selected = selectedShelfNumber == shelfNum,
                        onClick = { onSelect(activeBookcase.id, shelfNum) },
                        label = {
                            Text(
                                text = BookcaseNaming.formatShelfTitle(
                                    activeBookcase,
                                    shelfNum,
                                    stringResource(R.string.shelf_word)
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun BookcaseEditorDialog(
    initialBookcase: Bookcase? = null,
    suggestedCode: String,
    onDismiss: () -> Unit,
    onSave: (code: String, name: String, shelfCount: Int) -> Unit
) {
    var code by remember { mutableStateOf(initialBookcase?.code ?: suggestedCode) }
    var name by remember { mutableStateOf(initialBookcase?.name.orEmpty()) }
    var shelfCount by remember {
        mutableIntStateOf(initialBookcase?.shelfCount ?: BookcaseNaming.DEFAULT_SHELF_COUNT)
    }
    val reducingShelves = initialBookcase != null && shelfCount < initialBookcase.shelfCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                stringResource(
                    if (initialBookcase == null) R.string.bookcase_add_title else R.string.bookcase_edit_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { input ->
                        code = input.filter { it.isLetterOrDigit() }.take(4).uppercase()
                    },
                    label = { Text(stringResource(R.string.bookcase_code_label)) },
                    placeholder = { Text(suggestedCode) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(32) },
                    label = { Text(stringResource(R.string.bookcase_name_label)) },
                    placeholder = { Text(stringResource(R.string.bookcase_name_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.bookcase_shelf_count_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                if (shelfCount > BookcaseNaming.MIN_SHELF_COUNT) shelfCount--
                            },
                            enabled = shelfCount > BookcaseNaming.MIN_SHELF_COUNT
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Remove,
                                contentDescription = stringResource(R.string.bookcase_decrease_shelves)
                            )
                        }
                        Text(
                            text = stringResource(R.string.bookcase_shelf_count_value, shelfCount),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        FilledTonalIconButton(
                            onClick = {
                                if (shelfCount < BookcaseNaming.MAX_SHELF_COUNT) shelfCount++
                            },
                            enabled = shelfCount < BookcaseNaming.MAX_SHELF_COUNT
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = stringResource(R.string.bookcase_increase_shelves)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.bookcase_bottom_to_top_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (reducingShelves) {
                        Text(
                            text = stringResource(R.string.bookcase_reduce_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalCode = code.trim().ifBlank { suggestedCode }
                    onSave(finalCode, name.trim(), shelfCount)
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun MoveToShelfDialog(
    bookCount: Int,
    bookcases: List<Bookcase>,
    initialBookcaseId: Long? = null,
    initialShelfNumber: Int? = null,
    onDismiss: () -> Unit,
    onConfirm: (bookcase: Bookcase?, shelfNumber: Int?) -> Unit
) {
    var selectedBookcaseId by remember {
        mutableStateOf(initialBookcaseId ?: bookcases.firstOrNull()?.id)
    }
    var selectedShelfNumber by remember {
        mutableStateOf(
            if (selectedBookcaseId != null) {
                initialShelfNumber ?: 1
            } else {
                null
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shelf_move_dialog_title, bookCount)) },
        text = {
            BookcaseShelfSelector(
                bookcases = bookcases,
                selectedBookcaseId = selectedBookcaseId,
                selectedShelfNumber = selectedShelfNumber,
                onSelect = { caseId, shelfNum ->
                    selectedBookcaseId = caseId
                    selectedShelfNumber = shelfNum
                }
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val bookcase = bookcases.firstOrNull { it.id == selectedBookcaseId }
                    onConfirm(bookcase, if (bookcase != null) selectedShelfNumber else null)
                }
            ) {
                Text(stringResource(R.string.shelf_move_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun AssignBooksToShelfDialog(
    bookcase: Bookcase,
    shelfNumber: Int,
    allBooks: List<Book>,
    onDismiss: () -> Unit,
    onAssignExisting: (List<Long>) -> Unit,
    onAddNewBookForShelf: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }

    val eligibleBooks =
        remember(allBooks, bookcase.id, shelfNumber, query) {
            val normalizedQuery = TextNormalizer.normalize(query)
            allBooks
                .filter { !(it.bookcaseId == bookcase.id && it.shelfNumber == shelfNumber) }
                .filter { book ->
                    normalizedQuery.isBlank() ||
                        TextNormalizer.normalize(book.title).contains(normalizedQuery) ||
                        TextNormalizer.normalize(book.author).contains(normalizedQuery)
                }.sortedWith(
                    compareBy<Book> { it.bookcaseId != null && it.shelfNumber != null }
                        .thenBy { TextNormalizer.normalizeTitle(it.title) }
                )
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                stringResource(
                    R.string.shelf_assign_dialog_title,
                    BookcaseNaming.formatShelfLocation(
                        bookcase = bookcase,
                        shelfNumber = shelfNumber,
                        shelfPrefix = stringResource(R.string.shelf_word)
                    )
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onAddNewBookForShelf,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.shelf_assign_add_new_book))
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.shelf_assign_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (eligibleBooks.isEmpty()) {
                    Text(
                        text = stringResource(R.string.shelf_assign_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        items(eligibleBooks, key = { it.id }) { book ->
                            val checked = book.id in selectedIds
                            Row(
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedIds =
                                            if (checked) selectedIds - book.id else selectedIds + book.id
                                    }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedIds =
                                            if (isChecked) selectedIds + book.id else selectedIds - book.id
                                    }
                                )
                                BookCoverThumbnail(
                                    title = book.title,
                                    coverUrl = book.coverUrl,
                                    width = 32.dp,
                                    height = 48.dp,
                                    cornerRadius = 4.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = book.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (book.status == BookStatus.WISHLIST) {
                                            Icon(
                                                imageVector = Icons.Outlined.Bookmark,
                                                contentDescription = stringResource(R.string.library_filter_wishlist),
                                                tint = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text =
                                        listOfNotNull(
                                            book.author.takeIf { it.isNotBlank() },
                                            book.shelfLabel?.takeIf { it.isNotBlank() }
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAssignExisting(selectedIds.toList()) },
                enabled = selectedIds.isNotEmpty()
            ) {
                Text(stringResource(R.string.shelf_assign_confirm, selectedIds.size))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShelfNameDialog(shelfNumber: Int, initialName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    val presetNames = shelfPresetResIds.map { stringResource(it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shelf_name_title, shelfNumber)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(BookcaseNaming.MAX_SHELF_NAME_LENGTH) },
                    label = { Text(stringResource(R.string.shelf_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(R.string.shelf_name_presets),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    presetNames.forEach { preset ->
                        FilterChip(
                            selected = name.trim() == preset,
                            onClick = { name = preset },
                            label = { Text(text = preset, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(name) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row {
                if (initialName.isNotBlank()) {
                    TextButton(onClick = { onSave("") }) {
                        Text(stringResource(R.string.shelf_name_clear))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    )
}

private val shelfPresetResIds: List<Int> =
    listOf(
        R.string.shelf_preset_novel,
        R.string.shelf_preset_turkish_lit,
        R.string.shelf_preset_classics,
        R.string.shelf_preset_scifi,
        R.string.shelf_preset_fantasy,
        R.string.shelf_preset_crime,
        R.string.shelf_preset_history,
        R.string.shelf_preset_philosophy,
        R.string.shelf_preset_psychology,
        R.string.shelf_preset_science,
        R.string.shelf_preset_biography,
        R.string.shelf_preset_self_help,
        R.string.shelf_preset_poetry,
        R.string.shelf_preset_kids,
        R.string.shelf_preset_comics,
        R.string.shelf_preset_to_read
    )
