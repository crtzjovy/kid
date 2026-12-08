package com.vyrel.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        // time-in-app: touch the session when the app goes to the background
        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) vy.store.touchSession()
        })
        setContent { Root() }
    }
}

@Composable
fun Root() {
    val store = vy.store
    // touch the usage session every minute while the app is open
    LaunchedEffect(store.currentUser?.id) {
        while (true) {
            delay(60_000)
            store.touchSession()
        }
    }
    VyrelTheme(dark = Prefs.dark) {
        Surface(Modifier.fillMaxSize(), color = Theme.bg, contentColor = Theme.text) {
            when {
                store.currentUser == null -> LoginScreen()
                store.showWelcome -> WelcomeScreen()
                else -> MainTabs()
            }
        }
    }
}

// ---------- login ----------
@Composable
fun LoginScreen() {
    val store = vy.store
    var creating by remember { mutableStateOf(store.userCount == 0) }
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var password2 by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var attempts by remember { mutableIntStateOf(0) }
    var lockedUntil by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val lockSeconds = maxOf(0L, (lockedUntil - now + 999) / 1000)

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
                lockedUntil = System.currentTimeMillis() + 30_000
                now = System.currentTimeMillis()
            } else message = "Wrong username or password."
        }
    }

    @Composable
    fun field(title: String, value: String, onChange: (String) -> Unit, secure: Boolean, words: Boolean) {
        OutlinedTextField(
            value = value, onValueChange = onChange, singleLine = true, label = { Text(title) },
            visualTransformation = if (secure) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                capitalization = if (words) KeyboardCapitalization.Words else KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = if (secure) KeyboardType.Password else KeyboardType.Text
            ),
            shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
        )
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))
        BrandMark(52.dp)
        Text(if (creating) "Create your account" else "Sign in to Vyrel", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 12.dp))
        if (creating && store.userCount == 0) {
            MutedText("The first account created becomes the admin: it can add songs to the library.", Modifier.padding(bottom = 10.dp), align = TextAlign.Center)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (creating) field("Full name", fullName, { fullName = it }, false, true)
            field("Username", username, { username = it }, false, false)
            field("Password", password, { password = it }, !showPassword, false)
            if (creating) field("Repeat password", password2, { password2 = it }, !showPassword, false)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Show password", Modifier.weight(1f))
                Switch(checked = showPassword, onCheckedChange = { showPassword = it }, colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent))
            }
        }
        Spacer(Modifier.height(10.dp))
        if (lockSeconds > 0) Text("Too many wrong tries. Wait $lockSeconds s.", color = Theme.accent, fontSize = 14.sp)
        else if (message.isNotEmpty()) Text(message, color = Theme.accent, fontSize = 14.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
        PillButton(if (creating) "Create account" else "Sign in", Modifier.fillMaxWidth(), enabled = lockSeconds == 0L) { go() }
        TextButton(onClick = { creating = !creating; message = "" }, modifier = Modifier.padding(top = 6.dp)) {
            Text(if (creating) "I already have an account" else "Create a new account", color = Theme.accent, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(40.dp))
    }
}

// ---------- welcome ----------
@Composable
fun WelcomeScreen() {
    val store = vy.store
    var progress by remember { mutableFloatStateOf(0f) }
    var done by remember { mutableStateOf(false) }
    val steps = listOf("Signing you in", "Loading your library", "Syncing playlists", "Starting the player")
    val stepAt = listOf(0f, 0.25f, 0.55f, 0.85f)

    fun finish() { if (!done) { done = true; store.showWelcome = false } }

    LaunchedEffect(Unit) {
        val loadSeconds = 8f
        var hold = 0f
        while (!done) {
            delay(50)
            if (progress < 1f) progress = minOf(1f, progress + 0.05f / loadSeconds)
            else { hold += 0.05f; if (hold >= 0.5f) finish() }
        }
    }

    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = if (h < 12) "Good morning" else if (h < 18) "Good afternoon" else "Good evening"
    val n = store.currentUser?.fullName?.trim() ?: ""
    val firstName = if (n.isNotEmpty()) n.split(" ").first() else store.currentUser?.username ?: ""
    var stepText = steps[0]
    for (i in steps.indices) if (progress >= stepAt[i]) stepText = steps[i]
    val last = store.previousLogin
    val lastText = if (last == null) "This is your first sign-in. Welcome!"
    else "Last sign-in: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last))

    Column(
        Modifier.fillMaxSize().systemBarsPadding()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() }
            .padding(horizontal = 26.dp, vertical = 20.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BrandMark(30.dp)
            Spacer(Modifier.weight(1f))
            MutedText(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date()))
        }
        Spacer(Modifier.weight(1f))
        Text(greeting, fontSize = 20.sp, color = Theme.muted)
        Text(firstName, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        MutedText(lastText, Modifier.padding(top = 4.dp), 14)
        Row(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((v, l) in listOf("${store.data.tracks.size}" to "songs", "${store.artists().size}" to "artists", "${store.playlists().size}" to "playlists")) {
                Column(Modifier.weight(1f).clip12().background(Theme.raised).padding(14.dp)) {
                    Text(v, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    MutedText(l, size = 12)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 44) {
                val bh = 8 + 34 * abs(sin(i * 0.55)) * (0.55 + 0.45 * abs(cos(i * 0.21)))
                Box(Modifier.weight(1f).height(bh.dp).clip(CircleShape).background(if (i / 44f < progress) Theme.accent else Theme.raised))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            MutedText("$stepText...", Modifier.weight(1f), 14)
            Text("${(progress * 100).toInt()}%", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(progress = { progress }, color = Theme.accent, trackColor = Theme.raised, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        MutedText("Tap anywhere to skip", Modifier.fillMaxWidth().padding(top = 14.dp), 12, align = TextAlign.Center)
    }
}

private fun Modifier.clip12(): Modifier = this.then(Modifier.clip(RoundedCornerShape(12.dp)))

// ---------- tabs ----------
@Composable
fun MainTabs() {
    val player = vy.player
    val tab = Nav.tab
    val stack = Nav.stacks[tab]
    BackHandler(enabled = stack.isNotEmpty()) { Nav.pop() }

    Scaffold(
        containerColor = Theme.bg,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Column {
                MiniPlayerBar()
                NavigationBar(containerColor = Theme.panel) {
                    val items = listOf(
                        "Library" to Icons.Filled.LibraryMusic, "Trending" to Icons.Filled.Whatshot, "Explore" to Icons.Filled.Search,
                        "Listen" to Icons.Filled.Mic, "Profile" to Icons.Filled.AccountCircle
                    )
                    items.forEachIndexed { i, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { if (tab == i) Nav.stacks[i].clear() else Nav.tab = i },
                            icon = { Icon(icon, label) },
                            label = { Text(label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Theme.accent, selectedTextColor = Theme.accent,
                                indicatorColor = Theme.raised, unselectedIconColor = Theme.muted, unselectedTextColor = Theme.muted
                            )
                        )
                    }
                }
            }
        }
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(bottom = inner.calculateBottomPadding())) {
            val top = stack.lastOrNull()
            if (top != null) {
                when (top) {
                    is SongListS -> SongListScreen(top.kind, top.title)
                    ArtistListS -> ArtistListScreen()
                    is ArtistDetailS -> ArtistDetailScreen(top.name)
                    GenreListS -> GenreListScreen()
                    DownloadsS -> DownloadsScreen()
                    ShareS -> ShareScreen()
                    is OnlineSearchS -> OnlineSearchScreen(top.query)
                    FreeMusicS -> FreeMusicScreen()
                }
            } else {
                when (tab) {
                    0 -> LibraryHomeScreen()
                    1 -> TrendingScreen()
                    2 -> ExploreScreen()
                    3 -> ListenScreen()
                    else -> ProfileScreen()
                }
            }
        }
    }
    NowPlayingDialog()
}
