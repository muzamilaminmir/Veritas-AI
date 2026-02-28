package com.veritasai.app.ui.scan.sms

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.veritasai.app.data.models.ScanResult
import com.veritasai.app.data.repository.ScanRepository
import kotlinx.coroutines.launch

data class SmsScanUiState(
    val isLoading: Boolean = false,
    val result: ScanResult? = null,
    val errorMessage: String? = null
)

class SmsScanViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val scanRepository = ScanRepository(application)

    var uiState by mutableStateOf(SmsScanUiState())
        private set

    fun analyzeSms(message: String, sender: String = "") {
        if (message.isBlank()) {
            uiState = uiState.copy(errorMessage = "Please enter an SMS message to analyze")
            return
        }
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            val result = scanRepository.analyzeSms(message, sender)
            result.fold(
                onSuccess = { uiState = uiState.copy(isLoading = false, result = it) },
                onFailure = { uiState = uiState.copy(isLoading = false, errorMessage = it.message) }
            )
        }
    }

    fun clearResult() {
        uiState = SmsScanUiState()
    }
}
