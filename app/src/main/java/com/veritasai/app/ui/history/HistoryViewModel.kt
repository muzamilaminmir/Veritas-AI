package com.veritasai.app.ui.history

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.veritasai.app.data.models.ScanResult
import com.veritasai.app.data.repository.ScanRepository
import kotlinx.coroutines.launch

data class HistoryUiState(
    val isLoading: Boolean = false,
    val scans: List<ScanResult> = emptyList(),
    val errorMessage: String? = null
)

class HistoryViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val scanRepository = ScanRepository(application)

    var uiState by mutableStateOf(HistoryUiState())
        private set

    init {
        loadHistory()
    }

    fun loadHistory() {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true)
            val result = scanRepository.getHistory()
            result.fold(
                onSuccess = { uiState = uiState.copy(isLoading = false, scans = it) },
                onFailure = { uiState = uiState.copy(isLoading = false, errorMessage = it.message) }
            )
        }
    }

    fun refresh() {
        loadHistory()
    }
}
