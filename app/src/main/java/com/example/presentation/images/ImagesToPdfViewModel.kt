package com.example.presentation.images

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.domain.model.ImagePdfPageSize
import com.example.domain.model.ImagePdfQuality
import com.example.domain.model.ToolkitPdfResult
import com.example.utils.FileSizeFormatter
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

data class ImagesToPdfUiState(
    val imageUris: List<String> = emptyList(),
    val pageSize: ImagePdfPageSize = ImagePdfPageSize.A4,
    val quality: ImagePdfQuality = ImagePdfQuality.BALANCED,
    val outputName: String = "images_document.pdf",
    val isGenerating: Boolean = false,
    val currentImageIndex: Int = 0,
    val result: ToolkitPdfResult? = null,
    val errorMessage: String? = null
)

sealed class ImagesToPdfEvent {
    data class ShowMessage(val message: String) : ImagesToPdfEvent()
    data class OpenInViewer(val filePath: String, val title: String) : ImagesToPdfEvent()
}

class ImagesToPdfViewModel(
    private val initialUris: List<String>,
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImagesToPdfUiState(imageUris = initialUris))
    val uiState: StateFlow<ImagesToPdfUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<ImagesToPdfEvent>()
    val events: SharedFlow<ImagesToPdfEvent> = _events.asSharedFlow()

    fun addImages(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.isGenerating) return
        _uiState.update { state ->
            val merged = (state.imageUris + uris.map { it.toString() }).distinct()
            state.copy(imageUris = merged, result = null, errorMessage = null)
        }
    }

    fun moveUp(index: Int) {
        if (index <= 0) return
        _uiState.update { state ->
            val list = state.imageUris.toMutableList()
            val item = list.removeAt(index)
            list.add(index - 1, item)
            state.copy(imageUris = list, result = null)
        }
    }

    fun removeImage(uriString: String) {
        _uiState.update { state ->
            state.copy(imageUris = state.imageUris.filterNot { it == uriString }, result = null)
        }
    }

    fun selectPageSize(size: ImagePdfPageSize) {
        _uiState.update { it.copy(pageSize = size, result = null) }
    }

    fun selectQuality(quality: ImagePdfQuality) {
        _uiState.update { it.copy(quality = quality, result = null) }
    }

    fun updateOutputName(name: String) {
        _uiState.update { it.copy(outputName = name) }
    }

    fun generatePdf() {
        val current = _uiState.value
        if (current.imageUris.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select at least 1 image first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isGenerating = true, currentImageIndex = 0, errorMessage = null, result = null) }
            val name = FileSizeFormatter.ensurePdfExtension(current.outputName)
            val outcome = container.toolkitEngine.imagesToPdf(
                imageUris = current.imageUris.map { Uri.parse(it) },
                pageSize = current.pageSize,
                quality = current.quality,
                outputFileName = name,
                onProgress = { idx, _ ->
                    _uiState.update { it.copy(currentImageIndex = idx) }
                }
            )
            outcome.onSuccess { res ->
                _uiState.update { it.copy(isGenerating = false, result = res) }
            }.onFailure { err ->
                _uiState.update { it.copy(isGenerating = false, errorMessage = err.message ?: "Failed creating PDF.") }
            }
        }
    }

    fun saveToUri(destinationUri: Uri) {
        val res = _uiState.value.result ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isGenerating = true, errorMessage = null) }
            try {
                withContext(Dispatchers.IO) {
                    container.storageManager.copyFileToUri(File(res.tempFilePath), destinationUri)
                    container.storageManager.verifyUriReadable(destinationUri)
                }
                _uiState.update { it.copy(isGenerating = false) }
                _events.emit(ImagesToPdfEvent.ShowMessage("Saved ${res.suggestedName}"))
            } catch (e: Exception) {
                _uiState.update { it.copy(isGenerating = false, errorMessage = e.message ?: "Could not save PDF.") }
            }
        }
    }

    fun viewGeneratedPdf() {
        val res = _uiState.value.result ?: return
        viewModelScope.launch {
            _events.emit(ImagesToPdfEvent.OpenInViewer(res.tempFilePath, res.suggestedName))
        }
    }

    class Factory(
        private val initialUris: List<String>,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ImagesToPdfViewModel(initialUris, container) as T
        }
    }
}
