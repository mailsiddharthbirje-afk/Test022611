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
import com.familyguard.app.device.sos.SosActivity
import com.familyguard.app.device.sos.SosReceiver

/**
 * The managed person is always told what is happening: a permanent notification while
 * management is active, plus a visible notification for each remote action.
 */
object Notifier {
    const val SERVICE_ID = 1
    const val ADMIN_SERVICE_ID = 2
    const val ASSIST_ID = 3
    private const val SOS_ID = 4

    private fun openApp(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    private fun sosAction(ctx: Context) = NotificationCompat.Action(
        android.R.drawable.ic_dialog_alert, "SOS",
        PendingIntent.getBroadcast(ctx, 1, Intent(ctx, SosReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
    )

    fun serviceNotification(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, FamilyGuardApp.CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Managed by your family")
            .setContentText("FamilyGuard is active. Tap SOS in an emergency.")
            .setContentIntent(openApp(ctx))
            .addAction(sosAction(ctx))
            .setOngoing(true)
            .build()

    fun adminServiceNotification(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, FamilyGuardApp.CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("FamilyGuard Admin")
            .setContentText("Watching for SOS and family alerts")
            .setContentIntent(openApp(ctx))
            .addAction(sosAction(ctx))
            .setOngoing(true)
            .build()

    private fun canNotify(ctx: Context) = ContextCompat.checkSelfPermission(
        ctx, Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED

    private var nextId = 100

    fun action(ctx: Context, text: String) = post(ctx, FamilyGuardApp.CHANNEL_ACTIONS, "Family admin action", text)

    fun alert(ctx: Context, title: String, text: String) = post(ctx, FamilyGuardApp.CHANNEL_ALERTS, title, text)

    private fun post(ctx: Context, channel: String, title: String, text: String) {
        if (!canNotify(ctx)) return
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(nextId++, n)
    }

    fun sos(ctx: Context, sosId: String, fromName: String) {
        if (!canNotify(ctx)) return
        val full = PendingIntent.getActivity(
            ctx, 2, SosActivity.intent(ctx, sosId, fromName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, FamilyGuardApp.CHANNEL_SOS)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("SOS from $fromName")
            .setContentText("Tap to see location and respond")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setOngoing(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(SOS_ID, n)
    }

    fun clearSos(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(SOS_ID)
}
