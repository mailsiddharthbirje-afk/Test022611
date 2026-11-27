package com.familyguard.app.data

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
    val locationEnabled: Boolean,
    val lat: Double?,
    val lng: Double?,
    val accuracy: Double?,
    val locationTime: Long?,
    val lastSeen: Long?,
    val restrictions: Map<String, Boolean>,
    val updatePolicy: String,
    val pendingUpdate: String?,
) {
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
            locationEnabled = d.getBoolean("locationEnabled") ?: false,
            lat = d.getDouble("lat"),
            lng = d.getDouble("lng"),
            accuracy = d.getDouble("accuracy"),
            locationTime = d.getLong("locationTime"),
            lastSeen = d.getTimestamp("lastSeen")?.toDate()?.time,
            restrictions = (d.get("restrictions") as? Map<String, Boolean>) ?: emptyMap(),
            updatePolicy = d.getString("updatePolicy") ?: UpdateModes.DEFAULT,
            pendingUpdate = d.getString("pendingUpdate"),
        )
    }
}

data class CommandInfo(
    val id: String,
    val type: String,
    val status: String,
    val result: String?,
    val createdAt: Long?,
)

data class AppEntry(
    val pkg: String,
    val label: String,
    val version: String,
    val hidden: Boolean,
    val system: Boolean,
)

/**
 * Firestore layout (all under the parent's account uid, see firestore.rules):
 *   families/{uid}/devices/{deviceId}                 device status
 *   families/{uid}/devices/{deviceId}/commands/{id}   command queue
 *   families/{uid}/devices/{deviceId}/meta/apps       installed apps snapshot
 */
object Repo {
    private val db get() = FirebaseFirestore.getInstance()

    fun devices(uid: String) = db.collection("families").document(uid).collection("devices")
    fun device(uid: String, deviceId: String) = devices(uid).document(deviceId)
    fun commands(uid: String, deviceId: String) = device(uid, deviceId).collection("commands")
    fun appsDoc(uid: String, deviceId: String) = device(uid, deviceId).collection("meta").document("apps")

    suspend fun sendCommand(uid: String, deviceId: String, type: String, args: Map<String, Any?> = emptyMap()) {
        commands(uid, deviceId).add(
            mapOf(
                "type" to type,
                "args" to args,
                "status" to "pending",
                "result" to null,
                "createdAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun mergeDevice(uid: String, deviceId: String, data: Map<String, Any?>) {
        device(uid, deviceId).set(data, SetOptions.merge()).await()
    }

    fun devicesFlow(uid: String): Flow<List<DeviceInfo>> = callbackFlow {
        val reg = devices(uid).addSnapshotListener { snap, _ ->
            if (snap != null) trySend(snap.documents.map { DeviceInfo.from(it) }.sortedBy { it.name })
        }
        awaitClose { reg.remove() }
    }

    fun deviceFlow(uid: String, deviceId: String): Flow<DeviceInfo?> = callbackFlow {
        val reg = device(uid, deviceId).addSnapshotListener { snap, _ ->
            trySend(if (snap != null && snap.exists()) DeviceInfo.from(snap) else null)
        }
        awaitClose { reg.remove() }
    }

    fun commandsFlow(uid: String, deviceId: String): Flow<List<CommandInfo>> = callbackFlow {
        val reg = commands(uid, deviceId)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(15)
            .addSnapshotListener { snap, _ ->
                if (snap != null) trySend(snap.documents.map {
                    CommandInfo(
                        id = it.id,
                        type = it.getString("type") ?: "?",
                        status = it.getString("status") ?: "?",
                        result = it.getString("result"),
                        createdAt = it.getTimestamp("createdAt")?.toDate()?.time,
                    )
                })
            }
        awaitClose { reg.remove() }
    }

    @Suppress("UNCHECKED_CAST")
    fun appsFlow(uid: String, deviceId: String): Flow<List<AppEntry>> = callbackFlow {
        val reg = appsDoc(uid, deviceId).addSnapshotListener { snap, _ ->
            val list = (snap?.get("apps") as? List<Map<String, Any?>>).orEmpty().map {
                AppEntry(
                    pkg = it["pkg"] as? String ?: "",
                    label = it["label"] as? String ?: "",
                    version = it["version"] as? String ?: "",
                    hidden = it["hidden"] as? Boolean ?: false,
                    system = it["system"] as? Boolean ?: false,
                )
            }
            trySend(list.sortedBy { it.label.lowercase() })
        }
        awaitClose { reg.remove() }
    }
}
