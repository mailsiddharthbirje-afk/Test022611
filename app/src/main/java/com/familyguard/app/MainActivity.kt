package com.familyguard.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Role
import com.familyguard.app.parent.AdminAlertService
import com.familyguard.app.ui.DeviceHome
import com.familyguard.app.ui.FamilyGuardTheme
import com.familyguard.app.ui.RoleScreen
import com.familyguard.app.ui.SignInScreen
import com.familyguard.app.ui.admin.AdminHome
import com.google.firebase.auth.FirebaseAuth

class MainActivity : FragmentActivity() {
    /** The admin console unlocks once per app launch. */
    var adminUnlocked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FamilyGuardTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { AppRoot(this) }
            }
        }
    }

    fun canUseAppLock(): Boolean =
        BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    fun promptUnlock() {
        if (!canUseAppLock()) { adminUnlocked = true; return }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    adminUnlocked = true
                }
            })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock FamilyGuard Admin")
                .setSubtitle("Use your fingerprint, face or screen lock")
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build()
        )
    }
}

@Composable
fun AppRoot(activity: MainActivity) {
    val ctx = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    var role by remember { mutableStateOf(Prefs.role(ctx)) }
    var user by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener {
            user = it.currentUser
            Prefs.setFamilyUid(ctx, it.currentUser?.uid)
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val r = role
    val u = user
    when {
        r == null -> RoleScreen { Prefs.setRole(ctx, it); role = it }
        u == null -> SignInScreen(r) { Prefs.setRole(ctx, null); role = null }
        r == Role.PARENT -> {
            LaunchedEffect(u.uid) { AdminAlertService.start(ctx) }
            val needLock = Prefs.appLockEnabled(ctx) && activity.canUseAppLock()
            if (needLock && !activity.adminUnlocked) {
                LockScreen { activity.promptUnlock() }
            } else {
                AdminHome(u.uid, onSignOut = {
                    AdminAlertService.stop(ctx)
                    auth.signOut()
                    Prefs.setRole(ctx, null)
                    role = null
                })
            }
        }
        else -> DeviceHome(u.uid)
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Lock, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Text("FamilyGuard Admin is locked", style = MaterialTheme.typography.headlineSmall)
        Button(onClick = onUnlock) { Text("Unlock") }
    }
}
