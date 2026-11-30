package com.familyguard.app.device.sos

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyguard.app.data.Repo
import com.familyguard.app.device.Notifier
import com.familyguard.app.device.Ringer
import com.familyguard.app.device.Session
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** Full-screen red SOS alert shown on the receiving phones. */
class SosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val sosId = intent.getStringExtra(EXTRA_ID) ?: return finish()
        val fromName = intent.getStringExtra(EXTRA_NAME) ?: "Family member"
        val uid = Session.uid(this)

        setContent {
            val scope = rememberCoroutineScope()
            val flow = remember { if (uid != null) Repo.activeSosFlow(uid) else emptyFlow() }
            val active by flow.collectAsState(initial = null)
            val sos = active?.firstOrNull { it.id == sosId }
            LaunchedEffect(active) {
                // Someone else ended this SOS.
                if (active != null && sos == null) { Ringer.stop(); Notifier.clearSos(this@SosActivity); finish() }
            }

            Column(
                Modifier.fillMaxSize().background(Color(0xFFB71C1C)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("SOS", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Black)
                Text("$fromName needs help", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (sos?.lat != null && sos.lng != null) {
                    Text("Location: %.5f, %.5f".format(sos.lat, sos.lng), color = Color.White)
                    Button(
                        onClick = {
                            startActivity(Intent(Intent.ACTION_VIEW,
                                Uri.parse("geo:${sos.lat},${sos.lng}?q=${sos.lat},${sos.lng}(SOS)")))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFFB71C1C)),
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                    ) { Text("Open location in Maps", fontWeight = FontWeight.Bold) }
                } else {
                    Text("Location not available", color = Color.White)
                }
                OutlinedButton(
                    onClick = { Ringer.stop() },
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) { Text("Silence alarm", color = Color.White) }
                Button(
                    onClick = {
                        scope.launch {
                            Ringer.stop()
                            Notifier.clearSos(this@SosActivity)
                            if (uid != null) runCatching { Repo.resolveSos(uid, sosId) }
                            finish()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) { Text("I'm responding — end SOS for everyone", color = Color.White) }
            }
        }
    }

    companion object {
        private const val EXTRA_ID = "sosId"
        private const val EXTRA_NAME = "fromName"
        fun intent(ctx: Context, sosId: String, fromName: String) =
            Intent(ctx, SosActivity::class.java).putExtra(EXTRA_ID, sosId).putExtra(EXTRA_NAME, fromName)
    }
}
