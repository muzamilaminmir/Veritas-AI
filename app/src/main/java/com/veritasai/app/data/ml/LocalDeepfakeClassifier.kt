package com.veritasai.app.data.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.veritasai.app.data.remote.ModelResult
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * On-device deepfake detection using a TFLite MobileNetV2 model
 * trained on the VeritasAI dataset.
 *
 * - Runs entirely offline (no API key or internet needed)
 * - Input:  224×224 RGB image
 * - Output: probability of being "Real" (class 1)
 *
 * Classes: [Fake=0, Real=1]
 */
class LocalDeepfakeClassifier(private val context: Context) {

    companion object {
        private const val TAG = "VeritasAI-Local"
        private const val MODEL_FILE = "deepfake_detector.tflite"
        private const val IMG_SIZE = 224
    }

    private var interpreter: Interpreter? = null

    /**
     * Load the TFLite model. Call once (e.g. in ViewModel init).
     * Returns true if successful.
     */
    fun loadModel(): Boolean {
        return try {
            val modelBuffer = loadModelFile()
            interpreter = Interpreter(modelBuffer)
            Log.d(TAG, "✅ TFLite model loaded successfully")
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to load TFLite model: ${e.message}")
            false
        }
    }

    /**
     * Run inference on raw image bytes.
     * Returns a ModelResult compatible with MultiModelAggregator.
     */
    fun classify(imageBytes: ByteArray): ModelResult {
        val interp = interpreter
        if (interp == null) {
            Log.w(TAG, "Model not loaded, attempting to load...")
            if (!loadModel()) {
                return ModelResult(
                    modelName = "🧠 On-Device CNN",
                    verdict = "error",
                    confidence = 0f,
                    details = "Failed to load local model"
                )
            }
        }

        return try {
            // Decode image bytes to Bitmap
            val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                ?: return ModelResult(
                    modelName = "🧠 On-Device CNN",
                    verdict = "error",
                    confidence = 0f,
                    details = "Could not decode image"
                )

            // Resize to model input size (224×224)
            val resized = Bitmap.createScaledBitmap(bitmap, IMG_SIZE, IMG_SIZE, true)

            // Convert to float buffer with MobileNetV2 preprocessing [-1, 1]
            val inputBuffer = preprocessImage(resized)

            // Run inference
            val output = Array(1) { FloatArray(1) }
            interpreter!!.run(inputBuffer, output)

            val realProbability = output[0][0]   // Sigmoid output: P(Real)
            val fakeProbability = 1f - realProbability

            Log.d(TAG, "Inference result: P(Real)=$realProbability, P(Fake)=$fakeProbability")

            // Determine verdict
            val verdict: String
            val confidence: Float
            val details: String

            if (realProbability > 0.6f) {
                verdict = "real"
                confidence = (realProbability * 100f).coerceIn(60f, 98f)
                details = "On-device CNN detected authentic content (${String.format("%.1f", realProbability * 100)}% real)"
            } else if (realProbability < 0.4f) {
                verdict = "fake"
                confidence = (fakeProbability * 100f).coerceIn(60f, 98f)
                details = "On-device CNN detected potential AI-generated content (${String.format("%.1f", fakeProbability * 100)}% fake)"
            } else {
                verdict = "suspicious"
                confidence = (50f + Math.abs(realProbability - 0.5f) * 100f).coerceIn(45f, 70f)
                details = "On-device CNN inconclusive — borderline result (${String.format("%.1f", realProbability * 100)}% real)"
            }

            // Clean up
            if (resized != bitmap) resized.recycle()
            bitmap.recycle()

            ModelResult(
                modelName = "🧠 On-Device CNN",
                verdict = verdict,
                confidence = confidence,
                details = details
            )
        } catch (e: Exception) {
            Log.e(TAG, "Inference failed: ${e.message}", e)
            ModelResult(
                modelName = "🧠 On-Device CNN",
                verdict = "error",
                confidence = 0f,
                details = "Inference error: ${e.message}"
            )
        }
    }

    /**
     * Convert bitmap to a float ByteBuffer with raw [0, 255] values.
     * NOTE: The TFLite model has MobileNetV2's preprocess_input baked in,
     * so we must NOT manually normalize to [-1, 1] — that causes double
     * preprocessing and breaks all predictions.
     */
    private fun preprocessImage(bitmap: Bitmap): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(4 * IMG_SIZE * IMG_SIZE * 3)
        buffer.order(ByteOrder.nativeOrder())

        val pixels = IntArray(IMG_SIZE * IMG_SIZE)
        bitmap.getPixels(pixels, 0, IMG_SIZE, 0, 0, IMG_SIZE, IMG_SIZE)

        for (pixel in pixels) {
            // Raw [0, 255] — model handles preprocessing internally
            val r = ((pixel shr 16) and 0xFF).toFloat()
            val g = ((pixel shr 8) and 0xFF).toFloat()
            val b = (pixel and 0xFF).toFloat()
            buffer.putFloat(r)
            buffer.putFloat(g)
            buffer.putFloat(b)
        }

        buffer.rewind()
        return buffer
    }

    /**
     * Memory-map the TFLite model from assets for efficient loading.
     */
    private fun loadModelFile(): MappedByteBuffer {
        val assetDescriptor = context.assets.openFd(MODEL_FILE)
        val inputStream = FileInputStream(assetDescriptor.fileDescriptor)
        val channel = inputStream.channel
        return channel.map(
            FileChannel.MapMode.READ_ONLY,
            assetDescriptor.startOffset,
            assetDescriptor.declaredLength
        )
    }

    /**
     * Release model resources.
     */
    fun close() {
        interpreter?.close()
        interpreter = null
        Log.d(TAG, "TFLite model closed")
    }
}
