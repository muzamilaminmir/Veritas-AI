package com.veritasai.app.data.remote

import android.content.Context
import android.util.Log
import com.veritasai.app.data.ml.LocalDeepfakeClassifier
import kotlinx.coroutines.*

/**
 * Represents the result from a single AI model.
 */
data class ModelResult(
    val modelName: String,
    val verdict: String,       // "real", "suspicious", "fake", "error", "unavailable"
    val confidence: Float,     // 0-100
    val details: String
)

/**
 * Multi-Model Aggregator using OpenRouter.
 *
 * Runs multiple AI models in parallel through OpenRouter's unified API
 * and combines results using weighted voting.
 *
 * Models used:
 * - Google Gemini 2.5 Flash (vision + analysis)
 * - Meta LLaMA 4 Maverick (second opinion)
 * - Heuristic analysis (file metadata)
 */
class MultiModelAggregator(context: Context) {

    private val openRouterService = OpenRouterService()
    private val localClassifier = LocalDeepfakeClassifier(context)

    // Models to use for image analysis via OpenRouter
    private val visionModels = listOf(
        "google/gemini-2.0-flash-001",
        "meta-llama/llama-3.3-70b-instruct:free"
    )

    suspend fun analyzeImage(
        imageBytes: ByteArray?,
        mimeType: String,
        fileName: String,
        fileSize: Long
    ): AggregatedResult = coroutineScope {

        val modelResults = mutableListOf<ModelResult>()
        val jobs = mutableListOf<Deferred<ModelResult>>()

        if (imageBytes != null && openRouterService.isConfigured()) {
            // Launch vision analysis on each model in parallel
            for (model in visionModels) {
                jobs.add(async {
                    Log.d("VeritasAI", "Starting analysis with $model...")
                    openRouterService.analyzeImageWithVision(imageBytes, mimeType, model)
                })
            }
        }

        // Run on-device TFLite model (works offline)
        if (imageBytes != null) {
            jobs.add(async(Dispatchers.Default) {
                Log.d("VeritasAI", "Starting local TFLite model...")
                localClassifier.loadModel()
                localClassifier.classify(imageBytes)
            })
        }

        // Always run heuristics
        jobs.add(async { analyzeWithHeuristics(fileName, fileSize, mimeType) })

        // Await all results
        for (job in jobs) {
            try {
                val result = job.await()
                if (result.verdict != "unavailable") {
                    modelResults.add(result)
                }
            } catch (e: Exception) {
                Log.e("VeritasAI", "Model failed: ${e.message}")
            }
        }

        aggregateResults(modelResults)
    }

    private fun aggregateResults(results: List<ModelResult>): AggregatedResult {
        if (results.isEmpty()) {
            return AggregatedResult("suspicious", 50f, emptyList(), "No models available.")
        }

        val validResults = results.filter { it.verdict != "error" && it.verdict != "unavailable" }

        if (validResults.isEmpty()) {
            val explanation = buildString {
                appendLine("🤖 Multi-Model AI Analysis")
                appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                results.forEach {
                    appendLine("⚠️ ${it.modelName}: ${it.details}")
                }
            }
            return AggregatedResult("suspicious", 50f, results, explanation)
        }

        // The on-device CNN is the ONLY model actually trained for deepfake detection.
        // Cloud LLMs are generalists — they almost always say "real".
        // Heuristics can only check file metadata, not pixel-level AI artifacts.
        val weightedScores = validResults.map { result ->
            val weight = when {
                result.modelName.contains("CNN") -> 0.50f      // Trained deepfake detector
                result.modelName.contains("Gemini") -> 0.20f   // General-purpose LLM
                result.modelName.contains("LLaMA") || result.modelName.contains("Llama") -> 0.20f
                result.modelName.contains("GPT") -> 0.20f
                else -> 0.10f  // File heuristics
            }
            val riskScore = when (result.verdict) {
                "fake" -> result.confidence
                "suspicious" -> result.confidence * 0.6f
                "real" -> 100f - result.confidence
                else -> 50f
            }
            Pair(weight, riskScore)
        }

        val totalWeight = weightedScores.sumOf { it.first.toDouble() }.toFloat()
        var weightedRisk = weightedScores.sumOf { (w, s) ->
            ((w / totalWeight) * s).toDouble()
        }.toFloat()

        // CNN override: if the trained model has high confidence in "fake",
        // boost the risk — don't let generic LLMs outvote a specialized detector
        val cnnResult = validResults.find { it.modelName.contains("CNN") }
        if (cnnResult != null && cnnResult.verdict == "fake" && cnnResult.confidence > 85f) {
            weightedRisk = maxOf(weightedRisk, cnnResult.confidence * 0.85f)
        }
        
        // Cloud Override: The CNN is trained on PHOTOGRAPHIC deepfakes. It often says 
        // "real" for clean digital graphics, logos, or watermarks. If cloud models strongly detect 
        // synthetic/graphic content, boost the risk so it isn't buried by the CNN.
        val strongFakeClouds = validResults.count { !it.modelName.contains("CNN") && !it.modelName.contains("Heuristics") && it.verdict == "fake" && it.confidence > 80f }
        if (strongFakeClouds > 0 && weightedRisk < 55f) {
            weightedRisk = maxOf(weightedRisk, 65f)
        }

        val finalVerdict = when {
            weightedRisk >= 55f -> "fake"
            weightedRisk >= 30f -> "suspicious"
            else -> "real"
        }

        val finalConfidence = when (finalVerdict) {
            "fake" -> weightedRisk.coerceIn(55f, 98f)
            "suspicious" -> (50f + weightedRisk * 0.3f).coerceIn(45f, 80f)
            else -> (100f - weightedRisk).coerceIn(60f, 98f)
        }

        val explanation = buildString {
            val verdictEmoji = when (finalVerdict) {
                "fake" -> "🔴"
                "suspicious" -> "🟡"
                else -> "🟢"
            }
            val verdictLabel = when (finalVerdict) {
                "fake" -> "AI-Generated / Manipulated"
                "suspicious" -> "Suspicious — Needs Caution"
                else -> "Authentic — Appears Genuine"
            }
            appendLine("$verdictEmoji $verdictLabel")
            appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            appendLine()
            appendLine("Confidence: ${String.format("%.0f", finalConfidence)}%")
            appendLine("Models analyzed: ${validResults.size}")
            appendLine()

            // Collect key findings from all models (no individual model names)
            val keyFindings = mutableListOf<String>()
            for (result in validResults) {
                if (result.verdict == "fake") {
                    keyFindings.add("⚠️ ${result.details.take(120)}")
                } else if (result.verdict == "suspicious") {
                    keyFindings.add("⚠️ ${result.details.take(120)}")
                } else if (result.verdict == "real") {
                    keyFindings.add("✅ ${result.details.take(120)}")
                }
            }

            if (keyFindings.isNotEmpty()) {
                appendLine("Key Findings:")
                keyFindings.distinct().forEach { appendLine("   $it") }
                appendLine()
            }

            appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            appendLine("Powered by VeritasAI")
        }

        return AggregatedResult(finalVerdict, finalConfidence, results, explanation)
    }

    private fun analyzeWithHeuristics(fileName: String, fileSize: Long, mimeType: String): ModelResult {
        var riskScore = 0f
        val findings = mutableListOf<String>()
        val fileSizeMB = fileSize / (1024.0 * 1024.0)

        if (fileSizeMB < 0.1) { riskScore += 25f; findings.add("Very small file size (common for logos/icons)") }
        if (mimeType.contains("gif") || mimeType.contains("webp") || mimeType.contains("png")) { riskScore += 5f; findings.add("Format supports transparency/graphics") }
        val suspicious = listOf("screenshot", "forward", "whatsapp", "telegram", "received", "fake", "viral")
        if (suspicious.any { fileName.lowercase().contains(it) }) { riskScore += 10f; findings.add("Suspicious file name") }
        if (findings.isEmpty()) findings.add("No red flags from file properties")

        return ModelResult(
            modelName = "📋 File Metadata Heuristics",
            verdict = if (riskScore >= 15f) "suspicious" else "real",
            confidence = (100f - riskScore).coerceIn(50f, 95f),
            details = findings.joinToString(", ")
        )
    }
}

data class AggregatedResult(
    val finalVerdict: String,
    val finalConfidence: Float,
    val modelResults: List<ModelResult>,
    val explanation: String
)
