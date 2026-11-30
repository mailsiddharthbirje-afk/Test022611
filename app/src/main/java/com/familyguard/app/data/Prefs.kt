package com.familyguard.app.data

import android.content.Context
import java.util.UUID

enum class Role { PARENT, DEVICE }

/** Small local settings store. */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("familyguard", Context.MODE_PRIVATE)

    fun role(ctx: Context): Role? = sp(ctx).getString("role", null)?.let { Role.valueOf(it) }
    fun setRole(ctx: Context, role: Role?) = sp(ctx).edit().putString("role", role?.name).apply()

    fun deviceId(ctx: Context): String {
        sp(ctx).getString("deviceId", null)?.let { return it }
        val id = UUID.randomUUID().toString()
        sp(ctx).edit().putString("deviceId", id).apply()
        return id
    }

    fun isEnrolled(ctx: Context) = sp(ctx).getBoolean("enrolled", false)
    fun setEnrolled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("enrolled", v).apply()

    fun deviceName(ctx: Context): String? = sp(ctx).getString("deviceName", null)
    fun setDeviceName(ctx: Context, name: String) = sp(ctx).edit().putString("deviceName", name).apply()

    /** Signed-in family uid, cached so receivers can work before Firebase Auth restores the session. */
    fun familyUid(ctx: Context): String? = sp(ctx).getString("familyUid", null)
    fun setFamilyUid(ctx: Context, uid: String?) = sp(ctx).edit().putString("familyUid", uid).apply()

    /** Apps we suspended last time, so we can un-suspend the ones the admin unlocked. */
    fun lockedApps(ctx: Context): Set<String> = sp(ctx).getStringSet("lockedApps", emptySet()).orEmpty()
    fun setLockedApps(ctx: Context, v: Set<String>) = sp(ctx).edit().putStringSet("lockedApps", v).apply()

    fun lastAlertedUpdate(ctx: Context) = sp(ctx).getLong("lastAlertedUpdate", 0)
    fun setLastAlertedUpdate(ctx: Context, v: Long) = sp(ctx).edit().putLong("lastAlertedUpdate", v).apply()

    fun adminName(ctx: Context): String = sp(ctx).getString("adminName", null) ?: "Admin"
    fun setAdminName(ctx: Context, v: String) = sp(ctx).edit().putString("adminName", v).apply()

    fun appLockEnabled(ctx: Context) = sp(ctx).getBoolean("appLock", true)
    fun setAppLockEnabled(ctx: Context, v: Boolean) = sp(ctx).edit().putBoolean("appLock", v).apply()

    fun myName(ctx: Context): String =
        if (role(ctx) == Role.PARENT) adminName(ctx) else deviceName(ctx) ?: android.os.Build.MODEL

    fun myId(ctx: Context): String = if (role(ctx) == Role.PARENT) "admin" else deviceId(ctx)
}
