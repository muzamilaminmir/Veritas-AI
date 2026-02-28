package com.veritasai.app.data.remote

import android.content.Context
import android.net.Uri
import android.util.Log
import com.veritasai.app.data.ml.LocalTextClassifier
import com.veritasai.app.data.ml.LocalVideoClassifier
import com.veritasai.app.data.ml.SmsHeuristicAnalyzer
import com.veritasai.app.data.models.ScanResult
import com.veritasai.app.data.models.ScanType
import com.veritasai.app.data.models.Verdict
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * AI-powered content analysis engine.
 *
 * Routes all AI requests through OpenRouter for access to multiple models
 * via a single API key. Uses on-device ML for offline detection.
 * Falls back to rule-based detection if both are unavailable.
 */
class AnalysisService(context: Context) {

    private val openRouter = OpenRouterService()
    private val multiModelAggregator = MultiModelAggregator(context)
    private val localTextClassifier = LocalTextClassifier(context)
    private val localVideoClassifier = LocalVideoClassifier(context)
    private val smsHeuristicAnalyzer = SmsHeuristicAnalyzer()

    private fun useAI(): Boolean = openRouter.isConfigured()

    // ── TEXT ANALYSIS ─────────────────────────────────────────────
    suspend fun analyzeText(text: String, userId: String?): ScanResult {
        // Run local ML model + heuristics (both work offline)
        val localResult = runLocalTextModel(text)
        val heuristic = smsHeuristicAnalyzer.analyze(text)

        if (useAI()) {
            val aiResult = openRouter.analyzeText(text)
            Log.d("VeritasAI", "Text Result: verdict=${aiResult.verdict}, conf=${aiResult.confidenceScore}")
            if (aiResult.verdict != "unknown") {
                val combined = combineAllTextResults(aiResult, localResult, heuristic)
                return buildScanResult(
                    scanType = ScanType.TEXT,
                    inputContent = text.take(500),
                    verdict = parseVerdict(combined.first),
                    confidence = combined.second,
                    explanation = combined.third,
                    userId = userId
                )
            }
        }

        // Offline: combine local ML + heuristics
        return buildScanResult(
            scanType = ScanType.TEXT,
            inputContent = text.take(500),
            verdict = parseVerdict(combineOfflineVerdict(localResult, heuristic)),
            confidence = combineOfflineConfidence(localResult, heuristic),
            explanation = buildOfflineExplanation(localResult, heuristic),
            userId = userId
        )
    }

    // ── SMS ANALYSIS ──────────────────────────────────────────────
    suspend fun analyzeSms(message: String, sender: String = "", userId: String?): ScanResult {
        // Run local ML model + heuristics (both work offline)
        val localResult = runLocalTextModel(message)
        val heuristic = smsHeuristicAnalyzer.analyze(message)

        if (useAI()) {
            val aiResult = openRouter.analyzeSms(message, sender)
            Log.d("VeritasAI", "SMS Result: verdict=${aiResult.verdict}, conf=${aiResult.confidenceScore}")
            if (aiResult.verdict != "unknown") {
                val combined = combineAllTextResults(aiResult, localResult, heuristic)
                return buildScanResult(
                    scanType = ScanType.SMS,
                    inputContent = message.take(500),
                    verdict = parseVerdict(combined.first),
                    confidence = combined.second,
                    explanation = combined.third,
                    userId = userId
                )
            }
        }

        // Offline: combine local ML + heuristics
        return buildScanResult(
            scanType = ScanType.SMS,
            inputContent = message.take(500),
            verdict = parseVerdict(combineOfflineVerdict(localResult, heuristic)),
            confidence = combineOfflineConfidence(localResult, heuristic),
            explanation = buildOfflineExplanation(localResult, heuristic),
            userId = userId
        )
    }

    // ── IMAGE ANALYSIS (Multi-Model) ─────────────────────────────
    suspend fun analyzeImage(
        fileName: String,
        fileSize: Long,
        mimeType: String,
        userId: String?,
        imageBytes: ByteArray? = null
    ): ScanResult {
        // Always use multi-model aggregator when image bytes available
        // (local TFLite model works even without API key/internet)
        if (imageBytes != null) {
            Log.d("VeritasAI", "Starting multi-model image analysis (${imageBytes.size} bytes)...")
            val aggregated = multiModelAggregator.analyzeImage(imageBytes, mimeType, fileName, fileSize)
            return buildScanResult(
                scanType = ScanType.IMAGE,
                inputContent = "Image: $fileName",
                verdict = parseVerdict(aggregated.finalVerdict),
                confidence = aggregated.finalConfidence,
                explanation = aggregated.explanation,
                userId = userId
            )
        }
        return analyzeImageRuleBased(fileName, fileSize, mimeType, userId)
    }

    // ── AUDIO/VIDEO ANALYSIS ──────────────────────────────────────
    suspend fun analyzeMedia(
        fileName: String,
        fileSize: Long,
        mimeType: String,
        durationMs: Long = 0,
        userId: String?,
        videoUri: Uri? = null
    ): ScanResult {
        val isVideo = mimeType.contains("video")
        val isAudio = mimeType.contains("audio")
        val mediaType = if (isAudio) "Audio" else "Video"

        // Run on-device video classifier if we have a URI and it's a video
        var localVideoResult: com.veritasai.app.data.ml.VideoClassificationResult? = null
        if (isVideo && videoUri != null) {
            try {
                localVideoClassifier.loadModel()
                localVideoResult = localVideoClassifier.classifyFromUri(videoUri)
                Log.d("VeritasAI", "Local video: ${localVideoResult.verdict} (${localVideoResult.framesAnalyzed} frames)")
            } catch (e: Exception) {
                Log.e("VeritasAI", "Local video classifier failed: ${e.message}")
            }
        }

        if (useAI()) {
            val prompt = """
                Analyze this $mediaType file metadata for signs of deepfake or manipulation:
                - File name: $fileName
                - File size: ${fileSize / 1024}KB
                - MIME type: $mimeType
                - Duration: ${durationMs / 1000} seconds
            """.trimIndent()
            val aiResult = openRouter.analyzeText(prompt)
            if (aiResult.verdict != "unknown") {
                val finalVerdict: String
                val finalConfidence: Float
                val finalExplanation: String

                if (localVideoResult != null && localVideoResult.verdict != "error") {
                    // CNN gets 75% weight — it analyzes actual frames
                    // Cloud only gets 25% — it only sees metadata text
                    val localRisk = 1f - localVideoResult.realProbability
                    val cloudRisk = when (aiResult.verdict) {
                        "fake" -> aiResult.confidenceScore / 100f
                        "suspicious" -> aiResult.confidenceScore / 200f
                        else -> 0.1f
                    }
                    var combinedRisk = 0.75f * localRisk + 0.25f * cloudRisk

                    // CNN override: if CNN strongly says fake, trust it
                    if (localVideoResult.verdict == "fake" && localRisk > 0.7f) {
                        combinedRisk = maxOf(combinedRisk, localRisk * 0.9f)
                    }

                    finalVerdict = when {
                        combinedRisk >= 0.50f -> "fake"
                        combinedRisk >= 0.25f -> "suspicious"
                        else -> "real"
                    }
                    finalConfidence = when (finalVerdict) {
                        "fake" -> (combinedRisk * 100f).coerceIn(55f, 98f)
                        else -> ((1f - combinedRisk) * 100f).coerceIn(55f, 98f)
                    }

                    // Unified report — no per-model breakdown
                    val verdictEmoji = when (finalVerdict) {
                        "fake" -> "🔴"
                        "suspicious" -> "🟡"
                        else -> "🟢"
                    }
                    val verdictLabel = when (finalVerdict) {
                        "fake" -> "AI-Generated / Manipulated Video"
                        "suspicious" -> "Suspicious — Needs Caution"
                        else -> "Authentic — Appears Genuine"
                    }
                    finalExplanation = buildString {
                        appendLine("$verdictEmoji $verdictLabel")
                        appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                        appendLine()
                        appendLine("Confidence: ${String.format("%.0f", finalConfidence)}%")
                        appendLine("Frames analyzed: ${localVideoResult.framesAnalyzed}")
                        appendLine()
                        appendLine("Key Findings:")
                        appendLine("   ${localVideoResult.details}")
                        if (aiResult.explanation.isNotBlank()) {
                            appendLine("   ${aiResult.explanation.take(120)}")
                        }
                        appendLine()
                        appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                        appendLine("Powered by VeritasAI")
                    }
                } else {
                    finalVerdict = aiResult.verdict
                    finalConfidence = aiResult.confidenceScore.coerceIn(40f, 85f)
                    finalExplanation = buildAIExplanation(mediaType, aiResult)
                }

                return buildScanResult(
                    scanType = if (isAudio) ScanType.AUDIO else ScanType.VIDEO,
                    inputContent = "$mediaType: $fileName",
                    verdict = parseVerdict(finalVerdict),
                    confidence = finalConfidence,
                    explanation = finalExplanation,
                    userId = userId
                )
            }
        }

        // Offline: use local video CNN directly — unified report
        if (localVideoResult != null && localVideoResult.verdict != "error") {
            val conf = if (localVideoResult.verdict == "fake") (1f - localVideoResult.realProbability) * 100f else localVideoResult.realProbability * 100f
            val verdictEmoji = when (localVideoResult.verdict) {
                "fake" -> "🔴"
                "suspicious" -> "🟡"
                else -> "🟢"
            }
            val verdictLabel = when (localVideoResult.verdict) {
                "fake" -> "AI-Generated / Manipulated Video"
                "suspicious" -> "Suspicious — Needs Caution"
                else -> "Authentic — Appears Genuine"
            }
            return buildScanResult(
                scanType = ScanType.VIDEO,
                inputContent = "Video: $fileName",
                verdict = parseVerdict(localVideoResult.verdict),
                confidence = conf,
                explanation = "$verdictEmoji $verdictLabel\n━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n\nConfidence: ${String.format("%.0f", conf)}%\nFrames analyzed: ${localVideoResult.framesAnalyzed}\n\nKey Findings:\n   ${localVideoResult.details}\n\n━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\nPowered by VeritasAI",
                userId = userId
            )
        }

        return analyzeMediaRuleBased(fileName, fileSize, mimeType, durationMs, userId)
    }

    // ══════════════════════════════════════════════════════════════
    // Helpers
    // ══════════════════════════════════════════════════════════════

    private fun runLocalTextModel(text: String): com.veritasai.app.data.ml.TextClassificationResult? {
        return try {
            localTextClassifier.loadModel()
            localTextClassifier.classify(text)
        } catch (e: Exception) {
            Log.e("VeritasAI", "Local text model failed: ${e.message}")
            null
        }
    }

    /**
     * Combine cloud AI + local ML + heuristic rules.
     * Returns (verdict, confidence, explanation).
     */
    private fun combineAllTextResults(
        aiResult: OpenAIAnalysisResult,
        localResult: com.veritasai.app.data.ml.TextClassificationResult?,
        heuristic: com.veritasai.app.data.ml.SmsHeuristicAnalyzer.HeuristicResult
    ): Triple<String, Float, String> {
        // Weight: 50% cloud, 25% local ML, 25% heuristics
        val cloudRisk = when (aiResult.verdict) {
            "fake" -> aiResult.confidenceScore / 100f
            "suspicious" -> aiResult.confidenceScore / 200f
            else -> (100f - aiResult.confidenceScore) / 100f * 0.1f
        }
        val mlRisk = localResult?.scamProbability ?: cloudRisk
        val heuristicRisk = (heuristic.riskScore.coerceIn(-5, 9).toFloat() + 5f) / 14f

        val combinedRisk = 0.50f * cloudRisk + 0.25f * mlRisk + 0.25f * heuristicRisk

        val verdict = when {
            combinedRisk >= 0.55f -> "fake"
            combinedRisk >= 0.25f -> "suspicious"
            else -> "real"
        }
        val confidence = when (verdict) {
            "fake" -> (combinedRisk * 100f).coerceIn(60f, 98f)
            "suspicious" -> (50f + combinedRisk * 50f).coerceIn(45f, 80f)
            else -> ((1f - combinedRisk) * 100f).coerceIn(60f, 98f)
        }

        val explanation = buildString {
            appendLine("🤖 Cloud AI + 🧠 On-Device ML + 📋 Heuristic Rules")
            appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            appendLine()
            appendLine("☁️ Cloud AI: ${aiResult.verdict.uppercase()} (${String.format("%.0f", aiResult.confidenceScore)}%)")
            appendLine("   ${aiResult.explanation.take(150)}")
            if (localResult != null && localResult.verdict != "error") {
                appendLine()
                appendLine("🧠 On-Device ML: ${localResult.verdict.uppercase()}")
                appendLine("   ${localResult.details}")
            }
            if (heuristic.reasons.isNotEmpty() || heuristic.safeSignals.isNotEmpty()) {
                appendLine()
                appendLine("📋 Rules: ${heuristic.verdict.uppercase()} (score: ${heuristic.riskScore})")
                heuristic.reasons.forEach { appendLine("   $it") }
                heuristic.safeSignals.forEach { appendLine("   $it") }
            }
            appendLine()
            appendLine("Powered by VeritasAI × triple analysis")
        }

        return Triple(verdict, confidence, explanation)
    }

    /**
     * Offline: combine local ML + heuristic verdict.
     */
    private fun combineOfflineVerdict(
        localResult: com.veritasai.app.data.ml.TextClassificationResult?,
        heuristic: com.veritasai.app.data.ml.SmsHeuristicAnalyzer.HeuristicResult
    ): String {
        val mlVerdict = localResult?.verdict ?: "unknown"
        val hVerdict = heuristic.verdict

        // If both agree, use that
        if (mlVerdict == hVerdict) return mlVerdict

        // If heuristics found strong signal (score >= 4 or <= -3), trust it
        if (heuristic.riskScore >= 4) return "fake"
        if (heuristic.riskScore <= -3) return "real"

        // Otherwise trust ML if available
        if (mlVerdict != "unknown" && mlVerdict != "error") return mlVerdict

        return hVerdict
    }

    private fun combineOfflineConfidence(
        localResult: com.veritasai.app.data.ml.TextClassificationResult?,
        heuristic: com.veritasai.app.data.ml.SmsHeuristicAnalyzer.HeuristicResult
    ): Float {
        val mlConf = if (localResult != null && localResult.verdict != "error") {
            if (localResult.verdict == "fake") localResult.scamProbability * 100f
            else (1f - localResult.scamProbability) * 100f
        } else null

        val hConf = heuristic.confidence

        return if (mlConf != null) {
            (0.6f * mlConf + 0.4f * hConf).coerceIn(40f, 98f)
        } else {
            hConf
        }
    }

    private fun buildOfflineExplanation(
        localResult: com.veritasai.app.data.ml.TextClassificationResult?,
        heuristic: com.veritasai.app.data.ml.SmsHeuristicAnalyzer.HeuristicResult
    ): String = buildString {
        appendLine("🧠 On-Device ML + 📋 Heuristic Rules (Offline)")
        appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        if (localResult != null && localResult.verdict != "error") {
            appendLine()
            appendLine("🧠 ML Model: ${localResult.verdict.uppercase()}")
            appendLine("   ${localResult.details}")
        }
        if (heuristic.reasons.isNotEmpty() || heuristic.safeSignals.isNotEmpty()) {
            appendLine()
            appendLine("📋 Rules: ${heuristic.verdict.uppercase()} (score: ${heuristic.riskScore})")
            heuristic.reasons.forEach { appendLine("   $it") }
            heuristic.safeSignals.forEach { appendLine("   $it") }
        }
        appendLine()
        appendLine("Powered by VeritasAI local analysis")
    }

    private fun parseVerdict(verdict: String): Verdict = when (verdict) {
        "real" -> Verdict.REAL
        "fake" -> Verdict.FAKE
        else -> Verdict.SUSPICIOUS
    }

    private fun buildAIExplanation(type: String, result: OpenAIAnalysisResult): String {
        return buildString {
            appendLine("🤖 AI-Powered $type Analysis:")
            appendLine()
            appendLine(result.explanation)
            if (result.signals.isNotEmpty()) {
                appendLine()
                appendLine("Findings:")
                result.signals.forEach { appendLine("• $it") }
            }
            appendLine()
            appendLine("Powered by VeritasAI × OpenRouter")
        }
    }

    private fun buildScanResult(
        scanType: ScanType, inputContent: String, verdict: Verdict,
        confidence: Float, explanation: String, userId: String?
    ): ScanResult = ScanResult(
        id = UUID.randomUUID().toString(),
        userId = userId,
        scanType = scanType,
        inputContent = inputContent,
        verdict = verdict,
        confidenceScore = confidence,
        explanation = explanation,
        createdAt = System.currentTimeMillis().toString()
    )

    // ══════════════════════════════════════════════════════════════
    // RULE-BASED FALLBACK
    // ══════════════════════════════════════════════════════════════

    private suspend fun analyzeTextRuleBased(text: String, userId: String?): ScanResult {
        delay(1500)
        val signals = mutableListOf<String>()
        var riskScore = 0f
        val lowerText = text.lowercase()
        val words = text.split("\\s+".toRegex())

        val urgency = listOf("act now", "urgent", "immediately", "hurry", "limited time", "last chance", "expires today", "breaking")
        urgency.count { lowerText.contains(it) }.let { if (it > 0) { riskScore += it * 12f; signals.add("⚠️ Urgency language ($it)") } }

        val scams = listOf("won a prize", "click this link", "verify your account", "send money", "lottery winner", "free gift")
        scams.count { lowerText.contains(it) }.let { if (it > 0) { riskScore += it * 20f; signals.add("🚨 Scam patterns ($it)") } }

        val misinfo = listOf("doctors don't want you to know", "government is hiding", "100% proven", "miracle cure", "shocking truth")
        misinfo.count { lowerText.contains(it) }.let { if (it > 0) { riskScore += it * 15f; signals.add("📰 Misinformation flags ($it)") } }

        val capsRatio = words.count { it.length > 2 && it == it.uppercase() && it.any { c -> c.isLetter() } }.toFloat() / words.size.coerceAtLeast(1)
        if (capsRatio > 0.3f) { riskScore += 15f; signals.add("🔠 Excessive CAPS") }

        if (signals.isEmpty()) signals.add("✅ No known patterns detected")
        riskScore = riskScore.coerceIn(0f, 100f)

        val verdict = when { riskScore >= 60f -> Verdict.FAKE; riskScore >= 30f -> Verdict.SUSPICIOUS; else -> Verdict.REAL }
        val confidence = when (verdict) { Verdict.REAL -> (100f - riskScore).coerceIn(60f, 98f); Verdict.SUSPICIOUS -> (50f + riskScore * 0.3f).coerceIn(50f, 80f); Verdict.FAKE -> riskScore.coerceIn(60f, 98f) }
        val explanation = buildString { appendLine("📋 Offline Analysis:"); signals.forEach { appendLine("• $it") }; appendLine("Risk: ${riskScore.toInt()}/100") }
        return buildScanResult(ScanType.TEXT, text.take(500), verdict, confidence, explanation, userId)
    }

    private suspend fun analyzeSmsRuleBased(message: String, sender: String, userId: String?): ScanResult {
        delay(1000)
        val signals = mutableListOf<String>()
        var riskScore = 0f
        val lower = message.lowercase()

        val bank = listOf("otp", "pin", "cvv", "account blocked", "kyc update", "pan card", "aadhaar", "upi id")
        if (bank.count { lower.contains(it) } >= 2) { riskScore += 30f; signals.add("🏦 Banking scam indicators") }

        val prize = listOf("won", "winner", "prize", "lottery", "reward", "cashback", "congratulations")
        if (prize.count { lower.contains(it) } >= 2) { riskScore += 25f; signals.add("🎰 Prize scam indicators") }

        val urgency = listOf("immediately", "urgent", "now", "today only", "act fast", "last chance")
        urgency.count { lower.contains(it) }.let { if (it > 0) { riskScore += it * 10f; signals.add("⏰ Urgency ($it)") } }

        if (signals.isEmpty()) signals.add("✅ No spam patterns detected")
        riskScore = riskScore.coerceIn(0f, 100f)

        val verdict = when { riskScore >= 50f -> Verdict.FAKE; riskScore >= 25f -> Verdict.SUSPICIOUS; else -> Verdict.REAL }
        val confidence = when (verdict) { Verdict.REAL -> (100f - riskScore).coerceIn(60f, 95f); Verdict.SUSPICIOUS -> (50f + riskScore * 0.3f).coerceIn(50f, 80f); Verdict.FAKE -> riskScore.coerceIn(60f, 95f) }
        val explanation = buildString { appendLine("📋 SMS Offline Analysis:"); signals.forEach { appendLine("• $it") } }
        return buildScanResult(ScanType.SMS, message.take(500), verdict, confidence, explanation, userId)
    }

    private suspend fun analyzeImageRuleBased(fileName: String, fileSize: Long, mimeType: String, userId: String?): ScanResult {
        delay(2000)
        val signals = mutableListOf<String>()
        var riskScore = 0f
        val mb = fileSize / (1024.0 * 1024.0)
        if (mb < 0.05) { riskScore += 15f; signals.add("📦 Very small file") }
        if (listOf("screenshot", "forward", "whatsapp").any { fileName.lowercase().contains(it) }) { riskScore += 10f; signals.add("📁 Forwarded content") }
        if (signals.isEmpty()) signals.add("✅ No manipulation indicators")
        riskScore = riskScore.coerceIn(0f, 100f)
        val verdict = when { riskScore >= 30f -> Verdict.SUSPICIOUS; else -> Verdict.REAL }
        val confidence = (100f - riskScore).coerceIn(60f, 90f)
        val explanation = buildString { appendLine("📋 Image Offline Analysis:"); appendLine("File: $fileName | ${String.format("%.2f", mb)}MB"); signals.forEach { appendLine("• $it") } }
        return buildScanResult(ScanType.IMAGE, "Image: $fileName", verdict, confidence, explanation, userId)
    }

    private suspend fun analyzeMediaRuleBased(fileName: String, fileSize: Long, mimeType: String, durationMs: Long, userId: String?): ScanResult {
        delay(2500)
        val isAudio = mimeType.contains("audio")
        val type = if (isAudio) ScanType.AUDIO else ScanType.VIDEO
        val signals = mutableListOf<String>()
        var riskScore = 0f
        if (listOf("forward", "whatsapp", "viral", "leaked").any { fileName.lowercase().contains(it) }) { riskScore += 12f; signals.add("📁 Viral/forwarded") }
        if (signals.isEmpty()) signals.add("✅ No manipulation indicators")
        riskScore = riskScore.coerceIn(0f, 100f)
        val verdict = when { riskScore >= 30f -> Verdict.SUSPICIOUS; else -> Verdict.REAL }
        val confidence = (100f - riskScore).coerceIn(60f, 90f)
        val mediaType = if (isAudio) "Audio" else "Video"
        val explanation = buildString { appendLine("📋 $mediaType Offline Analysis:"); signals.forEach { appendLine("• $it") } }
        return buildScanResult(type, "$mediaType: $fileName", verdict, confidence, explanation, userId)
    }
}
