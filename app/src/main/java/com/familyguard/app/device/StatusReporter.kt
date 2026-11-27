package com.familyguard.app.device

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.familyguard.app.admin.PolicyManager
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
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
        val data = mutableMapOf<String, Any?>(
            "name" to (Prefs.deviceName(ctx) ?: Build.MODEL),
            "model" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "androidVersion" to "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            "isDeviceOwner" to pm.isDeviceOwner,
            "network" to networkType(ctx),
            "wifiEnabled" to ctx.applicationContext.getSystemService(WifiManager::class.java).isWifiEnabled,
            "locationEnabled" to ctx.getSystemService(LocationManager::class.java).isLocationEnabled,
            "restrictions" to pm.restrictionState(),
            "updatePolicy" to pm.updatePolicyMode(),
            "pendingUpdate" to pm.pendingSystemUpdate(),
            "lastSeen" to FieldValue.serverTimestamp(),
        )
        battery(ctx)?.let { (level, charging) ->
            data["battery"] = level
            data["charging"] = charging
        }
        if (withLocation) {
            locate(ctx)?.let { data.putAll(it) }
        }
        Repo.mergeDevice(uid, deviceId, data)
    }

    @SuppressLint("MissingPermission")
    suspend fun locate(ctx: Context): Map<String, Any>? {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        val cts = CancellationTokenSource()
        val loc = withTimeoutOrNull(30_000) {
            client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
        } ?: run {
            cts.cancel()
            client.lastLocation.await()
        } ?: return null
        return mapOf(
            "lat" to loc.latitude,
            "lng" to loc.longitude,
            "accuracy" to loc.accuracy.toDouble(),
            "locationTime" to loc.time,
        )
    }

    private fun battery(ctx: Context): Pair<Int, Boolean>? {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return (if (level >= 0) level * 100 / scale else -1) to charging
    }

    private fun networkType(ctx: Context): String {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Other"
        }
    }

    /** Snapshot of user-facing installed apps (launchable ones plus anything hidden by the parent). */
    @Suppress("DEPRECATION")
    suspend fun reportApps(ctx: Context, uid: String, deviceId: String): Int {
        val pm = ctx.packageManager
        val policy = PolicyManager(ctx)
        val apps = pm.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES)
            .filter { it.packageName != ctx.packageName }
            .mapNotNull { ai ->
                val hidden = policy.isAppHidden(ai.packageName)
                val launchable = pm.getLaunchIntentForPackage(ai.packageName) != null
                if (!launchable && !hidden) return@mapNotNull null
                val version = runCatching { pm.getPackageInfo(ai.packageName, 0).versionName }.getOrNull() ?: ""
                mapOf(
                    "pkg" to ai.packageName,
                    "label" to pm.getApplicationLabel(ai).toString(),
                    "version" to version,
                    "hidden" to hidden,
                    "system" to ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0),
                )
            }
        Repo.appsDoc(uid, deviceId).set(mapOf("apps" to apps, "updatedAt" to FieldValue.serverTimestamp())).await()
        return apps.size
    }
}
