package com.shelfie.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shelfie.app.BuildConfig
import com.shelfie.app.R
import com.shelfie.app.domain.model.AppLanguage
import com.shelfie.app.domain.model.ScanMode
import kotlinx.coroutines.launch

private const val GEMINI_API_KEY_URL = "https://aistudio.google.com/apikey"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var apiKeyInput by remember { mutableStateOf(prefs.geminiApiKey) }
    var modelInput by remember { mutableStateOf(prefs.geminiModel) }
    var shelfInput by remember { mutableStateOf(prefs.defaultShelfLabel) }
    var showApiKey by remember { mutableStateOf(false) }

    LaunchedEffect(prefs.geminiApiKey, prefs.geminiModel) {
        apiKeyInput = prefs.geminiApiKey
        modelInput = prefs.geminiModel
    }

    LaunchedEffect(prefs.defaultShelfLabel) {
        shelfInput = prefs.defaultShelfLabel
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_language),
                    subtitle = stringResource(R.string.settings_language_description)
                ) {
                    RadioOptionRow(
                        selected = prefs.language == AppLanguage.SYSTEM,
                        label = stringResource(R.string.settings_language_system),
                        onClick = { viewModel.selectLanguage(AppLanguage.SYSTEM) }
                    )
                    RadioOptionRow(
                        selected = prefs.language == AppLanguage.TURKISH,
                        label = stringResource(R.string.settings_language_turkish),
                        onClick = { viewModel.selectLanguage(AppLanguage.TURKISH) }
                    )
                    RadioOptionRow(
                        selected = prefs.language == AppLanguage.ENGLISH,
                        label = stringResource(R.string.settings_language_english),
                        onClick = { viewModel.selectLanguage(AppLanguage.ENGLISH) }
                    )
                }
            }

            item {
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_scanner)
                ) {
                    RadioOptionRow(
                        selected = prefs.scanMode == ScanMode.AUTO,
                        label = stringResource(R.string.settings_scan_mode_auto),
                        description = stringResource(R.string.settings_scan_mode_auto_desc),
                        onClick = { viewModel.selectScanMode(ScanMode.AUTO) }
                    )
                    RadioOptionRow(
                        selected = prefs.scanMode == ScanMode.ON_DEVICE_OCR,
                        label = stringResource(R.string.settings_scan_mode_ocr),
                        description = stringResource(R.string.settings_scan_mode_ocr_desc),
                        onClick = { viewModel.selectScanMode(ScanMode.ON_DEVICE_OCR) }
                    )
                    RadioOptionRow(
                        selected = prefs.scanMode == ScanMode.GEMINI_VISION,
                        label = stringResource(R.string.settings_scan_mode_gemini),
                        description = stringResource(R.string.settings_scan_mode_gemini_desc),
                        onClick = { viewModel.selectScanMode(ScanMode.GEMINI_VISION) }
                    )
                }
            }

            item {
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_gemini),
                    subtitle = stringResource(R.string.settings_gemini_description)
                ) {
                    GeminiApiKeyGuideBox(
                        onOpenAiStudio = {
                            runCatching { uriHandler.openUri(GEMINI_API_KEY_URL) }.onFailure {
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.settings_gemini_open_browser_error)
                                    )
                                }
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(stringResource(R.string.settings_gemini_key_label)) },
                        singleLine = true,
                        visualTransformation =
                        if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector =
                                    if (showApiKey) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = modelInput,
                        onValueChange = { modelInput = it },
                        label = { Text(stringResource(R.string.settings_gemini_model_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                viewModel.saveGeminiConfig(apiKeyInput, modelInput)
                                scope.launch {
                                    snackbarHostState.showSnackbar(context.getString(R.string.settings_gemini_saved))
                                }
                            }
                        ) {
                            Text(
                                text = stringResource(R.string.action_save),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (apiKeyInput.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    apiKeyInput = ""
                                    viewModel.saveGeminiConfig("", modelInput)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.settings_gemini_saved)
                                        )
                                    }
                                }
                            ) {
                                Text(
                                    text = stringResource(R.string.action_clear),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_library)
                ) {
                    OutlinedTextField(
                        value = shelfInput,
                        onValueChange = { shelfInput = it },
                        label = { Text(stringResource(R.string.settings_default_shelf_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            viewModel.saveDefaultShelfLabel(shelfInput)
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.settings_default_shelf_saved)
                                )
                            }
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.action_save),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            item {
                SettingsSectionCard(
                    title = stringResource(R.string.settings_section_about)
                ) {
                    Text(
                        text = stringResource(R.string.settings_version_format, BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_catalog_attribution),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun GeminiApiKeyGuideBox(onOpenAiStudio: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.settings_gemini_how_to_title),
                    style = MaterialTheme.typography.titleSmall
                )
            }
            Text(
                text = stringResource(R.string.settings_gemini_how_to_steps),
                style = MaterialTheme.typography.bodySmall
            )
            FilledTonalButton(
                onClick = onOpenAiStudio,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.settings_gemini_get_key_cta))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors =
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun RadioOptionRow(selected: Boolean, label: String, description: String? = null, onClick: () -> Unit) {
    val hasDescription = !description.isNullOrBlank()
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton
            )
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = if (hasDescription) Alignment.Top else Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            modifier = if (hasDescription) Modifier.padding(top = 2.dp) else Modifier
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge
            )
            if (hasDescription) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = description.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
