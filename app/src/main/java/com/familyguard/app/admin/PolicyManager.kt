package com.familyguard.app.admin

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.app.admin.SystemUpdatePolicy
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import com.familyguard.app.data.Restrictions
import com.familyguard.app.data.UpdateModes
import java.text.DateFormat
import java.util.Date

/**
 * Thin wrapper over DevicePolicyManager. Almost everything here requires the app
 * to be the Device Owner (see README "Provisioning"); calls fail with a clear
 * message otherwise.
 */
class PolicyManager(private val context: Context) {
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = FamilyAdminReceiver.component(context)

    val isDeviceOwner: Boolean get() = dpm.isDeviceOwnerApp(context.packageName)
    val isAdminActive: Boolean get() = dpm.isAdminActive(admin)

    private fun requireOwner() {
        check(isDeviceOwner) {
            "FamilyGuard is not the device owner on this phone. Provision it first (see README)."
        }
    }

    /** Run once after becoming device owner: grant our own runtime permissions and show who manages the device. */
    fun applyBaseline() {
        if (!isDeviceOwner) return
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        for (p in perms) {
            runCatching {
                dpm.setPermissionGrantState(
                    admin, context.packageName, p, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED
                )
            }
        }
        // Transparency: the lock screen says the device is family-managed.
        runCatching { dpm.setDeviceOwnerLockScreenInfo(admin, "This device is managed by your family (FamilyGuard)") }
    }

    // ---- System controls -------------------------------------------------

    fun setLocationEnabled(enabled: Boolean) {
        requireOwner()
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) { "Turning location on/off needs Android 11+" }
        dpm.setLocationEnabled(admin, enabled)
    }

    @Suppress("DEPRECATION")
    fun setWifiEnabled(enabled: Boolean): Boolean {
        requireOwner() // device owners are exempt from the Android 10 setWifiEnabled restriction
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        return wifi.setWifiEnabled(enabled)
    }

    fun setRestriction(key: String, enabled: Boolean) {
        requireOwner()
        require(Restrictions.all.any { it.first == key }) { "Unknown restriction $key" }
        if (enabled) dpm.addUserRestriction(admin, key) else dpm.clearUserRestriction(admin, key)
    }

    fun restrictionState(): Map<String, Boolean> {
        if (!isDeviceOwner) return emptyMap()
        val bundle = dpm.getUserRestrictions(admin)
        return Restrictions.all.associate { (key, _) -> key to bundle.getBoolean(key, false) }
    }

    // ---- Power / security ------------------------------------------------

    fun lockNow(message: String?) {
        if (!message.isNullOrBlank() && isDeviceOwner) {
            dpm.setDeviceOwnerLockScreenInfo(admin, message)
        }
        check(isAdminActive) { "Device admin is not active" }
        dpm.lockNow()
    }

    fun reboot() {
        requireOwner()
        dpm.reboot(admin)
    }

    // ---- Apps ------------------------------------------------------------

    fun setAppHidden(pkg: String, hidden: Boolean): Boolean {
        requireOwner()
        require(pkg != context.packageName) { "Cannot hide FamilyGuard itself" }
        return dpm.setApplicationHidden(admin, pkg, hidden)
    }

    fun isAppHidden(pkg: String): Boolean =
        isDeviceOwner && runCatching { dpm.isApplicationHidden(admin, pkg) }.getOrDefault(false)

    fun setUninstallBlocked(pkg: String, blocked: Boolean) {
        requireOwner()
        dpm.setUninstallBlocked(admin, pkg, blocked)
    }

    // ---- System updates --------------------------------------------------

    fun setUpdatePolicy(mode: String) {
        requireOwner()
        val policy = when (mode) {
            UpdateModes.AUTOMATIC -> SystemUpdatePolicy.createAutomaticInstallPolicy()
            UpdateModes.WINDOWED -> SystemUpdatePolicy.createWindowedInstallPolicy(120, 300)
            UpdateModes.POSTPONE -> SystemUpdatePolicy.createPostponeInstallPolicy()
            UpdateModes.DEFAULT -> null
            else -> throw IllegalArgumentException("Unknown update mode $mode")
        }
        dpm.setSystemUpdatePolicy(admin, policy)
    }

    fun updatePolicyMode(): String = when (dpm.systemUpdatePolicy?.policyType) {
        SystemUpdatePolicy.TYPE_INSTALL_AUTOMATIC -> UpdateModes.AUTOMATIC
        SystemUpdatePolicy.TYPE_INSTALL_WINDOWED -> UpdateModes.WINDOWED
        SystemUpdatePolicy.TYPE_POSTPONE -> UpdateModes.POSTPONE
        else -> UpdateModes.DEFAULT
    }

    fun pendingSystemUpdate(): String? {
        if (!isDeviceOwner) return null
        val info = dpm.getPendingSystemUpdate(admin) ?: return null
        val kind = if (info.securityPatchState == android.app.admin.SystemUpdateInfo.SECURITY_PATCH_STATE_TRUE)
            "Security update" else "System update"
        return "$kind available since ${DateFormat.getDateInstance().format(Date(info.receivedTime))}"
    }

    // ---- Release ---------------------------------------------------------

    /** Gives up device-owner management entirely. The device returns to normal. */
    @Suppress("DEPRECATION")
    fun release() {
        requireOwner()
        Restrictions.all.forEach { (key, _) -> runCatching { dpm.clearUserRestriction(admin, key) } }
        runCatching { dpm.setUninstallBlocked(admin, context.packageName, false) }
        runCatching { dpm.setDeviceOwnerLockScreenInfo(admin, null) }
        dpm.clearDeviceOwnerApp(context.packageName)
    }
}
