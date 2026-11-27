package com.familyguard.app.device

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Silent install / uninstall. As device owner, PackageInstaller sessions complete
 * without a user prompt. Results arrive in [InstallResultReceiver].
 */
object AppInstaller {
    const val EXTRA_COMMAND_PATH = "commandPath"

    suspend fun installFromUrl(ctx: Context, url: String, sha256: String?, commandPath: String): String =
        withContext(Dispatchers.IO) {
            require(url.startsWith("https://")) { "Only https:// APK links are allowed" }
            val tmp = File.createTempFile("install", ".apk", ctx.cacheDir)
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 20_000
                conn.readTimeout = 60_000
                conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }

                val actual = sha256Of(tmp)
                if (!sha256.isNullOrBlank()) {
                    check(actual.equals(sha256.trim(), ignoreCase = true)) {
                        "SHA-256 mismatch: expected $sha256, got $actual. Not installed."
                    }
                }

                val installer = ctx.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                val sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    tmp.inputStream().use { input ->
                        session.openWrite("base.apk", 0, tmp.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                    session.commit(resultSender(ctx, sessionId, commandPath))
                }
                "Downloaded ${tmp.length() / 1024} KB (sha256 $actual); install started"
            } finally {
                tmp.delete()
            }
        }

    fun uninstall(ctx: Context, pkg: String, commandPath: String): String {
        require(pkg != ctx.packageName) { "Use 'Release device' to remove FamilyGuard" }
        ctx.packageManager.packageInstaller.uninstall(pkg, resultSender(ctx, pkg.hashCode(), commandPath))
        return "Uninstall of $pkg started"
    }

    private fun resultSender(ctx: Context, requestCode: Int, commandPath: String) =
        PendingIntent.getBroadcast(
            ctx,
            requestCode,
            Intent(ctx, InstallResultReceiver::class.java).putExtra(EXTRA_COMMAND_PATH, commandPath),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        ).intentSender

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
