package com.kha333n.fronus.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kha333n.fronus.FronusApp
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(savedServer: String) {
    val container = (LocalContext.current.applicationContext as FronusApp).container
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(savedServer.ifEmpty { "https://" }) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = C.text, unfocusedBorderColor = C.hairline2, focusedLabelColor = C.text,
        unfocusedLabelColor = C.muted, cursorColor = C.text, focusedTextColor = C.text, unfocusedTextColor = C.text,
        focusedContainerColor = C.card, unfocusedContainerColor = C.card,
    )
    val fieldShape = RoundedCornerShape(14.dp)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Icons.sun, contentDescription = null, tint = C.sun, modifier = Modifier.padding(top = 40.dp).size(44.dp))
        ScreenTitle("Home Solar")
        Text("Sign in to your logger's server.", color = C.muted, fontSize = 14.sp)
        OutlinedTextField(
            server, { server = it.trim() }, label = { Text("Server address") }, singleLine = true, shape = fieldShape,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            username, { username = it.trim() }, label = { Text("Username") }, singleLine = true, shape = fieldShape,
            colors = fieldColors, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            password, { password = it }, label = { Text("Password") }, singleLine = true, shape = fieldShape,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorLine(error)
        PillButton(
            if (busy) "Signing in…" else "Sign in",
            onClick = {
                busy = true
                error = null
                scope.launch {
                    runCatching {
                        val token = container.api.login(server, username, password, Build.MODEL ?: "android")
                        container.signedIn(server.trimEnd('/'), token)
                    }.onFailure { error = it.message ?: "Could not sign in" }
                    busy = false
                }
            },
            enabled = !busy && server.length > 8 && username.isNotEmpty() && password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}
