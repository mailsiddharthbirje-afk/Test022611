package com.familyguard.app.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.familyguard.app.admin.PolicyManager
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
import com.familyguard.app.device.assist.AssistAccessibilityService
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/** Collects the device's state and writes it to its Firestore document. */
object StatusReporter {

    suspend fun report(ctx: Context, uid: String, deviceId: String, withLocation: Boolean) {
        val pm = PolicyManager(ctx)
        val (battery, charging) = Session.battery(ctx)
        val data = mutableMapOf<String, Any?>(
            "name" to (Prefs.deviceName(ctx) ?: Build.MODEL),
            "model" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "androidVersion" to "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "isDeviceOwner" to pm.isDeviceOwner,
            "battery" to battery,
            "charging" to charging,
            "network" to networkType(ctx),
            "wifiEnabled" to pm.isWifiOn(),
            "bluetoothEnabled" to pm.isBluetoothOn(),
            "locationEnabled" to pm.isLocationOn(),
            "ringerMode" to pm.ringerMode(),
            "backupEnabled" to pm.isBackupEnabled(),
            "soundControlReady" to pm.hasSoundControl(),
            "assistReady" to AssistAccessibilityService.isEnabled(ctx),
            "restrictions" to pm.restrictionState(),
            "updatePolicy" to pm.updatePolicyMode(),
            "pendingUpdate" to pm.pendingSystemUpdate()?.let { pm.describe(it) },
            "poweredOff" to false,
            "lastSeen" to FieldValue.serverTimestamp(),
        )
        if (withLocation) locate(ctx)?.let { data.putAll(it) }
        Repo.mergeDevice(uid, deviceId, data)
    }

    @SuppressLint("MissingPermission")
    suspend fun locate(ctx: Context): Map<String, Any>? {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        val cts = CancellationTokenSource()
        val loc = runCatching {
            withTimeoutOrNull(30_000) {
                client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
            } ?: run { cts.cancel(); client.lastLocation.await() }
        }.getOrNull() ?: return null
        return mapOf(
            "lat" to loc.latitude, "lng" to loc.longitude,
            "accuracy" to loc.accuracy.toDouble(), "locationTime" to loc.time,
        )
    }

    private fun networkType(ctx: Context): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Other"
        }
    }

    private val knownFileManagers = setOf(
        "com.google.android.apps.nbu.files", "com.google.android.documentsui", "com.android.documentsui",
        "com.sec.android.app.myfiles", "com.mi.android.globalFileexplorer", "com.android.fileexplorer",
        "com.coloros.filemanager", "com.oneplus.filemanager", "com.huawei.hidisk", "com.lenovo.FileBrowser2",
        "com.motorola.filemanager", "com.asus.filemanager", "com.realme.filemanager", "com.vivo.filemanager",
    )

    private fun categories(pm: PackageManager): Map<String, String> {
        val out = mutableMapOf<String, String>()
        val gallery = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_GALLERY)
        val imageView = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://media/external/images/media/1"), "image/*")
        (pm.queryIntentActivities(gallery, 0) + pm.queryIntentActivities(imageView, 0))
            .forEach { out[it.activityInfo.packageName] = "gallery" }
        if (Build.VERSION.SDK_INT >= 29) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_FILES), 0)
                .forEach { out[it.activityInfo.packageName] = "files" }
        }
        knownFileManagers.forEach { out[it] = "files" }
        return out
    }

    @Suppress("DEPRECATION")
    private fun installer(pm: PackageManager, p: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(p).installingPackageName
        else pm.getInstallerPackageName(p)
    }.getOrNull()

    /** Snapshot of user-facing apps (launchable ones plus anything locked by the admin). */
    suspend fun reportApps(ctx: Context, uid: String, deviceId: String): Int {
        val pm = ctx.packageManager
        val policy = PolicyManager(ctx)
        val cats = categories(pm)
        val apps = pm.getInstalledApplications(0)
            .filter { it.packageName != ctx.packageName }
            .mapNotNull { ai ->
                val locked = policy.isAppLocked(ai.packageName)
                val launchable = pm.getLaunchIntentForPackage(ai.packageName) != null
                val cat = cats[ai.packageName]
                if (!launchable && !locked && cat == null) return@mapNotNull null
                mapOf(
                    "pkg" to ai.packageName,
                    "label" to pm.getApplicationLabel(ai).toString(),
                    "version" to (runCatching { pm.getPackageInfo(ai.packageName, 0).versionName }.getOrNull() ?: ""),
                    "locked" to locked,
                    "system" to ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0),
                    "category" to cat,
                    "fromPlay" to (installer(pm, ai.packageName) == "com.android.vending"),
                )
            }
        Repo.appsDoc(uid, deviceId).set(mapOf("apps" to apps, "updatedAt" to FieldValue.serverTimestamp())).await()
        return apps.size
    }
}
