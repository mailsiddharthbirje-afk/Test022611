package com.familyguard.app.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.familyguard.app.data.AppEntry
import com.familyguard.app.data.Cmd
import com.familyguard.app.data.CommandInfo
import com.familyguard.app.data.DeviceInfo
import com.familyguard.app.data.Repo
import com.familyguard.app.data.Restrictions
import com.familyguard.app.data.UpdateModes
import kotlinx.coroutines.launch

@Composable
fun ParentHome(uid: String, onSignOut: () -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    val current = selected
    if (current != null) {
        BackHandler { selected = null }
        DeviceDetail(uid, current) { selected = null }
        return
    }
    val devices by remember(uid) { Repo.devicesFlow(uid) }.collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Family devices", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onSignOut) { Text("Sign out") }
        }
        if (devices.isEmpty()) {
            Text("No devices yet. Install FamilyGuard on a family phone, choose \"managed device\", and sign in with this account.")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(devices, key = { it.id }) { d ->
                Card(Modifier.fillMaxWidth().clickable { selected = d.id }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(d.name, style = MaterialTheme.typography.titleMedium)
                        Text("${d.model} · battery ${d.battery}% · ${d.network}")
                        Text("Last seen ${ago(d.lastSeen)}" + if (!d.isDeviceOwner) " · ⚠ not device owner" else "")
                    }
                }
            }
        }
    }
}

private fun ago(t: Long?) =
    if (t == null) "never" else DateUtils.getRelativeTimeSpanString(t).toString()

private data class Confirm(val title: String, val text: String, val action: () -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceDetail(uid: String, deviceId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val device by remember(deviceId) { Repo.deviceFlow(uid, deviceId) }.collectAsState(initial = null)
    val commands by remember(deviceId) { Repo.commandsFlow(uid, deviceId) }.collectAsState(initial = emptyList())
    val apps by remember(deviceId) { Repo.appsFlow(uid, deviceId) }.collectAsState(initial = emptyList())
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun send(type: String, args: Map<String, Any?> = emptyMap()) {
        scope.launch {
            runCatching { Repo.sendCommand(uid, deviceId, type, args) }
                .onFailure { error = it.message }
        }
    }

    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(c.title) },
            text = { Text(c.text) },
            confirmButton = { TextButton(onClick = { c.action(); confirm = null }) { Text("Confirm") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }

    val d = device
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                TextButton(onClick = onBack) { Text("← Back") }
                Text(d?.name ?: "Device", style = MaterialTheme.typography.headlineSmall)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        if (d == null) {
            item { Text("Loading…") }
            return@LazyColumn
        }

        item { StatusCard(d, onRefresh = { send(Cmd.REFRESH_STATUS) }, onOpenMap = {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${d.lat},${d.lng}?q=${d.lat},${d.lng}(${Uri.encode(d.name)})")))
        }) }

        item {
            Section("Emergency") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { send(Cmd.LOCATE) }) { Text("Locate now") }
                    Button(onClick = { send(Cmd.RING, mapOf("seconds" to 60)) }) { Text("Ring 60 s") }
                    OutlinedButton(onClick = { send(Cmd.STOP_RING) }) { Text("Stop ring") }
                }
                var msg by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = msg, onValueChange = { msg = it },
                    label = { Text("Lock-screen message (e.g. call Mom at …)") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { send(Cmd.LOCK_NOW, mapOf("message" to msg)) }) { Text("Lock with message") }
            }
        }

        item {
            Section("System controls") {
                ToggleRow("Location", d.locationEnabled) { send(Cmd.SET_LOCATION, mapOf("enabled" to it)) }
                ToggleRow("Wi-Fi", d.wifiEnabled) { send(Cmd.SET_WIFI, mapOf("enabled" to it)) }
                Text(
                    "Android doesn't let any app switch mobile data on/off directly. Use \"Lock mobile data / network settings\" below to stop changes.",
                    style = MaterialTheme.typography.bodySmall
                )
                HorizontalDivider()
                Restrictions.all.forEach { (key, label) ->
                    ToggleRow(label, d.restrictions[key] == true) {
                        send(Cmd.SET_RESTRICTION, mapOf("key" to key, "enabled" to it))
                    }
                }
            }
        }

        item {
            Section("Power") {
                Text("Android doesn't let apps power a phone off. You can lock it or restart it.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { send(Cmd.LOCK_NOW) }) { Text("Lock now") }
                    OutlinedButton(onClick = {
                        confirm = Confirm("Restart ${d.name}?", "The phone will restart right away.") { send(Cmd.REBOOT) }
                    }) { Text("Restart") }
                }
            }
        }

        item {
            Section("System updates") {
                d.pendingUpdate?.let { Text("⬆ $it") } ?: Text("No pending system update reported.")
                UpdateModes.labels.forEach { (mode, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = d.updatePolicy == mode, onClick = {
                            send(Cmd.SET_UPDATE_POLICY, mapOf("mode" to mode))
                        })
                        Text(label)
                    }
                }
            }
        }

        item {
            Section("Install or update an app") {
                var url by remember { mutableStateOf("") }
                var sha by remember { mutableStateOf("") }
                OutlinedTextField(url, { url = it.trim() }, label = { Text("https:// link to .apk") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(sha, { sha = it.trim() }, label = { Text("SHA-256 (optional, recommended)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Text("Installing a newer version of an installed app updates it.", style = MaterialTheme.typography.bodySmall)
                Button(enabled = url.startsWith("https://"), onClick = {
                    send(Cmd.INSTALL_APP, mapOf("url" to url, "sha256" to sha.ifBlank { null }))
                    url = ""; sha = ""
                }) { Text("Install") }
            }
        }

        item {
            Section("Apps on device (${apps.size})") {
                OutlinedButton(onClick = { send(Cmd.LIST_APPS) }) { Text("Refresh app list") }
            }
        }
        items(apps, key = { it.pkg }) { app ->
            AppRow(
                app,
                onHide = { send(Cmd.HIDE_APP, mapOf("package" to app.pkg, "hidden" to !app.hidden)) },
                onUninstall = {
                    confirm = Confirm("Uninstall ${app.label}?", "This removes ${app.pkg} and its data from ${d.name}.") {
                        send(Cmd.UNINSTALL_APP, mapOf("package" to app.pkg))
                    }
                },
            )
        }

        item {
            Section("Recent commands") {
                if (commands.isEmpty()) Text("None yet")
                commands.forEach { CommandRow(it) }
            }
        }

        item {
            Section("Remove management") {
                Text("Clears all restrictions and stops FamilyGuard controlling this device.", style = MaterialTheme.typography.bodySmall)
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        confirm = Confirm("Release ${d.name}?", "FamilyGuard will stop being device owner. To manage it again you must re-provision the phone.") {
                            send(Cmd.RELEASE_DEVICE)
                        }
                    }
                ) { Text("Release device") }
            }
        }
        item { androidx.compose.foundation.layout.Spacer(Modifier.padding(24.dp)) }
    }
}

@Composable
private fun StatusCard(d: DeviceInfo, onRefresh: () -> Unit, onOpenMap: () -> Unit) {
    Section("Status") {
        if (!d.isDeviceOwner) {
            Text(
                "⚠ FamilyGuard is not device owner on this phone, so most controls will fail. See README → Provisioning.",
                color = MaterialTheme.colorScheme.error
            )
        }
        Text("Last seen: ${ago(d.lastSeen)}")
        Text("Battery: ${d.battery}%${if (d.charging) " (charging)" else ""}")
        Text("Network: ${d.network}")
        Text("${d.model} · ${d.androidVersion}")
        if (d.lat != null && d.lng != null) {
            Text("Location: %.5f, %.5f (±%d m, %s)".format(d.lat, d.lng, (d.accuracy ?: 0.0).toInt(), ago(d.locationTime)))
        } else {
            Text("Location: not reported yet")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onRefresh) { Text("Refresh") }
            if (d.lat != null) OutlinedButton(onClick = onOpenMap) { Text("Open in Maps") }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AppRow(app: AppEntry, onHide: () -> Unit, onUninstall: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(app.label + if (app.hidden) " (blocked)" else "")
                Text("${app.pkg} ${app.version}", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onHide) { Text(if (app.hidden) "Unblock" else "Block") }
            if (!app.system) TextButton(onClick = onUninstall) { Text("Uninstall") }
        }
    }
}

@Composable
private fun CommandRow(c: CommandInfo) {
    Column {
        Text("${c.type} — ${c.status}", style = MaterialTheme.typography.bodyMedium)
        Text("${ago(c.createdAt)}${c.result?.let { " · $it" } ?: ""}", style = MaterialTheme.typography.bodySmall)
    }
}
