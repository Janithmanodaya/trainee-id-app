package com.traineeid.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.traineeid.app.data.PdfExportResult
import com.traineeid.app.data.TraineeIdRepository
import com.traineeid.app.model.TraineeIdCard
import com.traineeid.app.util.ImageHelper
import com.traineeid.app.util.TraineeIdValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PendingPhotoCapture(
    val sourceFile: File? = null,
    val sourceUri: Uri? = null,
    val fromInAppCamera: Boolean = false
)

data class MainUiState(
    val cards: List<TraineeIdCard> = emptyList(),
    val isCameraOpen: Boolean = false,
    val pendingCapture: PendingPhotoCapture? = null,
    val selectedCard: TraineeIdCard? = null,
    val lastPdfExport: PdfExportResult? = null,
    val isBusy: Boolean = false,
    val busyMessage: String = "",
    val snackbarMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val repository = TraineeIdRepository(appContext)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        refreshCards()
    }

    fun openCamera() {
        _uiState.update { it.copy(isCameraOpen = true) }
    }

    fun closeCamera() {
        _uiState.update { it.copy(isCameraOpen = false) }
    }

    fun onInAppPhotoCaptured(file: File) {
        if (file.exists() && file.length() > 0L) {
            _uiState.update {
                it.copy(
                    isCameraOpen = false,
                    pendingCapture = PendingPhotoCapture(
                        sourceFile = file,
                        fromInAppCamera = true
                    )
                )
            }
        } else {
            file.delete()
            _uiState.update {
                it.copy(
                    isCameraOpen = false,
                    snackbarMessage = "Captured photo was empty. Please try again."
                )
            }
        }
    }

    fun onGalleryImageSelected(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCameraOpen = false,
                    isBusy = true,
                    busyMessage = "Loading selected photo..."
                )
            }
            // Copy URI bytes once into local cache immediately so decoding never fails later
            val localFile = withContext(Dispatchers.IO) {
                ImageHelper.copyUriToTempFile(appContext, uri)
            }
            if (localFile != null) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        pendingCapture = PendingPhotoCapture(
                            sourceFile = localFile,
                            fromInAppCamera = false
                        )
                    )
                }
            } else {
                // Fallback to passing URI directly if copying failed
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        pendingCapture = PendingPhotoCapture(
                            sourceUri = uri,
                            fromInAppCamera = false
                        )
                    )
                }
            }
        }
    }

    fun dismissPendingCapture() {
        val pending = _uiState.value.pendingCapture
        pending?.sourceFile?.delete()
        _uiState.update { it.copy(pendingCapture = null) }
    }

    fun retakePendingCapture() {
        val pending = _uiState.value.pendingCapture
        pending?.sourceFile?.delete()
        _uiState.update { it.copy(pendingCapture = null, isCameraOpen = true) }
    }

    fun confirmIdAndGenerateCard(rawInput: String) {
        val validation = TraineeIdValidator.validate(rawInput)
        if (validation !is TraineeIdValidator.Result.Valid) {
            return
        }
        val idNumber = validation.normalizedId
        val capture = _uiState.value.pendingCapture ?: return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingCapture = null,
                    isBusy = true,
                    busyMessage = "Saving $idNumber.jpg & generating ID card..."
                )
            }
            try {
                val createdCard = withContext(Dispatchers.IO) {
                    repository.savePhotoAndGenerateCard(
                        idNumber = idNumber,
                        sourceFile = capture.sourceFile,
                        sourceUri = capture.sourceUri
                    )
                }
                capture.sourceFile?.delete()

                val updatedCards = withContext(Dispatchers.IO) { repository.loadAllCards() }
                _uiState.update {
                    it.copy(
                        cards = updatedCards,
                        selectedCard = createdCard,
                        isBusy = false,
                        busyMessage = "",
                        snackbarMessage = "Saved $idNumber.jpg and generated ID card"
                    )
                }
            } catch (e: Exception) {
                capture.sourceFile?.delete()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        snackbarMessage = "Failed to generate ID card: ${e.message ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun selectCardForPreview(card: TraineeIdCard?) {
        _uiState.update { it.copy(selectedCard = card) }
    }

    fun deleteCard(card: TraineeIdCard) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.deleteCard(card)
            }
            val updatedCards = withContext(Dispatchers.IO) { repository.loadAllCards() }
            _uiState.update {
                it.copy(
                    cards = updatedCards,
                    selectedCard = if (it.selectedCard?.idNumber == card.idNumber) null else it.selectedCard,
                    snackbarMessage = "Deleted ${card.idNumber}"
                )
            }
        }
    }

    fun exportAllCardsToA4Pdf() {
        val currentCards = _uiState.value.cards
        if (currentCards.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = "Create at least one ID card before exporting to PDF.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = "Generating A4 PDF with ${currentCards.size} ID card(s)..."
                )
            }
            try {
                val result = withContext(Dispatchers.IO) {
                    repository.exportAllToA4Pdf(currentCards)
                }
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        lastPdfExport = result
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = "",
                        snackbarMessage = "Failed to export PDF: ${e.message ?: "Unknown error"}"
                    )
                }
            }
        }
    }

    fun dismissPdfExportDialog() {
        _uiState.update { it.copy(lastPdfExport = null) }
    }

    fun consumeSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun refreshCards() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { repository.loadAllCards() }
            _uiState.update { it.copy(cards = loaded) }
        }
    }
}
