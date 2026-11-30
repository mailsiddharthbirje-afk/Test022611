package com.familyguard.app.data

import com.google.firebase.firestore.DocumentSnapshot

/**
 * The settings the admin wants a device to have. Stored at
 * families/{uid}/devices/{id}/config/policy. The device re-applies it whenever it changes
 * and every time it comes back online, so changes made while it was offline are never lost.
 * A null value means "don't touch".
 */
data class DevicePolicy(
    val wifi: Boolean? = null,
    val bluetooth: Boolean? = null,
    val location: Boolean? = null,
    val ringer: String? = null,
    val lockRinger: Boolean = false,
    val restrictions: Map<String, Boolean> = emptyMap(),
    val lockedApps: List<String> = emptyList(),
    val backup: Boolean? = null,
    val updateMode: String = UpdateModes.DEFAULT,
    val updateHour: Int = 2,
    val minBattery: Int = 50,
    val version: Long = 0,
) {
    companion object {
        @Suppress("UNCHECKED_CAST")
        fun from(d: DocumentSnapshot?): DevicePolicy {
            if (d == null || !d.exists()) return DevicePolicy()
            return DevicePolicy(
                wifi = d.getBoolean("wifi"),
                bluetooth = d.getBoolean("bluetooth"),
                location = d.getBoolean("location"),
                ringer = d.getString("ringer"),
                lockRinger = d.getBoolean("lockRinger") ?: false,
                restrictions = (d.get("restrictions") as? Map<String, Boolean>).orEmpty(),
                lockedApps = (d.get("lockedApps") as? List<String>).orEmpty(),
                backup = d.getBoolean("backup"),
                updateMode = d.getString("updateMode") ?: UpdateModes.DEFAULT,
                updateHour = d.getLong("updateHour")?.toInt() ?: 2,
                minBattery = d.getLong("minBattery")?.toInt() ?: 50,
                version = d.getLong("version") ?: 0,
            )
        }
    }
}
