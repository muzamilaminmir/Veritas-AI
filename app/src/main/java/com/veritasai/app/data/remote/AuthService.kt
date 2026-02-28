package com.veritasai.app.data.remote

import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession

/**
 * Authentication service powered by Supabase.
 * Handles signup, login, logout, password reset, and session management.
 */
class AuthService {

    private val client = SupabaseClientProvider.client

    /**
     * Sign up a new user with email and password.
     */
    suspend fun signUp(email: String, password: String): Result<Unit> {
        return try {
            client.auth.signUpWith(Email) {
                this.email = email
                this.password = password
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Log in an existing user with email and password.
     */
    suspend fun signIn(email: String, password: String): Result<Unit> {
        return try {
            client.auth.signInWith(Email) {
                this.email = email
                this.password = password
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Start OAuth Web Flow (GitHub, Facebook).
     */
    suspend fun signInWithProvider(provider: io.github.jan.supabase.auth.providers.OAuthProvider): Result<Unit> {
        return try {
            client.auth.signInWith(provider)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Log out the current user.
     */
    suspend fun signOut(): Result<Unit> {
        return try {
            client.auth.signOut()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Send a password reset email.
     */
    suspend fun resetPassword(email: String): Result<Unit> {
        return try {
            client.auth.resetPasswordForEmail(email)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Get the current session (null if not logged in).
     */
    suspend fun getCurrentSession(): UserSession? {
        return try {
            client.auth.currentSessionOrNull()
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Get the current user info.
     */
    suspend fun getCurrentUser(): UserInfo? {
        return try {
            client.auth.currentUserOrNull()
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Check if user is currently logged in.
     */
    suspend fun isLoggedIn(): Boolean {
        return try {
            client.auth.awaitInitialization()
            getCurrentSession() != null
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Get the current user's ID.
     */
    suspend fun getCurrentUserId(): String? {
        return getCurrentUser()?.id
    }
}
