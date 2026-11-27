package com.familyguard.app.device

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.familyguard.app.FamilyGuardApp
import com.familyguard.app.MainActivity

/**
 * The managed person is always told what is happening: a permanent notification
 * while management is active, plus a visible notification for each remote action.
 */
object Notifier {
    const val SERVICE_ID = 1

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    fun serviceNotification(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, FamilyGuardApp.CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Managed by your family")
            .setContentText("FamilyGuard is active. Tap to see what your family manager can do.")
            .setContentIntent(openApp(ctx))
            .setOngoing(true)
            .build()

    private var nextId = 100

    fun action(ctx: Context, text: String) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val n = NotificationCompat.Builder(ctx, FamilyGuardApp.CHANNEL_ACTIONS)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Family manager action")
            .setContentText(text)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(nextId++, n)
    }
}
