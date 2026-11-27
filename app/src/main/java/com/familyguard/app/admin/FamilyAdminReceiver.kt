package com.familyguard.app.admin

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class FamilyAdminReceiver : DeviceAdminReceiver() {
    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        PolicyManager(context).applyBaseline()
    }

    override fun onEnabled(context: Context, intent: Intent) {
        PolicyManager(context).applyBaseline()
    }

    companion object {
        fun component(context: Context) = ComponentName(context, FamilyAdminReceiver::class.java)
    }
}
