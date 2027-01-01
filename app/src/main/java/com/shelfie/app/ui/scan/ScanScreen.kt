package com.shelfie.app.ui.scan

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.shelfie.app.R
import com.shelfie.app.data.scanner.IsbnBarcodeScanner
import com.shelfie.app.data.scanner.IsbnScanResult
import com.shelfie.app.domain.matching.FuzzyBookMatcher
import com.shelfie.app.domain.model.BookCandidate
import com.shelfie.app.domain.model.RecognitionSource
import com.shelfie.app.domain.model.ScanMode
import com.shelfie.app.domain.scanner.ScanProgress
import com.shelfie.app.domain.scanner.ScanProgressCalculator
import com.shelfie.app.domain.scanner.ScanStage
import com.shelfie.app.domain.scanner.ScanStepState
import com.shelfie.app.domain.scanner.ScanSummary
import com.shelfie.app.ui.components.BookCoverThumbnail
import com.shelfie.app.ui.library.BookcaseShelfSelector
import java.io.File
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScanScreen(viewModel: ScanViewModel, onOpenSettings: () -> Unit, onBooksImported: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var editingCandidate by remember { mutableStateOf<BookCandidate?>(null) }

    val multiPhotoPicker =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = ScanViewModel.MAX_PHOTOS)
        ) { uris ->
            viewModel.addPhotos(uris)
        }

    val cameraLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.TakePicture()
        ) { success ->
            val captured = pendingCameraUri
            if (success && captured != null) {
                viewModel.addPhotos(listOf(captured))
            }
            pendingCameraUri = null
        }

    val savedCount = state.lastSavedCount
    LaunchedEffect(savedCount) {
        if (savedCount != null && savedCount > 0) {
            snackbarHostState.showSnackbar(
                context.getString(R.string.scan_saved_snackbar, savedCount)
            )
            viewModel.consumeSavedEvent()
            onBooksImported()
        }
    }

    val isbnFeedback = state.isbnFeedback
    LaunchedEffect(isbnFeedback) {
        when (isbnFeedback) {
            is IsbnFeedbackEvent.Found -> {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.scan_isbn_found, isbnFeedback.title)
                )
                viewModel.consumeIsbnFeedback()
            }
            is IsbnFeedbackEvent.NotFound -> {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.scan_isbn_not_found, isbnFeedback.isbn)
                )
                viewModel.consumeIsbnFeedback()
            }
            null -> Unit
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.scan_title),
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier =
            Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors =
                    CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.scan_hero_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = stringResource(R.string.scan_hero_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    multiPhotoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !state.isScanning && !state.isLookingUpIsbn,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.scan_pick_photos),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    val captureUri = createCameraCaptureUri(context)
                                    pendingCameraUri = captureUri
                                    runCatching { cameraLauncher.launch(captureUri) }.onFailure {
                                        pendingCameraUri = null
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.scan_camera_unavailable)
                                            )
                                        }
                                    }
                                },
                                enabled = !state.isScanning && !state.isLookingUpIsbn,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CameraAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.scan_take_photo),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    when (val scanResult = IsbnBarcodeScanner.scanIsbn(context)) {
                                        is IsbnScanResult.Success -> viewModel.lookupIsbn(scanResult.isbn)
                                        is IsbnScanResult.Cancelled -> Unit
                                        is IsbnScanResult.NotAnIsbn -> {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.scan_isbn_invalid, scanResult.rawValue)
                                            )
                                        }
                                        is IsbnScanResult.Error -> {
                                            snackbarHostState.showSnackbar(
                                                context.getString(R.string.scan_isbn_unavailable, scanResult.message)
                                            )
                                        }
                                    }
                                }
                            },
                            enabled = !state.isScanning && !state.isLookingUpIsbn,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (state.isLookingUpIsbn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.scan_isbn_searching),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.QrCodeScanner,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.scan_isbn_barcode),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            item {
                EngineStatusBanner(
                    scanMode = state.preferences.scanMode,
                    hasGeminiKey = state.preferences.hasGeminiApiKey,
                    onConfigure = onOpenSettings
                )
            }

            if (state.selectedPhotos.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.scan_selected_photos_count, state.selectedPhotos.size),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = viewModel::clearPhotos,
                                enabled = !state.isScanning
                            ) {
                                Text(
                                    text = stringResource(R.string.scan_clear_photos),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.selectedPhotos, key = { it.toString() }) { uri ->
                                Box(
                                    modifier =
                                    Modifier
                                        .size(width = 96.dp, height = 120.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                ) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (!state.isScanning) {
                                        IconButton(
                                            onClick = { viewModel.removePhoto(uri) },
                                            modifier =
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(26.dp)
                                                .background(
                                                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f),
                                                    shape = CircleShape
                                                )
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = stringResource(R.string.action_remove),
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = viewModel::startScan,
                            enabled = !state.isScanning,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.scan_start_action, state.selectedPhotos.size))
                        }
                    }
                }
            }

            if (state.isScanning) {
                item {
                    ScanProgressCard(
                        progress = state.progress,
                        totalPhotos = state.selectedPhotos.size,
                        onCancel = viewModel::cancelScan
                    )
                }
            } else {
                val summary = state.scanSummary
                if (summary != null) {
                    item {
                        ScanSummaryCard(
                            summary = summary,
                            onDismiss = viewModel::dismissSummary
                        )
                    }
                }
            }

            if (state.usedGeminiFallback) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.scan_fallback_notice),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            if (!state.isScanning && state.hasCompletedScan && state.candidates.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.scan_results_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            if (state.candidates.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text =
                            stringResource(
                                if (state.isScanning) {
                                    R.string.scan_results_streaming_header
                                } else {
                                    R.string.scan_results_header
                                },
                                state.candidates.size
                            ),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (state.isScanning) {
                            Text(
                                text = stringResource(R.string.scan_results_streaming_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::selectAllNewCandidates,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.scan_select_all_new),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                TextButton(
                                    onClick = viewModel::deselectAllCandidates,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.scan_deselect_all),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            if (state.bookcases.isNotEmpty()) {
                                BookcaseShelfSelector(
                                    bookcases = state.bookcases,
                                    selectedBookcaseId = state.selectedBookcaseId,
                                    selectedShelfNumber = state.selectedShelfNumber,
                                    onSelect = viewModel::selectBatchShelf,
                                    title = stringResource(R.string.scan_batch_shelf_label)
                                )
                            } else {
                                OutlinedTextField(
                                    value = state.batchShelfLabel,
                                    onValueChange = viewModel::updateBatchShelfLabel,
                                    label = { Text(stringResource(R.string.scan_batch_shelf_label)) },
                                    placeholder = { Text(stringResource(R.string.scan_batch_shelf_placeholder)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                items(state.candidates, key = { it.id }) { candidate ->
                    DetectedCandidateCard(
                        candidate = candidate,
                        interactive = !state.isScanning,
                        onToggleSelect = { viewModel.toggleCandidateSelection(candidate.id) },
                        onEdit = { editingCandidate = candidate },
                        onRemove = { viewModel.removeCandidate(candidate.id) }
                    )
                }

                if (!state.isScanning) {
                    item {
                        Button(
                            onClick = viewModel::saveSelectedCandidates,
                            enabled = state.selectedCandidateCount > 0,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.scan_save_selected, state.selectedCandidateCount))
                        }
                    }
                }
            }
        }
    }

    val targetCandidate = editingCandidate
    if (targetCandidate != null) {
        EditCandidateDialog(
            candidate = targetCandidate,
            onDismiss = { editingCandidate = null },
            onSave = { updated ->
                viewModel.updateCandidate(updated)
                editingCandidate = null
            }
        )
    }
}

@Composable
private fun EngineStatusBanner(scanMode: ScanMode, hasGeminiKey: Boolean, onConfigure: () -> Unit) {
    val labelRes =
        when (scanMode) {
            ScanMode.AUTO -> if (hasGeminiKey) R.string.scan_engine_auto_gemini else R.string.scan_engine_auto_ocr
            ScanMode.ON_DEVICE_OCR -> R.string.scan_engine_ocr_only
            ScanMode.GEMINI_VISION ->
                if (hasGeminiKey) R.string.scan_engine_gemini_only else R.string.scan_engine_gemini_missing_key
        }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onConfigure) {
                Text(stringResource(R.string.scan_configure_engine))
            }
        }
    }
}

@Composable
private fun ScanProgressCard(progress: ScanProgress?, totalPhotos: Int, onCancel: () -> Unit) {
    val targetFraction = (progress?.progressFraction ?: 0.02f).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 240),
        label = "scanProgressFraction"
    )
    val displayPercent = progress?.percent ?: 0
    val photoIndex = progress?.currentPhotoIndex ?: 1
    val safeTotalPhotos = (progress?.totalPhotos ?: totalPhotos).coerceAtLeast(1)
    val currentStage = progress?.stage ?: ScanStage.READING_IMAGE

    val recognizeDetail =
        when (currentStage) {
            ScanStage.RUNNING_GEMINI -> stringResource(R.string.scan_step_detail_gemini)
            ScanStage.RUNNING_OCR ->
                stringResource(
                    R.string.scan_step_detail_ocr,
                    progress?.ocrOrientationsCompleted ?: 0,
                    progress?.ocrOrientationsTotal ?: 3
                )
            else -> null
        }

    val catalogDetail =
        if (currentStage == ScanStage.MATCHING_CATALOG && progress != null && progress.totalItemsInPhoto > 0) {
            val activeLabel = progress.activeBookLabel?.takeIf { it.isNotBlank() }
            val matched = progress.matchedItemsInPhoto.coerceAtMost(progress.totalItemsInPhoto)
            val total = progress.totalItemsInPhoto
            val workers = progress.activeParallelWorkers
            when {
                progress.isRateLimited && workers > 0 ->
                    stringResource(R.string.scan_step_detail_catalog_throttled, matched, total, workers)
                workers > 1 && activeLabel != null ->
                    stringResource(
                        R.string.scan_step_detail_catalog_parallel_book,
                        matched,
                        total,
                        workers,
                        activeLabel
                    )
                workers > 1 ->
                    stringResource(R.string.scan_step_detail_catalog_parallel, matched, total, workers)
                activeLabel != null ->
                    stringResource(R.string.scan_step_detail_catalog_book, matched, total, activeLabel)
                else ->
                    stringResource(R.string.scan_step_detail_catalog_count, matched, total)
            }
        } else {
            null
        }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors =
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.scan_progress_photo, photoIndex, safeTotalPhotos),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.scan_progress_percent, displayPercent),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.scan_cancel_action),
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            LinearProgressIndicator(
                progress = { animatedFraction },
                modifier =
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ScanProgressStepRow(
                    title = stringResource(R.string.scan_step_prepare),
                    detail = null,
                    state = ScanProgressCalculator.stepState(currentStage, 0)
                )
                ScanProgressStepRow(
                    title = stringResource(R.string.scan_step_recognize),
                    detail = recognizeDetail,
                    state = ScanProgressCalculator.stepState(currentStage, 1)
                )
                ScanProgressStepRow(
                    title = stringResource(R.string.scan_step_catalog),
                    detail = catalogDetail,
                    state = ScanProgressCalculator.stepState(currentStage, 2)
                )
                ScanProgressStepRow(
                    title = stringResource(R.string.scan_step_finalize),
                    detail = null,
                    state = ScanProgressCalculator.stepState(currentStage, 3)
                )
            }
        }
    }
}

@Composable
private fun ScanProgressStepRow(title: String, detail: String?, state: ScanStepState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(20.dp),
            contentAlignment = Alignment.Center
        ) {
            when (state) {
                ScanStepState.COMPLETED -> {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                ScanStepState.ACTIVE -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                }
                ScanStepState.PENDING -> {
                    Icon(
                        imageVector = Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (state == ScanStepState.ACTIVE) FontWeight.SemiBold else FontWeight.Normal,
                color =
                when (state) {
                    ScanStepState.ACTIVE -> MaterialTheme.colorScheme.onSurface
                    ScanStepState.COMPLETED -> MaterialTheme.colorScheme.onSurfaceVariant
                    ScanStepState.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanSummaryCard(summary: ScanSummary, onDismiss: () -> Unit) {
    val containerColor =
        if (summary.cancelled) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        }
    val accentColor =
        if (summary.cancelled) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.primary
        }

    val engineText =
        when {
            summary.usedGeminiFallbackToOcr -> stringResource(R.string.scan_summary_engine_fallback)
            summary.usedGemini -> stringResource(R.string.scan_summary_engine_gemini)
            else -> stringResource(R.string.scan_summary_engine_mlkit)
        }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (summary.cancelled) Icons.Outlined.Info else Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text =
                    stringResource(
                        if (summary.cancelled) {
                            R.string.scan_summary_cancelled
                        } else {
                            R.string.scan_summary_completed
                        },
                        summary.finalPercent
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.scan_dismiss_summary),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SummaryMetricChip(
                    text = stringResource(R.string.scan_summary_duration, summary.durationMillis / 1000.0),
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                SummaryMetricChip(
                    text = engineText,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                if (summary.totalFound > 0) {
                    SummaryMetricChip(
                        text =
                        stringResource(
                            R.string.scan_summary_catalog_matched,
                            summary.catalogMatchedCount,
                            summary.totalFound
                        ),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
                if (summary.colorMatchedCount > 0) {
                    SummaryMetricChip(
                        text = stringResource(R.string.scan_summary_color_matched, summary.colorMatchedCount),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
                if (summary.alreadyInLibraryCount > 0) {
                    SummaryMetricChip(
                        text = stringResource(R.string.scan_summary_already_owned, summary.alreadyInLibraryCount),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricChip(text: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetectedCandidateCard(
    candidate: BookCandidate,
    interactive: Boolean = true,
    onToggleSelect: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors =
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = candidate.selected,
                enabled = interactive,
                onCheckedChange = { if (interactive) onToggleSelect() }
            )
            BookCoverThumbnail(
                title = candidate.title,
                coverUrl = candidate.coverUrl,
                width = 44.dp,
                height = 66.dp,
                cornerRadius = 6.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = candidate.author.ifBlank { stringResource(R.string.library_unknown_author) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val sourceRes =
                        when (candidate.source) {
                            RecognitionSource.ML_KIT_OCR -> R.string.scan_source_mlkit
                            RecognitionSource.GEMINI_VISION -> R.string.scan_source_gemini
                            RecognitionSource.ISBN_BARCODE -> R.string.scan_source_isbn
                            RecognitionSource.CATALOG_SEARCH -> R.string.scan_source_catalog
                        }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Text(
                            text = stringResource(sourceRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.scan_confidence_percent, (candidate.confidence * 100).toInt()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if ((candidate.colorMatchScore ?: 0f) >= FuzzyBookMatcher.COLOR_MATCH_BADGE_THRESHOLD) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            Text(
                                text = stringResource(R.string.scan_color_match_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (candidate.alreadyInLibrary) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.scan_already_in_library),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (interactive) {
                Column {
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = stringResource(R.string.action_edit),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.action_remove),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditCandidateDialog(candidate: BookCandidate, onDismiss: () -> Unit, onSave: (BookCandidate) -> Unit) {
    var title by remember { mutableStateOf(candidate.title) }
    var author by remember { mutableStateOf(candidate.author) }
    var yearText by remember { mutableStateOf(candidate.publishedYear?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scan_edit_candidate_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                OutlinedTextField(
                    value = yearText,
                    onValueChange = { yearText = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text(stringResource(R.string.book_form_year_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        candidate.copy(
                            title = title.trim(),
                            author = author.trim(),
                            publishedYear = yearText.toIntOrNull()
                        )
                    )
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

private fun createCameraCaptureUri(context: Context): Uri {
    val capturesDir = File(context.cacheDir, "captures").apply { mkdirs() }
    val imageFile = File(capturesDir, "shelf_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        imageFile
    )
}
