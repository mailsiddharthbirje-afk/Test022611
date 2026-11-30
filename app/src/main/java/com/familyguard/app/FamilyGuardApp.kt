package com.familyguard.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager

class FamilyGuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SERVICE, "FamilyGuard running", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shows that FamilyGuard is active" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ACTIONS, "Admin actions", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Tells you when the family admin performs an action on this device" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Family alerts", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Device switched off/on, system updates and problems" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SOS, "SOS emergencies", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Emergency SOS from a family member"
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                )
                enableVibration(true)
                setBypassDnd(true)
            }
        )
    }

    companion object {
        const val CHANNEL_SERVICE = "service"
        const val CHANNEL_ACTIONS = "actions"
        const val CHANNEL_ALERTS = "alerts"
        const val CHANNEL_SOS = "sos"
    }
}
