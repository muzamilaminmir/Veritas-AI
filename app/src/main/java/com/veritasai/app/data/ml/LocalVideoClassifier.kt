package com.veritasai.app.data.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/**
 * On-device video deepfake detection using a TFLite MobileNetV2 model.
 *
 * Strategy: Extract N frames from the video, classify each frame,
 * and average the predictions for a per-video verdict.
 *
 * - Runs entirely offline
 * - Input:  224×224 RGB frames extracted from video
 * - Output: probability of being "Real" per frame, averaged
 *
 * Classes: [Fake/AI=0, Real=1]
 */
class LocalVideoClassifier(private val context: Context) {

    companion object {
        private const val TAG = "VeritasAI-VideoML"
        private const val MODEL_FILE = "video_deepfake_detector.tflite"
        private const val IMG_SIZE = 224
        private const val FRAMES_TO_SAMPLE = 8 // Sample 8 frames for inference
    }

    private var interpreter: Interpreter? = null

    fun loadModel(): Boolean {
        return try {
            val modelBuffer = loadModelFile()
            interpreter = Interpreter(modelBuffer)
            Log.d(TAG, "✅ Video TFLite model loaded")
            true
        } catch (e: Exception) {
            Log.e(TAG, "❌ Failed to load video model: ${e.message}")
            false
        }
    }

    /**
     * Classify a video from its URI by extracting and analyzing frames.
     */
    fun classifyFromUri(uri: Uri): VideoClassificationResult {
        if (interpreter == null && !loadModel()) {
            return VideoClassificationResult(0.5f, "error", "Video model not loaded", 0)
        }

        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)

            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L

            if (durationMs <= 0) {
                retriever.release()
                return VideoClassificationResult(0.5f, "error", "Could not read video duration", 0)
            }

            // Sample frames evenly across the video
            val frameScores = mutableListOf<Float>()
            val intervalMs = durationMs / (FRAMES_TO_SAMPLE + 1)

            for (i in 1..FRAMES_TO_SAMPLE) {
                val timeUs = intervalMs * i * 1000 // Convert ms to µs
                val bitmap = retriever.getFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )
                if (bitmap != null) {
                    val score = classifyFrame(bitmap)
                    frameScores.add(score)
                    bitmap.recycle()
                }
            }

            retriever.release()

            if (frameScores.isEmpty()) {
                return VideoClassificationResult(0.5f, "error", "Could not extract video frames", 0)
            }

            // Average frame predictions
            val avgScore = frameScores.average().toFloat()
            val framesAnalyzed = frameScores.size

            Log.d(TAG, "Video: $framesAnalyzed frames analyzed, avg=$avgScore")

            val verdict: String
            val details: String

            if (avgScore > 0.6f) {
                verdict = "real"
                details = "On-device CNN analyzed $framesAnalyzed frames — detected authentic video (${String.format("%.1f", avgScore * 100)}% real)"
            } else if (avgScore < 0.4f) {
                verdict = "fake"
                details = "On-device CNN analyzed $framesAnalyzed frames — detected potential AI-generated video (${String.format("%.1f", (1 - avgScore) * 100)}% fake)"
            } else {
                verdict = "suspicious"
                details = "On-device CNN analyzed $framesAnalyzed frames — borderline result (${String.format("%.1f", avgScore * 100)}% real)"
            }

            VideoClassificationResult(avgScore, verdict, details, framesAnalyzed)
        } catch (e: Exception) {
            Log.e(TAG, "Video inference failed: ${e.message}", e)
            VideoClassificationResult(0.5f, "error", "Video analysis error: ${e.message}", 0)
        }
    }

    /**
     * Classify a single frame (224×224 RGB image).
     */
    private fun classifyFrame(bitmap: Bitmap): Float {
        val resized = Bitmap.createScaledBitmap(bitmap, IMG_SIZE, IMG_SIZE, true)
        val inputBuffer = preprocessFrame(resized)

        val output = Array(1) { FloatArray(1) }
        interpreter!!.run(inputBuffer, output)

        if (resized != bitmap) resized.recycle()
        return output[0][0] // P(Real)
    }

    /**
     * Convert frame to MobileNetV2 input format — raw [0, 255].
     * NOTE: preprocess_input is baked into the TFLite model,
     * so we must NOT manually convert to [-1, 1].
     */
    private fun preprocessFrame(bitmap: Bitmap): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(4 * IMG_SIZE * IMG_SIZE * 3)
        buffer.order(ByteOrder.nativeOrder())

        val pixels = IntArray(IMG_SIZE * IMG_SIZE)
        bitmap.getPixels(pixels, 0, IMG_SIZE, 0, 0, IMG_SIZE, IMG_SIZE)

        for (pixel in pixels) {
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

    fun close() {
        interpreter?.close()
        interpreter = null
        Log.d(TAG, "Video model closed")
    }
}

data class VideoClassificationResult(
    val realProbability: Float,
    val verdict: String,
    val details: String,
    val framesAnalyzed: Int
)
