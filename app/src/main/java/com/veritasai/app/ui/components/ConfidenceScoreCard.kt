package com.veritasai.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritasai.app.data.models.Verdict
import com.veritasai.app.ui.theme.*

/**
 * Animated circular confidence score indicator.
 * Shows a colored arc that animates from 0 to the actual score.
 */
@Composable
fun ConfidenceScoreCard(
    score: Float, // 0f to 100f
    verdict: Verdict,
    size: Dp = 140.dp,
    strokeWidth: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    var animationPlayed by remember { mutableStateOf(false) }
    val animatedScore by animateFloatAsState(
        targetValue = if (animationPlayed) score else 0f,
        animationSpec = tween(durationMillis = 1200, delayMillis = 200),
        label = "score_animation"
    )

    LaunchedEffect(true) { animationPlayed = true }

    val scoreColor = when (verdict) {
        Verdict.REAL -> VerdictReal
        Verdict.SUSPICIOUS -> VerdictSuspicious
        Verdict.FAKE -> VerdictFake
    }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Background track
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            )
        }

        // Score arc
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawArc(
                color = scoreColor,
                startAngle = -90f,
                sweepAngle = (animatedScore / 100f) * 360f,
                useCenter = false,
                style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            )
        }

        // Score text
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${animatedScore.toInt()}%",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = scoreColor
            )
            Text(
                text = "Confidence",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
