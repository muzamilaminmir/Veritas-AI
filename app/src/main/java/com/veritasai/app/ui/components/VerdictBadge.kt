package com.veritasai.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.veritasai.app.data.models.Verdict
import com.veritasai.app.data.models.displayLabel
import com.veritasai.app.ui.theme.*

/**
 * Verdict badge — colored pill showing "Real", "Suspicious", or "Fake".
 */
@Composable
fun VerdictBadge(
    verdict: Verdict,
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor) = when (verdict) {
        Verdict.REAL -> VerdictRealBg to VerdictReal
        Verdict.SUSPICIOUS -> VerdictSuspiciousBg to VerdictSuspicious
        Verdict.FAKE -> VerdictFakeBg to VerdictFake
    }

    Text(
        text = verdict.displayLabel(),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = textColor,
        modifier = modifier
            .background(
                color = bgColor,
                shape = MaterialTheme.shapes.extraSmall
            )
            .padding(horizontal = 16.dp, vertical = 6.dp)
    )
}
