package com.familyguard.app.device.assist

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.core.content.ContextCompat

/**
 * Asks the phone's user for permission to share the screen with the admin.
 * Android also shows its own "Start recording or casting?" prompt — sharing never starts without the user.
 */
class AssistConsentActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlertDialog.Builder(this)
            .setTitle("Remote help request")
            .setMessage("Your family admin wants to see your screen to help you. Only allow if you asked for help. You can stop anytime from the notification.")
            .setPositiveButton("Allow") { _, _ ->
                val mpm = getSystemService(MediaProjectionManager::class.java)
                @Suppress("DEPRECATION")
                startActivityForResult(mpm.createScreenCaptureIntent(), REQ)
            }
            .setNegativeButton("Decline") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ && resultCode == RESULT_OK && data != null) {
            ContextCompat.startForegroundService(this, AssistService.startIntent(this, resultCode, data))
        }
        finish()
    }

    companion object { private const val REQ = 42 }
}
