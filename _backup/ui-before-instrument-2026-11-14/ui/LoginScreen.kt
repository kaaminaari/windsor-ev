package com.anandu.windsor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LoginScreen(vm: AppViewModel) {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    val busy by vm.signingIn.collectAsState()
    val error by vm.signInError.collectAsState()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CarStage(null, charging = false)
        Text("Windsor EV", fontFamily = Fonts.display, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, color = Palette.text, letterSpacing = (-0.6).sp)
        Muted("Sign in with the same mobile number and password you use in the MG iSMART app.")
        Gap(4.dp)
        OutlinedTextField(
            value = phone, onValueChange = { phone = it.filter(Char::isDigit).take(10) },
            label = { Text("Mobile number") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it },
            label = { Text("MG iSMART password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(4) },
            label = { Text("4-digit app PIN (optional)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            supportingText = { Text("Only needed for Lock, AC and other remote buttons. You can add it later.") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (error != null) Text(error!!, color = Palette.red, fontSize = 14.sp)
        Button(
            onClick = { vm.signIn(phone, password, pin) },
            enabled = !busy && phone.length == 10 && password.length >= 6 && (pin.isEmpty() || pin.length == 4),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text("Connect my car")
        }
        SectionCard("Before you start") {
            Muted(
                "• Turn off two-step login (multi-factor) in the MG iSMART app, or sign-in will fail.\n" +
                    "• MG allows only a few logins a day. This app logs in once and reuses the session.\n" +
                    "• Your password stays on this phone, encrypted, and is only sent to MG's own servers.\n" +
                    "• This is an unofficial app, not made or supported by MG.",
            )
        }
    }
}
