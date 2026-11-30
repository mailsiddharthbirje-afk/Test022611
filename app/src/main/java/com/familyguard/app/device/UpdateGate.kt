package com.familyguard.app.device

import android.app.admin.SystemUpdatePolicy
import android.content.Context
import com.familyguard.app.admin.PolicyManager
import com.familyguard.app.data.AlertTypes
import com.familyguard.app.data.DevicePolicy
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
import com.familyguard.app.data.UpdateModes
import java.util.Calendar

/**
 * Controls when manufacturer (OTA) system updates install.
 * Android downloads updates itself; we decide *when they may install*:
 *  - SCHEDULED: only inside a 3-hour daily window starting at [DevicePolicy.updateHour],
 *  - IMMEDIATE: as soon as available,
 * and in both cases only while the battery is above [DevicePolicy.minBattery] percent —
 * otherwise we hold the update (postpone) and re-check every 15 minutes.
 */
object UpdateGate {

    fun evaluate(ctx: Context, p: DevicePolicy): String {
        val pm = PolicyManager(ctx)
        if (!pm.isDeviceOwner) return "not device owner"
        val (battery, _) = Session.battery(ctx)
        val batteryOk = battery > p.minBattery
        val start = (p.updateHour.coerceIn(0, 23)) * 60
        val end = (start + 180) % (24 * 60)
        val now = Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        val inWindow = if (start < end) now in start until end else now >= start || now < end

        val (policy, why) = when (p.updateMode) {
            UpdateModes.SCHEDULED ->
                if (inWindow && !batteryOk) SystemUpdatePolicy.createPostponeInstallPolicy() to "held: battery $battery%"
                else SystemUpdatePolicy.createWindowedInstallPolicy(start, end) to "window ${fmt(start)}–${fmt(end)}"
            UpdateModes.IMMEDIATE ->
                if (batteryOk) SystemUpdatePolicy.createAutomaticInstallPolicy() to "install now"
                else SystemUpdatePolicy.createPostponeInstallPolicy() to "held: battery $battery%"
            UpdateModes.POSTPONE -> SystemUpdatePolicy.createPostponeInstallPolicy() to "postponed"
            else -> null to "phone default"
        }
        pm.setUpdatePolicy(policy)
        return why
    }

    /** Called from the admin receiver and the periodic check. Alerts the admin once per update. */
    fun onUpdatePending(ctx: Context) {
        val pm = PolicyManager(ctx)
        val info = pm.pendingSystemUpdate() ?: return
        val uid = Session.uid(ctx) ?: return
        val id = Prefs.deviceId(ctx)
        val text = pm.describe(info)
        Repo.device(uid, id).update("pendingUpdate", text)
        if (Prefs.lastAlertedUpdate(ctx) != info.receivedTime) {
            Prefs.setLastAlertedUpdate(ctx, info.receivedTime)
            Repo.addAlert(uid, AlertTypes.UPDATE_AVAILABLE, id, Prefs.myName(ctx), text)
        }
    }

    private fun fmt(min: Int) = "%02d:%02d".format(min / 60, min % 60)
}
