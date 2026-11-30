package com.familyguard.app.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.familyguard.app.data.Prefs
import com.google.firebase.auth.FirebaseAuth

/** Who we are, for code that runs outside the UI (services, receivers). */
object Session {
    fun uid(ctx: Context): String? = FirebaseAuth.getInstance().currentUser?.uid ?: Prefs.familyUid(ctx)

    /** Battery percentage and whether it is charging. */
    fun battery(ctx: Context): Pair<Int, Boolean> {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return -1 to false
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return (if (level >= 0) level * 100 / scale else -1) to charging
    }
}
