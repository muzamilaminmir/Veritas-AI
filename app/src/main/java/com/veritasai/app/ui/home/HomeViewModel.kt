package com.veritasai.app.ui.home

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.veritasai.app.data.models.Verdict
import com.veritasai.app.data.repository.ScanRepository
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = false,
    val totalScans: Int = 0,
    val threatsFound: Int = 0,
    val safeItems: Int = 0
)

class HomeViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val scanRepository = ScanRepository(application)

    var uiState by mutableStateOf(HomeUiState(isLoading = true))
        private set

    init {
        loadStats()
    }

    fun loadStats() {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true)
            val result = scanRepository.getHistory()
            result.fold(
                onSuccess = { scans ->
                    val total = scans.size
                    val threats = scans.count { it.verdict == Verdict.FAKE || it.verdict == Verdict.SUSPICIOUS }
                    val safe = scans.count { it.verdict == Verdict.REAL }
                    
                    uiState = HomeUiState(
                        isLoading = false,
                        totalScans = total,
                        threatsFound = threats,
                        safeItems = safe
                    )
                },
                onFailure = {
                    uiState = uiState.copy(isLoading = false)
                }
            )
        }
    }
}
