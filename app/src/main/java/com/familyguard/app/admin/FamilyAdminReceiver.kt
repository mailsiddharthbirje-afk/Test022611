package com.familyguard.app.admin

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.familyguard.app.device.UpdateGate

class FamilyAdminReceiver : DeviceAdminReceiver() {
    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        PolicyManager(context).applyBaseline()
    }

    override fun onEnabled(context: Context, intent: Intent) {
        PolicyManager(context).applyBaseline()
    }

    /** Called by Android when the manufacturer pushes a new OTA update to this phone. */
    override fun onSystemUpdatePending(context: Context, intent: Intent, receivedTime: Long) {
        UpdateGate.onUpdatePending(context)
    }

    companion object {
        fun component(context: Context) = ComponentName(context, FamilyAdminReceiver::class.java)
    }
}
