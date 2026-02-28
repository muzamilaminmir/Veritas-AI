package com.veritasai.app.data.repository

import com.veritasai.app.data.remote.AuthService
import io.github.jan.supabase.auth.user.UserInfo

/**
 * Repository layer for authentication.
 * Clean architecture pattern — ViewModels use this, not AuthService directly.
 */
class AuthRepository(
    private val authService: AuthService = AuthService()
) {
    suspend fun signUp(email: String, password: String): Result<Unit> =
        authService.signUp(email, password)

    suspend fun signIn(email: String, password: String): Result<Unit> =
        authService.signIn(email, password)

    suspend fun signInWithProvider(provider: io.github.jan.supabase.auth.providers.OAuthProvider): Result<Unit> =
        authService.signInWithProvider(provider)

    suspend fun signOut(): Result<Unit> =
        authService.signOut()

    suspend fun resetPassword(email: String): Result<Unit> =
        authService.resetPassword(email)

    suspend fun isLoggedIn(): Boolean =
        authService.isLoggedIn()

    suspend fun getCurrentUser(): UserInfo? =
        authService.getCurrentUser()

    suspend fun getCurrentUserId(): String? =
        authService.getCurrentUserId()
}
