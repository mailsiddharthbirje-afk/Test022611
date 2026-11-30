package com.familyguard.app.ui.admin

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.familyguard.app.data.AppEntry
import com.familyguard.app.data.Cmd
import com.familyguard.app.data.CommandInfo
import com.familyguard.app.data.DeviceInfo
import com.familyguard.app.data.DevicePolicy
import com.familyguard.app.data.Repo
import com.familyguard.app.data.Restrictions
import com.familyguard.app.data.RingerModes
import com.familyguard.app.data.UpdateModes
import com.familyguard.app.ui.Confirm
import com.familyguard.app.ui.ConfirmDialog
import com.familyguard.app.ui.InfoLine
import com.familyguard.app.ui.OkGreen
import com.familyguard.app.ui.SectionCard
import com.familyguard.app.ui.SosRed
import com.familyguard.app.ui.StatusChip
import com.familyguard.app.ui.ToggleRow
import com.familyguard.app.ui.WarnAmber
import com.familyguard.app.ui.ago
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.launch

/** System packages that other apps rely on for picking files; not included in "quick lock". */
private val pickerPackages = setOf("com.google.android.documentsui", "com.android.documentsui")

private class Actions(
    val send: (String, Map<String, Any?>) -> Unit,
    val setPolicy: (Map<String, Any?>) -> Unit,
    val confirm: (Confirm) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceConsole(uid: String, deviceId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val device by remember(deviceId) { Repo.deviceFlow(uid, deviceId) }.collectAsState(initial = null)
    val policy by remember(deviceId) { Repo.policyFlow(uid, deviceId) }.collectAsState(initial = DevicePolicy())
    val commands by remember(deviceId) { Repo.commandsFlow(uid, deviceId) }.collectAsState(initial = emptyList())
    val apps by remember(deviceId) { Repo.appsFlow(uid, deviceId) }.collectAsState(initial = emptyList())
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    val actions = remember(deviceId) {
        Actions(
            send = { type, args ->
                scope.launch {
                    runCatching { Repo.sendCommand(uid, deviceId, type, args) }
                        .onSuccess { Toast.makeText(ctx, "${Cmd.labels[type] ?: type}: sent", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(ctx, "Failed: ${it.message}", Toast.LENGTH_LONG).show() }
                }
            },
            setPolicy = { fields ->
                scope.launch {
                    runCatching { Repo.updatePolicy(uid, deviceId, fields) }
                        .onFailure { Toast.makeText(ctx, "Failed: ${it.message}", Toast.LENGTH_LONG).show() }
                }
            },
            confirm = { confirm = it },
        )
    }
    confirm?.let { ConfirmDialog(it) { confirm = null } }

    val tabs = listOf("Overview", "Controls", "Apps", "Updates", "Remote help", "Security")
    val d = device

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    Column {
                        Text(d?.name ?: "Device", fontWeight = FontWeight.Bold)
                        if (d != null) Text(
                            when { d.poweredOff -> "Switched off"; d.isOnline -> "Online"; else -> "Offline" } +
                                " · seen ${ago(d.lastSeen)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
            )
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) }
            }
            if (d == null) {
                Text("Loading…", Modifier.padding(24.dp))
                return@Column
            }
            if (tab == 4) {
                AssistPanel(uid, deviceId, d, actions.send)
                return@Column
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item { SyncBanner(d, policy) }
                when (tab) {
                    0 -> overview(d, commands, actions)
                    1 -> controls(d, policy, actions)
                    2 -> appsTab(apps, policy, actions)
                    3 -> updates(d, policy, actions)
                    5 -> security(d, actions)
                }
                item { Spacer(Modifier.height(40.dp)) }
            }
        }
    }
}

@Composable
private fun SyncBanner(d: DeviceInfo, p: DevicePolicy) {
    val waiting = p.version > d.policyAppliedVersion
    if (!waiting && d.policyErrors.isEmpty()) return
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = WarnAmber.copy(alpha = 0.18f))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (waiting) Text("⏳ Changes are waiting for the phone. They apply automatically as soon as it is online.",
                fontWeight = FontWeight.Medium)
            d.policyErrors.forEach { Text("⚠ $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

// ---------------------------------------------------------------- Overview

private fun LazyListScope.overview(d: DeviceInfo, commands: List<CommandInfo>, a: Actions) {
    item {
        SectionCard("Status", Icons.Filled.Info) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    d.poweredOff -> StatusChip("Switched off", Color.Gray)
                    d.isOnline -> StatusChip("Online", OkGreen)
                    else -> StatusChip("Offline", WarnAmber)
                }
                if (!d.isDeviceOwner) StatusChip("Setup incomplete", SosRed)
            }
            InfoLine("Battery", "${d.battery}%${if (d.charging) " (charging)" else ""}")
            InfoLine("Network", d.network)
            InfoLine("Wi-Fi / Bluetooth / Location",
                listOf(d.wifiEnabled, d.bluetoothEnabled, d.locationEnabled).joinToString(" / ") { if (it) "On" else "Off" })
            InfoLine("Sound", d.ringerMode.replaceFirstChar { it.uppercase() })
            InfoLine("Phone", d.model)
            InfoLine("System", d.androidVersion)
            InfoLine("Last seen", ago(d.lastSeen))
            OutlinedButton(onClick = { a.send(Cmd.REFRESH_STATUS, emptyMap()) }) {
                Icon(Icons.Filled.Refresh, null); Spacer(Modifier.padding(4.dp)); Text("Refresh")
            }
        }
    }
    item { LocationCard(d, a) }
    item { QuickActions(a, d) }
    item {
        SectionCard("Recent activity", Icons.Filled.List) {
            if (commands.isEmpty()) Text("Nothing yet")
            commands.forEach { c ->
                Column {
                    Text("${Cmd.labels[c.type] ?: c.type} — ${c.status}", fontWeight = FontWeight.Medium)
                    Text("${ago(c.createdAt)}${c.result?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LocationCard(d: DeviceInfo, a: Actions) {
    val ctx = LocalContext.current
    SectionCard("Location", Icons.Filled.LocationOn,
        subtitle = d.locationTime?.let { "Updated ${ago(it)}" } ?: "Not reported yet") {
        if (d.lat != null && d.lng != null) {
            Text("%.5f, %.5f  (±%d m)".format(d.lat, d.lng, (d.accuracy ?: 0.0).toInt()))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { a.send(Cmd.LOCATE, emptyMap()) }) { Text("Locate now") }
            if (d.lat != null) OutlinedButton(onClick = {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${d.lat},${d.lng}?q=${d.lat},${d.lng}(${Uri.encode(d.name)})")))
            }) { Text("Open in Maps") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickActions(a: Actions, d: DeviceInfo) {
    var msg by remember { mutableStateOf("") }
    SectionCard("Quick actions", Icons.Filled.Notifications) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { a.send(Cmd.RING, mapOf("seconds" to 60)) }) { Text("Ring 60 s") }
            OutlinedButton(onClick = { a.send(Cmd.STOP_RING, emptyMap()) }) { Text("Stop ring") }
            OutlinedButton(onClick = { a.send(Cmd.LOCK_NOW, emptyMap()) }) { Text("Lock screen") }
            OutlinedButton(onClick = {
                a.confirm(Confirm("Restart ${d.name}?", "The phone restarts right away.") { a.send(Cmd.REBOOT, emptyMap()) })
            }) { Text("Restart") }
        }
        OutlinedTextField(msg, { msg = it }, label = { Text("Lock-screen message (e.g. Call Dad on …)") },
            modifier = Modifier.fillMaxWidth())
        Button(enabled = msg.isNotBlank(), onClick = { a.send(Cmd.LOCK_NOW, mapOf("message" to msg)) }) {
            Text("Lock with message")
        }
    }
}

// ---------------------------------------------------------------- Controls

private fun LazyListScope.controls(d: DeviceInfo, p: DevicePolicy, a: Actions) {
    item {
        SectionCard("Wireless & location", Icons.Filled.Settings, subtitle = "Switch on or off remotely") {
            ToggleRow("Wi-Fi", p.wifi ?: d.wifiEnabled) { a.setPolicy(mapOf("wifi" to it)) }
            ToggleRow("Bluetooth", p.bluetooth ?: d.bluetoothEnabled) { a.setPolicy(mapOf("bluetooth" to it)) }
            ToggleRow("Location", p.location ?: d.locationEnabled, hint = "Needs Android 11+") {
                a.setPolicy(mapOf("location" to it))
            }
            Text("Mobile data and airplane mode can't be switched remotely on Android — lock their settings below instead.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    item { SoundCard(d, p, a) }
    Restrictions.groups.forEach { group ->
        item {
            SectionCard(group, Icons.Filled.Lock, subtitle = "Locked items can't be changed on the phone") {
                Restrictions.all.filter { it.group == group }.forEach { r ->
                    ToggleRow(r.label, p.restrictions[r.key] == true) {
                        a.setPolicy(mapOf("restrictions" to mapOf(r.key to it)))
                    }
                }
            }
        }
    }
    item {
        SectionCard("Power", Icons.Filled.Warning) {
            Text("Android doesn't allow any app to block or perform power-off. You'll get an alert whenever this phone is switched off and on. Use Restart in Overview to restart it remotely.",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
    item {
        SectionCard("Backup to Google", Icons.Filled.Share) {
            ToggleRow("Google backup service", p.backup ?: d.backupEnabled,
                hint = "Backs up to the Google account on the phone (Google Drive / Google One): app data, settings, call history, SMS. Photos are backed up by the Google Photos app.") {
                a.setPolicy(mapOf("backup" to it))
            }
            Text("Lock copying under \"Data copying\" above to stop files leaving the phone by USB, Bluetooth or SD card.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundCard(d: DeviceInfo, p: DevicePolicy, a: Actions) {
    SectionCard("Sound mode", Icons.Filled.Notifications) {
        val current = p.ringer ?: d.ringerMode
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RingerModes.labels.forEach { (mode, label) ->
                FilterChip(selected = current == mode, onClick = { a.setPolicy(mapOf("ringer" to mode)) },
                    label = { Text(label) })
            }
        }
        ToggleRow("Lock sound mode", p.lockRinger, hint = "Puts it back if the user changes it") {
            a.setPolicy(mapOf("lockRinger" to it))
        }
        if (!d.soundControlReady) Text("Silent mode needs 'Sound control' allowed once in the phone's FamilyGuard checklist.",
            color = WarnAmber, style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------- Apps

private fun LazyListScope.appsTab(apps: List<AppEntry>, p: DevicePolicy, a: Actions) {
    val lockedSet = p.lockedApps.toSet()
    item {
        SectionCard("Lock Gallery & Files", Icons.Filled.Lock,
            subtitle = "Locked apps stay installed but can't be opened") {
            val targets = apps.filter { it.category != null && it.pkg !in pickerPackages }.map { it.pkg }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = targets.isNotEmpty(), onClick = {
                    a.setPolicy(mapOf("lockedApps" to FieldValue.arrayUnion(*targets.toTypedArray())))
                }) { Text("Lock all (${targets.size})") }
                OutlinedButton(enabled = lockedSet.isNotEmpty(), onClick = {
                    a.setPolicy(mapOf("lockedApps" to emptyList<String>()))
                }) { Text("Unlock all") }
            }
            if (apps.isEmpty()) Text("Tap 'Refresh app list' below first.", style = MaterialTheme.typography.bodySmall)
        }
    }
    item { InstallCard(a) }
    item {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Apps on phone (${apps.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { a.send(Cmd.LIST_APPS, emptyMap()) }) { Text("Refresh app list") }
        }
    }
    items(apps, key = { it.pkg }) { app -> AppRow(app, app.pkg in lockedSet, a) }
}

@Composable
private fun InstallCard(a: Actions) {
    var url by remember { mutableStateOf("") }
    var sha by remember { mutableStateOf("") }
    SectionCard("Install or update from a link", Icons.Filled.Build) {
        OutlinedTextField(url, { url = it.trim() }, label = { Text("https:// link to an .apk file") },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(sha, { sha = it.trim() }, label = { Text("SHA-256 checksum (optional, safer)") },
            modifier = Modifier.fillMaxWidth(), singleLine = true)
        Text("A newer version of an installed app updates it. Play Store apps: use 'Update' in the list below.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(enabled = url.startsWith("https://"), onClick = {
            a.send(Cmd.INSTALL_APP, mapOf("url" to url, "sha256" to sha.ifBlank { null })); url = ""; sha = ""
        }) { Text("Install") }
    }
}

@Composable
private fun AppRow(app: AppEntry, locked: Boolean, a: Actions) {
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(app.label, fontWeight = FontWeight.Medium)
                    val tags = listOfNotNull(
                        app.category?.replaceFirstChar { it.uppercase() },
                        if (app.fromPlay) "Play Store" else null,
                        if (app.system) "System" else null,
                    )
                    Text("${app.version}${if (tags.isNotEmpty()) " · " + tags.joinToString(" · ") else ""}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(if (locked) "Locked" else "Open", style = MaterialTheme.typography.labelMedium,
                    color = if (locked) SosRed else MaterialTheme.colorScheme.onSurfaceVariant)
                Switch(checked = locked, onCheckedChange = {
                    a.setPolicy(mapOf("lockedApps" to if (it) FieldValue.arrayUnion(app.pkg) else FieldValue.arrayRemove(app.pkg)))
                })
            }
            Row {
                if (app.fromPlay) TextButton(onClick = { a.send(Cmd.OPEN_PLAY_STORE, mapOf("package" to app.pkg)) }) { Text("Update") }
                if (!app.system) TextButton(onClick = {
                    a.confirm(Confirm("Uninstall ${app.label}?", "This removes the app and its data from the phone.") {
                        a.send(Cmd.UNINSTALL_APP, mapOf("package" to app.pkg))
                    })
                }) { Text("Uninstall", color = SosRed) }
            }
        }
    }
}

// ---------------------------------------------------------------- Updates

private fun LazyListScope.updates(d: DeviceInfo, p: DevicePolicy, a: Actions) {
    item {
        SectionCard("System update from the manufacturer", Icons.Filled.Refresh) {
            Text(d.pendingUpdate ?: "No update waiting. You'll get an alert as soon as the manufacturer pushes one.")
            Text("Some manufacturers (especially Samsung) don't report updates to apps; then you'll only see it once installed.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    item { UpdatePolicyCard(p, a) }
    item {
        SectionCard("App updates", Icons.Filled.Build) {
            Text("• Play Store apps: open the Apps tab and tap Update — the Play Store opens on the phone.\n• Other apps: install the newer .apk from a link in the Apps tab — it updates silently.")
        }
    }
}

@Composable
private fun UpdatePolicyCard(p: DevicePolicy, a: Actions) {
    var hour by remember(p.updateHour) { mutableIntStateOf(p.updateHour) }
    var battery by remember(p.minBattery) { mutableFloatStateOf(p.minBattery.toFloat()) }
    SectionCard("When to install system updates", Icons.Filled.Settings) {
        UpdateModes.labels.forEach { (mode, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = p.updateMode == mode, onClick = { a.setPolicy(mapOf("updateMode" to mode)) })
                Text(label)
            }
        }
        if (p.updateMode == UpdateModes.SCHEDULED) {
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Start time", Modifier.weight(1f))
                OutlinedButton(onClick = { hour = (hour + 23) % 24 }) { Text("−") }
                Text("  %02d:00  ".format(hour), fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { hour = (hour + 1) % 24 }) { Text("+") }
            }
            Text("Installs between %02d:00 and %02d:00.".format(hour, (hour + 3) % 24),
                style = MaterialTheme.typography.bodySmall)
        }
        if (p.updateMode == UpdateModes.SCHEDULED || p.updateMode == UpdateModes.IMMEDIATE) {
            Text("Only if battery is above ${battery.toInt()}%")
            Slider(value = battery, onValueChange = { battery = it }, valueRange = 20f..90f, steps = 13)
        }
        if (hour != p.updateHour || battery.toInt() != p.minBattery) {
            Button(onClick = { a.setPolicy(mapOf("updateHour" to hour, "minBattery" to battery.toInt())) }) { Text("Save") }
        }
        Text("The phone downloads updates by itself. FamilyGuard decides when they may install, re-checking the battery every 15 minutes. Android may force an update after 30 days of postponing.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- Security

private fun LazyListScope.security(d: DeviceInfo, a: Actions) {
    item {
        SectionCard("Erase phone", Icons.Filled.Delete, subtitle = "Emergency only — e.g. lost or stolen") {
            Text("Deletes everything and resets the phone to factory settings. It can't be undone. The Google account lock stays on, so a thief can't use it.")
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = SosRed),
                onClick = {
                    a.confirm(Confirm("Erase ${d.name}?", "Everything on the phone will be deleted.", typeToConfirm = "ERASE") {
                        a.send(Cmd.WIPE, emptyMap())
                    })
                }
            ) { Text("Erase phone", color = Color.White) }
        }
    }
    item {
        SectionCard("Restore after erase", Icons.Filled.Refresh) {
            Text("1. Make sure \"Google backup service\" (Controls tab) was on before erasing.\n" +
                "2. Turn the phone on and follow the setup guide to make FamilyGuard device owner again (skip the Google account at first).\n" +
                "3. Then add the same Google account: contacts, Google Photos and Drive files come back automatically.\n" +
                "4. App data/settings restore is offered by Google only during the setup screens; if you need it, sign in during setup and choose Restore — you'll then need to reset once more to set up FamilyGuard, so do this only if the data matters more than the controls.")
        }
    }
    item {
        SectionCard("Release phone", Icons.Filled.Warning, subtitle = "Remove FamilyGuard control completely") {
            Text("Clears all locks and restrictions. To manage the phone again you must repeat the computer setup step.")
            OutlinedButton(onClick = {
                a.confirm(Confirm("Release ${d.name}?", "FamilyGuard will stop controlling this phone.", typeToConfirm = "RELEASE") {
                    a.send(Cmd.RELEASE_DEVICE, emptyMap())
                })
            }) { Text("Release phone") }
        }
    }
}
