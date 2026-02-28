package com.veritasai.app.ui.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veritasai.app.data.repository.AuthRepository
import kotlinx.coroutines.launch

/**
 * Authentication state for the UI.
 */
data class AuthUiState(
    val isLoading: Boolean = false,
    val isLoggedIn: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

/**
 * ViewModel for all authentication screens.
 * Manages login, signup, and password reset flows.
 */
class AuthViewModel(
    private val authRepository: AuthRepository = AuthRepository()
) : ViewModel() {

    var uiState by mutableStateOf(AuthUiState())
        private set

    init {
        checkLoginStatus()
    }

    /**
     * Check if user is already logged in (session persistence).
     */
    private fun checkLoginStatus() {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true)
            val loggedIn = authRepository.isLoggedIn()
            uiState = uiState.copy(isLoading = false, isLoggedIn = loggedIn)
        }
    }

    /**
     * Sign up with email and password.
     */
    fun signUp(email: String, password: String, confirmPassword: String) {
        // Validate inputs
        if (email.isBlank() || password.isBlank()) {
            uiState = uiState.copy(errorMessage = "Please fill in all fields")
            return
        }
        if (password != confirmPassword) {
            uiState = uiState.copy(errorMessage = "Passwords don't match")
            return
        }
        if (password.length < 6) {
            uiState = uiState.copy(errorMessage = "Password must be at least 6 characters")
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            val result = authRepository.signUp(email.trim(), password)
            result.fold(
                onSuccess = {
                    uiState = uiState.copy(
                        isLoading = false,
                        successMessage = "Account created! Check your email to verify."
                    )
                },
                onFailure = { error ->
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "Signup failed. Please try again."
                    )
                }
            )
        }
    }

    /**
     * Log in with email and password.
     */
    fun signIn(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            uiState = uiState.copy(errorMessage = "Please fill in all fields")
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            val result = authRepository.signIn(email.trim(), password)
            result.fold(
                onSuccess = {
                    uiState = uiState.copy(isLoading = false, isLoggedIn = true)
                },
                onFailure = { error ->
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "Login failed. Check your credentials."
                    )
                }
            )
        }
    }

    /**
     * Log out the current user.
     */
    fun signOut() {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true)
            authRepository.signOut()
            uiState = AuthUiState(isLoggedIn = false)
        }
    }

    /**
     * Send password reset email.
     */
    fun resetPassword(email: String) {
        if (email.isBlank()) {
            uiState = uiState.copy(errorMessage = "Please enter your email")
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            val result = authRepository.resetPassword(email.trim())
            result.fold(
                onSuccess = {
                    uiState = uiState.copy(
                        isLoading = false,
                        successMessage = "Password reset email sent! Check your inbox."
                    )
                },
                onFailure = { error ->
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "Failed to send reset email."
                    )
                }
            )
        }
    }

    /**
     * Clear error/success messages.
     */
    fun clearMessages() {
        uiState = uiState.copy(errorMessage = null, successMessage = null)
    }

    /**
     * Display a specific error message (used by native Compose Auth).
     */
    fun setErrorMessage(message: String) {
        uiState = uiState.copy(errorMessage = message, isLoading = false)
    }

    /**
     * Launch OAuth web flow for providers like GitHub or Facebook.
     */
    fun signInWithProvider(provider: io.github.jan.supabase.auth.providers.OAuthProvider) {
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            val result = authRepository.signInWithProvider(provider)
            result.fold(
                onSuccess = {
                    uiState = uiState.copy(isLoading = false, isLoggedIn = true)
                },
                onFailure = { error ->
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = error.message ?: "OAuth login failed."
                    )
                }
            )
        }
    }
}
