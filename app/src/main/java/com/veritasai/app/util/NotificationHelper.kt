package com.veritasai.app.util

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.veritasai.app.MainActivity
import com.veritasai.app.VeritasAIApp
import com.veritasai.app.data.models.Verdict
import com.veritasai.app.data.models.displayLabel

/**
 * Helper for creating and showing push notifications.
 * Used by SmsReceiver to alert users about spam/scam SMS.
 */
object NotificationHelper {

    fun showSpamAlert(
        context: Context,
        sender: String,
        verdict: Verdict,
        confidence: Float,
        message: String
    ) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (verdict) {
            Verdict.FAKE -> "🚨 Scam SMS Detected!"
            Verdict.SUSPICIOUS -> "⚠️ Suspicious SMS Received"
            Verdict.REAL -> "✅ SMS appears safe"
        }

        val body = buildString {
            appendLine("From: $sender")
            appendLine("Verdict: ${verdict.displayLabel()} (${confidence.toInt()}% confidence)")
            appendLine("\"${message}...\"")
        }

        val notification = NotificationCompat.Builder(context, VeritasAIApp.SMS_ALERT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText("From $sender — Tap to view details")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVibrate(longArrayOf(0, 250, 100, 250))
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }
}
