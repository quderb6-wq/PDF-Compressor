package com.example.presentation.batch

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.domain.model.AutoSaveSettings
import com.example.domain.model.CompressionConfig
import com.example.domain.model.CompressionPreset
import com.example.domain.model.CompressionResult
import com.example.domain.model.FileSizeUnit
import com.example.domain.model.PdfDocumentInfo
import com.example.domain.repository.CompressionOutcome
import com.example.domain.repository.InspectionOutcome
import com.example.domain.repository.SaveOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BatchItemStatus {
    READY,
    COMPRESSING,
    DONE,
    SAVED,
    FAILED
}

data class BatchItem(
    val uriString: String,
    val info: PdfDocumentInfo? = null,
    val displayName: String,
    val status: BatchItemStatus = BatchItemStatus.READY,
    val result: CompressionResult? = null,
    val error: String? = null
)

data class BatchUiState(
    val items: List<BatchItem> = emptyList(),
    val isInspecting: Boolean = false,
    val selectedPreset: CompressionPreset = CompressionPreset.RECOMMENDED,
    val targetSizeInput: String = "500",
    val targetSizeUnit: FileSizeUnit = FileSizeUnit.KB,
    val isCompressing: Boolean = false,
    val currentIndex: Int = 0,
    val isSavingAll: Boolean = false,
    val autoSaveSettings: AutoSaveSettings = AutoSaveSettings(),
    val errorMessage: String? = null
)

sealed class BatchEvent {
    data class ShowMessage(val message: String) : BatchEvent()
    data class NavigateToResult(val resultId: String) : BatchEvent()
}

class BatchViewModel(
    private val initialUris: List<String>,
    private val container: AppContainer
) : ViewModel() {

    private val _localState = MutableStateFlow(BatchUiState())
    private val _events = MutableSharedFlow<BatchEvent>()
    val events: SharedFlow<BatchEvent> = _events.asSharedFlow()

    private var batchJob: Job? = null

    val uiState: StateFlow<BatchUiState> = combine(
        _localState,
        container.settingsRepository.autoSaveSettings
    ) { state, autoSave ->
        state.copy(autoSaveSettings = autoSave)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BatchUiState()
    )

    init {
        if (initialUris.isNotEmpty()) {
            addPdfs(initialUris.map { Uri.parse(it) })
        }
    }

    fun addPdfs(uris: List<Uri>) {
        if (uris.isEmpty() || _localState.value.isCompressing) return
        viewModelScope.launch {
            _localState.update { it.copy(isInspecting = true, errorMessage = null) }
            val existingUris = _localState.value.items.map { it.uriString }.toSet()
            val added = mutableListOf<BatchItem>()

            for (uri in uris) {
                val uriStr = uri.toString()
                if (uriStr in existingUris) continue
                when (val outcome = container.inspectPdfUseCase(uri)) {
                    is InspectionOutcome.Success -> {
                        added.add(
                            BatchItem(
                                uriString = uriStr,
                                info = outcome.info,
                                displayName = outcome.info.displayName,
                                status = BatchItemStatus.READY
                            )
                        )
                    }
                    is InspectionOutcome.Error -> {
                        val (name, _) = container.storageManager.queryDisplayNameAndSize(uri)
                        added.add(
                            BatchItem(
                                uriString = uriStr,
                                info = null,
                                displayName = name,
                                status = BatchItemStatus.FAILED,
                                error = outcome.error.userMessage
                            )
                        )
                    }
                }
            }

            _localState.update { state ->
                state.copy(
                    items = state.items + added,
                    isInspecting = false
                )
            }
        }
    }

    fun removeItem(uriString: String) {
        if (_localState.value.isCompressing) return
        val item = _localState.value.items.firstOrNull { it.uriString == uriString }
        _localState.update { state ->
            state.copy(items = state.items.filterNot { it.uriString == uriString })
        }
        viewModelScope.launch {
            container.pdfCompressionRepository.cleanupTempFile(item?.result?.tempFilePath)
            container.pdfCompressionRepository.cleanupTempFile(item?.result?.originalTempPath)
            container.pdfCompressionRepository.cleanupTempFile(item?.info?.thumbnailPath)
        }
    }

    fun selectPreset(preset: CompressionPreset) {
        if (_localState.value.isCompressing) return
        _localState.update { it.copy(selectedPreset = preset, errorMessage = null) }
    }

    fun updateTargetSizeInput(raw: String) {
        val filtered = raw.filter { it.isDigit() || it == '.' }.take(7)
        _localState.update { it.copy(targetSizeInput = filtered, errorMessage = null) }
    }

    fun updateTargetSizeUnit(unit: FileSizeUnit) {
        _localState.update { it.copy(targetSizeUnit = unit, errorMessage = null) }
    }

    fun startBatchCompression() {
        val current = _localState.value
        if (current.isCompressing || current.isInspecting) return
        val readyIndices = current.items.indices.filter {
            current.items[it].info != null && current.items[it].status != BatchItemStatus.FAILED
        }
        if (readyIndices.isEmpty()) {
            _localState.update { it.copy(errorMessage = "Select at least one valid PDF to compress.") }
            return
        }

        val config = if (current.selectedPreset == CompressionPreset.TARGET_SIZE) {
            val numeric = current.targetSizeInput.toDoubleOrNull()
            if (numeric == null || numeric <= 0.0) {
                _localState.update { it.copy(errorMessage = "Enter a valid target size greater than 0.") }
                return
            }
            val targetBytes = (numeric * current.targetSizeUnit.multiplierBytes).toLong().coerceAtLeast(10L * 1024L)
            CompressionConfig.forPreset(CompressionPreset.TARGET_SIZE, targetBytes)
        } else {
            CompressionConfig.forPreset(current.selectedPreset)
        }

        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            _localState.update { it.copy(isCompressing = true, currentIndex = 0, errorMessage = null) }
            val autoSave = container.settingsRepository.autoSaveSettings.first()

            try {
                readyIndices.forEachIndexed { progressIdx, itemIdx ->
                    val targetItem = _localState.value.items.getOrNull(itemIdx) ?: return@forEachIndexed
                    val info = targetItem.info ?: return@forEachIndexed

                    _localState.update { state ->
                        val mutable = state.items.toMutableList()
                        mutable[itemIdx] = targetItem.copy(status = BatchItemStatus.COMPRESSING, error = null)
                        state.copy(items = mutable, currentIndex = progressIdx + 1)
                    }

                    when (val outcome = container.compressPdfUseCase(info, config) {}) {
                        is CompressionOutcome.Success -> {
                            var result = outcome.result
                            var finalStatus = BatchItemStatus.DONE

                            if (autoSave.enabled && !autoSave.treeUriString.isNullOrBlank() && result.isSmaller) {
                                val saveOut = container.saveCompressedPdfUseCase.autoSaveToFolder(
                                    result,
                                    Uri.parse(autoSave.treeUriString),
                                    result.suggestedOutputName
                                )
                                if (saveOut is SaveOutcome.Success) {
                                    result = result.copy(
                                        savedUriString = saveOut.savedUriString,
                                        savedDisplayName = saveOut.savedFileName,
                                        managedCopyPath = saveOut.managedCopyPath,
                                        historyRecordId = saveOut.historyId
                                    )
                                    finalStatus = BatchItemStatus.SAVED
                                }
                            }
                            container.putActiveResult(result)
                            _localState.update { state ->
                                val mutable = state.items.toMutableList()
                                if (itemIdx < mutable.size) {
                                    mutable[itemIdx] = mutable[itemIdx].copy(
                                        status = finalStatus,
                                        result = result
                                    )
                                }
                                state.copy(items = mutable)
                            }
                        }
                        is CompressionOutcome.Error -> {
                            _localState.update { state ->
                                val mutable = state.items.toMutableList()
                                if (itemIdx < mutable.size) {
                                    mutable[itemIdx] = mutable[itemIdx].copy(
                                        status = BatchItemStatus.FAILED,
                                        error = outcome.error.userMessage
                                    )
                                }
                                state.copy(items = mutable)
                            }
                        }
                    }
                }
                _localState.update { it.copy(isCompressing = false) }
                _events.emit(BatchEvent.ShowMessage("Batch compression finished."))
            } catch (_: CancellationException) {
                _localState.update { state ->
                    val reset = state.items.map { item ->
                        if (item.status == BatchItemStatus.COMPRESSING) item.copy(status = BatchItemStatus.READY) else item
                    }
                    state.copy(items = reset, isCompressing = false)
                }
                _events.emit(BatchEvent.ShowMessage("Batch compression cancelled."))
            }
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
        batchJob = null
    }

    fun saveAllToFolder(treeUri: Uri) {
        val current = _localState.value
        val unsavedIndices = current.items.indices.filter { idx ->
            val r = current.items[idx].result
            r != null && current.items[idx].status == BatchItemStatus.DONE
        }
        if (unsavedIndices.isEmpty()) return

        viewModelScope.launch {
            _localState.update { it.copy(isSavingAll = true) }
            var savedCount = 0
            for (idx in unsavedIndices) {
                val item = _localState.value.items.getOrNull(idx) ?: continue
                val res = item.result ?: continue
                when (
                    val saveOut = container.saveCompressedPdfUseCase.autoSaveToFolder(
                        res,
                        treeUri,
                        res.suggestedOutputName
                    )
                ) {
                    is SaveOutcome.Success -> {
                        savedCount++
                        val updated = res.copy(
                            savedUriString = saveOut.savedUriString,
                            savedDisplayName = saveOut.savedFileName,
                            managedCopyPath = saveOut.managedCopyPath,
                            historyRecordId = saveOut.historyId
                        )
                        container.putActiveResult(updated)
                        _localState.update { state ->
                            val mutable = state.items.toMutableList()
                            if (idx < mutable.size) {
                                mutable[idx] = mutable[idx].copy(status = BatchItemStatus.SAVED, result = updated)
                            }
                            state.copy(items = mutable)
                        }
                    }
                    is SaveOutcome.Error -> {
                        _events.emit(BatchEvent.ShowMessage("Failed saving ${item.displayName}: ${saveOut.error.userMessage}"))
                    }
                }
            }
            _localState.update { it.copy(isSavingAll = false) }
            if (savedCount > 0) {
                _events.emit(BatchEvent.ShowMessage("Saved $savedCount compressed PDFs to folder."))
            }
        }
    }

    fun openResultDetails(resultId: String) {
        viewModelScope.launch {
            _events.emit(BatchEvent.NavigateToResult(resultId))
        }
    }

    class Factory(
        private val initialUris: List<String>,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BatchViewModel(initialUris, container) as T
        }
    }
}
