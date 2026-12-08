package com.vyrel.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// ---------- Listen (song recognition) ----------
@Composable
fun ListenView() {
    val store = vy.store
    val listen = vy.listen
    val player = vy.player
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var tokenSaved by remember { mutableStateOf(SongRecognizer.token.isNotEmpty()) }
    var previewMessage by remember { mutableStateOf("") }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listen.start() else listen.message = "Allow the microphone for Vyrel in Settings > Apps > Vyrel > Permissions to identify songs."
    }

    val statusLine = when (listen.phase) {
        ListenManager.Phase.IDLE -> "Tap the button and hold the phone near the music.\nVyrel listens for ${Listen.SECONDS.toInt()} seconds."
        ListenManager.Phase.RECORDING -> "Listening... ${maxOf(0, (Listen.SECONDS - listen.elapsed).toInt())} s"
        ListenManager.Phase.IDENTIFYING -> "Identifying the song..."
    }
    val clips = store.clips()

    Page("Listen") {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { 1f }, modifier = Modifier.size(150.dp), strokeWidth = 8.dp,
                            color = Theme.raised, trackColor = Theme.raised
                        )
                        CircularProgressIndicator(
                            progress = { if (listen.phase == ListenManager.Phase.RECORDING) (listen.elapsed / Listen.SECONDS).toFloat().coerceIn(0f, 1f) else 0f },
                            modifier = Modifier.size(150.dp), strokeWidth = 8.dp, color = Theme.accent, trackColor = Color.Transparent
                        )
                        Box(
                            Modifier.size(116.dp).clip(CircleShape).background(Theme.accent).clickable(enabled = listen.phase != ListenManager.Phase.IDENTIFYING) {
                                if (listen.phase == ListenManager.Phase.IDLE) micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                else if (listen.phase == ListenManager.Phase.RECORDING) listen.cancel()
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            if (listen.phase == ListenManager.Phase.IDENTIFYING) {
                                CircularProgressIndicator(Modifier.size(34.dp), color = Color.White, strokeWidth = 3.dp)
                            } else {
                                Icon(
                                    if (listen.phase == ListenManager.Phase.RECORDING) Icons.Filled.Stop else Icons.Filled.Mic, null,
                                    tint = Color.White, modifier = Modifier.size(44.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    MutedText(statusLine, Modifier.padding(horizontal = 24.dp), size = 14, align = TextAlign.Center)
                    if (listen.message.isNotEmpty() && listen.phase == ListenManager.Phase.IDLE) {
                        Text(listen.message, color = Theme.accent, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                    }
                }
            }

            val last = listen.last
            if (last != null && last.status == "found") {
                item { SectionLabel("Found") }
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(last.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        MutedText(last.artist, size = 16)
                        if (last.album.isNotEmpty()) MutedText(last.album)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            PillButton("Preview", icon = Icons.Filled.PlayArrow) {
                                scope.launch {
                                    previewMessage = ""
                                    val p = TrendingData.findPreview(last.artist, last.title)
                                    if (p.isEmpty()) previewMessage = "No preview found." else player.playPreview(last.title, last.artist, p)
                                }
                            }
                            PillButton("Find free", filled = false, icon = Icons.Filled.Search) {
                                Nav.push(OnlineSearchS(last.artist + " " + last.title))
                            }
                            if (last.link.isNotEmpty()) {
                                IconButton(onClick = { openLink(ctx, last.link) }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open") }
                            }
                        }
                        if (previewMessage.isNotEmpty()) MutedText(previewMessage, Modifier.padding(top = 6.dp))
                    }
                }
            } else if (last != null && last.status == "nomatch") {
                item { MutedText("No match found. Move closer to the sound and try again.", Modifier.padding(16.dp), size = 15) }
            }

            item { SectionLabel("AudD token") }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    if (!tokenSaved || showToken) {
                        OutlinedTextField(
                            value = token, onValueChange = { token = it }, singleLine = true,
                            placeholder = { Text("Paste your AudD token") },
                            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                enabled = token.trim().isNotEmpty(),
                                onClick = {
                                    SongRecognizer.saveToken(token)
                                    token = ""
                                    showToken = false
                                    tokenSaved = true
                                    listen.tokenChanged()
                                }
                            ) { Text("Save token") }
                            TextButton(onClick = { openLink(ctx, "https://dashboard.audd.io") }) { Text("Get a free token") }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = Color(0xFF34C759))
                            Spacer(Modifier.width(8.dp))
                            Text("Token saved", color = Color(0xFF34C759), modifier = Modifier.weight(1f))
                            TextButton(onClick = { showToken = true }) { Text("Change") }
                        }
                    }
                }
            }

            item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("HISTORY", color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (store.pendingClipCount() > 0) Text("${store.pendingClipCount()} waiting", color = Theme.accent, fontSize = 12.sp)
                }
            }
            if (clips.isEmpty()) item { MutedText("Songs you identify appear here.", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), size = 15) }
            items(clips, key = { it.id }) { c ->
                val name = if (c.status == "found") c.title else when (c.status) {
                    "pending" -> "Waiting for internet"
                    "config" -> "Waiting for the token"
                    "nomatch" -> "No match"
                    else -> "Could not identify"
                }
                val sub = if (c.status == "found") c.artist else c.message.ifEmpty { formatDateTime(c.created) }
                val icon = when (c.status) {
                    "found" -> Icons.Filled.MusicNote
                    "pending", "config" -> Icons.Filled.Schedule
                    else -> Icons.Filled.QuestionMark
                }
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = c.status == "found") { listen.last = c }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverView(if (c.title.isEmpty()) "clip" else c.title, 42.dp, icon = icon)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MutedText(sub, size = 12, maxLines = 2)
                    }
                    IconButton(onClick = { store.removeClip(c.id) }) { Icon(Icons.Filled.Delete, "Delete", tint = Theme.muted) }
                }
            }
            if (clips.isNotEmpty()) {
                item { TextButton(onClick = { store.clearFinishedClips() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Clear finished") } }
            }
        }
    }
}

// ---------- Profile ----------
@Composable
fun ProfileView() {
    val store = vy.store
    val player = vy.player
    val lyricsAuto = vy.lyricsAuto
    var confirmSignOut by remember { mutableStateOf(false) }
    val stats = store.userStats()
    val usage = store.usageMinutes(7)
    val user = store.currentUser
    val fullName = user?.fullName?.trim() ?: ""

    Page("Profile") {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(Theme.accent), contentAlignment = Alignment.Center) {
                    Text((user?.username?.take(1) ?: "?").uppercase(), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(if (fullName.isEmpty()) user?.username ?: "" else fullName, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    MutedText("@${user?.username ?: ""}  ${if (store.isAdmin) "Admin" else "Listener"}")
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                for ((v, l) in listOf("${stats.songs}" to "songs", "${stats.playlists}" to "playlists", "${stats.favorites}" to "favorites")) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(v, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        MutedText(l, size = 12)
                    }
                }
            }

            Text("TIME IN VYREL (LAST 7 DAYS)", color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            val maxV = maxOf(usage.maxOrNull() ?: 1, 1)
            Row(Modifier.fillMaxWidth().height(120.dp).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                for (i in usage.indices) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        MutedText("${usage[i]}", size = 10)
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier.fillMaxWidth(0.5f).height(maxOf(4f, usage[i].toFloat() / maxV * 70f).dp).clip(CircleShape)
                                .background(if (i == usage.size - 1) Theme.accent else Theme.raised)
                        )
                        Spacer(Modifier.height(4.dp))
                        val day = java.time.LocalDate.now().minusDays((usage.size - 1 - i).toLong())
                        MutedText(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), size = 10)
                    }
                }
            }
            MutedText("Total: ${store.usageTotalMinutes()} minutes (numbers above are minutes per day)", Modifier.padding(top = 8.dp))

            Text("SETTINGS", color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 22.dp, bottom = 6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Dark mode", fontSize = 16.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = Prefs.dark, onCheckedChange = { Prefs.setDark(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent, checkedThumbColor = Color.White)
                )
            }
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !lyricsAuto.running) { lyricsAuto.run(store) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.FormatQuote, null, tint = Theme.accent)
                Spacer(Modifier.width(12.dp))
                Text(
                    if (lyricsAuto.running) "Finding lyrics ${lyricsAuto.done}/${lyricsAuto.total}..." else "Find lyrics for all songs",
                    fontSize = 16.sp
                )
            }
            if (lyricsAuto.running) {
                TextButton(onClick = { lyricsAuto.cancel() }) { Text("Stop", color = Theme.accent) }
            } else if (lyricsAuto.total > 0) {
                MutedText("Last run: lyrics found for ${lyricsAuto.found} of ${lyricsAuto.total} songs.")
            }

            if (store.isAdmin) {
                Text("ADMIN", color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 22.dp, bottom = 6.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { Nav.push(DuplicatesS) }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.ContentCopy, null, tint = Theme.accent)
                    Spacer(Modifier.width(12.dp))
                    Text("Find and merge duplicate songs", fontSize = 16.sp)
                }
                MutedText("${store.userCount} account${if (store.userCount == 1) "" else "s"} on this phone")
                MutedText(
                    "Tip: copy songs into the Vyrel Library folder (${store.libraryDir.absolutePath}) then use + > Scan in Library.",
                    Modifier.padding(top = 4.dp)
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 24.dp).clickable { confirmSignOut = true }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, null, tint = Theme.accent)
                Spacer(Modifier.width(12.dp))
                Text("Sign out", fontSize = 16.sp, color = Theme.accent)
            }
        }
    }
    if (confirmSignOut) {
        ConfirmDialog("Sign out of Vyrel?", "Sign out", { confirmSignOut = false }) {
            confirmSignOut = false
            player.stop()
            store.signOut()
            Nav.reset()
        }
    }
}

@Composable
fun DuplicatesView() {
    val store = vy.store
    val player = vy.player
    var groups by remember { mutableStateOf(store.duplicateGroups()) }
    var result by remember { mutableStateOf("") }
    Page("Duplicates", onBack = { Nav.pop() }) {
        LazyColumn(Modifier.fillMaxSize()) {
            if (groups.isEmpty()) {
                item { MutedText(result.ifEmpty { "No duplicate songs found." }, Modifier.padding(16.dp), size = 15) }
            }
            items(groups.indices.toList()) { gi ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    for (t in groups[gi]) {
                        Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        MutedText("${t.artist}  ${TextTools.mmss(t.durationSec.toDouble())}  played ${t.playCount}x  ${if (t.fileName.isEmpty()) "On phone" else "file"}", size = 12)
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
            if (groups.isNotEmpty()) {
                item {
                    Column(Modifier.padding(16.dp)) {
                        PillButton("Merge all (keeps one song per group)", Modifier.fillMaxWidth()) {
                            for (g in groups) for (t in g) player.forget(t.id)
                            val n = store.mergeDuplicates(groups)
                            result = "$n duplicate song${if (n == 1) "" else "s"} removed."
                            groups = store.duplicateGroups()
                        }
                        MutedText("Favorites, playlists and play counts are moved to the song that is kept.", Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
}

// ---------- Share ----------
@Composable
fun ShareView() {
    val store = vy.store
    val ctx = LocalContext.current
    val view = LocalView.current
    val server = remember { ShareServer(store) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var receive by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }

    DisposableEffect(Unit) { onDispose { server.stop() } }
    DisposableEffect(server.running) {
        view.keepScreenOn = server.running
        onDispose { view.keepScreenOn = false }
    }

    Page("Share", onBack = { Nav.pop() }) {
        if (server.running) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Sharing is on", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                val bmp = remember(server.address) { LocalNet.qr(server.address)?.asImageBitmap() }
                if (bmp != null) {
                    Image(bmp, null, Modifier.size(240.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(10.dp))
                }
                MutedText("Scan this with the other phone's camera", Modifier.padding(top = 8.dp))
                Text(server.address, fontFamily = FontFamily.Monospace, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 10.dp))
                OutlinedButton(onClick = { shareText(ctx, server.address) }) {
                    Icon(Icons.Filled.Share, null, tint = Theme.accent)
                    Spacer(Modifier.width(8.dp))
                    Text("Send the link", color = Theme.accent)
                }
                MutedText("Keep this screen open while songs move. If the page will not open, turn off mobile data on the other phone and try again.", Modifier.padding(vertical = 10.dp), align = TextAlign.Center)
                Column(Modifier.fillMaxWidth()) {
                    Text("PROGRESS", color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${server.sentCount} song${if (server.sentCount == 1) "" else "s"} sent", modifier = Modifier.padding(vertical = 4.dp))
                    if (server.noFileCount > 0) {
                        MutedText("${server.noFileCount} song${if (server.noFileCount == 1) "" else "s"} stored on the phone (not copied into Vyrel) cannot be shared.")
                    }
                    for (n in server.received) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                            Icon(Icons.Filled.CheckCircle, null, tint = Color(0xFF34C759), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(n, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (server.receivedSkipped > 0) {
                        MutedText("${server.receivedSkipped} received song${if (server.receivedSkipped == 1) " was" else "s were"} already in your library.")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = { server.stop() }, colors = ButtonDefaults.buttonColors(containerColor = Theme.raised, contentColor = Theme.accent)) {
                    Icon(Icons.Filled.Stop, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Stop sharing")
                }
            }
        } else {
            val list = store.tracks(LibKind.All, search).filter { it.fileName.isNotEmpty() }
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        if (store.isAdmin) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Let the other phone send songs to me", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = receive, onCheckedChange = { receive = it },
                                    colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent, checkedThumbColor = Color.White)
                                )
                            }
                        }
                        PillButton(
                            "Start sharing", Modifier.fillMaxWidth().padding(vertical = 8.dp), icon = Icons.Filled.Wifi,
                            enabled = !(selected.isEmpty() && !(receive && store.isAdmin))
                        ) {
                            val chosen = store.tracks(LibKind.All).filter { it.id in selected }
                            server.start(chosen, receive)
                        }
                        if (server.error.isNotEmpty()) Text(server.error, color = Theme.accent, fontSize = 13.sp)
                        MutedText(
                            "Works with Android phones and iPhones. The other phone does not need Vyrel: it just opens a link in its browser. Both phones must be on the same Wi-Fi, or one phone can turn on its hotspot and the other joins it.",
                            Modifier.padding(vertical = 6.dp)
                        )
                    }
                }
                item { SearchField(search, { search = it }, "Search your songs") }
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        MutedText("${selected.size} selected", Modifier.weight(1f))
                        TextButton(onClick = { selected = list.map { it.id }.toSet() }) { Text("Select all") }
                        TextButton(onClick = { selected = emptySet() }) { Text("Clear") }
                    }
                }
                items(list, key = { it.id }) { t ->
                    val on = t.id in selected
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = if (on) selected - t.id else selected + t.id }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null, tint = if (on) Theme.accent else Theme.muted)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            MutedText(store.displayArtist(t), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
