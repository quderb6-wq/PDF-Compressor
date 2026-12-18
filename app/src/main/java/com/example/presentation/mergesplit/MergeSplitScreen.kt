package com.example.presentation.mergesplit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Merge
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.presentation.theme.LocalSemanticColors
import com.example.utils.FileSizeFormatter
import com.example.utils.ShareAndOpenHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeSplitScreen(
    viewModel: MergeSplitViewModel,
    onNavigateBack: () -> Unit,
    onOpenInViewer: (filePath: String, title: String) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val semantic = LocalSemanticColors.current

    val pickMergePdfs = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris -> if (uris.isNotEmpty()) viewModel.addMergePdfs(uris) }
    )

    val pickSplitPdf = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> if (uri != null) viewModel.selectSplitPdf(uri) }
    )

    val saveSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = { uri -> if (uri != null) viewModel.saveOutputToUri(uri) }
    )

    val splitAllFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri -> if (treeUri != null) viewModel.splitAllPagesToFolder(treeUri) }
    )

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is MergeSplitEvent.ShowMessage -> onShowSnackbar(event.message)
                is MergeSplitEvent.OpenInViewer -> onOpenInViewer(event.filePath, event.title)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Merge & Split", style = MaterialTheme.typography.titleLarge) },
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
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        MergeSplitTab.entries.forEachIndexed { idx, tab ->
                            SegmentedButton(
                                selected = uiState.activeTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                shape = SegmentedButtonDefaults.itemShape(idx, MergeSplitTab.entries.size),
                                modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
                            ) {
                                Text(tab.label)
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

                if (uiState.isBusy) {
                    item {
                        LinearProgressIndicator(
                            progress = { uiState.progress.coerceIn(0.1f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (uiState.activeTab == MergeSplitTab.MERGE) {
                    item {
                        OutlinedButton(
                            onClick = { pickMergePdfs.launch(arrayOf("application/pdf")) },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("merge_add_pdfs_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Add PDFs to Merge")
                        }
                    }

                    itemsIndexed(uiState.mergeList, key = { _, item -> item.uriString }) { index, doc ->
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${index + 1}.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = doc.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${doc.pageCount} pages • ${FileSizeFormatter.formatBytes(doc.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.moveMergeItemUp(index) },
                                    enabled = index > 0 && !uiState.isBusy,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up")
                                }
                                IconButton(
                                    onClick = { viewModel.moveMergeItemDown(index) },
                                    enabled = index < uiState.mergeList.lastIndex && !uiState.isBusy,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down")
                                }
                                IconButton(
                                    onClick = { viewModel.removeMergeItem(doc.uriString) },
                                    enabled = !uiState.isBusy,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove")
                                }
                            }
                        }
                    }

                    if (uiState.mergeList.size >= 2) {
                        item {
                            Button(
                                onClick = viewModel::mergeNow,
                                enabled = !uiState.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("merge_execute_button")
                            ) {
                                Icon(Icons.Outlined.Merge, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Merge ${uiState.mergeList.size} PDFs")
                            }
                        }
                    }
                } else {
                    // SPLIT TAB
                    item {
                        OutlinedButton(
                            onClick = { pickSplitPdf.launch(arrayOf("application/pdf")) },
                            enabled = !uiState.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("split_pick_pdf_button")
                        ) {
                            Icon(Icons.Outlined.ContentCut, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(uiState.splitDocument?.displayName ?: "Select PDF to Split")
                        }
                    }

                    uiState.splitDocument?.let { doc ->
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
                                    Text(
                                        text = "${doc.pageCount} total pages • ${FileSizeFormatter.formatBytes(doc.sizeBytes)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SplitMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = uiState.splitMode == mode,
                                                onClick = { viewModel.selectSplitMode(mode) },
                                                label = { Text(mode.label) }
                                            )
                                        }
                                    }

                                    if (uiState.splitMode == SplitMode.EXTRACT_RANGE) {
                                        OutlinedTextField(
                                            value = uiState.pageRangeInput,
                                            onValueChange = viewModel::updatePageRangeInput,
                                            label = { Text("Pages (e.g. 1-3, 5)") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("split_range_input")
                                        )
                                        Button(
                                            onClick = viewModel::extractSelectedPages,
                                            enabled = !uiState.isBusy,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp)
                                                .testTag("split_extract_button")
                                        ) {
                                            Text("Extract Pages")
                                        }
                                    } else {
                                        Text(
                                            text = "Choose a destination folder to save each of the ${doc.pageCount} pages as its own PDF.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = { splitAllFolderLauncher.launch(null) },
                                            enabled = !uiState.isBusy,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp)
                                        ) {
                                            Icon(Icons.Outlined.DriveFileMove, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("Choose Folder & Split All")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Output Result Card
                uiState.outputResult?.let { output ->
                    item {
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = semantic.successContainer)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = semantic.success)
                                    Column {
                                        Text(output.suggestedName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            text = "${output.pageCount} pages • ${FileSizeFormatter.formatBytes(output.sizeBytes)}",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { saveSafLauncher.launch(output.suggestedName) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Save")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val shareUri = ShareAndOpenHelper.prepareShareUri(
                                                context = context,
                                                tempFilePath = output.tempFilePath,
                                                desiredDisplayName = output.suggestedName
                                            )
                                            if (shareUri != null) {
                                                ShareAndOpenHelper.sharePdf(context, shareUri, output.suggestedName).onFailure {
                                                    onShowSnackbar(it.message ?: "Unable to share PDF.")
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("mergesplit_share_button")
                                    ) {
                                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Share")
                                    }
                                }
                            }
                        }
                    }
                }

                if (uiState.splitAllUris.isNotEmpty()) {
                    item {
                        Card(
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = semantic.successContainer)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = semantic.success)
                                    Text(
                                        text = "Saved ${uiState.splitAllUris.size} split page PDFs",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        ShareAndOpenHelper.shareMultiplePdfs(
                                            context = context,
                                            uris = uiState.splitAllUris,
                                            subject = "Split PDF Pages (${uiState.splitAllUris.size})"
                                        ).onFailure {
                                            onShowSnackbar(it.message ?: "Unable to share split PDFs.")
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("split_all_share_button")
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share All Split Pages")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
