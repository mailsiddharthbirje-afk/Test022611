package com.familyguard.app.device

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentChange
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
 * Runs on the managed device. Listens to its command queue in Firestore,
 * executes commands, and reports status every 15 minutes.
 */
class CommandService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var registration: ListenerRegistration? = null
    private val inFlight = mutableSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val type = if (hasLocation) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        ServiceCompat.startForeground(this, Notifier.SERVICE_ID, Notifier.serviceNotification(this), type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            Log.w(TAG, "Not signed in; stopping")
            stopSelf()
            return START_NOT_STICKY
        }
        if (registration == null) listen(uid, Prefs.deviceId(this))
        return START_STICKY
    }

    private fun listen(uid: String, deviceId: String) {
        val executor = CommandExecutor(applicationContext, uid, deviceId)
        registration = Repo.commands(uid, deviceId)
            .whereEqualTo("status", "pending")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.e(TAG, "Command listener error", err)
                    return@addSnapshotListener
                }
                snap?.documentChanges
                    ?.filter { it.type == DocumentChange.Type.ADDED }
                    ?.forEach { handle(executor, it.document) }
            }

        scope.launch {
            while (isActive) {
                runCatching { StatusReporter.report(applicationContext, uid, deviceId, withLocation = true) }
                    .onFailure { Log.e(TAG, "Status report failed", it) }
                delay(15 * 60 * 1000L)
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
                        runCatching(o.after).onFailure { Log.e(TAG, "Post-action failed", it) }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Command ${doc.id} failed", e)
            } finally {
                inFlight.remove(doc.id)
            }
        }
    }

    private suspend fun finish(ref: com.google.firebase.firestore.DocumentReference, message: String) {
        ref.update(
            mapOf(
                "status" to if (message.startsWith("ERROR")) "failed" else "done",
                "result" to message,
                "completedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    override fun onDestroy() {
        registration?.remove()
        scope.cancel()
        Ringer.stop()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "CommandService"

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, CommandService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, CommandService::class.java))
        }
    }
}
