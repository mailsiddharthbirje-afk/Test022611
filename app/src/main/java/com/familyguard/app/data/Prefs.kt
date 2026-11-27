package com.familyguard.app.data

import android.content.Context
import java.util.UUID

enum class Role { PARENT, DEVICE }

/** Small local settings store: which role this install plays and, for managed devices, its id. */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("familyguard", Context.MODE_PRIVATE)

    fun role(ctx: Context): Role? = sp(ctx).getString("role", null)?.let { Role.valueOf(it) }
    fun setRole(ctx: Context, role: Role?) = sp(ctx).edit().putString("role", role?.name).apply()

    fun deviceId(ctx: Context): String {
        val existing = sp(ctx).getString("deviceId", null)
        if (existing != null) return existing
        val id = UUID.randomUUID().toString()
        sp(ctx).edit().putString("deviceId", id).apply()
        return id
    }

    fun isEnrolled(ctx: Context) = sp(ctx).getBoolean("enrolled", false)
    fun setEnrolled(ctx: Context, enrolled: Boolean) = sp(ctx).edit().putBoolean("enrolled", enrolled).apply()

    fun deviceName(ctx: Context): String? = sp(ctx).getString("deviceName", null)
    fun setDeviceName(ctx: Context, name: String) = sp(ctx).edit().putString("deviceName", name).apply()
}
