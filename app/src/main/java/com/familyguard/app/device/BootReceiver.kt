package com.familyguard.app.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Role

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs.role(context) == Role.DEVICE && Prefs.isEnrolled(context)) {
            CommandService.start(context)
        }
    }
}
