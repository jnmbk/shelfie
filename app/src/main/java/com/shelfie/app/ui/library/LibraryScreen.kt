package com.shelfie.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.TableRows
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelfie.app.R
import com.shelfie.app.domain.model.Book
import com.shelfie.app.domain.model.BookStatus
import com.shelfie.app.domain.model.Bookcase
import com.shelfie.app.domain.model.BookcaseNaming
import com.shelfie.app.domain.model.LibrarySelection
import com.shelfie.app.domain.model.LibraryViewMode
import com.shelfie.app.ui.components.BookCoverThumbnail
import com.shelfie.app.ui.components.EmptyStateView
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(viewModel: LibraryViewModel, onBookClick: (Long) -> Unit, onNavigateToScan: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showAddDialog by remember { mutableStateOf(false) }
    var preselectedAddShelf by remember { mutableStateOf<Pair<Long?, Int?>?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }

    // Swipe-to-reveal state in List view (only one card open at a time)
    var revealedBookId by remember { mutableStateOf<Long?>(null) }

    // Multi-selection state (shared across Shelves & List views)
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedBookIds by remember { mutableStateOf(setOf<Long>()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }

    // Bookcase & Shelf dialogs
    var showAddBookcaseDialog by remember { mutableStateOf(false) }
    var editingBookcase by remember { mutableStateOf<Bookcase?>(null) }
    var deletingBookcase by remember { mutableStateOf<Bookcase?>(null) }
    var assigningShelfTarget by remember { mutableStateOf<Pair<Bookcase, Int>?>(null) }
    var renamingShelfTarget by remember { mutableStateOf<Pair<Bookcase, Int>?>(null) }
    var moveBooksTarget by remember { mutableStateOf<List<Long>?>(null) }

    fun exitSelectionMode() {
        isSelectionMode = false
        selectedBookIds = emptySet()
        showBulkDeleteConfirm = false
    }

    fun toggleBookSelection(bookId: Long) {
        selectedBookIds =
            if (bookId in selectedBookIds) {
                selectedBookIds - bookId
            } else {
                selectedBookIds + bookId
            }
    }

    fun startSelectionWith(bookId: Long) {
        revealedBookId = null
        isSelectionMode = true
        selectedBookIds = selectedBookIds + bookId
    }

    val visibleSelectableIds =
        remember(state.viewMode, state.filteredBooks, state.selectedBookcaseId) {
            LibrarySelection.visibleSelectableBookIds(
                viewMode = state.viewMode,
                filteredBooks = state.filteredBooks,
                activeBookcaseId = state.selectedBookcaseId
            )
        }
    val allVisibleSelected =
        visibleSelectableIds.isNotEmpty() && visibleSelectableIds.all { it in selectedBookIds }

    LaunchedEffect(state.viewMode, isSelectionMode) {
        if (state.viewMode != LibraryViewMode.LIST || isSelectionMode) {
            revealedBookId = null
        }
    }

    LaunchedEffect(state.books) {
        val validIds = state.books.map { it.id }.toSet()
        selectedBookIds = selectedBookIds.intersect(validIds)
        if (state.books.isEmpty() && isSelectionMode) {
            exitSelectionMode()
        }
        if (revealedBookId != null && revealedBookId !in validIds) {
            revealedBookId = null
        }
    }

    BackHandler(enabled = isSelectionMode) {
        exitSelectionMode()
    }

    val feedbackEvent = state.feedbackEvent
    LaunchedEffect(feedbackEvent) {
        when (feedbackEvent) {
            is LibraryFeedbackEvent.AlreadyInWishlist -> {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.library_duplicate_wishlist_message, feedbackEvent.title)
                )
                viewModel.consumeFeedbackEvent()
            }
            is LibraryFeedbackEvent.AlreadyOwned -> {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.library_duplicate_owned_message, feedbackEvent.title)
                )
                viewModel.consumeFeedbackEvent()
            }
            is LibraryFeedbackEvent.BooksDeleted -> {
                val message =
                    if (feedbackEvent.deletedBooks.size == 1) {
                        context.getString(R.string.library_deleted_single, feedbackEvent.deletedBooks.first().title)
                    } else {
                        context.getString(R.string.library_deleted_multiple, feedbackEvent.deletedBooks.size)
                    }
                val result =
                    snackbarHostState.showSnackbar(
                        message = message,
                        actionLabel = context.getString(R.string.action_undo),
                        duration = SnackbarDuration.Long
                    )
                if (result == SnackbarResult.ActionPerformed) {
                    viewModel.restoreDeletedBooks(feedbackEvent.deletedBooks)
                }
                viewModel.consumeFeedbackEvent()
            }
            is LibraryFeedbackEvent.MovedToShelf -> {
                val msg =
                    if (feedbackEvent.destinationLabel != null) {
                        context.getString(
                            R.string.shelf_moved_message,
                            feedbackEvent.count,
                            feedbackEvent.destinationLabel
                        )
                    } else {
                        context.getString(R.string.shelf_unassigned_message, feedbackEvent.count)
                    }
                snackbarHostState.showSnackbar(msg)
                viewModel.consumeFeedbackEvent()
            }
            is LibraryFeedbackEvent.BookcaseDeleted -> {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.bookcase_deleted_message, feedbackEvent.label)
                )
                viewModel.consumeFeedbackEvent()
            }
            null -> Unit
        }
    }

    Scaffold(
        topBar = {
            if (isSelectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text =
                            if (selectedBookIds.isNotEmpty()) {
                                stringResource(R.string.library_selected_count, selectedBookIds.size)
                            } else {
                                stringResource(R.string.library_select_mode_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = ::exitSelectionMode) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.action_cancel)
                            )
                        }
                    },
                    colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    actions = {
                        IconButton(
                            onClick = {
                                selectedBookIds =
                                    LibrarySelection.toggleSelectAll(selectedBookIds, visibleSelectableIds)
                            },
                            enabled = visibleSelectableIds.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SelectAll,
                                contentDescription =
                                stringResource(
                                    if (allVisibleSelected) {
                                        R.string.library_deselect_all
                                    } else {
                                        R.string.library_select_all
                                    }
                                ),
                                tint =
                                if (allVisibleSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        IconButton(
                            onClick = { moveBooksTarget = selectedBookIds.toList() },
                            enabled = selectedBookIds.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.TableRows,
                                contentDescription = stringResource(R.string.shelf_move_action)
                            )
                        }
                        IconButton(
                            onClick = { showBulkDeleteConfirm = true },
                            enabled = selectedBookIds.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.library_delete_selected),
                                tint =
                                if (selectedBookIds.isNotEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                }
                            )
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.library_title),
                            style = MaterialTheme.typography.headlineSmall
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    actions = {
                        if (state.books.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    revealedBookId = null
                                    isSelectionMode = true
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Checklist,
                                    contentDescription = stringResource(R.string.library_select_mode_action)
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Sort,
                                    contentDescription = stringResource(R.string.library_sort_label)
                                )
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.library_sort_recent)) },
                                    onClick = {
                                        viewModel.onSortChange(LibrarySort.RECENT)
                                        showSortMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.library_sort_title)) },
                                    onClick = {
                                        viewModel.onSortChange(LibrarySort.TITLE)
                                        showSortMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.library_sort_author)) },
                                    onClick = {
                                        viewModel.onSortChange(LibrarySort.AUTHOR)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!isSelectionMode) {
                FloatingActionButton(
                    onClick = {
                        viewModel.clearCatalogResults()
                        preselectedAddShelf = null
                        showAddDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.library_add_book_fab)
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.books.isEmpty()) {
                EmptyStateView(
                    icon = Icons.AutoMirrored.Outlined.LibraryBooks,
                    title = stringResource(R.string.library_empty_title),
                    subtitle = stringResource(R.string.library_empty_subtitle),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(onClick = onNavigateToScan) {
                            Icon(
                                imageVector = Icons.Outlined.CameraAlt,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.library_empty_scan_cta))
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.clearCatalogResults()
                                preselectedAddShelf = null
                                showAddDialog = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.library_empty_add_cta))
                        }
                    }
                }
            } else {
                when (state.viewMode) {
                    LibraryViewMode.SHELVES -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "header_controls") {
                                LibraryHeaderControls(
                                    state = state,
                                    onViewModeChange = viewModel::onViewModeChange,
                                    onSearchQueryChange = viewModel::onSearchQueryChange,
                                    onFilterChange = viewModel::onFilterChange
                                )
                            }

                            libraryShelvesItems(
                                bookcases = state.bookcases,
                                selectedBookcaseId = state.selectedBookcaseId,
                                books = state.filteredBooks,
                                isSelectionMode = isSelectionMode,
                                selectedBookIds = selectedBookIds,
                                onSelectBookcase = viewModel::selectBookcase,
                                onAddBookcase = { showAddBookcaseDialog = true },
                                onEditBookcase = { editingBookcase = it },
                                onDeleteBookcase = { deletingBookcase = it },
                                onAddBooksToShelf = { bookcase, shelfNum ->
                                    assigningShelfTarget = bookcase to shelfNum
                                },
                                onBookClick = { bookId ->
                                    if (isSelectionMode) {
                                        toggleBookSelection(bookId)
                                    } else {
                                        onBookClick(bookId)
                                    }
                                },
                                onBookLongClick = ::startSelectionWith,
                                shelfStyle = state.shelvesViewStyle,
                                onShelfStyleChange = viewModel::onShelvesViewStyleChange,
                                onRenameShelf = { bookcase, shelfNum -> renamingShelfTarget = bookcase to shelfNum },
                                onAssignUnassignedBook = { book ->
                                    moveBooksTarget = listOf(book.id)
                                }
                            )
                        }
                    }

                    LibraryViewMode.LIST -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "header_controls") {
                                LibraryHeaderControls(
                                    state = state,
                                    onViewModeChange = viewModel::onViewModeChange,
                                    onSearchQueryChange = viewModel::onSearchQueryChange,
                                    onFilterChange = viewModel::onFilterChange
                                )
                            }

                            if (state.filteredBooks.isEmpty()) {
                                item(key = "empty_filter") {
                                    Text(
                                        text = stringResource(R.string.library_no_search_results),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 32.dp)
                                    )
                                }
                            } else {
                                items(state.filteredBooks, key = { it.id }) { book ->
                                    SwipeToRevealDeleteBookCard(
                                        book = book,
                                        isRevealed = !isSelectionMode && revealedBookId == book.id,
                                        isSelectionMode = isSelectionMode,
                                        isSelected = book.id in selectedBookIds,
                                        onRevealChange = { open ->
                                            if (!isSelectionMode) {
                                                revealedBookId =
                                                    if (open) {
                                                        book.id
                                                    } else if (revealedBookId == book.id) {
                                                        null
                                                    } else {
                                                        revealedBookId
                                                    }
                                            }
                                        },
                                        onClick = {
                                            if (isSelectionMode) {
                                                toggleBookSelection(book.id)
                                            } else if (revealedBookId != null) {
                                                revealedBookId = null
                                            } else {
                                                onBookClick(book.id)
                                            }
                                        },
                                        onLongClick = { startSelectionWith(book.id) },
                                        onDelete = {
                                            revealedBookId = null
                                            viewModel.deleteBookWithUndo(book)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        BookEditorDialog(
            defaultShelfLabel = state.defaultShelfLabel,
            bookcases = state.bookcases,
            initialBookcaseId = preselectedAddShelf?.first,
            initialShelfNumber = preselectedAddShelf?.second,
            catalogResults = state.catalogResults,
            isSearchingCatalog = state.isSearchingCatalog,
            onSearchCatalog = viewModel::searchOnlineCatalog,
            onDismiss = {
                viewModel.clearCatalogResults()
                showAddDialog = false
                preselectedAddShelf = null
            },
            onSave = { book ->
                viewModel.saveBook(book)
                viewModel.clearCatalogResults()
                showAddDialog = false
                preselectedAddShelf = null
            }
        )
    }

    if (showAddBookcaseDialog) {
        val suggested = BookcaseNaming.nextAvailableCode(state.bookcases.map { it.code })
        BookcaseEditorDialog(
            suggestedCode = suggested,
            onDismiss = { showAddBookcaseDialog = false },
            onSave = { code, name, shelfCount ->
                viewModel.addBookcase(code = code, name = name, shelfCount = shelfCount)
                showAddBookcaseDialog = false
            }
        )
    }

    val bookcaseToEdit = editingBookcase
    if (bookcaseToEdit != null) {
        BookcaseEditorDialog(
            initialBookcase = bookcaseToEdit,
            suggestedCode = bookcaseToEdit.code,
            onDismiss = { editingBookcase = null },
            onSave = { code, name, shelfCount ->
                viewModel.updateBookcase(
                    bookcaseToEdit.copy(
                        code = code,
                        name = name,
                        shelfCount = shelfCount
                    )
                )
                editingBookcase = null
            }
        )
    }

    val shelfToRename = renamingShelfTarget
    if (shelfToRename != null) {
        val (renameCase, renameShelfNum) = shelfToRename
        ShelfNameDialog(
            shelfNumber = renameShelfNum,
            initialName = state.bookcases.firstOrNull { it.id == renameCase.id }?.shelfName(renameShelfNum).orEmpty(),
            onDismiss = { renamingShelfTarget = null },
            onSave = { name ->
                viewModel.renameShelf(renameCase.id, renameShelfNum, name)
                renamingShelfTarget = null
            }
        )
    }

    val bookcaseToDelete = deletingBookcase
    if (bookcaseToDelete != null) {
        val affectedCount = state.books.count { it.bookcaseId == bookcaseToDelete.id }
        AlertDialog(
            onDismissRequest = { deletingBookcase = null },
            title = { Text(stringResource(R.string.bookcase_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.bookcase_delete_message,
                        bookcaseToDelete.displayLabel,
                        affectedCount
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteBookcase(bookcaseToDelete)
                        deletingBookcase = null
                    },
                    colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingBookcase = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    val shelfAssignTarget = assigningShelfTarget
    if (shelfAssignTarget != null) {
        val (targetCase, targetShelf) = shelfAssignTarget
        AssignBooksToShelfDialog(
            bookcase = targetCase,
            shelfNumber = targetShelf,
            allBooks = state.books,
            onDismiss = { assigningShelfTarget = null },
            onAssignExisting = { bookIds ->
                viewModel.assignBooksToShelf(bookIds, targetCase, targetShelf)
                assigningShelfTarget = null
            },
            onAddNewBookForShelf = {
                assigningShelfTarget = null
                viewModel.clearCatalogResults()
                preselectedAddShelf = targetCase.id to targetShelf
                showAddDialog = true
            }
        )
    }

    val moveIds = moveBooksTarget
    if (moveIds != null && moveIds.isNotEmpty()) {
        MoveToShelfDialog(
            bookCount = moveIds.size,
            bookcases = state.bookcases,
            initialBookcaseId = state.selectedBookcaseId,
            onDismiss = { moveBooksTarget = null },
            onConfirm = { bookcase, shelfNumber ->
                viewModel.assignBooksToShelf(moveIds, bookcase, shelfNumber)
                moveBooksTarget = null
                if (isSelectionMode) {
                    exitSelectionMode()
                }
            }
        )
    }

    if (showBulkDeleteConfirm && selectedBookIds.isNotEmpty()) {
        val count = selectedBookIds.size
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text(stringResource(R.string.library_bulk_delete_title, count)) },
            text = { Text(stringResource(R.string.library_bulk_delete_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        val toDelete = state.books.filter { it.id in selectedBookIds }
                        viewModel.deleteBooksWithUndo(toDelete)
                        exitSelectionMode()
                    },
                    colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun LibraryHeaderControls(
    state: LibraryUiState,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (LibraryFilter) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val modes =
                listOf(
                    Triple(
                        LibraryViewMode.SHELVES,
                        R.string.library_view_shelves,
                        Icons.Outlined.TableRows
                    ),
                    Triple(
                        LibraryViewMode.LIST,
                        R.string.library_view_list,
                        Icons.AutoMirrored.Outlined.ViewList
                    )
                )
            modes.forEachIndexed { index, (mode, labelRes, icon) ->
                SegmentedButton(
                    selected = state.viewMode == mode,
                    onClick = { onViewModeChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                ) {
                    Text(
                        text = stringResource(labelRes),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text(stringResource(R.string.library_search_placeholder)) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.action_clear)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FilterChip(
                selected = state.filter == LibraryFilter.ALL,
                onClick = { onFilterChange(LibraryFilter.ALL) },
                label = {
                    Text(
                        text = stringResource(R.string.library_filter_all_count, state.books.size),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            )
            FilterChip(
                selected = state.filter == LibraryFilter.OWNED,
                onClick = { onFilterChange(LibraryFilter.OWNED) },
                label = {
                    Text(
                        text = stringResource(R.string.library_filter_owned_count, state.ownedCount),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            )
            FilterChip(
                selected = state.filter == LibraryFilter.WISHLIST,
                onClick = { onFilterChange(LibraryFilter.WISHLIST) },
                label = {
                    Text(
                        text = stringResource(R.string.library_filter_wishlist_count, state.wishlistCount),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            )
        }
    }
}

@Composable
private fun SwipeToRevealDeleteBookCard(
    book: Book,
    isRevealed: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onRevealChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit
) {
    val actionWidthDp = 84.dp
    val actionWidthPx = with(LocalDensity.current) { actionWidthDp.toPx() }
    var rawOffsetPx by remember(book.id) { mutableFloatStateOf(0f) }
    var isDragging by remember(book.id) { mutableStateOf(false) }

    LaunchedEffect(isRevealed, isSelectionMode) {
        if (!isDragging || isSelectionMode) {
            rawOffsetPx = if (!isSelectionMode && isRevealed) -actionWidthPx else 0f
        }
    }

    val animatedOffsetPx by animateFloatAsState(
        targetValue = if (isSelectionMode) {
            0f
        } else if (isDragging) {
            rawOffsetPx
        } else if (isRevealed) {
            -actionWidthPx
        } else {
            0f
        },
        animationSpec = tween(durationMillis = if (isDragging) 0 else 180),
        label = "swipeRevealOffset"
    )

    Box(
        modifier =
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
    ) {
        if (!isSelectionMode) {
            // Right-side red Delete action revealed when swiping the card left
            Box(
                modifier =
                Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier =
                    Modifier
                        .width(actionWidthDp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.error)
                        .clickable(onClick = onDelete),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.action_delete),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onError,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        Box(
            modifier =
            Modifier
                .fillMaxWidth()
                .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                .draggable(
                    enabled = !isSelectionMode,
                    orientation = Orientation.Horizontal,
                    state =
                    rememberDraggableState { delta ->
                        rawOffsetPx = (rawOffsetPx + delta).coerceIn(-actionWidthPx, 0f)
                    },
                    onDragStarted = {
                        isDragging = true
                        rawOffsetPx = if (isRevealed) -actionWidthPx else 0f
                    },
                    onDragStopped = { velocity ->
                        isDragging = false
                        val shouldOpen = rawOffsetPx < -actionWidthPx * 0.35f || velocity < -600f
                        onRevealChange(shouldOpen)
                        rawOffsetPx = if (shouldOpen) -actionWidthPx else 0f
                    }
                )
        ) {
            LibraryBookCard(
                book = book,
                isSelectionMode = isSelectionMode,
                isSelected = isSelected,
                onClick = onClick,
                onLongClick = onLongClick
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun LibraryBookCard(
    book: Book,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Card(
        modifier =
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            ),
        shape = RoundedCornerShape(16.dp),
        border =
        if (isSelectionMode && isSelected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        colors =
        CardDefaults.cardColors(
            containerColor =
            if (isSelectionMode && isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        )
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
            BookCoverThumbnail(
                title = book.title,
                coverUrl = book.coverUrl,
                width = 56.dp,
                height = 84.dp
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = book.author.ifBlank { stringResource(R.string.library_unknown_author) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusBadge(
                        status = book.status,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    book.publishedYear?.let { year ->
                        Text(
                            text = year.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                    book.shelfLabel?.let { shelf ->
                        AssistChip(
                            onClick = onClick,
                            label = {
                                Text(
                                    text = shelf,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier =
                            Modifier
                                .height(26.dp)
                                .align(Alignment.CenterVertically)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: BookStatus, modifier: Modifier = Modifier) {
    val isOwned = status == BookStatus.OWNED
    Surface(
        modifier = modifier,
        color =
        if (isOwned) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        },
        contentColor =
        if (isOwned) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onTertiaryContainer
        },
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isOwned) Icons.Outlined.CheckCircle else Icons.Outlined.BookmarkBorder,
                contentDescription = null,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text =
                stringResource(
                    if (isOwned) R.string.library_filter_owned else R.string.library_filter_wishlist
                ),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
