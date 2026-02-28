package com.veritasai.app.data.repository

import android.content.Context
import android.net.Uri
import com.veritasai.app.data.models.ScanResult
import com.veritasai.app.data.remote.AnalysisService
import com.veritasai.app.data.remote.SupabaseClientProvider
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.withTimeout

/**
 * Repository for scan operations.
 * Handles analysis and persisting results to Supabase.
 */
class ScanRepository(
    context: Context,
    private val analysisService: AnalysisService = AnalysisService(context),
    private val authRepository: AuthRepository = AuthRepository()
) {
    private val client = SupabaseClientProvider.client

    /**
     * Analyze text content and save result.
     */
    suspend fun analyzeText(text: String): Result<ScanResult> {
        return try {
            val userId = authRepository.getCurrentUserId()
            val result = analysisService.analyzeText(text, userId)
            saveResult(result)
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Analyze SMS message and save result.
     */
    suspend fun analyzeSms(message: String, sender: String = ""): Result<ScanResult> {
        return try {
            val userId = authRepository.getCurrentUserId()
            val result = analysisService.analyzeSms(message, sender, userId)
            saveResult(result)
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Analyze image and save result.
     */
    suspend fun analyzeImage(
        fileName: String,
        fileSize: Long,
        mimeType: String,
        imageBytes: ByteArray? = null
    ): Result<ScanResult> {
        return try {
            val userId = authRepository.getCurrentUserId()
            val result = analysisService.analyzeImage(fileName, fileSize, mimeType, userId, imageBytes)
            saveResult(result)
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Analyze audio/video media and save result.
     */
    suspend fun analyzeMedia(
        fileName: String,
        fileSize: Long,
        mimeType: String,
        durationMs: Long = 0,
        videoUri: Uri? = null
    ): Result<ScanResult> {
        return try {
            val userId = authRepository.getCurrentUserId()
            val result = analysisService.analyzeMedia(fileName, fileSize, mimeType, durationMs, userId, videoUri)
            saveResult(result)
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Get scan history for current user from Supabase.
     */
    suspend fun getHistory(): Result<List<ScanResult>> {
        return try {
            // Force a 10-second timeout to prevent infinite UI hangs if network is down
            val results = withTimeout(10_000L) {
                client.postgrest["scan_results"]
                    .select()
                    .decodeList<ScanResult>()
            }
            Result.success(results.sortedByDescending { it.createdAt })
        } catch (e: Exception) {
            // Log the actual error to diagnose why history is empty or hanging
            android.util.Log.e("VeritasAI", "Failed to fetch history via Supabase: ${e.message}", e)
            // Return empty list if table doesn't exist yet/fails
            Result.success(emptyList())
        }
    }

    /**
     * Save scan result to Supabase.
     */
    private suspend fun saveResult(result: ScanResult) {
        try {
            client.postgrest["scan_results"].insert(result)
            android.util.Log.d("VeritasAI", "Successfully saved scan result to Supabase.")
        } catch (e: Exception) {
            // Log the actual error to see why it fails (e.g. missing column, RLS blocked)
            android.util.Log.e("VeritasAI", "Failed to save to Supabase: ${e.message}", e)
        }
    }
}
