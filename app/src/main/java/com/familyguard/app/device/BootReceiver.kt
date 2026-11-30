package com.familyguard.app.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.familyguard.app.data.AlertTypes
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
import com.familyguard.app.data.Role
import com.familyguard.app.parent.AdminAlertService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (Prefs.role(context)) {
            Role.DEVICE -> if (Prefs.isEnrolled(context)) {
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                    Session.uid(context)?.let { uid ->
                        Repo.addAlert(uid, AlertTypes.POWER_ON, Prefs.deviceId(context), Prefs.myName(context),
                            "Phone was switched on")
                    }
                }
                CommandService.start(context)
            }
            Role.PARENT -> if (Session.uid(context) != null) AdminAlertService.start(context)
            null -> {}
        }
    }
}
