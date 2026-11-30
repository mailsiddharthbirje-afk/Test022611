package com.familyguard.app.parent

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.familyguard.app.data.AlertTypes
import com.familyguard.app.data.Repo
import com.familyguard.app.device.Notifier
import com.familyguard.app.device.Session
import com.familyguard.app.device.sos.SosManager
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.ListenerRegistration

/**
 * Runs on the admin's phone so SOS and family alerts arrive even when the app is closed
 * (no paid push service needed). Shows a small permanent notification.
 */
class AdminAlertService : Service() {
    private val regs = mutableListOf<ListenerRegistration>()
    private val notified = mutableSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ServiceCompat.startForeground(this, Notifier.ADMIN_SERVICE_ID, Notifier.adminServiceNotification(this),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uid = Session.uid(this) ?: run { stopSelf(); return START_NOT_STICKY }
        if (regs.isNotEmpty()) return START_STICKY

        regs += Repo.sos(uid).whereEqualTo("active", true).addSnapshotListener { snap, _ ->
            if (snap != null) SosManager.onActive(applicationContext, snap.documents.map { Repo.sosFrom(it) })
        }

        regs += Repo.alerts(uid).whereEqualTo("ack", false).addSnapshotListener { snap, _ ->
            snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { ch ->
                val a = Repo.alertFrom(ch.document)
                if (!notified.add(a.id)) return@forEach
                if (System.currentTimeMillis() - a.at > 24 * 60 * 60 * 1000) return@forEach
                val title = when (a.type) {
                    AlertTypes.POWER_OFF -> "${a.deviceName} was switched off"
                    AlertTypes.POWER_ON -> "${a.deviceName} was switched on"
                    AlertTypes.UPDATE_AVAILABLE -> "System update for ${a.deviceName}"
                    AlertTypes.POLICY_ERROR -> "Problem on ${a.deviceName}"
                    else -> a.deviceName
                }
                Notifier.alert(applicationContext, title, a.message)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        regs.forEach { it.remove() }
        super.onDestroy()
    }

    companion object {
        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, AdminAlertService::class.java))
        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, AdminAlertService::class.java))
    }
}
