package com.familyguard.app.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.familyguard.app.admin.PolicyManager
import com.familyguard.app.data.Cmd
import com.familyguard.app.data.Prefs
import com.familyguard.app.device.assist.AssistConsentActivity
import com.familyguard.app.device.assist.AssistService

sealed class Outcome {
    /** Finished; record [message] as the result. */
    data class Done(val message: String) : Outcome()
    /** Still running; a receiver will write the final result later. */
    data class Running(val message: String) : Outcome()
    /** Write the result first, then run [after] (reboot, erase, release). */
    data class DoneThen(val message: String, val after: () -> Unit) : Outcome()
}

/** Runs one-off commands. Persistent settings are handled by [PolicyEnforcer]. */
class CommandExecutor(private val ctx: Context, private val uid: String, private val deviceId: String) {
    private val policy = PolicyManager(ctx)

    suspend fun execute(type: String, args: Map<String, Any?>, commandPath: String): Outcome {
        fun str(key: String) = (args[key] as? String)?.takeIf { it.isNotBlank() } ?: error("missing '$key'")

        val outcome = when (type) {
            Cmd.REFRESH_STATUS -> Outcome.Done("Status refreshed")

            Cmd.LOCK_NOW -> { policy.lockNow(args["message"] as? String); Outcome.Done("Locked") }

            Cmd.REBOOT -> {
                Notifier.action(ctx, "Restarting at your family admin's request")
                Outcome.DoneThen("Restarting") { policy.reboot() }
            }

            Cmd.LOCATE -> {
                Notifier.action(ctx, "Your family admin requested this device's location")
                val loc = StatusReporter.locate(ctx)
                if (loc == null) Outcome.Done("Location unavailable (is location on?)")
                else Outcome.Done("Located: ${loc["lat"]}, ${loc["lng"]} (±${(loc["accuracy"] as Double).toInt()} m)")
            }

            Cmd.RING -> {
                val seconds = (args["seconds"] as? Number)?.toInt() ?: 60
                Notifier.action(ctx, "Ringing so the phone can be found")
                Ringer.start(ctx, seconds)
                Outcome.Done("Ringing for ${seconds}s")
            }

            Cmd.STOP_RING -> { Ringer.stop(); Outcome.Done("Stopped ringing") }

            Cmd.LIST_APPS -> Outcome.Done("Reported ${StatusReporter.reportApps(ctx, uid, deviceId)} apps")

            Cmd.INSTALL_APP -> {
                Notifier.action(ctx, "Installing/updating an app from your family admin")
                Outcome.Running(AppInstaller.installFromUrl(ctx, str("url"), args["sha256"] as? String, commandPath))
            }

            Cmd.UNINSTALL_APP -> {
                val pkg = str("package")
                Notifier.action(ctx, "Removing app $pkg")
                Outcome.Running(AppInstaller.uninstall(ctx, pkg, commandPath))
            }

            Cmd.OPEN_PLAY_STORE -> {
                val pkg = str("package")
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                Notifier.action(ctx, "Your family admin asked you to update $pkg — tap Update in Play Store")
                Outcome.Done("Opened Play Store page on the phone")
            }

            Cmd.ASSIST_START -> {
                ctx.startActivity(Intent(ctx, AssistConsentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Outcome.Done("Asked the user to share their screen")
            }

            Cmd.ASSIST_STOP -> { AssistService.stop(ctx); Outcome.Done("Screen sharing stopped") }

            Cmd.WIPE -> {
                Notifier.action(ctx, "This phone is being erased by your family admin")
                Outcome.DoneThen("Erasing phone") { policy.wipe() }
            }

            Cmd.RELEASE_DEVICE -> {
                Notifier.action(ctx, "Family management is being removed from this device")
                Outcome.DoneThen("Device released") {
                    policy.release()
                    Prefs.setEnrolled(ctx, false)
                    CommandService.stop(ctx)
                }
            }

            else -> Outcome.Done("Unknown command $type")
        }

        if (type !in setOf(Cmd.REBOOT, Cmd.WIPE, Cmd.RELEASE_DEVICE)) {
            runCatching { StatusReporter.report(ctx, uid, deviceId, withLocation = type == Cmd.LOCATE) }
        }
        return outcome
    }
}
