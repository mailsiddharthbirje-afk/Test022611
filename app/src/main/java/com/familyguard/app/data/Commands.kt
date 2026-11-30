package com.familyguard.app.data

import android.os.UserManager

/**
 * One-off actions sent from the admin to a device (queued in Firestore, run when the device is online).
 * Persistent settings (Wi-Fi, Bluetooth, locks, sound mode...) are NOT commands: they live in the
 * device's desired policy, see [DevicePolicy].
 */
object Cmd {
    const val REFRESH_STATUS = "REFRESH_STATUS"
    const val LOCK_NOW = "LOCK_NOW"                  // args: message (optional)
    const val REBOOT = "REBOOT"
    const val LOCATE = "LOCATE"
    const val RING = "RING"                          // args: seconds
    const val STOP_RING = "STOP_RING"
    const val LIST_APPS = "LIST_APPS"
    const val INSTALL_APP = "INSTALL_APP"            // args: url, sha256 (optional)
    const val UNINSTALL_APP = "UNINSTALL_APP"        // args: package
    const val OPEN_PLAY_STORE = "OPEN_PLAY_STORE"    // args: package — asks the user to update via Play
    const val ASSIST_START = "ASSIST_START"
    const val ASSIST_STOP = "ASSIST_STOP"
    const val WIPE = "WIPE"
    const val RELEASE_DEVICE = "RELEASE_DEVICE"

    val labels = mapOf(
        REFRESH_STATUS to "Refresh status", LOCK_NOW to "Lock screen", REBOOT to "Restart",
        LOCATE to "Locate", RING to "Ring", STOP_RING to "Stop ringing", LIST_APPS to "Refresh app list",
        INSTALL_APP to "Install app", UNINSTALL_APP to "Uninstall app", OPEN_PLAY_STORE to "Update via Play Store",
        ASSIST_START to "Start remote assist", ASSIST_STOP to "Stop remote assist",
        WIPE to "Erase device", RELEASE_DEVICE to "Release device",
    )
}

data class RestrictionDef(val key: String, val label: String, val group: String)

/** Android user restrictions the admin can lock / unlock. */
object Restrictions {
    val all: List<RestrictionDef> = listOf(
        RestrictionDef(UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS, "Lock mobile data & network settings", "Connectivity"),
        RestrictionDef(UserManager.DISALLOW_AIRPLANE_MODE, "Block airplane mode", "Connectivity"),
        RestrictionDef(UserManager.DISALLOW_CONFIG_WIFI, "Lock Wi-Fi settings", "Connectivity"),
        RestrictionDef(UserManager.DISALLOW_CONFIG_BLUETOOTH, "Lock Bluetooth settings", "Connectivity"),
        RestrictionDef(UserManager.DISALLOW_CONFIG_LOCATION, "Lock location settings", "Connectivity"),
        RestrictionDef(UserManager.DISALLOW_DATA_ROAMING, "Block data roaming", "Connectivity"),
        RestrictionDef(UserManager.DISALLOW_INSTALL_APPS, "Block installing apps", "Apps"),
        RestrictionDef(UserManager.DISALLOW_UNINSTALL_APPS, "Block uninstalling apps", "Apps"),
        RestrictionDef(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, "Block APK files from unknown sources", "Apps"),
        RestrictionDef(UserManager.DISALLOW_APPS_CONTROL, "Block clearing app data / force stop", "Apps"),
        RestrictionDef(UserManager.DISALLOW_USB_FILE_TRANSFER, "Block copying files over USB", "Data copying"),
        RestrictionDef(UserManager.DISALLOW_BLUETOOTH_SHARING, "Block sending files over Bluetooth", "Data copying"),
        RestrictionDef(UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA, "Block SD cards / USB drives", "Data copying"),
        RestrictionDef(UserManager.DISALLOW_FACTORY_RESET, "Block factory reset", "Protection"),
        RestrictionDef(UserManager.DISALLOW_SAFE_BOOT, "Block safe mode", "Protection"),
        RestrictionDef(UserManager.DISALLOW_ADD_USER, "Block adding users", "Protection"),
        RestrictionDef(UserManager.DISALLOW_CONFIG_DATE_TIME, "Lock date & time", "Protection"),
        RestrictionDef(UserManager.DISALLOW_DEBUGGING_FEATURES, "Block developer options / USB debugging", "Protection"),
    )
    val groups: List<String> = all.map { it.group }.distinct()
}

object RingerModes {
    const val NORMAL = "normal"
    const val VIBRATE = "vibrate"
    const val SILENT = "silent"
    val labels = listOf(NORMAL to "Loud", VIBRATE to "Vibrate", SILENT to "Silent")
}

object UpdateModes {
    const val SCHEDULED = "scheduled"   // daily window at a chosen hour, only if battery >= minBattery
    const val IMMEDIATE = "immediate"   // install as soon as available, only if battery >= minBattery
    const val POSTPONE = "postpone"     // hold for up to 30 days
    const val DEFAULT = "default"       // phone's own behaviour
    val labels = listOf(
        SCHEDULED to "Install at a set time",
        IMMEDIATE to "Install as soon as available",
        POSTPONE to "Postpone (max 30 days)",
        DEFAULT to "Phone default",
    )
}

object AlertTypes {
    const val SOS = "SOS"
    const val POWER_OFF = "POWER_OFF"
    const val POWER_ON = "POWER_ON"
    const val UPDATE_AVAILABLE = "UPDATE_AVAILABLE"
    const val POLICY_ERROR = "POLICY_ERROR"
}
