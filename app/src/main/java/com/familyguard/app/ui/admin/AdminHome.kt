package com.familyguard.app.ui.admin

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.familyguard.app.MainActivity
import com.familyguard.app.data.AlertInfo
import com.familyguard.app.data.AlertTypes
import com.familyguard.app.data.DeviceInfo
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Repo
import com.familyguard.app.data.SosInfo
import com.familyguard.app.device.sos.SosManager
import com.familyguard.app.ui.Confirm
import com.familyguard.app.ui.ConfirmDialog
import com.familyguard.app.ui.OkGreen
import com.familyguard.app.ui.SectionCard
import com.familyguard.app.ui.SosRed
import com.familyguard.app.ui.StatusChip
import com.familyguard.app.ui.ToggleRow
import com.familyguard.app.ui.WarnAmber
import com.familyguard.app.ui.ago
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminHome(uid: String, onSignOut: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    val devices by remember(uid) { Repo.devicesFlow(uid) }.collectAsState(initial = emptyList())
    val alerts by remember(uid) { Repo.alertsFlow(uid) }.collectAsState(initial = emptyList())
    val activeSos by remember(uid) { Repo.activeSosFlow(uid) }.collectAsState(initial = emptyList())
    val unread = alerts.count { !it.ack }

    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        val list = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
        perms.launch(list.toTypedArray())
    }

    confirm?.let { ConfirmDialog(it) { confirm = null } }

    val sel = selected
    if (sel != null) {
        BackHandler { selected = null }
        DeviceConsole(uid, sel) { selected = null }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(title = {
                Column {
                    Text("FamilyGuard", fontWeight = FontWeight.Bold)
                    Text("Administrator · ${Prefs.adminName(ctx)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    confirm = Confirm("Send SOS to the whole family?",
                        "Every family phone will sound an alarm and show your location.") {
                        scope.launch {
                            val ok = runCatching { SosManager.send(ctx) }.getOrDefault(false)
                            Toast.makeText(ctx, if (ok) "SOS sent" else "SOS failed", Toast.LENGTH_LONG).show()
                        }
                    }
                },
                containerColor = SosRed, contentColor = Color.White,
                icon = { Icon(Icons.Filled.Warning, null) }, text = { Text("SOS", fontWeight = FontWeight.Bold) }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Home, null) }, label = { Text("Devices") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 },
                    icon = {
                        BadgedBox(badge = { if (unread > 0) Badge { Text("$unread") } }) {
                            Icon(Icons.Filled.Notifications, null)
                        }
                    }, label = { Text("Alerts") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.Person, null) }, label = { Text("Profile") })
            }
        }
    ) { pad ->
        when (tab) {
            0 -> DevicesTab(uid, devices, activeSos, unread, pad) { selected = it }
            1 -> AlertsTab(uid, alerts, pad)
            else -> ProfileTab(pad, onSignOut)
        }
    }
}

@Composable
private fun DevicesTab(
    uid: String, devices: List<DeviceInfo>, sos: List<SosInfo>, unread: Int, pad: PaddingValues, onOpen: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    LazyColumn(
        Modifier.fillMaxSize().padding(pad),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(sos, key = { "sos-" + it.id }) { s ->
            Card(colors = CardDefaults.cardColors(containerColor = SosRed), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("SOS from ${s.fromName}", color = Color.White, style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold)
                    Text("Sent ${ago(s.at)}", color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (s.lat != null && s.lng != null) Button(
                            onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${s.lat},${s.lng}?q=${s.lat},${s.lng}(SOS)"))) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = SosRed)
                        ) { Text("Open map") }
                        OutlinedButton(onClick = { scope.launch { runCatching { Repo.resolveSos(uid, s.id) } } }) {
                            Text("End SOS", color = Color.White)
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                SummaryTile("Devices", "${devices.size}", Modifier.weight(1f))
                SummaryTile("Online", "${devices.count { it.isOnline }}", Modifier.weight(1f))
                SummaryTile("New alerts", "$unread", Modifier.weight(1f))
            }
        }

        if (devices.isEmpty()) item {
            SectionCard("No family phones yet", Icons.Filled.Phone) {
                Text("Install FamilyGuard on a family phone, choose \"Family member's phone\" and sign in with this account.")
            }
        }

        items(devices, key = { it.id }) { d -> DeviceCard(d) { onOpen(d.id) } }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun SummaryTile(label: String, value: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(14.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
fun DeviceCard(d: DeviceInfo, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Phone, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(d.model, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    d.poweredOff -> StatusChip("Switched off", Color.Gray)
                    d.isOnline -> StatusChip("Online", OkGreen)
                    else -> StatusChip("Offline", WarnAmber)
                }
            }
            Text("🔋 ${d.battery}%${if (d.charging) " ⚡" else ""}   ·   ${d.network}   ·   seen ${ago(d.lastSeen)}",
                style = MaterialTheme.typography.bodyMedium)
            if (!d.isDeviceOwner) Text("⚠ Setup not finished (not device owner)", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
            if (d.pendingUpdate != null) Text("⬆ ${d.pendingUpdate}", style = MaterialTheme.typography.bodySmall)
            if (d.policyErrors.isNotEmpty()) Text("⚠ ${d.policyErrors.size} setting(s) could not be applied",
                color = WarnAmber, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AlertsTab(uid: String, alerts: List<AlertInfo>, pad: PaddingValues) {
    val scope = rememberCoroutineScope()
    LazyColumn(
        Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Alerts", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { scope.launch { runCatching { Repo.ackAllAlerts(uid) } } }) { Text("Mark all read") }
            }
        }
        if (alerts.isEmpty()) item { Text("No alerts yet. You'll see power off/on, system updates and problems here.") }
        items(alerts, key = { it.id }) { a ->
            val icon = when (a.type) {
                AlertTypes.POWER_OFF -> "⏻"; AlertTypes.POWER_ON -> "🔌"; AlertTypes.UPDATE_AVAILABLE -> "⬆"
                AlertTypes.SOS -> "🆘"; else -> "⚠"
            }
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(
                containerColor = if (a.ack) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.secondaryContainer)) {
                Row(Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(icon, style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.deviceName, fontWeight = FontWeight.SemiBold)
                        Text(a.message, style = MaterialTheme.typography.bodyMedium)
                        Text(ago(a.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun ProfileTab(pad: PaddingValues, onSignOut: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(Prefs.adminName(ctx)) }
    var appLock by remember { mutableStateOf(Prefs.appLockEnabled(ctx)) }
    val canLock = (ctx as? MainActivity)?.canUseAppLock() ?: false
    Column(
        Modifier.fillMaxSize().padding(pad).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard("Administrator profile", Icons.Filled.Person) {
            OutlinedTextField(name, { name = it; Prefs.setAdminName(ctx, it.ifBlank { "Admin" }) },
                label = { Text("Your name (shown in SOS alerts)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Family account: ${FirebaseAuth.getInstance().currentUser?.email ?: ""}",
                style = MaterialTheme.typography.bodyMedium)
        }
        SectionCard("Security", Icons.Filled.Warning) {
            ToggleRow("Lock admin app with fingerprint / screen lock", appLock && canLock, enabled = canLock,
                hint = if (canLock) "Stops others from opening the admin controls on this phone"
                else "Set a screen lock on this phone to use this") {
                appLock = it; Prefs.setAppLockEnabled(ctx, it)
            }
            Text("Keep the family password private — anyone who has it can control the family's phones.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("Sign out") }
    }
}
