package com.familyguard.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.familyguard.app.admin.PolicyManager
import com.familyguard.app.data.Prefs
import com.familyguard.app.device.CommandService
import com.familyguard.app.device.StatusReporter
import com.familyguard.app.device.assist.AssistAccessibilityService
import com.familyguard.app.device.sos.SosManager
import kotlinx.coroutines.launch

/** Screen on a family member's phone: SOS, setup checklist, and what the admin can do. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeviceHome(uid: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val policy = remember { PolicyManager(ctx) }
    var enrolled by remember { mutableStateOf(Prefs.isEnrolled(ctx)) }
    var name by remember { mutableStateOf(Prefs.deviceName(ctx) ?: Build.MODEL) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    // Re-check the checklist whenever the user returns from Settings.
    val owner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }

    LaunchedEffect(enrolled) {
        if (enrolled) {
            policy.applyBaseline()
            CommandService.start(ctx)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Hi${Prefs.deviceName(ctx)?.let { ", $it" } ?: ""}", style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 24.dp))
        Text("This phone is managed by your family administrator.", color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (enrolled) {
            // Big SOS button — long-press to avoid accidental alarms.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(190.dp).clip(CircleShape).background(SosRed)
                        .combinedClickable(
                            onClick = { Toast.makeText(ctx, "Press and hold to send SOS", Toast.LENGTH_SHORT).show() },
                            onLongClick = {
                                scope.launch {
                                    Toast.makeText(ctx, "Sending SOS…", Toast.LENGTH_SHORT).show()
                                    val ok = runCatching { SosManager.send(ctx) }.getOrDefault(false)
                                    Toast.makeText(ctx, if (ok) "SOS sent to your family" else "SOS failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SOS", color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.Black)
                        Text("Press & hold", color = Color.White)
                    }
                }
            }
            Text("Also available: the SOS button in the notification, and an SOS tile in Quick Settings (swipe down twice → edit ✎ → drag 'SOS' in).",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
        }

        // ---- Setup checklist ----
        key(refresh) { SectionCard("Setup checklist", Icons.Filled.Settings) {
            CheckRow("Device owner (full control)", policy.isDeviceOwner,
                if (policy.isDeviceOwner) null else "Needs the one-time computer step from the setup guide")
            CheckRow("Connected to family", enrolled, null)
            CheckRow("Notifications", policy.hasPermission(Manifest.permission.POST_NOTIFICATIONS) || Build.VERSION.SDK_INT < 33, null)
            val sound = policy.hasSoundControl()
            CheckRow("Sound control (for Silent mode)", sound, if (sound) null else "Tap 'Allow' and switch FamilyGuard on") {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
            val assist = AssistAccessibilityService.isEnabled(ctx)
            CheckRow("Remote help (tap & swipe)", assist,
                if (assist) null else "Optional. Tap 'Allow' → Installed apps → FamilyGuard remote help → On") {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        } }

        if (!policy.isDeviceOwner) {
            SectionCard("Finish setup on a computer", Icons.Filled.Warning) {
                Text("Run this once on a freshly reset phone (no Google account added yet):")
                Text("adb shell dpm set-device-owner com.clusterguard.app/com.familyguard.app.admin.FamilyAdminReceiver",
                    fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }

        if (!enrolled) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text("This phone's name (e.g. Riya's phone)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                    if (!policy.isDeviceOwner) permissionLauncher.launch(perms.toTypedArray())
                    Prefs.setDeviceName(ctx, name.trim())
                    scope.launch {
                        try {
                            StatusReporter.report(ctx, uid, Prefs.deviceId(ctx), withLocation = false)
                            Prefs.setEnrolled(ctx, true)
                            enrolled = true
                            message = "Connected. The administrator can now see this phone."
                        } catch (e: Exception) {
                            message = "Could not connect: ${e.message}"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Connect this phone to the family") }
        }
        message?.let { Text(it) }

        SectionCard("What your administrator can do", Icons.Filled.Info) {
            listOf(
                "See this phone's location, battery and network",
                "Switch Wi-Fi, Bluetooth and location on/off; change sound mode",
                "Lock settings (mobile data, airplane mode, Wi-Fi, Bluetooth, file copying…)",
                "Lock apps such as Gallery or Files",
                "Install, update and remove apps; control system update times",
                "Lock, restart or (in emergencies) erase the phone",
                "Help you remotely — only after you tap Allow",
            ).forEach { Text("• $it") }
            Text("You get a notification every time one of these is used.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CheckRow(label: String, ok: Boolean, hint: String?, onFix: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, null,
            tint = if (ok) OkGreen else WarnAmber, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(label)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!ok && onFix != null) TextButton(onClick = onFix) { Text("Allow") }
    }
}
