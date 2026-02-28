package com.veritasai.app.ui.scan.image

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.veritasai.app.data.models.ScanResult
import com.veritasai.app.data.repository.ScanRepository
import kotlinx.coroutines.launch

data class ImageScanUiState(
    val isLoading: Boolean = false,
    val result: ScanResult? = null,
    val errorMessage: String? = null,
    val selectedImageName: String? = null
)

class ImageScanViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val scanRepository = ScanRepository(application)

    var uiState by mutableStateOf(ImageScanUiState())
        private set

    fun analyzeImage(fileName: String, fileSize: Long, mimeType: String, imageBytes: ByteArray? = null) {
        viewModelScope.launch {
            uiState = uiState.copy(
                isLoading = true,
                errorMessage = null,
                selectedImageName = fileName
            )
            val result = scanRepository.analyzeImage(fileName, fileSize, mimeType, imageBytes)
            result.fold(
                onSuccess = { uiState = uiState.copy(isLoading = false, result = it) },
                onFailure = { uiState = uiState.copy(isLoading = false, errorMessage = it.message) }
            )
        }
    }

    fun clearResult() {
        uiState = ImageScanUiState()
    }
}
