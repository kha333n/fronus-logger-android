package com.kha333n.fronus.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.foundation.layout.size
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
        focusedBorderColor = C.solar, unfocusedBorderColor = C.edge, focusedLabelColor = C.solar,
        unfocusedLabelColor = C.muted, cursorColor = C.solar, focusedTextColor = C.text, unfocusedTextColor = C.text,
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Icons.sun, contentDescription = null, tint = C.solar, modifier = Modifier.padding(top = 48.dp).size(48.dp))
        ScreenTitle("Fronus Solar")
        Text("Sign in to your logger's server.", color = C.muted, fontSize = 14.sp)
        OutlinedTextField(
            server, { server = it.trim() }, label = { Text("Server address") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            username, { username = it.trim() }, label = { Text("Username") }, singleLine = true,
            colors = fieldColors, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            password, { password = it }, label = { Text("Password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), colors = fieldColors,
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorLine(error)
        Button(
            onClick = {
                busy = true
                error = null
                scope.launch {
                    runCatching {
                        val token = container.api.login(server, username, password, Build.MODEL ?: "android")
                        container.forgetDevice()
                        container.prefs.saveLogin(server.trimEnd('/'), token)
                    }.onFailure { error = it.message ?: "Could not sign in" }
                    busy = false
                }
            },
            enabled = !busy && server.length > 8 && username.isNotEmpty() && password.isNotEmpty(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = C.solar),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(if (busy) "Signing in…" else "Sign in", fontSize = 15.sp) }
    }
}
