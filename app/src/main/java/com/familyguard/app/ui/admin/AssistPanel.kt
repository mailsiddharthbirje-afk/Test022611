package com.familyguard.app.ui.admin

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.familyguard.app.data.Cmd
import com.familyguard.app.data.DeviceInfo
import com.familyguard.app.data.Repo
import com.familyguard.app.ui.WarnAmber
import kotlinx.coroutines.launch

/**
 * Remote help: shows the family phone's screen (about one picture per second) and sends taps,
 * swipes and Back/Home/Recents. Requires the user to tap Allow on their phone each session.
 */
@Composable
fun AssistPanel(uid: String, deviceId: String, d: DeviceInfo, send: (String, Map<String, Any?>) -> Unit) {
    val scope = rememberCoroutineScope()
    val frame by remember(deviceId) { Repo.assistFrameFlow(uid, deviceId) }.collectAsState(initial = null)
    val live = frame?.active == true

    fun input(event: Map<String, Any?>) = scope.launch { runCatching { Repo.sendAssistInput(uid, deviceId, event) } }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { send(Cmd.ASSIST_START, emptyMap()) }) { Text("Request screen") }
            OutlinedButton(enabled = live, onClick = { send(Cmd.ASSIST_STOP, emptyMap()) }) { Text("Stop") }
        }
        if (!live) {
            Text("Tap 'Request screen'. The family member must tap Allow, then 'Start now' on their phone.",
                style = MaterialTheme.typography.bodyMedium)
        }
        if (!d.assistReady) {
            Text("View only: to tap and swipe for them, 'Remote help' must be switched on once in their FamilyGuard checklist.",
                color = WarnAmber, style = MaterialTheme.typography.bodySmall)
        }
        val f = frame
        if (f != null && live) {
            val bmp = remember(f.ts) { BitmapFactory.decodeByteArray(f.jpg, 0, f.jpg.size)?.asImageBitmap() }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("back" to "Back", "home" to "Home", "recents" to "Apps", "notifications" to "Notif.").forEach { (k, l) ->
                    OutlinedButton(onClick = { input(mapOf("type" to k)) }) { Text(l) }
                }
            }
            if (bmp != null) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
                    Image(
                        bitmap = bmp, contentDescription = "Family phone screen", contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .aspectRatio(f.w.toFloat() / f.h)
                            .border(1.dp, MaterialTheme.colorScheme.outline)
                            .pointerInput(Unit) {
                                detectTapGestures { o ->
                                    input(mapOf("type" to "tap", "x" to (o.x / size.width).toDouble(), "y" to (o.y / size.height).toDouble()))
                                }
                            }
                            .pointerInput(Unit) {
                                var start = Offset.Zero
                                var end = Offset.Zero
                                detectDragGestures(
                                    onDragStart = { start = it; end = it },
                                    onDrag = { change, amount -> change.consume(); end += amount },
                                    onDragEnd = {
                                        input(mapOf(
                                            "type" to "swipe",
                                            "x" to (start.x / size.width).toDouble(), "y" to (start.y / size.height).toDouble(),
                                            "x2" to (end.x / size.width).toDouble(), "y2" to (end.y / size.height).toDouble(),
                                        ))
                                    }
                                )
                            }
                    )
                }
            }
            Text("Picture updates about once a second.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
