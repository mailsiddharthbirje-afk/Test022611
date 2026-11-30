package com.familyguard.app.device

import android.Manifest
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.familyguard.app.data.AlertTypes
import com.familyguard.app.data.DevicePolicy
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
import com.familyguard.app.device.sos.SosManager
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Runs on each family phone. It:
 *  - keeps the phone matching the admin's desired policy (re-applied on every change and on reconnect),
 *  - runs one-off commands from the queue,
 *  - listens for family SOS,
 *  - reports status every 15 minutes and alerts the admin when the phone powers off/on.
 */
class CommandService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val regs = mutableListOf<ListenerRegistration>()
    private val inFlight = mutableSetOf<String>()
    private var policy = DevicePolicy()
    private var uid: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val type = if (hasLocation) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        ServiceCompat.startForeground(this, Notifier.SERVICE_ID, Notifier.serviceNotification(this), type)

        ContextCompat.registerReceiver(this, systemReceiver, IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_SHUTDOWN)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val u = Session.uid(this)
        if (u == null) {
            Log.w(TAG, "Not signed in; stopping")
            stopSelf()
            return START_NOT_STICKY
        }
        if (uid == null) {
            uid = u
            start(u, Prefs.deviceId(this))
        }
        return START_STICKY
    }

    private fun start(uid: String, deviceId: String) {
        val executor = CommandExecutor(applicationContext, uid, deviceId)

        // 1) Desired policy — Firestore delivers the latest version whenever we (re)connect.
        regs += Repo.policyDoc(uid, deviceId).addSnapshotListener { snap, err ->
            if (err != null || snap == null) return@addSnapshotListener
            policy = DevicePolicy.from(snap)
            applyPolicy(uid, deviceId)
        }

        // 2) One-off command queue.
        regs += Repo.commands(uid, deviceId).whereEqualTo("status", "pending")
            .addSnapshotListener { snap, err ->
                if (err != null) { Log.e(TAG, "commands", err); return@addSnapshotListener }
                snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }
                    ?.forEach { handle(executor, it.document) }
            }

        // 3) Family SOS.
        regs += Repo.sos(uid).whereEqualTo("active", true).addSnapshotListener { snap, _ ->
            if (snap != null) SosManager.onActive(applicationContext, snap.documents.map { Repo.sosFrom(it) })
        }

        // 4) Periodic status + update gate.
        scope.launch {
            while (isActive) {
                runCatching { StatusReporter.report(applicationContext, uid, deviceId, withLocation = true) }
                    .onFailure { Log.e(TAG, "status", it) }
                runCatching { UpdateGate.evaluate(applicationContext, policy) }
                runCatching { UpdateGate.onUpdatePending(applicationContext) }
                delay(15 * 60 * 1000L)
            }
        }
    }

    private fun applyPolicy(uid: String, deviceId: String) {
        val errors = PolicyEnforcer.apply(applicationContext, policy)
        Repo.device(uid, deviceId).set(
            mapOf(
                "policyAppliedVersion" to policy.version,
                "policyErrors" to errors,
                "policyAppliedAt" to FieldValue.serverTimestamp(),
            ),
            com.google.firebase.firestore.SetOptions.merge()
        )
        scope.launch { runCatching { StatusReporter.report(applicationContext, uid, deviceId, withLocation = false) } }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val u = uid ?: return
            val id = Prefs.deviceId(context)
            when (intent.action) {
                // Sound mode locked by admin: put it back if the user changed it.
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val want = policy.ringer
                    if (policy.lockRinger && want != null) {
                        runCatching { com.familyguard.app.admin.PolicyManager(context).setRingerMode(want) }
                    }
                }
                // Power off can't be blocked on Android, but the admin is told. The write is queued
                // locally and reaches the admin as soon as the phone is back online, at the latest.
                Intent.ACTION_SHUTDOWN -> {
                    Repo.device(u, id).update("poweredOff", true)
                    Repo.addAlert(u, AlertTypes.POWER_OFF, id, Prefs.myName(context), "Phone is being switched off")
                }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun handle(executor: CommandExecutor, doc: DocumentSnapshot) {
        if (!inFlight.add(doc.id)) return
        val ref = doc.reference
        val type = doc.getString("type") ?: return
        val args = (doc.get("args") as? Map<String, Any?>).orEmpty()
        scope.launch {
            try {
                ref.update("status", "running").await()
                when (val o = runCatching { executor.execute(type, args, ref.path) }
                    .getOrElse { Outcome.Done("ERROR: ${it.message}") }) {
                    is Outcome.Done -> finish(ref, o.message)
                    is Outcome.Running -> ref.update("result", o.message).await()
                    is Outcome.DoneThen -> {
                        finish(ref, o.message)
                        delay(1500)
                        runCatching(o.after).onFailure { Log.e(TAG, "post-action", it) }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "command ${doc.id}", e)
            } finally {
                inFlight.remove(doc.id)
            }
        }
    }

    private suspend fun finish(ref: DocumentReference, message: String) {
        ref.update(
            mapOf(
                "status" to if (message.startsWith("ERROR")) "failed" else "done",
                "result" to message,
                "completedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(systemReceiver) }
        regs.forEach { it.remove() }
        scope.cancel()
        Ringer.stop()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "CommandService"
        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, CommandService::class.java))
        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, CommandService::class.java))
    }
}
