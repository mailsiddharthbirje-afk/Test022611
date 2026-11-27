package com.familyguard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.familyguard.app.data.Prefs
import com.familyguard.app.data.Role
import com.familyguard.app.ui.DeviceHome
import com.familyguard.app.ui.ParentHome
import com.familyguard.app.ui.RoleScreen
import com.familyguard.app.ui.SignInScreen
import com.google.firebase.auth.FirebaseAuth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface { AppRoot() }
            }
        }
    }
}

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    val auth = remember { FirebaseAuth.getInstance() }
    var role by remember { mutableStateOf(Prefs.role(ctx)) }
    var user by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val currentRole = role
    val currentUser = user
    when {
        currentRole == null -> RoleScreen { Prefs.setRole(ctx, it); role = it }
        currentUser == null -> SignInScreen(currentRole) { Prefs.setRole(ctx, null); role = null }
        currentRole == Role.PARENT -> ParentHome(currentUser.uid) {
            auth.signOut()
        }
        else -> DeviceHome(currentUser.uid)
    }
}
