package com.familyguard.app.data

import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

data class DeviceInfo(
    val id: String,
    val name: String,
    val model: String,
    val androidVersion: String,
    val isDeviceOwner: Boolean,
    val battery: Int,
    val charging: Boolean,
    val network: String,
    val wifiEnabled: Boolean,
    val bluetoothEnabled: Boolean,
    val locationEnabled: Boolean,
    val ringerMode: String,
    val backupEnabled: Boolean,
    val soundControlReady: Boolean,
    val assistReady: Boolean,
    val lat: Double?,
    val lng: Double?,
    val accuracy: Double?,
    val locationTime: Long?,
    val lastSeen: Long?,
    val restrictions: Map<String, Boolean>,
    val updatePolicy: String,
    val pendingUpdate: String?,
    val policyAppliedVersion: Long,
    val policyErrors: List<String>,
    val poweredOff: Boolean,
) {
    val isOnline: Boolean
        get() = !poweredOff && lastSeen != null && System.currentTimeMillis() - lastSeen < 20 * 60 * 1000

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun from(d: DocumentSnapshot) = DeviceInfo(
            id = d.id,
            name = d.getString("name") ?: "Device",
            model = d.getString("model") ?: "",
            androidVersion = d.getString("androidVersion") ?: "",
            isDeviceOwner = d.getBoolean("isDeviceOwner") ?: false,
            battery = d.getLong("battery")?.toInt() ?: -1,
            charging = d.getBoolean("charging") ?: false,
            network = d.getString("network") ?: "unknown",
            wifiEnabled = d.getBoolean("wifiEnabled") ?: false,
            bluetoothEnabled = d.getBoolean("bluetoothEnabled") ?: false,
            locationEnabled = d.getBoolean("locationEnabled") ?: false,
            ringerMode = d.getString("ringerMode") ?: "",
            backupEnabled = d.getBoolean("backupEnabled") ?: false,
            soundControlReady = d.getBoolean("soundControlReady") ?: false,
            assistReady = d.getBoolean("assistReady") ?: false,
            lat = d.getDouble("lat"),
            lng = d.getDouble("lng"),
            accuracy = d.getDouble("accuracy"),
            locationTime = d.getLong("locationTime"),
            lastSeen = d.getTimestamp("lastSeen")?.toDate()?.time,
            restrictions = (d.get("restrictions") as? Map<String, Boolean>).orEmpty(),
            updatePolicy = d.getString("updatePolicy") ?: UpdateModes.DEFAULT,
            pendingUpdate = d.getString("pendingUpdate"),
            policyAppliedVersion = d.getLong("policyAppliedVersion") ?: -1,
            policyErrors = (d.get("policyErrors") as? List<String>).orEmpty(),
            poweredOff = d.getBoolean("poweredOff") ?: false,
        )
    }
}

data class CommandInfo(val id: String, val type: String, val status: String, val result: String?, val createdAt: Long?)

data class AppEntry(
    val pkg: String,
    val label: String,
    val version: String,
    val locked: Boolean,
    val system: Boolean,
    val category: String?,   // "gallery" | "files" | null
    val fromPlay: Boolean,
)

data class AlertInfo(
    val id: String, val type: String, val deviceName: String, val message: String, val at: Long, val ack: Boolean,
)

data class SosInfo(
    val id: String, val from: String, val fromName: String, val lat: Double?, val lng: Double?, val at: Long,
)

data class AssistFrame(val jpg: ByteArray, val w: Int, val h: Int, val ts: Long, val active: Boolean)

/**
 * Firestore layout (everything under the admin's account uid, see firestore.rules):
 *   families/{uid}/devices/{id}                   device status (written by device)
 *   families/{uid}/devices/{id}/config/policy     desired settings (written by admin)
 *   families/{uid}/devices/{id}/commands/{c}      one-off command queue
 *   families/{uid}/devices/{id}/meta/apps         installed apps snapshot
 *   families/{uid}/devices/{id}/assist/frame      latest remote-assist screen image
 *   families/{uid}/devices/{id}/assistInput/{e}   remote-assist taps from admin
 *   families/{uid}/alerts/{a}                     alerts for the admin
 *   families/{uid}/sos/{s}                        active SOS events (all phones listen)
 */
object Repo {
    private val db get() = FirebaseFirestore.getInstance()

    fun family(uid: String) = db.collection("families").document(uid)
    fun devices(uid: String) = family(uid).collection("devices")
    fun device(uid: String, id: String) = devices(uid).document(id)
    fun policyDoc(uid: String, id: String) = device(uid, id).collection("config").document("policy")
    fun commands(uid: String, id: String) = device(uid, id).collection("commands")
    fun appsDoc(uid: String, id: String) = device(uid, id).collection("meta").document("apps")
    fun assistFrame(uid: String, id: String) = device(uid, id).collection("assist").document("frame")
    fun assistInput(uid: String, id: String) = device(uid, id).collection("assistInput")
    fun alerts(uid: String) = family(uid).collection("alerts")
    fun sos(uid: String) = family(uid).collection("sos")

    // ---------- writes ----------

    suspend fun sendCommand(uid: String, id: String, type: String, args: Map<String, Any?> = emptyMap()) {
        commands(uid, id).add(
            mapOf("type" to type, "args" to args, "status" to "pending", "result" to null,
                "createdAt" to FieldValue.serverTimestamp())
        ).await()
    }

    /** Merge-updates the desired policy and bumps its version so the device knows to re-apply. */
    suspend fun updatePolicy(uid: String, id: String, fields: Map<String, Any?>) {
        policyDoc(uid, id).set(
            fields + mapOf("version" to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp()),
            SetOptions.merge()
        ).await()
    }

    suspend fun mergeDevice(uid: String, id: String, data: Map<String, Any?>) {
        device(uid, id).set(data, SetOptions.merge()).await()
    }

    fun addAlert(uid: String, type: String, deviceId: String, deviceName: String, message: String) {
        // Not awaited on purpose: with offline persistence this is queued and sent when back online.
        alerts(uid).add(
            mapOf("type" to type, "deviceId" to deviceId, "deviceName" to deviceName, "message" to message,
                "at" to System.currentTimeMillis(), "ack" to false, "createdAt" to FieldValue.serverTimestamp())
        )
    }

    suspend fun ackAllAlerts(uid: String) {
        val snap = alerts(uid).whereEqualTo("ack", false).get().await()
        if (snap.isEmpty) return
        val batch = db.batch()
        snap.documents.forEach { batch.update(it.reference, "ack", true) }
        batch.commit().await()
    }

    suspend fun sendSos(uid: String, from: String, fromName: String, lat: Double?, lng: Double?) {
        sos(uid).add(
            mapOf("from" to from, "fromName" to fromName, "lat" to lat, "lng" to lng, "active" to true,
                "at" to System.currentTimeMillis(), "createdAt" to FieldValue.serverTimestamp())
        ).await()
    }

    suspend fun resolveSos(uid: String, sosId: String) {
        sos(uid).document(sosId).update("active", false).await()
    }

    suspend fun sendAssistInput(uid: String, id: String, event: Map<String, Any?>) {
        assistInput(uid, id).add(event + ("ts" to System.currentTimeMillis())).await()
    }

    // ---------- flows ----------

    fun devicesFlow(uid: String): Flow<List<DeviceInfo>> = callbackFlow {
        val reg = devices(uid).addSnapshotListener { snap, _ ->
            if (snap != null) trySend(snap.documents.map { DeviceInfo.from(it) }.sortedBy { it.name })
        }
        awaitClose { reg.remove() }
    }

    fun deviceFlow(uid: String, id: String): Flow<DeviceInfo?> = callbackFlow {
        val reg = device(uid, id).addSnapshotListener { snap, _ ->
            trySend(if (snap != null && snap.exists()) DeviceInfo.from(snap) else null)
        }
        awaitClose { reg.remove() }
    }

    fun policyFlow(uid: String, id: String): Flow<DevicePolicy> = callbackFlow {
        val reg = policyDoc(uid, id).addSnapshotListener { snap, _ -> trySend(DevicePolicy.from(snap)) }
        awaitClose { reg.remove() }
    }

    fun commandsFlow(uid: String, id: String): Flow<List<CommandInfo>> = callbackFlow {
        val reg = commands(uid, id).orderBy("createdAt", Query.Direction.DESCENDING).limit(20)
            .addSnapshotListener { snap, _ ->
                if (snap != null) trySend(snap.documents.map {
                    CommandInfo(it.id, it.getString("type") ?: "?", it.getString("status") ?: "?",
                        it.getString("result"), it.getTimestamp("createdAt")?.toDate()?.time)
                })
            }
        awaitClose { reg.remove() }
    }

    @Suppress("UNCHECKED_CAST")
    fun appsFlow(uid: String, id: String): Flow<List<AppEntry>> = callbackFlow {
        val reg = appsDoc(uid, id).addSnapshotListener { snap, _ ->
            val list = (snap?.get("apps") as? List<Map<String, Any?>>).orEmpty().map {
                AppEntry(
                    pkg = it["pkg"] as? String ?: "",
                    label = it["label"] as? String ?: "",
                    version = it["version"] as? String ?: "",
                    locked = it["locked"] as? Boolean ?: false,
                    system = it["system"] as? Boolean ?: false,
                    category = it["category"] as? String,
                    fromPlay = it["fromPlay"] as? Boolean ?: false,
                )
            }
            trySend(list.sortedBy { it.label.lowercase() })
        }
        awaitClose { reg.remove() }
    }

    fun alertsFlow(uid: String): Flow<List<AlertInfo>> = callbackFlow {
        val reg = alerts(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { snap, _ ->
                if (snap != null) trySend(snap.documents.map { alertFrom(it) })
            }
        awaitClose { reg.remove() }
    }

    fun activeSosFlow(uid: String): Flow<List<SosInfo>> = callbackFlow {
        val reg = sos(uid).whereEqualTo("active", true).addSnapshotListener { snap, _ ->
            if (snap != null) trySend(snap.documents.map { sosFrom(it) })
        }
        awaitClose { reg.remove() }
    }

    fun assistFrameFlow(uid: String, id: String): Flow<AssistFrame?> = callbackFlow {
        val reg = assistFrame(uid, id).addSnapshotListener { snap, _ ->
            val blob = snap?.getBlob("jpg")
            trySend(
                if (snap == null || blob == null) null
                else AssistFrame(
                    blob.toBytes(), snap.getLong("w")?.toInt() ?: 1, snap.getLong("h")?.toInt() ?: 1,
                    snap.getLong("ts") ?: 0, snap.getBoolean("active") ?: false
                )
            )
        }
        awaitClose { reg.remove() }
    }

    fun alertFrom(d: DocumentSnapshot) = AlertInfo(
        d.id, d.getString("type") ?: "", d.getString("deviceName") ?: "", d.getString("message") ?: "",
        d.getLong("at") ?: 0, d.getBoolean("ack") ?: false
    )

    fun sosFrom(d: DocumentSnapshot) = SosInfo(
        d.id, d.getString("from") ?: "", d.getString("fromName") ?: "", d.getDouble("lat"), d.getDouble("lng"),
        d.getLong("at") ?: 0
    )

    fun frameData(jpg: ByteArray, w: Int, h: Int) = mapOf(
        "jpg" to Blob.fromBytes(jpg), "w" to w, "h" to h, "ts" to System.currentTimeMillis(), "active" to true
    )
}
