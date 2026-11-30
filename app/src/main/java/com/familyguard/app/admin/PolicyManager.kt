package com.familyguard.app.admin

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.app.admin.SystemUpdateInfo
import android.app.admin.SystemUpdatePolicy
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import com.familyguard.app.data.Restrictions
import com.familyguard.app.data.RingerModes
import com.familyguard.app.data.UpdateModes
import java.text.DateFormat
import java.util.Date

/**
 * All DevicePolicyManager / system-setting calls. Most require the app to be Device Owner
 * (see README "Provisioning"); those calls fail with a clear message otherwise.
 */
class PolicyManager(private val context: Context) {
    private val dpm = context.getSystemService(DevicePolicyManager::class.java)
    private val admin = FamilyAdminReceiver.component(context)
    private val pkg = context.packageName

    val isDeviceOwner: Boolean get() = dpm.isDeviceOwnerApp(pkg)
    val isAdminActive: Boolean get() = dpm.isAdminActive(admin)

    private fun requireOwner() =
        check(isDeviceOwner) { "FamilyGuard is not the device owner on this phone (see setup guide)" }

    /** Run after becoming device owner: grant our own permissions, protect the app, label the lock screen. */
    fun applyBaseline() {
        if (!isDeviceOwner) return
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= 31) perms += Manifest.permission.BLUETOOTH_CONNECT
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        perms.forEach { p ->
            runCatching {
                dpm.setPermissionGrantState(admin, pkg, p, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED)
            }
        }
        runCatching { dpm.setUninstallBlocked(admin, pkg, true) }
        runCatching { dpm.setDeviceOwnerLockScreenInfo(admin, "This device is managed by your family (FamilyGuard)") }
    }

    // ---------------- Radios & location ----------------

    @Suppress("DEPRECATION")
    fun setWifiEnabled(enabled: Boolean) {
        requireOwner() // device owners are exempt from the Android 10+ setWifiEnabled block
        val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
        if (wifi.isWifiEnabled != enabled) check(wifi.setWifiEnabled(enabled)) { "system refused" }
    }

    fun isWifiOn() = context.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun setBluetoothEnabled(enabled: Boolean) {
        requireOwner() // device owners are exempt from the Android 13+ enable()/disable() block
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: error("this phone has no Bluetooth")
        if (adapter.isEnabled == enabled) return
        val ok = if (enabled) adapter.enable() else adapter.disable()
        check(ok) { "system refused" }
    }

    @SuppressLint("MissingPermission")
    fun isBluetoothOn(): Boolean =
        runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }
            .getOrDefault(false)

    fun setLocationEnabled(enabled: Boolean) {
        requireOwner()
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) { "needs Android 11 or newer" }
        if (isLocationOn() != enabled) dpm.setLocationEnabled(admin, enabled)
    }

    fun isLocationOn() = context.getSystemService(LocationManager::class.java).isLocationEnabled

    // ---------------- Sound ----------------

    fun hasSoundControl(): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    fun setRingerMode(mode: String) {
        val am = context.getSystemService(AudioManager::class.java)
        val target = when (mode) {
            RingerModes.NORMAL -> AudioManager.RINGER_MODE_NORMAL
            RingerModes.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            RingerModes.SILENT -> AudioManager.RINGER_MODE_SILENT
            else -> error("unknown mode $mode")
        }
        if (am.ringerMode == target) return
        // Switching into or out of Silent touches Do Not Disturb, which needs a one-time approval on the phone.
        val touchesSilent = target == AudioManager.RINGER_MODE_SILENT || am.ringerMode == AudioManager.RINGER_MODE_SILENT
        check(!touchesSilent || hasSoundControl()) {
            "needs 'Sound control' approval on the phone (FamilyGuard → Setup checklist)"
        }
        am.ringerMode = target
    }

    fun ringerMode(): String = when (context.getSystemService(AudioManager::class.java).ringerMode) {
        AudioManager.RINGER_MODE_SILENT -> RingerModes.SILENT
        AudioManager.RINGER_MODE_VIBRATE -> RingerModes.VIBRATE
        else -> RingerModes.NORMAL
    }

    // ---------------- Restrictions ----------------

    fun setRestriction(key: String, enabled: Boolean) {
        requireOwner()
        require(Restrictions.all.any { it.key == key }) { "unknown restriction $key" }
        if (enabled) dpm.addUserRestriction(admin, key) else dpm.clearUserRestriction(admin, key)
    }

    fun restrictionState(): Map<String, Boolean> {
        if (!isDeviceOwner) return emptyMap()
        val bundle = dpm.getUserRestrictions(admin)
        return Restrictions.all.associate { it.key to bundle.getBoolean(it.key, false) }
    }

    // ---------------- Power / security ----------------

    fun lockNow(message: String?) {
        if (!message.isNullOrBlank() && isDeviceOwner) dpm.setDeviceOwnerLockScreenInfo(admin, message)
        check(isAdminActive) { "device admin is not active" }
        dpm.lockNow()
    }

    fun reboot() {
        requireOwner()
        dpm.reboot(admin)
    }

    /** Factory reset. Irreversible. Factory-reset protection (Google account lock) stays on. */
    @Suppress("DEPRECATION")
    fun wipe() {
        requireOwner()
        if (Build.VERSION.SDK_INT >= 34) dpm.wipeDevice(0) else dpm.wipeData(0)
    }

    // ---------------- Apps ----------------

    /** Locks (suspends) apps: they stay installed but show "app paused" and can't be opened. Returns failures. */
    fun setAppsLocked(pkgs: Collection<String>, locked: Boolean): List<String> {
        requireOwner()
        val safe = pkgs.filter { it != pkg }
        if (safe.isEmpty()) return emptyList()
        return dpm.setPackagesSuspended(admin, safe.toTypedArray(), locked).toList()
    }

    fun isAppLocked(p: String): Boolean =
        isDeviceOwner && runCatching { dpm.isPackageSuspended(admin, p) }.getOrDefault(false)

    // ---------------- Backup ----------------

    fun setBackupEnabled(enabled: Boolean) {
        requireOwner()
        dpm.setBackupServiceEnabled(admin, enabled)
    }

    fun isBackupEnabled(): Boolean =
        isDeviceOwner && runCatching { dpm.isBackupServiceEnabled(admin) }.getOrDefault(false)

    // ---------------- System updates ----------------

    fun setUpdatePolicy(policy: SystemUpdatePolicy?) {
        requireOwner()
        dpm.setSystemUpdatePolicy(admin, policy)
    }

    fun updatePolicyMode(): String = when (dpm.systemUpdatePolicy?.policyType) {
        SystemUpdatePolicy.TYPE_INSTALL_AUTOMATIC -> UpdateModes.IMMEDIATE
        SystemUpdatePolicy.TYPE_INSTALL_WINDOWED -> UpdateModes.SCHEDULED
        SystemUpdatePolicy.TYPE_POSTPONE -> UpdateModes.POSTPONE
        else -> UpdateModes.DEFAULT
    }

    fun pendingSystemUpdate(): SystemUpdateInfo? =
        if (!isDeviceOwner) null else runCatching { dpm.getPendingSystemUpdate(admin) }.getOrNull()

    fun describe(info: SystemUpdateInfo): String {
        val kind = if (info.securityPatchState == SystemUpdateInfo.SECURITY_PATCH_STATE_TRUE)
            "Security update" else "System update"
        return "$kind available since ${DateFormat.getDateTimeInstance().format(Date(info.receivedTime))}"
    }

    // ---------------- Release ----------------

    @Suppress("DEPRECATION")
    fun release() {
        requireOwner()
        Restrictions.all.forEach { runCatching { dpm.clearUserRestriction(admin, it.key) } }
        runCatching { setAppsLocked(context.packageManager.getInstalledPackages(0).map { it.packageName }, false) }
        runCatching { dpm.setSystemUpdatePolicy(admin, null) }
        runCatching { dpm.setUninstallBlocked(admin, pkg, false) }
        runCatching { dpm.setDeviceOwnerLockScreenInfo(admin, null) }
        dpm.clearDeviceOwnerApp(pkg)
    }

    fun hasPermission(p: String) =
        context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
}
