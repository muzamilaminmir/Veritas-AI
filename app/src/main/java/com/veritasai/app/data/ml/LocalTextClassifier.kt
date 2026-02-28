package com.veritasai.app.data.ml

import android.content.Context
import android.util.Log
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * On-device SMS/text spam detection using a TFLite model
 * trained on the VeritasAI SMS dataset.
 *
 * - Runs entirely offline (no API key or internet needed)
 * - Input:  Raw text string → TF-IDF vector (5000 features)
 * - Output: probability of being spam/scam
 *
 * Classes: [Safe=0, Scam=1]
 */
class LocalTextClassifier(private val context: Context) {

    companion object {
        private const val TAG = "VeritasAI-TextML"
        private const val MODEL_FILE = "sms_spam_detector.tflite"
        private const val VOCAB_FILE = "tfidf_vocab.json"
    }

    private var interpreter: Interpreter? = null
    private var vocab: List<String> = emptyList()
    private var wordToIdx: Map<String, Int> = emptyMap()
    private var docFreq: Map<String, Int> = emptyMap()
    private var nDocsTrained: Int = 1
    private var maxFeatures: Int = 5000
    private var isLoaded = false

    /**
     * Load the TFLite model and vocabulary. Returns true if successful.
     */
    fun loadModel(): Boolean {
        if (isLoaded) return true
        return try {
            // Load TFLite model
            val modelBuffer = loadAssetFile(MODEL_FILE)
            interpreter = Interpreter(modelBuffer)

            // Load vocabulary
            val vocabJson = context.assets.open(VOCAB_FILE).bufferedReader().readText()
            val json = JSONObject(vocabJson)

            maxFeatures = json.getInt("max_features")
            nDocsTrained = json.getInt("n_docs_trained")

            // Parse vocab list
            val vocabArray = json.getJSONArray("vocab")
            val vocabList = mutableListOf<String>()
            for (i in 0 until vocabArray.length()) {
                vocabList.add(vocabArray.getString(i))
            }
            vocab = vocabList

            // Parse word_to_idx
            val idxObj = json.getJSONObject("word_to_idx")
            val idxMap = mutableMapOf<String, Int>()
            for (key in idxObj.keys()) {
                idxMap[key] = idxObj.getInt(key)
            }
            wordToIdx = idxMap

            // Parse doc_freq
            val dfObj = json.getJSONObject("doc_freq")
            val dfMap = mutableMapOf<String, Int>()
            for (key in dfObj.keys()) {
                dfMap[key] = dfObj.getInt(key)
            }
            docFreq = dfMap

            isLoaded = true
            Log.d(TAG, "✅ Text model loaded (vocab=${vocab.size}, features=$maxFeatures)")
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to load text model: ${e.message}")
            false
        }
    }

    /**
     * Classify a text message as safe or scam.
     * Returns a pair of (scamProbability: Float, verdict: String).
     */
    fun classify(text: String): TextClassificationResult {
        if (!isLoaded && !loadModel()) {
            return TextClassificationResult(0.5f, "error", "Text model not loaded")
        }

        return try {
            // Preprocess text
            val cleaned = cleanText(text)
            val tokens = cleaned.split(" ").filter { it.isNotBlank() }

            // Build TF-IDF vector
            val tfidfVector = buildTfidfVector(tokens)

            // Run inference
            val outputBuffer = Array(1) { FloatArray(1) }
            interpreter!!.run(tfidfVector, outputBuffer)

            val scamProbability = outputBuffer[0][0]

            Log.d(TAG, "Text inference: P(scam)=$scamProbability for \"${text.take(50)}...\"")

            val verdict: String
            val details: String

            if (scamProbability > 0.6f) {
                verdict = "fake"  // maps to scam/spam
                details = "On-device ML detected spam/scam patterns (${String.format("%.1f", scamProbability * 100)}% confidence)"
            } else if (scamProbability < 0.3f) {
                verdict = "real"  // maps to safe
                details = "On-device ML found no spam indicators (${String.format("%.1f", (1 - scamProbability) * 100)}% safe)"
            } else {
                verdict = "suspicious"
                details = "On-device ML borderline result (${String.format("%.1f", scamProbability * 100)}% scam probability)"
            }

            TextClassificationResult(scamProbability, verdict, details)
        } catch (e: Exception) {
            Log.e(TAG, "Text inference failed: ${e.message}", e)
            TextClassificationResult(0.5f, "error", "Inference error: ${e.message}")
        }
    }

    /**
     * Clean and normalize text (matches Python training preprocessing).
     */
    private fun cleanText(text: String): String {
        var cleaned = text.lowercase()
        cleaned = cleaned.replace(Regex("""http\S+|www\.\S+"""), " URL ")
        cleaned = cleaned.replace(Regex("""\b\d{5,}\b"""), " NUMBER ")
        cleaned = cleaned.replace(Regex("""[£$₹]\d+"""), " MONEY ")
        cleaned = cleaned.replace(Regex("""\b\d{10,}\b"""), " PHONE ")
        cleaned = cleaned.replace(Regex("""[^\w\s]"""), " ")
        cleaned = cleaned.replace(Regex("""\s+"""), " ").trim()
        return cleaned
    }

    /**
     * Build a TF-IDF feature vector from tokens.
     */
    private fun buildTfidfVector(tokens: List<String>): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(4 * maxFeatures)
        buffer.order(ByteOrder.nativeOrder())

        val vector = FloatArray(maxFeatures)
        val tokenCounts = mutableMapOf<String, Int>()
        for (token in tokens) {
            tokenCounts[token] = (tokenCounts[token] ?: 0) + 1
        }

        val docLen = tokens.size.coerceAtLeast(1)

        for ((token, count) in tokenCounts) {
            val idx = wordToIdx[token] ?: continue
            if (idx < maxFeatures) {
                val tfScore = count.toFloat() / docLen
                val df = docFreq[token] ?: 0
                val idfScore = ln(((nDocsTrained + 1).toFloat() / (df + 1))) + 1f
                vector[idx] = tfScore * idfScore
            }
        }

        // L2 normalize
        var norm = 0f
        for (v in vector) norm += v * v
        norm = sqrt(norm)
        if (norm > 0f) {
            for (i in vector.indices) vector[i] /= norm
        }

        for (v in vector) buffer.putFloat(v)
        buffer.rewind()
        return buffer
    }

    private fun loadAssetFile(fileName: String): MappedByteBuffer {
        val assetDescriptor = context.assets.openFd(fileName)
        val inputStream = FileInputStream(assetDescriptor.fileDescriptor)
        val channel = inputStream.channel
        return channel.map(
            FileChannel.MapMode.READ_ONLY,
            assetDescriptor.startOffset,
            assetDescriptor.declaredLength
        )
    }

    fun close() {
        interpreter?.close()
        interpreter = null
        isLoaded = false
        Log.d(TAG, "Text model closed")
    }
}

data class TextClassificationResult(
    val scamProbability: Float,
    val verdict: String,
    val details: String
)
