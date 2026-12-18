package com.example.presentation.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.CompressionPreset
import com.example.presentation.components.AppLogoBadge
import com.example.presentation.components.CompressionModeCard
import com.example.presentation.components.CompressionProgressDialog
import com.example.presentation.components.FolderTileCard
import com.example.presentation.components.PdfThumbnailPreview
import com.example.presentation.components.RecentHistoryCard
import com.example.presentation.theme.LocalSemanticColors
import com.example.utils.FileSizeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenBatch: () -> Unit,
    onOpenMergeSplit: () -> Unit,
    onOpenImagesToPdf: () -> Unit,
    onNavigateToResult: (String) -> Unit,
    onOpenHistoryItem: (uriString: String?, filePath: String?) -> Unit,
    onShareHistoryItem: (uriString: String?, filePath: String?, name: String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val semantic = LocalSemanticColors.current

    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.onPdfSelected(uri)
            }
        }
    )

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is HomeEvent.NavigateToResult -> onNavigateToResult(event.resultId)
                is HomeEvent.ShowMessage -> onShowSnackbar(event.message)
            }
        }
    }

    if (uiState.isCompressing && uiState.compressionProgress != null) {
        CompressionProgressDialog(
            progress = uiState.compressionProgress!!,
            fileName = uiState.selectedPdf?.displayName ?: "Document.pdf",
            onCancel = viewModel::cancelCompression
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppLogoBadge()
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            actions = {
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("theme_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = if (isDarkTheme) "Switch to light mode" else "Switch to dark mode"
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_icon_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Open settings"
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("home_lazy_column"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Minimalist Quick Select Card
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Offline • Private",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Text(
                                text = "Shrink PDFs cleanly without losing readability",
                                style = MaterialTheme.typography.titleLarge
                            )

                            Button(
                                onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                enabled = !uiState.isInspecting && !uiState.isCompressing,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("select_pdf_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (uiState.isInspecting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Inspecting PDF...")
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.UploadFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (uiState.selectedPdf == null) {
                                            stringResource(R.string.select_pdf)
                                        } else {
                                            stringResource(R.string.change_pdf)
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                            }
                        }
                    }
                }

                // Error Banner
                item {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.errorMessage != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = "Error",
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = uiState.errorMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = viewModel::dismissError,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Dismiss error"
                                    )
                                }
                            }
                        }
                    }
                }

                // Selected PDF Workspace (only expands cleanly when a PDF is chosen)
                item {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.selectedPdf != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        uiState.selectedPdf?.let { pdf ->
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("selected_pdf_card"),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        PdfThumbnailPreview(thumbnailPath = pdf.thumbnailPath)
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pdf.displayName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant
                                                ) {
                                                    Text(
                                                        text = FileSizeFormatter.formatBytes(pdf.sizeBytes),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant
                                                ) {
                                                    Text(
                                                        text = "${pdf.pageCount}p • ${pdf.embeddedImageCount} img",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                        IconButton(
                                            onClick = viewModel::clearSelectedPdf,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("clear_pdf_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = stringResource(R.string.clear_selection)
                                            )
                                        }
                                    }
                                }

                                // Compression Modes
                                CompressionPreset.entries.forEach { preset ->
                                    CompressionModeCard(
                                        preset = preset,
                                        selected = uiState.compressionConfig.preset == preset,
                                        config = uiState.compressionConfig,
                                        targetSizeInput = uiState.targetSizeInput,
                                        targetSizeUnit = uiState.targetSizeUnit,
                                        onSelect = { viewModel.selectPreset(preset) },
                                        onTargetSizeInputChange = viewModel::updateTargetSizeInput,
                                        onTargetSizeUnitChange = viewModel::updateTargetSizeUnit,
                                        onQualityChange = viewModel::updateCustomQuality,
                                        onResolutionChange = viewModel::updateCustomResolution,
                                        onLevelChange = viewModel::updateCustomLevel,
                                        onOptimizeColorChange = viewModel::updateOptimizeColor,
                                        onGrayscaleChange = viewModel::updateGrayscale
                                    )
                                }

                                Button(
                                    onClick = viewModel::startCompression,
                                    enabled = !uiState.isInspecting && !uiState.isCompressing,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = semantic.accentCoral,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("compress_pdf_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Compress,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(R.string.compress_now),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Minimalist Side-by-Side Folder Grid
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Workspace Folders",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FolderTileCard(
                                title = stringResource(R.string.folder_compress),
                                subtitle = "Presets & target KB",
                                icon = Icons.Outlined.Compress,
                                accentColor = semantic.accentCoral,
                                badgeText = if (uiState.selectedPdf != null) "Ready" else null,
                                onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                testTag = "folder_compress",
                                modifier = Modifier.weight(1f)
                            )
                            FolderTileCard(
                                title = stringResource(R.string.folder_batch),
                                subtitle = "Multiple PDFs",
                                icon = Icons.Outlined.FolderCopy,
                                accentColor = MaterialTheme.colorScheme.primary,
                                onClick = onOpenBatch,
                                testTag = "folder_batch",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FolderTileCard(
                                title = stringResource(R.string.folder_merge_split),
                                subtitle = "Combine or extract",
                                icon = Icons.Outlined.ContentCut,
                                accentColor = Color(0xFF0284C7),
                                onClick = onOpenMergeSplit,
                                testTag = "folder_merge_split",
                                modifier = Modifier.weight(1f)
                            )
                            FolderTileCard(
                                title = stringResource(R.string.folder_images_to_pdf),
                                subtitle = "Photos to PDF",
                                icon = Icons.Outlined.Collections,
                                accentColor = semantic.success,
                                onClick = onOpenImagesToPdf,
                                testTag = "folder_images_to_pdf",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Compact Recent Compressed Files
                if (uiState.recentHistory.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.recent_compressed_pdfs),
                                style = MaterialTheme.typography.titleMedium
                            )
                            TextButton(
                                onClick = onOpenHistory,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("view_all_history_button")
                            ) {
                                Text(stringResource(R.string.view_all_history))
                            }
                        }
                    }

                    items(uiState.recentHistory, key = { it.id }) { item ->
                        RecentHistoryCard(
                            item = item,
                            onOpen = { onOpenHistoryItem(item.exportedUriString, item.managedFilePath) },
                            onShare = {
                                onShareHistoryItem(item.exportedUriString, item.managedFilePath, item.compressedFileName)
                            }
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(10.dp)) }
            }
        }
    }
}
