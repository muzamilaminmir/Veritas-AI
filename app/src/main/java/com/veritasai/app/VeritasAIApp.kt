package com.veritasai.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

/**
 * VeritasAI Application class.
 * Initializes app-wide services and notification channels.
 */
class VeritasAIApp : Application() {

    companion object {
        const val SMS_ALERT_CHANNEL_ID = "sms_alert_channel"
        const val SMS_ALERT_CHANNEL_NAME = "SMS Spam Alerts"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    /**
     * Creates notification channels for Android 8.0+ (API 26+).
     * Required for SMS spam alert notifications.
     */
    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val smsAlertChannel = NotificationChannel(
                SMS_ALERT_CHANNEL_ID,
                SMS_ALERT_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when spam or scam SMS messages are detected"
                enableVibration(true)
                enableLights(true)
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(smsAlertChannel)
        }
    }
}
