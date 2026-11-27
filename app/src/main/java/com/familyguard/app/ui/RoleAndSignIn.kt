package com.familyguard.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.familyguard.app.data.Role
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun RoleScreen(onPick: (Role) -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(32.dp))
        Text("FamilyGuard", style = MaterialTheme.typography.headlineLarge)
        Text("How will this phone be used?")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Parent / manager phone", style = MaterialTheme.typography.titleMedium)
                Text("Control and locate family devices from this phone.")
                Button(onClick = { onPick(Role.PARENT) }) { Text("Use as parent") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Family member's device", style = MaterialTheme.typography.titleMedium)
                Text("This phone will be managed. Set it up while you have it in hand (see README).")
                OutlinedButton(onClick = { onPick(Role.DEVICE) }) { Text("Use as managed device") }
            }
        }
    }
}

@Composable
fun SignInScreen(role: Role, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val auth = FirebaseAuth.getInstance()

    fun submit(block: suspend () -> Unit) {
        busy = true; error = null
        scope.launch {
            try { block() } catch (e: Exception) { error = e.message } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(32.dp))
        Text(
            if (role == Role.PARENT) "Parent sign-in" else "Sign in with the family account",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            if (role == Role.PARENT) "Create the family account once, then use it on every managed device."
            else "Use the same email and password the parent created."
        )
        OutlinedTextField(
            value = email, onValueChange = { email = it.trim() }, label = { Text("Email") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it }, label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = !busy && email.isNotEmpty() && password.length >= 6,
            onClick = { submit { auth.signInWithEmailAndPassword(email, password).await() } },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Sign in") }
        if (role == Role.PARENT) {
            OutlinedButton(
                enabled = !busy && email.isNotEmpty() && password.length >= 6,
                onClick = { submit { auth.createUserWithEmailAndPassword(email, password).await() } },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Create family account") }
        }
        TextButton(onClick = onBack) { Text("Back") }
    }
}
