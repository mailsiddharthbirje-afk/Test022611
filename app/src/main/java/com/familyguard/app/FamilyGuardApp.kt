package com.familyguard.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager

class FamilyGuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SERVICE, "Family management", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shows that this device is managed by your family" }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ACTIONS, "Family manager actions", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Tells you when your family manager performs an action on this device" }
        )
    }

    companion object {
        const val CHANNEL_SERVICE = "service"
        const val CHANNEL_ACTIONS = "actions"
    }
}
