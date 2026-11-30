package com.familyguard.app.device.sos

import android.service.quicksettings.TileService
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Quick Settings tile ("SOS") — reachable by swiping down, even from the lock screen. */
class SosTileService : TileService() {
    override fun onClick() {
        super.onClick()
        Toast.makeText(this, "Sending SOS…", Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.Main).launch {
            val ok = runCatching { SosManager.send(applicationContext) }.getOrDefault(false)
            Toast.makeText(applicationContext, if (ok) "SOS sent to your family" else "SOS failed — open FamilyGuard", Toast.LENGTH_LONG).show()
        }
    }
}
