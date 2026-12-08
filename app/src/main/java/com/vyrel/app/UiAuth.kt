package com.vyrel.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
private fun AuthField(label: String, value: String, onChange: (String) -> Unit, secure: Boolean, words: Boolean) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, label = { Text(label) },
        visualTransformation = if (secure) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            capitalization = if (words) KeyboardCapitalization.Words else KeyboardCapitalization.None,
            keyboardType = if (secure) KeyboardType.Password else KeyboardType.Text
        ),
        shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun LoginView() {
    val store = vy.store
    var creating by remember { mutableStateOf(store.userCount == 0) }
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var password2 by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var attempts by remember { mutableStateOf(0) }
    var lockedUntil by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(lockedUntil) {
        while (lockedUntil > System.currentTimeMillis()) {
            now = System.currentTimeMillis()
            delay(500)
        }
        now = System.currentTimeMillis()
    }
    val lockSeconds = if (lockedUntil > now) Math.ceil((lockedUntil - now) / 1000.0).toInt() else 0

    fun go() {
        message = ""
        if (creating) {
            if (username.trim().isEmpty() || password.isEmpty()) { message = "Type a username and a password."; return }
            if (password != password2) { message = "The two passwords are not the same."; return }
            val err = store.register(username, fullName, password)
            if (err.isNotEmpty()) { message = err; return }
            store.signIn(username, password)
        } else {
            if (store.signIn(username, password)) return
            attempts += 1
            if (attempts >= 3) {
                attempts = 0
                lockedUntil = System.currentTimeMillis() + 30000
                now = System.currentTimeMillis()
                message = ""
            } else {
                message = "Wrong username or password."
            }
        }
    }

    Column(
        Modifier.fillMaxSize().background(Theme.bg).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(30.dp))
        BrandMark(52.dp)
        Text(if (creating) "Create your account" else "Sign in to Vyrel", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        if (creating && store.userCount == 0) {
            MutedText("The first account created becomes the admin: it can add songs to the library.", align = TextAlign.Center)
        }
        if (creating) AuthField("Full name", fullName, { fullName = it }, false, true)
        AuthField("Username", username, { username = it }, false, false)
        AuthField("Password", password, { password = it }, !showPassword, false)
        if (creating) AuthField("Repeat password", password2, { password2 = it }, !showPassword, false)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Show password", fontSize = 15.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = showPassword, onCheckedChange = { showPassword = it },
                colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent, checkedThumbColor = Color.White)
            )
        }
        if (lockSeconds > 0) {
            Text("Too many wrong tries. Wait $lockSeconds s.", color = Theme.accent, fontSize = 14.sp)
        } else if (message.isNotEmpty()) {
            Text(message, color = Theme.accent, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
        PillButton(if (creating) "Create account" else "Sign in", Modifier.fillMaxWidth(), enabled = lockSeconds == 0) { go() }
        TextButton(onClick = { creating = !creating; message = "" }) {
            Text(if (creating) "I already have an account" else "Create a new account", color = Theme.accent, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun WelcomeView() {
    val store = vy.store
    var progress by remember { mutableDoubleStateOf(0.0) }
    val steps = listOf("Signing you in", "Loading your library", "Syncing playlists", "Starting the player")
    val stepAt = listOf(0.0, 0.25, 0.55, 0.85)
    val loadSeconds = 8.0

    LaunchedEffect(Unit) {
        while (progress < 1.0) {
            delay(50)
            progress = minOf(1.0, progress + 0.05 / loadSeconds)
        }
        delay(500)
        store.showWelcome = false
    }

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = if (hour < 12) "Good morning" else if (hour < 18) "Good afternoon" else "Good evening"
    val full = store.currentUser?.fullName?.trim() ?: ""
    val firstName = if (full.isNotEmpty()) full.split(" ").first() else store.currentUser?.username ?: ""
    val prev = store.previousLogin
    val lastLogin = if (prev == null) "This is your first sign-in. Welcome!" else "Last sign-in: " + formatDateTime(prev)
    var stepText = steps[0]
    for (i in steps.indices) if (progress >= stepAt[i]) stepText = steps[i]

    Column(
        Modifier.fillMaxSize().background(Theme.bg).systemBarsPadding().clickable { store.showWelcome = false }.padding(horizontal = 26.dp, vertical = 20.dp)
    ) {
        BrandMark(30.dp)
        Spacer(Modifier.weight(1f))
        MutedText(greeting, size = 20)
        Text(firstName, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MutedText(lastLogin, Modifier.padding(top = 4.dp), size = 14)
        Row(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val stats = listOf("${store.data.tracks.size}" to "songs", "${store.artists().size}" to "artists", "${store.playlists().size}" to "playlists")
            for ((v, l) in stats) {
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Theme.raised).padding(14.dp)) {
                    Text(v, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    MutedText(l, size = 12)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 44) {
                val h = 8 + 34 * abs(sin(i * 0.55)) * (0.55 + 0.45 * abs(cos(i * 0.21)))
                Box(
                    Modifier.width(4.dp).height(h.dp).clip(CircleShape)
                        .background(if (i / 44.0 < progress) Theme.accent else Theme.raised)
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            MutedText("$stepText...", Modifier.weight(1f), size = 14)
            Text("${(progress * 100).toInt()}%", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(progress = { progress.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = Theme.accent, trackColor = Theme.raised)
        MutedText("Tap anywhere to skip", Modifier.fillMaxWidth().padding(top = 14.dp), size = 12, align = TextAlign.Center)
    }
}
