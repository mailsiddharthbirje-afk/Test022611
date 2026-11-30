package com.familyguard.app.device

import android.content.Context
import com.familyguard.app.admin.PolicyManager
import com.familyguard.app.data.DevicePolicy
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Restrictions

/** Makes the phone match the admin's desired [DevicePolicy]. Returns a list of problems (empty = all applied). */
object PolicyEnforcer {

    fun apply(ctx: Context, p: DevicePolicy): List<String> {
        val pm = PolicyManager(ctx)
        val errors = mutableListOf<String>()
        fun attempt(label: String, block: () -> Unit) {
            runCatching(block).onFailure { errors += "$label: ${it.message}" }
        }

        // Sound mode works without device owner.
        p.ringer?.let { attempt("Sound mode") { pm.setRingerMode(it) } }

        if (!pm.isDeviceOwner) {
            errors += "Not device owner — only sound mode can be applied"
            return errors
        }

        p.wifi?.let { attempt("Wi-Fi") { pm.setWifiEnabled(it) } }
        p.bluetooth?.let { attempt("Bluetooth") { pm.setBluetoothEnabled(it) } }
        p.location?.let { attempt("Location") { pm.setLocationEnabled(it) } }
        p.backup?.let { attempt("Google backup") { pm.setBackupEnabled(it) } }

        // Restrictions: the policy map is the source of truth; anything not set to true is unlocked.
        Restrictions.all.forEach { r ->
            attempt(r.label) { pm.setRestriction(r.key, p.restrictions[r.key] == true) }
        }

        // Locked apps: suspend the new list, un-suspend ones that were removed from it.
        val wanted = p.lockedApps.toSet()
        val previous = Prefs.lockedApps(ctx)
        attempt("Unlock apps") {
            val failed = pm.setAppsLocked(previous - wanted, false)
            check(failed.isEmpty()) { failed.joinToString() }
        }
        attempt("Lock apps") {
            val failed = pm.setAppsLocked(wanted, true)
            check(failed.isEmpty()) { "could not lock ${failed.joinToString()}" }
        }
        Prefs.setLockedApps(ctx, wanted)

        attempt("System updates") { UpdateGate.evaluate(ctx, p) }
        return errors
    }
}
