package com.familyguard.app.device.sos

import android.content.Context
import android.content.Intent
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
import com.familyguard.app.data.SosInfo
import com.familyguard.app.device.Notifier
import com.familyguard.app.device.Ringer
import com.familyguard.app.device.Session
import com.familyguard.app.device.StatusReporter

/**
 * SOS works the same on every phone (admin and family):
 * sending writes an active SOS (with location) to Firestore; every other phone of the family
 * is listening and sounds an alarm with a full-screen alert until someone taps "I'm responding".
 */
object SosManager {
    private val handled = mutableSetOf<String>()

    suspend fun send(ctx: Context): Boolean {
        val uid = Session.uid(ctx) ?: return false
        val loc = runCatching { StatusReporter.locate(ctx) }.getOrNull()
        Repo.sendSos(uid, Prefs.myId(ctx), Prefs.myName(ctx), loc?.get("lat") as? Double, loc?.get("lng") as? Double)
        return true
    }

    /** Called by the background listeners with the current list of active SOS events. */
    fun onActive(ctx: Context, active: List<SosInfo>) {
        val me = Prefs.myId(ctx)
        val incoming = active.filter { it.from != me && System.currentTimeMillis() - it.at < 6 * 60 * 60 * 1000 }
        val ids = incoming.map { it.id }.toSet()
        // New SOS → alarm + full-screen alert.
        incoming.filter { handled.add(it.id) }.forEach { s ->
            Ringer.start(ctx, 120)
            Notifier.sos(ctx, s.id, s.fromName)
            runCatching {
                ctx.startActivity(SosActivity.intent(ctx, s.id, s.fromName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        // Everything resolved → stop.
        if (ids.isEmpty() && handled.isNotEmpty()) {
            handled.clear()
            Ringer.stop()
            Notifier.clearSos(ctx)
        }
    }
}
