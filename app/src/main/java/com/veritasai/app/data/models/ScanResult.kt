package com.veritasai.app.data.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Represents the result of an AI content scan.
 * Stored in Supabase and displayed to the user.
 */
@Serializable
data class ScanResult(
    val id: String = "",
    @SerialName("user_id") val userId: String? = null,
    @SerialName("scan_type") val scanType: ScanType = ScanType.TEXT,
    @SerialName("input_content") val inputContent: String = "",
    val verdict: Verdict = Verdict.REAL,
    @SerialName("confidence_score") val confidenceScore: Float = 0f,
    val explanation: String = "",
    @SerialName("created_at") val createdAt: String = ""
)

/**
 * Types of content that can be scanned.
 */
@Serializable
enum class ScanType {
    @SerialName("text") TEXT,
    @SerialName("image") IMAGE,
    @SerialName("audio") AUDIO,
    @SerialName("video") VIDEO,
    @SerialName("sms") SMS
}

/**
 * Verdict classification for scanned content.
 */
@Serializable
enum class Verdict {
    @SerialName("real") REAL,
    @SerialName("suspicious") SUSPICIOUS,
    @SerialName("fake") FAKE
}

/**
 * UI-friendly extension to get display label.
 */
fun Verdict.displayLabel(): String = when (this) {
    Verdict.REAL -> "Real"
    Verdict.SUSPICIOUS -> "Suspicious"
    Verdict.FAKE -> "Fake"
}

/**
 * UI-friendly extension for scan type labels.
 */
fun ScanType.displayLabel(): String = when (this) {
    ScanType.TEXT -> "Text"
    ScanType.IMAGE -> "Image"
    ScanType.AUDIO -> "Audio"
    ScanType.VIDEO -> "Video"
    ScanType.SMS -> "SMS"
}
