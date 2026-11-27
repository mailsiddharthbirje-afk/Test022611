package com.familyguard.app.device

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/** Receives the final install/uninstall result and records it on the originating command. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Only happens when we are NOT device owner: let the user confirm.
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let(context::startActivity)
            return
        }

        val ok = status == PackageInstaller.STATUS_SUCCESS
        Notifier.action(context, if (ok) "App change completed: ${pkg ?: ""}" else "App change failed: ${message ?: ""}")

        val path = intent.getStringExtra(AppInstaller.EXTRA_COMMAND_PATH) ?: return
        val pending = goAsync()
        FirebaseFirestore.getInstance().document(path).update(
            mapOf(
                "status" to if (ok) "done" else "failed",
                "result" to (if (ok) "Success ${pkg ?: ""}" else "Failed: ${message ?: "status $status"}"),
                "completedAt" to FieldValue.serverTimestamp(),
            )
        ).addOnCompleteListener { pending.finish() }
    }
}
