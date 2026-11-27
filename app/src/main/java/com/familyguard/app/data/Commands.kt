package com.familyguard.app.data

import android.os.UserManager

/** Command types sent from the parent app to a managed device. */
object Cmd {
    const val REFRESH_STATUS = "REFRESH_STATUS"
    const val SET_LOCATION = "SET_LOCATION"          // args: enabled
    const val SET_WIFI = "SET_WIFI"                  // args: enabled
    const val SET_RESTRICTION = "SET_RESTRICTION"    // args: key, enabled
    const val LOCK_NOW = "LOCK_NOW"                  // args: message (optional)
    const val REBOOT = "REBOOT"
    const val LOCATE = "LOCATE"
    const val RING = "RING"                          // args: seconds
    const val STOP_RING = "STOP_RING"
    const val LIST_APPS = "LIST_APPS"
    const val INSTALL_APP = "INSTALL_APP"            // args: url, sha256 (optional)
    const val UNINSTALL_APP = "UNINSTALL_APP"        // args: package
    const val HIDE_APP = "HIDE_APP"                  // args: package, hidden
    const val BLOCK_UNINSTALL = "BLOCK_UNINSTALL"    // args: package, blocked
    const val SET_UPDATE_POLICY = "SET_UPDATE_POLICY" // args: mode
    const val RELEASE_DEVICE = "RELEASE_DEVICE"      // removes device-owner management
}

/** Android user restrictions the parent can toggle, with friendly labels. */
object Restrictions {
    val all: List<Pair<String, String>> = listOf(
        UserManager.DISALLOW_CONFIG_LOCATION to "Lock location settings",
        UserManager.DISALLOW_CONFIG_MOBILE_NETWORKS to "Lock mobile data / network settings",
        UserManager.DISALLOW_AIRPLANE_MODE to "Block airplane mode",
        UserManager.DISALLOW_CONFIG_WIFI to "Lock Wi-Fi settings",
        UserManager.DISALLOW_INSTALL_APPS to "Block installing apps",
        UserManager.DISALLOW_UNINSTALL_APPS to "Block uninstalling apps",
        UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES to "Block unknown-source APKs",
        UserManager.DISALLOW_APPS_CONTROL to "Block clearing app data / force stop",
        UserManager.DISALLOW_FACTORY_RESET to "Block factory reset",
        UserManager.DISALLOW_SAFE_BOOT to "Block safe mode",
        UserManager.DISALLOW_ADD_USER to "Block adding users",
        UserManager.DISALLOW_DEBUGGING_FEATURES to "Block developer options / USB debugging",
    )
}

object UpdateModes {
    const val AUTOMATIC = "automatic"
    const val WINDOWED = "windowed"   // 2:00–5:00 AM
    const val POSTPONE = "postpone"   // up to 30 days
    const val DEFAULT = "default"
    val labels = listOf(
        AUTOMATIC to "Install immediately",
        WINDOWED to "Night window (2–5 AM)",
        POSTPONE to "Postpone (30 days)",
        DEFAULT to "Device default",
    )
}
