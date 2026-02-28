package com.veritasai.app.ui.scan.media

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.veritasai.app.data.models.ScanResult
import com.veritasai.app.data.repository.ScanRepository
import kotlinx.coroutines.launch

data class MediaScanUiState(
    val isLoading: Boolean = false,
    val result: ScanResult? = null,
    val errorMessage: String? = null,
    val selectedFileName: String? = null
)

class MediaScanViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val scanRepository = ScanRepository(application)

    var uiState by mutableStateOf(MediaScanUiState())
        private set

    fun analyzeMedia(fileName: String, fileSize: Long, mimeType: String, durationMs: Long = 0, videoUri: Uri? = null) {
        viewModelScope.launch {
            uiState = uiState.copy(
                isLoading = true,
                errorMessage = null,
                selectedFileName = fileName
            )
            val result = scanRepository.analyzeMedia(fileName, fileSize, mimeType, durationMs, videoUri)
            result.fold(
                onSuccess = { uiState = uiState.copy(isLoading = false, result = it) },
                onFailure = { uiState = uiState.copy(isLoading = false, errorMessage = it.message) }
            )
        }
    }

    fun clearResult() {
        uiState = MediaScanUiState()
    }
}
