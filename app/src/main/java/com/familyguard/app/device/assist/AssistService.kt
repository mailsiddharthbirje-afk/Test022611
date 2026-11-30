package com.familyguard.app.device.assist

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.familyguard.app.FamilyGuardApp
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
import com.familyguard.app.device.Notifier
import com.familyguard.app.device.Session
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Remote-assist session (started only after the user approved):
 * sends a low-resolution screen image about once a second, and performs the admin's taps/swipes
 * through [AssistAccessibilityService] if the user has switched it on.
 */
class AssistService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var inputReg: ListenerRegistration? = null
    private var realW = 0
    private var realH = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_DATA, Intent::class.java) }
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val uid = Session.uid(this)
        if (data == null || uid == null || projection != null) return START_NOT_STICKY

        ServiceCompat.startForeground(this, Notifier.ASSIST_ID, notification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0)

        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = mpm.getMediaProjection(code, data) ?: run { stopSelf(); return START_NOT_STICKY }
        projection = proj
        proj.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, Handler(Looper.getMainLooper()))

        startCapture(proj)
        val deviceId = Prefs.deviceId(this)
        listenInput(uid, deviceId)
        scope.launch { streamFrames(uid, deviceId) }
        Notifier.action(this, "Screen sharing with your family admin started")
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun startCapture(proj: MediaProjection) {
        val metrics = DisplayMetrics()
        getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(metrics)
        realW = metrics.widthPixels
        realH = metrics.heightPixels
        val scale = 480f / realW
        val w = 480
        val h = (realH * scale).toInt()
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        reader = r
        display = proj.createVirtualDisplay(
            "familyguard-assist", w, h, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, null
        )
    }

    private suspend fun streamFrames(uid: String, deviceId: String) {
        var lastHash = 0
        while (scope.isActive) {
            val jpg = withContext(Dispatchers.Default) { grabJpeg() }
            if (jpg != null) {
                val hash = jpg.contentHashCode()
                if (hash != lastHash) {
                    lastHash = hash
                    val r = reader ?: break
                    runCatching { Repo.assistFrame(uid, deviceId).set(Repo.frameData(jpg, r.width, r.height)) }
                }
            }
            delay(900)
        }
    }

    private fun grabJpeg(): ByteArray? {
        val r = reader ?: return null
        val image = r.acquireLatestImage() ?: return null
        return try {
            val plane = image.planes[0]
            val rowPadding = plane.rowStride - plane.pixelStride * image.width
            val bmp = Bitmap.createBitmap(image.width + rowPadding / plane.pixelStride, image.height, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(plane.buffer)
            val cropped = Bitmap.createBitmap(bmp, 0, 0, image.width, image.height)
            ByteArrayOutputStream().use { out ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 45, out)
                out.toByteArray()
            }
        } catch (e: Exception) {
            Log.e(TAG, "frame failed", e); null
        } finally {
            image.close()
        }
    }

    private fun listenInput(uid: String, deviceId: String) {
        val since = System.currentTimeMillis() - 5_000
        inputReg = Repo.assistInput(uid, deviceId).addSnapshotListener { snap, _ ->
            snap?.documentChanges?.filter { it.type == DocumentChange.Type.ADDED }?.forEach { ch ->
                val d = ch.document
                if ((d.getLong("ts") ?: 0) >= since) perform(d.getString("type"), d.getDouble("x"), d.getDouble("y"),
                    d.getDouble("x2"), d.getDouble("y2"))
                d.reference.delete()
            }
        }
    }

    private fun perform(type: String?, x: Double?, y: Double?, x2: Double?, y2: Double?) {
        val a11y = AssistAccessibilityService.instance ?: return
        when (type) {
            "tap" -> if (x != null && y != null) a11y.tap((x * realW).toFloat(), (y * realH).toFloat())
            "swipe" -> if (x != null && y != null && x2 != null && y2 != null)
                a11y.swipe((x * realW).toFloat(), (y * realH).toFloat(), (x2 * realW).toFloat(), (y2 * realH).toFloat())
            else -> a11y.global(type ?: return)
        }
    }

    private fun notification() = NotificationCompat.Builder(this, FamilyGuardApp.CHANNEL_ACTIONS)
        .setSmallIcon(android.R.drawable.ic_menu_view)
        .setContentTitle("Sharing your screen with your family admin")
        .setContentText("Tap Stop to end at any time")
        .setOngoing(true)
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel, "Stop",
            PendingIntent.getService(this, 0, Intent(this, AssistService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE)
        )
        .build()

    override fun onDestroy() {
        inputReg?.remove()
        scope.cancel()
        display?.release()
        reader?.close()
        projection?.stop()
        projection = null
        Session.uid(this)?.let { uid ->
            Repo.assistFrame(uid, Prefs.deviceId(this)).update("active", false)
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AssistService"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val ACTION_STOP = "stop"

        fun startIntent(ctx: Context, code: Int, data: Intent) =
            Intent(ctx, AssistService::class.java).putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data)

        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, AssistService::class.java))
    }
}
