package com.familyguard.app.device.sos

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** "SOS" button on the permanent notification. */
class SosReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Toast.makeText(context, "Sending SOS…", Toast.LENGTH_SHORT).show()
        CoroutineScope(Dispatchers.Main).launch {
            val ok = runCatching { SosManager.send(context) }.getOrDefault(false)
            Toast.makeText(context, if (ok) "SOS sent to your family" else "SOS failed — not signed in", Toast.LENGTH_LONG).show()
            pending.finish()
        }
    }
}
