package com.example.presentation.mergesplit

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.domain.model.PdfDocumentInfo
import com.example.domain.model.ToolkitPdfResult
import com.example.domain.repository.InspectionOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class MergeSplitTab(val label: String) {
    MERGE("Merge PDFs"),
    SPLIT("Split PDF")
}

enum class SplitMode(val label: String) {
    EXTRACT_RANGE("Extract Pages"),
    SPLIT_ALL("Split Every Page")
}

data class MergeSplitUiState(
    val activeTab: MergeSplitTab = MergeSplitTab.MERGE,
    val mergeList: List<PdfDocumentInfo> = emptyList(),
    val splitDocument: PdfDocumentInfo? = null,
    val splitMode: SplitMode = SplitMode.EXTRACT_RANGE,
    val pageRangeInput: String = "1",
    val isBusy: Boolean = false,
    val progress: Float = 0f,
    val outputResult: ToolkitPdfResult? = null,
    val splitAllUris: List<Uri> = emptyList(),
    val errorMessage: String? = null
)

sealed class MergeSplitEvent {
    data class ShowMessage(val message: String) : MergeSplitEvent()
    data class OpenInViewer(val filePath: String, val title: String) : MergeSplitEvent()
}

class MergeSplitViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(MergeSplitUiState())
    val uiState: StateFlow<MergeSplitUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<MergeSplitEvent>()
    val events: SharedFlow<MergeSplitEvent> = _events.asSharedFlow()

    fun selectTab(tab: MergeSplitTab) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(activeTab = tab, outputResult = null, splitAllUris = emptyList(), errorMessage = null) }
    }

    fun addMergePdfs(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, outputResult = null) }
            val existing = _uiState.value.mergeList.map { it.uriString }.toSet()
            val added = mutableListOf<PdfDocumentInfo>()
            var lastError: String? = null

            for (uri in uris) {
                if (uri.toString() in existing) continue
                when (val outcome = container.inspectPdfUseCase(uri)) {
                    is InspectionOutcome.Success -> added.add(outcome.info)
                    is InspectionOutcome.Error -> lastError = outcome.error.userMessage
                }
            }
            _uiState.update { state ->
                state.copy(
                    mergeList = state.mergeList + added,
                    isBusy = false,
                    errorMessage = lastError
                )
            }
        }
    }

    fun moveMergeItemUp(index: Int) {
        if (index <= 0) return
        _uiState.update { state ->
            val list = state.mergeList.toMutableList()
            val item = list.removeAt(index)
            list.add(index - 1, item)
            state.copy(mergeList = list, outputResult = null)
        }
    }

    fun moveMergeItemDown(index: Int) {
        val list = _uiState.value.mergeList
        if (index < 0 || index >= list.lastIndex) return
        _uiState.update { state ->
            val mutable = state.mergeList.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(index + 1, item)
            state.copy(mergeList = mutable, outputResult = null)
        }
    }

    fun removeMergeItem(uriString: String) {
        _uiState.update { state ->
            state.copy(mergeList = state.mergeList.filterNot { it.uriString == uriString }, outputResult = null)
        }
    }

    fun mergeNow() {
        val docs = _uiState.value.mergeList
        if (docs.size < 2) {
            _uiState.update { it.copy(errorMessage = "Add at least 2 PDFs to merge.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progress = 0.1f, errorMessage = null, outputResult = null) }
            val result = container.toolkitEngine.mergePdfs(docs) { p ->
                _uiState.update { it.copy(progress = p) }
            }
            result.onSuccess { res ->
                _uiState.update { it.copy(isBusy = false, progress = 1f, outputResult = res) }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorMessage = err.message ?: "Merge failed.") }
            }
        }
    }

    fun selectSplitPdf(uri: Uri) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, outputResult = null) }
            when (val outcome = container.inspectPdfUseCase(uri)) {
                is InspectionOutcome.Success -> {
                    val defaultRange = if (outcome.info.pageCount > 1) "1-${outcome.info.pageCount.coerceAtMost(2)}" else "1"
                    _uiState.update {
                        it.copy(
                            splitDocument = outcome.info,
                            pageRangeInput = defaultRange,
                            isBusy = false
                        )
                    }
                }
                is InspectionOutcome.Error -> {
                    _uiState.update { it.copy(isBusy = false, errorMessage = outcome.error.userMessage) }
                }
            }
        }
    }

    fun selectSplitMode(mode: SplitMode) {
        _uiState.update { it.copy(splitMode = mode, errorMessage = null, outputResult = null) }
    }

    fun updatePageRangeInput(value: String) {
        _uiState.update { it.copy(pageRangeInput = value, errorMessage = null) }
    }

    fun extractSelectedPages() {
        val doc = _uiState.value.splitDocument ?: run {
            _uiState.update { it.copy(errorMessage = "Select a PDF first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progress = 0.1f, errorMessage = null, outputResult = null) }
            val result = container.toolkitEngine.extractPages(doc, _uiState.value.pageRangeInput) { p ->
                _uiState.update { it.copy(progress = p) }
            }
            result.onSuccess { res ->
                _uiState.update { it.copy(isBusy = false, progress = 1f, outputResult = res) }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorMessage = err.message ?: "Split failed.") }
            }
        }
    }

    fun splitAllPagesToFolder(treeUri: Uri) {
        val doc = _uiState.value.splitDocument ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, progress = 0.1f, splitAllUris = emptyList(), errorMessage = null) }
            try {
                val res = container.toolkitEngine.splitAllPagesToFolder(doc, treeUri) { current, total ->
                    _uiState.update { it.copy(progress = current.toFloat() / total.coerceAtLeast(1).toFloat()) }
                }
                res.onSuccess { uris ->
                    _uiState.update { it.copy(isBusy = false, splitAllUris = uris) }
                    _events.emit(MergeSplitEvent.ShowMessage("Saved ${uris.size} individual page PDFs to folder."))
                }.onFailure { err ->
                    _uiState.update { it.copy(isBusy = false, errorMessage = err.message ?: "Split failed.") }
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun saveOutputToUri(destinationUri: Uri) {
        val res = _uiState.value.outputResult ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            try {
                withContext(Dispatchers.IO) {
                    container.storageManager.copyFileToUri(File(res.tempFilePath), destinationUri)
                    container.storageManager.verifyUriReadable(destinationUri)
                }
                _uiState.update { it.copy(isBusy = false) }
                _events.emit(MergeSplitEvent.ShowMessage("Saved ${res.suggestedName}"))
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, errorMessage = e.message ?: "Could not save PDF.") }
            }
        }
    }

    fun viewOutputInApp() {
        val res = _uiState.value.outputResult ?: return
        viewModelScope.launch {
            _events.emit(MergeSplitEvent.OpenInViewer(res.tempFilePath, res.suggestedName))
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MergeSplitViewModel(container) as T
        }
    }
}
