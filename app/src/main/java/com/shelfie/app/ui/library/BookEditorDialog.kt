package com.shelfie.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelfie.app.R
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.Bookcase
import com.shelfie.app.domain.model.BookcaseNaming
import com.shelfie.app.domain.model.CatalogBook
import com.shelfie.app.ui.components.BookCoverThumbnail

@Composable
fun BookEditorDialog(
    initialBook: Book? = null,
    defaultShelfLabel: String = "",
    bookcases: List<Bookcase> = emptyList(),
    initialBookcaseId: Long? = null,
    initialShelfNumber: Int? = null,
    catalogResults: List<CatalogBook> = emptyList(),
    isSearchingCatalog: Boolean = false,
    onSearchCatalog: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (Book) -> Unit
) {
    var catalogQuery by remember { mutableStateOf("") }
    var title by remember { mutableStateOf(initialBook?.title.orEmpty()) }
    var author by remember { mutableStateOf(initialBook?.author.orEmpty()) }
    var yearText by remember { mutableStateOf(initialBook?.publishedYear?.toString().orEmpty()) }
    var isbn by remember { mutableStateOf(initialBook?.isbn.orEmpty()) }
    var selectedBookcaseId by remember { mutableStateOf(initialBook?.bookcaseId ?: initialBookcaseId) }
    var selectedShelfNumber by remember { mutableStateOf(initialBook?.shelfNumber ?: initialShelfNumber) }
    var shelfLabel by remember { mutableStateOf(initialBook?.shelfLabel ?: defaultShelfLabel) }
    var notes by remember { mutableStateOf(initialBook?.notes.orEmpty()) }
    var status by remember { mutableStateOf(initialBook?.status ?: BookStatus.OWNED) }
    var coverUrl by remember { mutableStateOf(initialBook?.coverUrl) }
    var authorKey by remember { mutableStateOf(initialBook?.authorKey) }
    var workKey by remember { mutableStateOf(initialBook?.workKey) }
    var description by remember { mutableStateOf(initialBook?.description) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                stringResource(
                    if (initialBook == null) R.string.book_form_add_title else R.string.book_form_edit_title
                )
            )
        },
        text = {
            Column(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (initialBook == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = catalogQuery,
                            onValueChange = { catalogQuery = it },
                            placeholder = { Text(stringResource(R.string.book_form_search_online)) },
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { onSearchCatalog(catalogQuery) },
                            enabled = catalogQuery.trim().length >= 2 && !isSearchingCatalog
                        ) {
                            Text(stringResource(R.string.book_form_search_action))
                        }
                    }

                    if (isSearchingCatalog) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(R.string.book_form_searching),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    if (catalogResults.isNotEmpty()) {
                        Card(
                            colors =
                            CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            )
                        ) {
                            LazyColumn(
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                            ) {
                                items(catalogResults) { item ->
                                    Row(
                                        modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                title = item.title
                                                author = item.author
                                                yearText = item.publishedYear?.toString().orEmpty()
                                                isbn = item.isbn.orEmpty()
                                                coverUrl = item.coverUrl
                                                authorKey = item.authorKey
                                                workKey = item.workKey
                                                description = item.description
                                            }.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        BookCoverThumbnail(
                                            title = item.title,
                                            coverUrl = item.coverUrl,
                                            width = 34.dp,
                                            height = 50.dp,
                                            cornerRadius = 4.dp
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text =
                                                listOfNotNull(
                                                    item.author.takeIf { it.isNotBlank() },
                                                    item.publishedYear?.toString()
                                                ).joinToString(" · "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.book_form_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = author,
                    onValueChange = { author = it },
                    label = { Text(stringResource(R.string.book_form_author_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = yearText,
                        onValueChange = { yearText = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(stringResource(R.string.book_form_year_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = isbn,
                        onValueChange = { isbn = it },
                        label = { Text(stringResource(R.string.book_form_isbn_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                }

                if (bookcases.isNotEmpty()) {
                    BookcaseShelfSelector(
                        bookcases = bookcases,
                        selectedBookcaseId = selectedBookcaseId,
                        selectedShelfNumber = selectedShelfNumber,
                        onSelect = { caseId, shelfNum ->
                            selectedBookcaseId = caseId
                            selectedShelfNumber = shelfNum
                        }
                    )
                } else {
                    OutlinedTextField(
                        value = shelfLabel,
                        onValueChange = { shelfLabel = it },
                        label = { Text(stringResource(R.string.book_form_shelf_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.book_form_notes_label)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                Column {
                    Text(
                        text = stringResource(R.string.book_form_status_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = status == BookStatus.OWNED,
                            onClick = { status = BookStatus.OWNED },
                            label = { Text(stringResource(R.string.book_status_owned)) }
                        )
                        FilterChip(
                            selected = status == BookStatus.WISHLIST,
                            onClick = { status = BookStatus.WISHLIST },
                            label = { Text(stringResource(R.string.book_status_wishlist)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val selectedCase = bookcases.firstOrNull { it.id == selectedBookcaseId }
                    val finalShelfNumber =
                        if (selectedCase != null) {
                            (selectedShelfNumber ?: 1).coerceIn(1, selectedCase.shelfCount)
                        } else {
                            null
                        }
                    val finalShelfLabel =
                        when {
                            selectedCase != null && finalShelfNumber != null ->
                                BookcaseNaming.formatShelfLocation(selectedCase, finalShelfNumber)
                            bookcases.isNotEmpty() -> null
                            else -> shelfLabel.trim().takeIf { it.isNotBlank() }
                        }
                    val saved =
                        (initialBook ?: Book(title = "", author = "")).copy(
                            title = title.trim(),
                            author = author.trim(),
                            authorKey = authorKey,
                            workKey = workKey,
                            isbn = isbn.trim().takeIf { it.isNotBlank() },
                            publishedYear = yearText.toIntOrNull(),
                            coverUrl = coverUrl,
                            description = description,
                            bookcaseId = selectedCase?.id,
                            shelfNumber = finalShelfNumber,
                            shelfLabel = finalShelfLabel,
                            notes = notes.trim().takeIf { it.isNotBlank() },
                            status = status
                        )
                    onSave(saved)
                },
                enabled = title.isNotBlank()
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
