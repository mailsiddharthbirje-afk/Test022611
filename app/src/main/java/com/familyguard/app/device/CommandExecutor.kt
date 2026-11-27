package com.familyguard.app.device

import android.content.Context
import com.familyguard.app.admin.PolicyManager
import com.familyguard.app.data.Cmd
import com.familyguard.app.data.Restrictions

sealed class Outcome {
    /** Finished; record [message] as the result. */
    data class Done(val message: String) : Outcome()
    /** Still running; a receiver will write the final result later. */
    data class Running(val message: String) : Outcome()
    /** Write the result first, then run [after] (used for reboot / release). */
    data class DoneThen(val message: String, val after: () -> Unit) : Outcome()
}

class CommandExecutor(
    private val ctx: Context,
    private val uid: String,
    private val deviceId: String,
) {
    private val policy = PolicyManager(ctx)

    suspend fun execute(type: String, args: Map<String, Any?>, commandPath: String): Outcome {
        fun bool(key: String) = args[key] as? Boolean ?: error("Missing '$key'")
        fun str(key: String) = (args[key] as? String)?.takeIf { it.isNotBlank() } ?: error("Missing '$key'")
        fun onOff(b: Boolean) = if (b) "on" else "off"

        val outcome = when (type) {
            Cmd.REFRESH_STATUS -> Outcome.Done("Status refreshed")

            Cmd.SET_LOCATION -> {
                val on = bool("enabled")
                policy.setLocationEnabled(on)
                Notifier.action(ctx, "Location turned ${onOff(on)}")
                Outcome.Done("Location ${onOff(on)}")
            }

            Cmd.SET_WIFI -> {
                val on = bool("enabled")
                val ok = policy.setWifiEnabled(on)
                Notifier.action(ctx, "Wi-Fi turned ${onOff(on)}")
                Outcome.Done(if (ok) "Wi-Fi ${onOff(on)}" else "System refused Wi-Fi change")
            }

            Cmd.SET_RESTRICTION -> {
                val key = str("key")
                val on = bool("enabled")
                policy.setRestriction(key, on)
                val label = Restrictions.all.firstOrNull { it.first == key }?.second ?: key
                Notifier.action(ctx, "$label: ${onOff(on)}")
                Outcome.Done("$label ${onOff(on)}")
            }

            Cmd.LOCK_NOW -> {
                policy.lockNow(args["message"] as? String)
                Outcome.Done("Locked")
            }

            Cmd.REBOOT -> {
                Notifier.action(ctx, "Restarting at your family manager's request")
                Outcome.DoneThen("Rebooting") { policy.reboot() }
            }

            Cmd.LOCATE -> {
                Notifier.action(ctx, "Your family manager requested this device's location")
                val loc = StatusReporter.locate(ctx)
                    ?: return Outcome.Done("Location unavailable (is location turned on?)").also {
                        StatusReporter.report(ctx, uid, deviceId, withLocation = false)
                    }
                Outcome.Done("Located: ${loc["lat"]}, ${loc["lng"]} (±${(loc["accuracy"] as Double).toInt()} m)")
            }

            Cmd.RING -> {
                val seconds = (args["seconds"] as? Number)?.toInt() ?: 60
                Notifier.action(ctx, "Ringing so you can find this device")
                Ringer.start(ctx, seconds)
                Outcome.Done("Ringing for ${seconds}s")
            }

            Cmd.STOP_RING -> {
                Ringer.stop()
                Outcome.Done("Stopped ringing")
            }

            Cmd.LIST_APPS -> Outcome.Done("Reported ${StatusReporter.reportApps(ctx, uid, deviceId)} apps")

            Cmd.INSTALL_APP -> {
                val url = str("url")
                Notifier.action(ctx, "Installing an app from your family manager")
                Outcome.Running(AppInstaller.installFromUrl(ctx, url, args["sha256"] as? String, commandPath))
            }

            Cmd.UNINSTALL_APP -> {
                val pkg = str("package")
                Notifier.action(ctx, "Removing app $pkg")
                Outcome.Running(AppInstaller.uninstall(ctx, pkg, commandPath))
            }

            Cmd.HIDE_APP -> {
                val pkg = str("package")
                val hidden = bool("hidden")
                val ok = policy.setAppHidden(pkg, hidden)
                Notifier.action(ctx, if (hidden) "App $pkg was blocked" else "App $pkg was unblocked")
                StatusReporter.reportApps(ctx, uid, deviceId)
                Outcome.Done(if (ok) "${if (hidden) "Hidden" else "Unhidden"} $pkg" else "No change for $pkg")
            }

            Cmd.BLOCK_UNINSTALL -> {
                val pkg = str("package")
                val blocked = bool("blocked")
                policy.setUninstallBlocked(pkg, blocked)
                Outcome.Done("Uninstall of $pkg ${if (blocked) "blocked" else "allowed"}")
            }

            Cmd.SET_UPDATE_POLICY -> {
                val mode = str("mode")
                policy.setUpdatePolicy(mode)
                Notifier.action(ctx, "System update policy changed to $mode")
                Outcome.Done("Update policy: $mode")
            }

            Cmd.RELEASE_DEVICE -> {
                Notifier.action(ctx, "Family management is being removed from this device")
                Outcome.DoneThen("Device released") {
                    policy.release()
                    com.familyguard.app.data.Prefs.setEnrolled(ctx, false)
                    CommandService.stop(ctx)
                }
            }

            else -> Outcome.Done("Unknown command $type")
        }

        // Keep the parent's view fresh after anything that changes state.
        if (type != Cmd.REBOOT && type != Cmd.RELEASE_DEVICE) {
            runCatching { StatusReporter.report(ctx, uid, deviceId, withLocation = type == Cmd.LOCATE) }
        }
        return outcome
    }
}
