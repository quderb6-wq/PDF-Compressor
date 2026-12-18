package com.example.presentation.batch

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.CompressionPreset
import com.example.domain.model.FileSizeUnit
import com.example.presentation.theme.LocalSemanticColors
import com.example.utils.FileSizeFormatter
import com.example.utils.ShareAndOpenHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BatchScreen(
    viewModel: BatchViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToResult: (String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val semantic = LocalSemanticColors.current

    val pickMultiplePdfs = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                viewModel.addPdfs(uris)
            }
        }
    )

    val pickSaveFolder = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri ->
            if (treeUri != null) {
                viewModel.saveAllToFolder(treeUri)
            }
        }
    )

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is BatchEvent.ShowMessage -> onShowSnackbar(event.message)
                is BatchEvent.NavigateToResult -> onNavigateToResult(event.resultId)
            }
        }
    }

    val completedItems = uiState.items.mapNotNull { it.result }
    val totalOrig = completedItems.sumOf { it.originalInfo.sizeBytes }
    val totalComp = completedItems.sumOf { it.compressedSizeBytes }
    val hasUnsavedResults = uiState.items.any { it.status == BatchItemStatus.DONE && it.result != null }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Batch Compression", style = MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    OutlinedButton(
                        onClick = { pickMultiplePdfs.launch(arrayOf("application/pdf")) },
                        enabled = !uiState.isCompressing && !uiState.isInspecting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("batch_add_pdfs_button")
                    ) {
                        if (uiState.isInspecting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Reading PDFs...")
                        } else {
                            Icon(Icons.Outlined.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Select Multiple PDFs")
                        }
                    }
                }

                // Preset Selector Card
                item {
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Compression Profile", style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    CompressionPreset.RECOMMENDED,
                                    CompressionPreset.EXTREME,
                                    CompressionPreset.LOW,
                                    CompressionPreset.TARGET_SIZE
                                ).forEach { preset ->
                                    FilterChip(
                                        selected = uiState.selectedPreset == preset,
                                        onClick = { viewModel.selectPreset(preset) },
                                        label = {
                                            Text(
                                                when (preset) {
                                                    CompressionPreset.RECOMMENDED -> "Recommended"
                                                    CompressionPreset.EXTREME -> "Extreme"
                                                    CompressionPreset.LOW -> "Low"
                                                    CompressionPreset.TARGET_SIZE -> "Target Size"
                                                    CompressionPreset.CUSTOM -> "Custom"
                                                }
                                            )
                                        }
                                    )
                                }
                            }

                            if (uiState.selectedPreset == CompressionPreset.TARGET_SIZE) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = uiState.targetSizeInput,
                                        onValueChange = viewModel::updateTargetSizeInput,
                                        label = { Text("Per-file target") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f)
                                    )
                                    SingleChoiceSegmentedButtonRow(modifier = Modifier.width(124.dp)) {
                                        FileSizeUnit.entries.forEachIndexed { idx, unit ->
                                            SegmentedButton(
                                                selected = uiState.targetSizeUnit == unit,
                                                onClick = { viewModel.updateTargetSizeUnit(unit) },
                                                shape = SegmentedButtonDefaults.itemShape(idx, FileSizeUnit.entries.size)
                                            ) {
                                                Text(unit.label, style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (uiState.errorMessage != null) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // Batch Progress Bar
                if (uiState.isCompressing) {
                    item {
                        val readyTotal = uiState.items.count { it.info != null }
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Compressing file ${uiState.currentIndex} of $readyTotal...",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    OutlinedButton(
                                        onClick = viewModel::cancelBatch,
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = {
                                        (uiState.currentIndex.toFloat() / readyTotal.coerceAtLeast(1).toFloat()).coerceIn(0.05f, 1f)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                // Summary Banner once items finish
                if (completedItems.isNotEmpty() && !uiState.isCompressing) {
                    item {
                        val saved = (totalOrig - totalComp).coerceAtLeast(0L)
                        val pct = if (totalOrig > 0L) (saved.toDouble() / totalOrig.toDouble()) * 100.0 else 0.0
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = semantic.successContainer)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Batch Summary • ${completedItems.size} PDFs",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "${FileSizeFormatter.formatBytes(totalOrig)} → ${FileSizeFormatter.formatBytes(totalComp)} (-${FileSizeFormatter.formatCompressionPercentage(pct)})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.success
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (hasUnsavedResults) {
                                        Button(
                                            onClick = { pickSaveFolder.launch(null) },
                                            enabled = !uiState.isSavingAll,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Icon(Icons.Outlined.DriveFileMove, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (uiState.isSavingAll) "Saving..." else "Save All")
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val uris = completedItems.mapNotNull { res ->
                                                ShareAndOpenHelper.prepareShareUri(
                                                    context = context,
                                                    savedUriString = res.savedUriString,
                                                    managedCopyPath = res.managedCopyPath,
                                                    tempFilePath = res.tempFilePath,
                                                    desiredDisplayName = res.savedDisplayName ?: res.suggestedOutputName
                                                )
                                            }
                                            ShareAndOpenHelper.shareMultiplePdfs(
                                                context = context,
                                                uris = uris,
                                                subject = "${completedItems.size} Compressed PDFs"
                                            ).onFailure {
                                                onShowSnackbar(it.message ?: "Unable to share PDFs.")
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("batch_share_all_button")
                                    ) {
                                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Share All")
                                    }
                                }
                            }
                        }
                    }
                }

                if (uiState.items.isEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FolderCopy,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(42.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text("No PDFs in queue", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Pick multiple PDFs to compress them sequentially on-device.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(uiState.items, key = { it.uriString }) { item ->
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            onClick = { item.result?.let { viewModel.openResultDetails(it.id) } }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = when {
                                        item.error != null -> item.error
                                        item.result != null -> {
                                            val r = item.result
                                            val tag = if (item.status == BatchItemStatus.SAVED) "Saved" else "Ready"
                                            "${FileSizeFormatter.formatBytes(r.originalInfo.sizeBytes)} → ${FileSizeFormatter.formatBytes(r.compressedSizeBytes)} • $tag"
                                        }
                                        item.info != null -> "${FileSizeFormatter.formatBytes(item.info.sizeBytes)} • ${item.info.pageCount} pages"
                                        else -> "Pending"
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (item.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                when (item.status) {
                                    BatchItemStatus.COMPRESSING -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                    BatchItemStatus.DONE, BatchItemStatus.SAVED -> Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Done",
                                        tint = semantic.success
                                    )
                                    BatchItemStatus.FAILED -> Icon(
                                        Icons.Rounded.ErrorOutline,
                                        contentDescription = "Failed",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                    BatchItemStatus.READY -> {}
                                }

                                if ((item.status == BatchItemStatus.DONE || item.status == BatchItemStatus.SAVED) && item.result != null) {
                                    IconButton(
                                        onClick = {
                                            val res = item.result
                                            val name = res.savedDisplayName ?: res.suggestedOutputName
                                            val shareUri = ShareAndOpenHelper.prepareShareUri(
                                                context = context,
                                                savedUriString = res.savedUriString,
                                                managedCopyPath = res.managedCopyPath,
                                                tempFilePath = res.tempFilePath,
                                                desiredDisplayName = name
                                            )
                                            if (shareUri != null) {
                                                ShareAndOpenHelper.sharePdf(context, shareUri, name).onFailure {
                                                    onShowSnackbar(it.message ?: "Unable to share PDF.")
                                                }
                                            }
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Outlined.Share, contentDescription = "Share ${item.displayName}")
                                    }
                                }

                                IconButton(
                                    onClick = { viewModel.removeItem(item.uriString) },
                                    enabled = !uiState.isCompressing,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove PDF")
                                }
                            }
                        }
                    }

                    item {
                        Button(
                            onClick = viewModel::startBatchCompression,
                            enabled = !uiState.isCompressing && !uiState.isInspecting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = semantic.accentCoral,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("batch_compress_button")
                        ) {
                            Icon(Icons.Outlined.Compress, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Compress All (${uiState.items.count { it.info != null }})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
