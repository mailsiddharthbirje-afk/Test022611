package com.familyguard.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.familyguard.app.admin.PolicyManager
import com.familyguard.app.data.Prefs
import com.familyguard.app.device.CommandService
import com.familyguard.app.device.StatusReporter
import kotlinx.coroutines.launch

/** Screen on the managed device: setup, plus a plain-language list of what the parent can do. */
@Composable
fun DeviceHome(uid: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val policy = remember { PolicyManager(ctx) }
    var enrolled by remember { mutableStateOf(Prefs.isEnrolled(ctx)) }
    var name by remember { mutableStateOf(Prefs.deviceName(ctx) ?: Build.MODEL) }
    var message by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    LaunchedEffect(enrolled) {
        if (enrolled) {
            policy.applyBaseline()
            CommandService.start(ctx)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("This device is managed by your family", style = MaterialTheme.typography.headlineSmall)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Management status", style = MaterialTheme.typography.titleMedium)
                Text("Device owner: ${if (policy.isDeviceOwner) "YES" else "NO"}")
                Text("Connected to family account: ${if (enrolled) "YES" else "NO"}")
            }
        }

        if (!policy.isDeviceOwner) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Finish setup: make FamilyGuard the device owner", style = MaterialTheme.typography.titleMedium)
                    Text("Without this, Android only allows locking and locating. On a freshly reset phone (no Google account added yet) run from a computer:")
                    Text(
                        "adb shell dpm set-device-owner com.clusterguard.app/com.familyguard.app.admin.FamilyAdminReceiver",
                        fontFamily = FontFamily.Monospace
                    )
                    Text("See README for QR-code setup without a computer.")
                }
            }
        }

        if (!enrolled) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text("Device name (e.g. Riya's phone)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true
            )
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val perms = mutableListOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    )
                    if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                    if (!policy.isDeviceOwner) permissionLauncher.launch(perms.toTypedArray())
                    Prefs.setDeviceName(ctx, name.trim())
                    scope.launch {
                        try {
                            StatusReporter.report(ctx, uid, Prefs.deviceId(ctx), withLocation = false)
                            Prefs.setEnrolled(ctx, true)
                            enrolled = true
                            message = "Connected. The parent app will now show this device."
                        } catch (e: Exception) {
                            message = "Could not connect: ${e.message}"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Connect this device to the family") }
        }

        message?.let { Text(it) }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("What your family manager can do", style = MaterialTheme.typography.titleMedium)
                listOf(
                    "See this phone's location, battery and network",
                    "Turn location and Wi-Fi on or off",
                    "Lock settings (location, mobile network, airplane mode, and more)",
                    "Lock or restart the phone",
                    "Ring the phone loudly to find it",
                    "Install, update, block or remove apps",
                    "Choose when system updates install",
                ).forEach { Text("• $it") }
                Text(
                    "You get a notification every time one of these actions is used.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
