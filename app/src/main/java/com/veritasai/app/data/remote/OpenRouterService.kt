package com.veritasai.app.data.remote

import android.util.Base64
import android.util.Log
import com.veritasai.app.BuildConfig
import io.ktor.client.*
import io.ktor.client.engine.android.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.serialization.json.*

/**
 * OpenRouter API Service — single gateway to multiple AI models.
 *
 * Uses OpenRouter.ai to access GPT-4o, Gemini, LLaMA, and other models
 * through one API key with an OpenAI-compatible API format.
 */
class OpenRouterService {

    private val apiKey = BuildConfig.OPENROUTER_API_KEY
    private val baseUrl = "https://openrouter.ai/api/v1"
    private val json = Json { ignoreUnknownKeys = true }

    private val client = HttpClient(Android) {
        engine {
            connectTimeout = 30_000
            socketTimeout = 60_000
        }
    }

    fun isConfigured(): Boolean {
        return apiKey.isNotBlank() && apiKey.startsWith("sk-or-")
    }

    // ── TEXT ANALYSIS ─────────────────────────────────────────────
    suspend fun analyzeText(text: String, model: String = "google/gemini-2.0-flash-001"): OpenAIAnalysisResult {
        if (!isConfigured()) {
            return OpenAIAnalysisResult("unknown", 0f, "OpenRouter API key not configured.", emptyList())
        }

        val systemPrompt = """
            You are VeritasAI, an expert misinformation and scam detection system.
            Analyze the following content and determine if it is:
            - REAL: Legitimate, factual content
            - SUSPICIOUS: Contains some concerning elements but not clearly fake
            - FAKE: Contains misinformation, scam content, or manipulated information
            
            Respond ONLY in this exact JSON format:
            {
                "verdict": "real" or "suspicious" or "fake",
                "confidence_score": 0-100,
                "explanation": "Brief summary of your analysis",
                "signals": ["signal 1", "signal 2"]
            }
            
            Be thorough but concise. Focus on factual accuracy, source credibility,
            manipulation tactics, and known misinformation patterns.
        """.trimIndent()

        return callModel(systemPrompt, text, model)
    }

    // ── SMS ANALYSIS ──────────────────────────────────────────────
    suspend fun analyzeSms(message: String, sender: String = "", model: String = "google/gemini-2.0-flash-001"): OpenAIAnalysisResult {
        if (!isConfigured()) {
            return OpenAIAnalysisResult("unknown", 0f, "OpenRouter API key not configured.", emptyList())
        }

        val systemPrompt = """
            You are VeritasAI, an expert SMS and Call scam detection system.
            You specialize in detecting text scams, phishing, spam, and fraudulent missed calls.
            
            Analyze the following input message (which may be an SMS or a missed call log) and determine if it is:
            - REAL: Legitimate message/call from a real service, bank, or person
            - SUSPICIOUS: Contains some red flags, spammy telemarketing, or unclear intent
            - FAKE: Scam, fraud, phishing link, or dangerous international missed call
            
            ${if (sender.isNotBlank()) "Sender: $sender" else "Sender: Unknown"}
            
            Respond ONLY in this exact JSON format:
            {
                "verdict": "real" or "suspicious" or "fake",
                "confidence_score": 0-100,
                "explanation": "Brief summary of your analysis",
                "signals": ["signal 1", "signal 2"]
            }
            
            KEY DIFFERENCES TO DETECT:
            Safe Indicators:
            - Official bank name (SBI, HDFC, ICICI, etc.)
            - No suspicious links
            - No urgency threats
            - Informational tone (e.g., "Your A/C XXXX is debited/credited", "Your OTP is")
            - Missed call from standard local number, known contact, friend/family.
            
            Fraud/Spam Indicators:
            - Suspicious links (e.g., secure-kyc-verify.com)
            - Urgency ("urgent", "immediately", "account blocked")
            - Requests for OTP or personal info to be shared
            - Fake prizes or rewards ("won ₹5,00,000")
            - Missed calls from International unknown numbers (e.g., +375, +882) or "Private Number"
            - Unknown sender / reported scam number / telemarketing
        """.trimIndent()

        return callModel(systemPrompt, message, model)
    }

    // ── IMAGE ANALYSIS (Vision) ───────────────────────────────────
    suspend fun analyzeImageWithVision(
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg",
        model: String = "google/gemini-2.0-flash-001"
    ): ModelResult {
        if (!isConfigured()) {
            return ModelResult(modelName = modelDisplayName(model), verdict = "unavailable", confidence = 0f, details = "Not configured")
        }

        try {
            val base64Image = Base64.encodeToString(imageBytes, Base64.NO_WRAP)

            val requestBody = buildJsonObject {
                put("model", model)
                put("temperature", 0.3)
                put("max_tokens", 500)
                putJsonArray("messages") {
                    addJsonObject {
                        put("role", "system")
                        put("content", """
                            You are an expert image forensics analyst. Analyze this image for:
                            - Signs of AI generation (DALL-E, Midjourney, Stable Diffusion)
                            - Digital graphics, UI elements, vector art, or non-photographic illustrations
                            - Digital watermarks, logos, or text overlays indicating synthetic origin
                            - Deepfake manipulation (face swaps, alterations)
                            - Photo manipulation (Photoshop, editing artifacts)
                            - Inconsistencies in lighting, shadows, or proportions
                            
                            IMPORTANT INSTRUCTION: If the image is a digital graphic, logo, icon, UI screenshot, or contains prominent AI watermarks (like Gemini stars/sparkles), you MUST classify it as "fake" (synthetic/AI-generated) rather than "real". A "real" verdict should ONLY be given to authentic, unmanipulated real-world photographs.
                            
                            Respond ONLY in JSON:
                            {"verdict":"real" or "suspicious" or "fake","confidence_score":0-100,"explanation":"brief","signals":["s1","s2"]}
                        """.trimIndent())
                    }
                    addJsonObject {
                        put("role", "user")
                        putJsonArray("content") {
                            addJsonObject {
                                put("type", "image_url")
                                putJsonObject("image_url") {
                                    put("url", "data:$mimeType;base64,$base64Image")
                                }
                            }
                            addJsonObject {
                                put("type", "text")
                                put("text", "Is this image an authentic real-world photograph, or is it AI-generated, synthetic, or manipulated? Analyze carefully.")
                            }
                        }
                    }
                }
            }

            val response: HttpResponse = client.post("$baseUrl/chat/completions") {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $apiKey")
                header("HTTP-Referer", "https://veritasai.app")
                header("X-Title", "VeritasAI")
                setBody(requestBody.toString())
            }

            val responseText = response.bodyAsText()
            Log.d("VeritasAI", "OpenRouter [$model] vision response: ${responseText.take(300)}")
            val responseJson = json.parseToJsonElement(responseText).jsonObject

            if (responseJson.containsKey("error")) {
                val errorMsg = responseJson["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "Unknown"
                return ModelResult(modelDisplayName(model), "error", 0f, "API Error: $errorMsg")
            }

            val content = responseJson["choices"]?.jsonArray?.get(0)?.jsonObject
                ?.get("message")?.jsonObject
                ?.get("content")?.jsonPrimitive?.content ?: ""

            return parseToModelResult(content, model)

        } catch (e: Exception) {
            Log.e("VeritasAI", "OpenRouter [$model] vision error: ${e.message}")
            return ModelResult(modelDisplayName(model), "error", 0f, "Error: ${e.message}")
        }
    }

    // ── INTERNAL: Call a model via OpenRouter ──────────────────────
    private suspend fun callModel(systemPrompt: String, userContent: String, model: String): OpenAIAnalysisResult {
        try {
            val requestBody = buildJsonObject {
                put("model", model)
                put("temperature", 0.3)
                put("max_tokens", 500)
                putJsonArray("messages") {
                    addJsonObject {
                        put("role", "system")
                        put("content", systemPrompt)
                    }
                    addJsonObject {
                        put("role", "user")
                        put("content", userContent)
                    }
                }
            }

            val response: HttpResponse = client.post("$baseUrl/chat/completions") {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $apiKey")
                header("HTTP-Referer", "https://veritasai.app")
                header("X-Title", "VeritasAI")
                setBody(requestBody.toString())
            }

            val responseText = response.bodyAsText()
            Log.d("VeritasAI", "OpenRouter [$model] response: ${responseText.take(300)}")
            val responseJson = json.parseToJsonElement(responseText).jsonObject

            if (responseJson.containsKey("error")) {
                val errorMsg = responseJson["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "Unknown"
                return OpenAIAnalysisResult("unknown", 0f, "API Error: $errorMsg", listOf("❌ $errorMsg"))
            }

            val content = responseJson["choices"]?.jsonArray?.get(0)?.jsonObject
                ?.get("message")?.jsonObject
                ?.get("content")?.jsonPrimitive?.content ?: ""

            // Try to parse JSON from response (may have markdown wrappers)
            val cleanContent = content
                .replace("```json", "").replace("```", "")
                .trim()

            val analysisJson = json.parseToJsonElement(cleanContent).jsonObject
            val verdict = analysisJson["verdict"]?.jsonPrimitive?.content ?: "suspicious"
            val confidence = analysisJson["confidence_score"]?.jsonPrimitive?.float ?: 50f
            val explanation = analysisJson["explanation"]?.jsonPrimitive?.content ?: "Analysis completed."
            val signals = analysisJson["signals"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()

            return OpenAIAnalysisResult(
                verdict = verdict.lowercase(),
                confidenceScore = confidence,
                explanation = explanation,
                signals = signals
            )

        } catch (e: Exception) {
            Log.e("VeritasAI", "OpenRouter [$model] error: ${e.message}")
            return OpenAIAnalysisResult(
                verdict = "unknown",
                confidenceScore = 0f,
                explanation = "Failed to connect: ${e.message}",
                signals = listOf("❌ Error: ${e.message}")
            )
        }
    }

    // ── HELPERS ───────────────────────────────────────────────────
    private fun parseToModelResult(content: String, model: String): ModelResult {
        try {
            val cleanContent = content.replace("```json", "").replace("```", "").trim()
            val analysisJson = json.parseToJsonElement(cleanContent).jsonObject
            val verdict = analysisJson["verdict"]?.jsonPrimitive?.content ?: "suspicious"
            val confidence = analysisJson["confidence_score"]?.jsonPrimitive?.float ?: 50f
            val explanation = analysisJson["explanation"]?.jsonPrimitive?.content ?: ""
            val signals = analysisJson["signals"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()

            return ModelResult(
                modelName = modelDisplayName(model),
                verdict = verdict.lowercase(),
                confidence = confidence,
                details = if (signals.isNotEmpty()) signals.joinToString("; ") else explanation
            )
        } catch (e: Exception) {
            return ModelResult(modelDisplayName(model), "error", 0f, "Parse error: ${e.message}")
        }
    }

    private fun modelDisplayName(model: String): String = when {
        model.contains("gemini") -> "🔍 Google Gemini"
        model.contains("gpt") -> "🧠 OpenAI GPT-4o"
        model.contains("llama") -> "🦙 Meta LLaMA"
        model.contains("claude") -> "🟣 Anthropic Claude"
        model.contains("qwen") -> "🌐 Qwen"
        else -> "🤖 $model"
    }
}

/**
 * Structured result from AI analysis.
 */
data class OpenAIAnalysisResult(
    val verdict: String,
    val confidenceScore: Float,
    val explanation: String,
    val signals: List<String>
)
