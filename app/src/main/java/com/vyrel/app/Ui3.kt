package com.vyrel.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- Explore ----------
@Composable
fun ExploreScreen() {
    var query by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf(Prefs.loadRecent()) }
    fun go(q: String) { if (q.trim().isNotEmpty()) Nav.push(OnlineSearchS(q.trim())) }
    LaunchedEffect(Nav.stacks[2].size) { recent = Prefs.loadRecent() }

    Page("Explore") {
        SearchField(query, { query = it }, "Search free music", onSearch = { go(query) })
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.fillMaxWidth().clickable { Nav.push(FreeMusicS) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView("free", 44.dp, icon = Icons.Filled.CardGiftcard)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Free music by style", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        MutedText("Creative Commons and public-domain songs", size = 12)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { Nav.push(DownloadsS) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView("dl", 44.dp, icon = Icons.Filled.Download)
                    Spacer(Modifier.width(12.dp))
                    Text("Downloads", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (recent.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("RECENT SEARCHES", color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { Prefs.clearRecent(); recent = emptyList() }) { Text("Clear") }
                    }
                }
                items(recent, key = { it }) { r ->
                    Row(Modifier.fillMaxWidth().clickable { go(r) }.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.History, null, tint = Theme.muted)
                        Spacer(Modifier.width(12.dp))
                        Text(r, Modifier.weight(1f))
                        IconButton(onClick = { Prefs.removeRecent(r); recent = Prefs.loadRecent() }) { Icon(Icons.Filled.Close, "Remove", tint = Theme.muted) }
                    }
                }
            }
            item {
                MutedText(
                    "Search finds free, legal music (Internet Archive). Commercial songs are not downloaded - use Trending to hear previews.",
                    Modifier.padding(16.dp)
                )
            }
        }
    }
}

@Composable
fun OnlineSearchScreen(initialQuery: String) {
    val store = vy.store
    var query by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<OnlineItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun run() {
        val q = query.trim()
        if (q.isEmpty()) return
        Prefs.saveRecent(q)
        loading = true; error = ""; searched = true
        scope.launch {
            try { results = OnlineMusic.search(q) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                results = emptyList(); error = Net.friendlyError(e)
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { if (initialQuery.isNotEmpty()) run() }

    Page("Search", onBack = { Nav.pop() }) {
        SearchField(query, { query = it }, "Artist or song", onSearch = { run() })
        LazyColumn(Modifier.fillMaxSize()) {
            if (loading) item { Loading("Searching...") }
            if (error.isNotEmpty()) item { Text(error, color = Theme.accent, modifier = Modifier.padding(16.dp)) }
            if (searched && !loading && results.isEmpty() && error.isEmpty()) {
                item { MutedText("Nothing free was found for \"$query\". Try fewer words or another spelling.", Modifier.padding(16.dp), 15) }
            }
            if (!store.isAdmin && results.isNotEmpty()) item { MutedText("Only the admin account can download music into the library.", Modifier.padding(16.dp)) }
            items(results, key = { it.id }) { r ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView(r.creator + r.title, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title.ifEmpty { r.id }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        MutedText("${r.creator}  ${r.license}", size = 12)
                    }
                    if (store.isAdmin) IconButton(onClick = { vy.downloads.enqueueItem(r) }) {
                        Icon(Icons.Filled.Download, "Download", tint = Theme.accent, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun FreeMusicScreen() {
    val store = vy.store
    var index by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<FreeEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(index) {
        loading = true; error = ""; entries = emptyList()
        try { entries = FreeMusicData.load(index) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = Net.friendlyError(e) }
        loading = false
    }

    Page("Free music", onBack = { Nav.pop() }) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(FreeMusicData.genres) { i, g ->
                Box(
                    Modifier.clip(CircleShape).background(if (i == index) Theme.accent else Theme.raised).clickable { index = i }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) { Text(g.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (i == index) Color.White else Theme.text) }
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (loading) item { Loading("Loading...") }
            if (error.isNotEmpty()) item { Text(error, color = Theme.accent, modifier = Modifier.padding(16.dp)) }
            if (!store.isAdmin) item { MutedText("Only the admin account can download music into the library.", Modifier.padding(16.dp)) }
            items(entries, key = { it.key }) { e ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView(e.artist + e.title, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        MutedText("${e.artist}  ${e.license}", size = 12)
                        MutedText(e.source, size = 11)
                    }
                    if (e.url.isNotEmpty()) IconButton(onClick = { vy.player.playPreview(e.title, e.artist, e.url, 0) }) {
                        Icon(Icons.Filled.PlayCircleOutline, "Play", tint = Theme.muted, modifier = Modifier.size(28.dp))
                    }
                    if (store.isAdmin) IconButton(onClick = {
                        if (e.item != null) vy.downloads.enqueueItem(e.item)
                        else if (e.url.isNotEmpty()) vy.downloads.enqueueFile(e.title, e.artist, e.url)
                    }) { Icon(Icons.Filled.Download, "Download", tint = Theme.accent, modifier = Modifier.size(28.dp)) }
                }
            }
        }
    }
}

// ---------- Trending ----------
@Composable
fun TrendingScreen() {
    val store = vy.store
    val player = vy.player
    val country = Prefs.country
    var songs by remember { mutableStateOf<List<TrendSong>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var rowMessage by remember { mutableStateOf("") }
    var picks by remember { mutableStateOf<List<FreePick>>(emptyList()) }
    var picksNote by remember { mutableStateOf("") }
    var picksLoading by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val countryName = TrendingData.countries.firstOrNull { it.first == country }?.second ?: "Worldwide"

    LaunchedEffect(country, reload) {
        loading = true; error = ""
        try {
            val r = TrendingData.chartFor(country)
            songs = r.first; note = r.second
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { error = Net.friendlyError(e) }
        loading = false
    }
    LaunchedEffect(reload) {
        picksLoading = true
        val r = TrendingData.freePicks(store.genres().map { it.name }, store.artists().map { it.name })
        picks = r.first; picksNote = r.second
        picksLoading = false
    }

    Page("Trending", actions = {
        IconButton(onClick = { reload++ }) { Icon(Icons.Filled.Refresh, "Refresh") }
        Box {
            TextButton(onClick = { menu = true }) {
                Icon(Icons.Filled.Public, null); Spacer(Modifier.width(4.dp)); Text(countryName)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                for ((code, name) in TrendingData.countries) {
                    DropdownMenuItem(text = { Text(name) }, onClick = { menu = false; Prefs.setCountry(code) },
                        trailingIcon = { if (code == country) Icon(Icons.Filled.Check, null, tint = Theme.accent) })
                }
            }
        }
    }) {
        LazyColumn(Modifier.fillMaxSize()) {
            item { SectionLabel("Top songs - $countryName") }
            if (loading && songs.isEmpty()) item { Loading("Loading the chart...") }
            if (error.isNotEmpty()) item { Text(error, color = Theme.accent, modifier = Modifier.padding(16.dp)) }
            if (note.isNotEmpty()) item { MutedText(note, Modifier.padding(horizontal = 16.dp)) }
            if (rowMessage.isNotEmpty()) item { Text(rowMessage, color = Theme.accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp)) }
            items(songs, key = { it.rank }) { s ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        rowMessage = ""
                        scope.launch {
                            var url = s.preview
                            if (url.isEmpty()) url = TrendingData.findPreview(s.artist, s.title)
                            if (url.isEmpty()) rowMessage = "No preview found for \"${s.title}\"." else player.playPreview(s.title, s.artist, url)
                        }
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${s.rank}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Theme.muted, modifier = Modifier.width(30.dp))
                    CoverView(s.artist + s.title, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MutedText(s.artist)
                    }
                    Icon(Icons.Filled.PlayCircleOutline, null, tint = Theme.accent)
                }
            }
            item { MutedText("Tap a song to hear a 30-second preview.", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), 12) }

            item { SectionLabel("Free for you") }
            if (picksLoading && picks.isEmpty()) item { Loading("Finding free music...") }
            items(picks, key = { it.item.id }) { p ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView(p.artist, 44.dp, icon = Icons.Filled.CardGiftcard)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.item.title.ifEmpty { p.item.id }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MutedText("${p.artist}  ${p.item.license}", size = 12)
                    }
                    if (store.isAdmin) IconButton(onClick = { vy.downloads.enqueueItem(p.item) }) {
                        Icon(Icons.Filled.Download, "Download", tint = Theme.accent, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item { MutedText(if (store.isAdmin) picksNote else "Only the admin account can download music into the library.", Modifier.padding(16.dp), 12) }
        }
    }
}

// ---------- Downloads ----------
@Composable
fun DownloadsScreen() {
    val manager = vy.downloads
    var menu by remember { mutableStateOf(false) }
    Page("Downloads", onBack = { Nav.pop() }, actions = {
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Cancel all") }, onClick = { menu = false; manager.cancelAll() })
                DropdownMenuItem(text = { Text("Clear finished") }, onClick = { menu = false; manager.clearFinished() })
            }
        }
    }) {
        LazyColumn(Modifier.fillMaxSize()) {
            if (manager.jobs.isEmpty()) item {
                EmptyBlock(Icons.Filled.Download, "No downloads yet", "Songs you download from Search or Free music show up here while they transfer.")
            }
            items(manager.jobs, key = { it.id }) { j -> DownloadRow(j) }
        }
    }
}

@Composable
fun DownloadRow(job: DownloadJob) {
    val manager = vy.downloads
    val store = vy.store
    val player = vy.player
    val icon = when (job.status) {
        "Done" -> Icons.Filled.Check
        "Failed" -> Icons.Filled.Warning
        "Cancelled" -> Icons.Filled.Close
        else -> Icons.Filled.Download
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CoverView(job.title, 46.dp, icon = icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(job.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (job.status == "Downloading") {
                LinearProgressIndicator(progress = { job.percent / 100f }, color = Theme.accent, trackColor = Theme.raised, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                MutedText("${job.percent}%  ${job.detail}", size = 12)
            } else {
                val sub = if (job.status == "Done" || job.status == "Queued") "${job.status}  ${job.detail}" else job.detail.ifEmpty { job.status }
                MutedText(sub, size = 12, color = if (job.status == "Failed") Theme.accent else Theme.muted)
            }
        }
        if (job.isActive) {
            IconButton(onClick = { manager.cancel(job) }) { Icon(Icons.Filled.Cancel, "Cancel", tint = Theme.muted) }
        } else if (job.savedIDs.isNotEmpty()) {
            IconButton(onClick = {
                val list = job.savedIDs.mapNotNull { store.track(it) }
                if (list.isNotEmpty()) player.play(list, 0)
            }) { Icon(Icons.Filled.PlayCircleFilled, "Play", tint = Theme.accent, modifier = Modifier.size(30.dp)) }
        }
    }
}

// ---------- Listen ----------
@Composable
fun ListenScreen() {
    val store = vy.store
    val listen = vy.listen
    val player = vy.player
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var previewMessage by remember { mutableStateOf("") }
    var tokenSaved by remember { mutableStateOf(SongRecognizer.token.isNotEmpty()) }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen.start() else listen.message = "Allow the microphone for Vyrel in Settings > Apps > Vyrel > Permissions to identify songs."
    }
    LaunchedEffect(Unit) { listen.processPending() }

    fun statusName(c: ListenItem) = when (c.status) {
        "pending" -> "Waiting for internet"
        "config" -> "Waiting for the token"
        "nomatch" -> "No match"
        else -> "Could not identify"
    }

    Page("Listen") {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(160.dp), contentAlignment = Alignment.Center) {
                        val ring = Theme.raised
                        val frac = if (listen.phase == ListenManager.Phase.RECORDING) (listen.elapsed / Listen.SECONDS).toFloat().coerceIn(0f, 1f) else 0f
                        Canvas(Modifier.fillMaxSize()) {
                            val w = 8.dp.toPx()
                            drawArc(ring, 0f, 360f, false, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w))
                            drawArc(Theme.accent, -90f, 360f * frac, false, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                        }
                        Box(
                            Modifier.size(120.dp).clip(CircleShape).background(Theme.accent).clickable(enabled = listen.phase != ListenManager.Phase.IDENTIFYING) {
                                when (listen.phase) {
                                    ListenManager.Phase.IDLE -> {
                                        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen.start()
                                        else mic.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                    ListenManager.Phase.RECORDING -> listen.cancel()
                                    else -> {}
                                }
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            if (listen.phase == ListenManager.Phase.IDENTIFYING) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(34.dp))
                            else Icon(if (listen.phase == ListenManager.Phase.RECORDING) Icons.Filled.Stop else Icons.Filled.Mic, null, tint = Color.White, modifier = Modifier.size(44.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    MutedText(
                        when (listen.phase) {
                            ListenManager.Phase.IDLE -> "Tap the button and hold the phone near the music.\nVyrel listens for ${Listen.SECONDS.toInt()} seconds."
                            ListenManager.Phase.RECORDING -> "Listening... ${maxOf(0, (Listen.SECONDS - listen.elapsed).toInt())} s"
                            ListenManager.Phase.IDENTIFYING -> "Identifying the song..."
                        }, size = 14, align = TextAlign.Center
                    )
                    if (listen.message.isNotEmpty() && listen.phase == ListenManager.Phase.IDLE) {
                        Text(listen.message, color = Theme.accent, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
                    }
                }
            }
            val r = listen.last
            if (r != null && r.status == "found") {
                item {
                    SectionLabel("Found")
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(r.title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        MutedText(r.artist, size = 16)
                        if (r.album.isNotEmpty()) MutedText(r.album)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = {
                                previewMessage = ""
                                scope.launch {
                                    val p = TrendingData.findPreview(r.artist, r.title)
                                    if (p.isEmpty()) previewMessage = "No preview found." else player.playPreview(r.title, r.artist, p)
                                }
                            }, colors = ButtonDefaults.buttonColors(containerColor = Theme.accent)) {
                                Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(4.dp)); Text("Preview")
                            }
                            OutlinedButton(onClick = { Nav.push(OnlineSearchS(r.artist + " " + r.title)) }) {
                                Icon(Icons.Filled.Search, null, tint = Theme.accent); Spacer(Modifier.width(4.dp)); Text("Find free", color = Theme.accent)
                            }
                            if (r.link.isNotEmpty()) IconButton(onClick = { openLink(ctx, r.link) }) { Icon(Icons.Filled.OpenInNew, "Open link") }
                        }
                        if (previewMessage.isNotEmpty()) MutedText(previewMessage)
                    }
                }
            } else if (r != null && r.status == "nomatch") {
                item { MutedText("No match found. Move closer to the sound and try again.", Modifier.padding(16.dp), 15) }
            }

            item {
                SectionLabel("AudD token")
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (!tokenSaved || showToken) {
                        OutlinedTextField(
                            value = token, onValueChange = { token = it }, singleLine = true, placeholder = { Text("Paste your AudD token") },
                            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(enabled = token.trim().isNotEmpty(), onClick = {
                                SongRecognizer.saveToken(token); token = ""; showToken = false; tokenSaved = true; listen.tokenChanged()
                            }) { Text("Save token") }
                            TextButton(onClick = { openLink(ctx, "https://dashboard.audd.io") }) { Text("Get a free token at dashboard.audd.io", fontSize = 12.sp) }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Verified, null, tint = Color(0xFF34C759))
                            Spacer(Modifier.width(8.dp))
                            Text("Token saved", color = Color(0xFF34C759), modifier = Modifier.weight(1f))
                            TextButton(onClick = { showToken = true }) { Text("Change") }
                        }
                    }
                }
            }

            val clips = store.clips()
            item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("HISTORY", color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    val waiting = store.pendingClipCount()
                    if (waiting > 0) Text("$waiting waiting", color = Theme.accent, fontSize = 12.sp)
                }
                if (clips.isEmpty()) MutedText("Songs you identify appear here.", Modifier.padding(horizontal = 16.dp), 15)
            }
            items(clips, key = { it.id }) { c ->
                val df = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView(c.title.ifEmpty { "clip" }, 42.dp, icon = when (c.status) {
                        "found" -> Icons.Filled.MusicNote
                        "pending", "config" -> Icons.Filled.Schedule
                        else -> Icons.Filled.QuestionMark
                    })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f).clickable(enabled = c.status == "found") { listen.last = c }) {
                        Text(if (c.status == "found") c.title else statusName(c), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MutedText(if (c.status == "found") c.artist else c.message.ifEmpty { df.format(Date(c.created)) }, size = 12)
                    }
                    IconButton(onClick = { store.removeClip(c.id) }) { Icon(Icons.Filled.Delete, "Delete", tint = Theme.muted) }
                }
            }
            if (clips.isNotEmpty()) item { TextButton(onClick = { store.clearFinishedClips() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Clear finished") } }
        }
    }
}

// ---------- Profile ----------
@Composable
fun ProfileScreen() {
    val store = vy.store
    val auto = vy.lyricsAuto
    var showDuplicates by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val stats = store.userStats()
    val usage = store.usageMinutes(7)
    val user = store.currentUser

    Page("Profile") {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).clip(CircleShape).background(Theme.accent), contentAlignment = Alignment.Center) {
                        Text((user?.username?.take(1) ?: "?").uppercase(), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        val n = user?.fullName?.trim() ?: ""
                        Text(n.ifEmpty { user?.username ?: "" }, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        MutedText("@${user?.username ?: ""}  ${if (store.isAdmin) "Admin" else "Listener"}")
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    for ((v, l) in listOf("${stats.songs}" to "songs", "${stats.playlists}" to "playlists", "${stats.favorites}" to "favorites")) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(v, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            MutedText(l, size = 12)
                        }
                    }
                }
                SectionLabel("Time in Vyrel (last 7 days)")
                val maxV = maxOf(usage.maxOrNull() ?: 1, 1)
                Row(Modifier.fillMaxWidth().height(120.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    for (i in usage.indices) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                            MutedText("${usage[i]}", size = 10)
                            Box(Modifier.fillMaxWidth().height(maxOf(4f, usage[i].toFloat() / maxV * 70f).dp).clip(CircleShape).background(if (i == usage.size - 1) Theme.accent else Theme.raised))
                            val day = Date(System.currentTimeMillis() - (usage.size - 1 - i) * 86400000L)
                            MutedText(SimpleDateFormat("EEE", Locale.getDefault()).format(day), size = 10)
                        }
                    }
                }
                MutedText("Total: ${store.usageTotalMinutes()} minutes (numbers above are minutes per day)", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), 12)

                SectionLabel("Settings")
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark mode", Modifier.weight(1f))
                    Switch(checked = Prefs.dark, onCheckedChange = { Prefs.setDark(it) }, colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent))
                }
                TextButton(enabled = !auto.running, onClick = { auto.run(store) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Icon(Icons.Filled.FormatQuote, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (auto.running) "Finding lyrics ${auto.done}/${auto.total}..." else "Find lyrics for all songs")
                }
                if (auto.running) TextButton(onClick = { auto.cancel() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Stop", color = Theme.accent) }
                else if (auto.total > 0) MutedText("Last run: lyrics found for ${auto.found} of ${auto.total} songs.", Modifier.padding(horizontal = 16.dp), 12)

                if (store.isAdmin) {
                    SectionLabel("Admin")
                    TextButton(onClick = { showDuplicates = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Icon(Icons.Filled.FileCopy, null); Spacer(Modifier.width(8.dp)); Text("Find and merge duplicate songs")
                    }
                    MutedText("${store.userCount} account${if (store.userCount == 1) "" else "s"} on this phone", Modifier.padding(horizontal = 16.dp), 12)
                    MutedText("Tip: copy songs into the \"Vyrel Library\" folder (Android/data/com.vyrel.app/files), then use + > Scan Vyrel Library folder.", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), 12)
                }
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = { confirmSignOut = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Logout, null, tint = Theme.accent); Spacer(Modifier.width(8.dp)); Text("Sign out", color = Theme.accent)
                }
            }
        }
    }
    if (showDuplicates) DuplicatesDialog { showDuplicates = false }
    if (confirmSignOut) ConfirmDialog("Sign out of Vyrel?", "Sign out", { confirmSignOut = false }) {
        confirmSignOut = false
        vy.player.stop()
        store.signOut()
        Nav.reset()
    }
}

@Composable
fun DuplicatesDialog(onDismiss: () -> Unit) {
    val store = vy.store
    val player = vy.player
    var groups by remember { mutableStateOf(store.duplicateGroups()) }
    var result by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = Theme.bg) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Duplicates", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    TextButton(onClick = onDismiss) { Text("Done") }
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    if (groups.isEmpty()) item { MutedText(result.ifEmpty { "No duplicate songs found." }, Modifier.padding(16.dp), 15) }
                    itemsIndexed(groups) { _, g ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(12.dp)).background(Theme.panel).padding(12.dp)) {
                            for (t in g) {
                                Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                MutedText("${t.artist}  ${TextTools.mmss(t.durationSec.toDouble())}  played ${t.playCount}x  ${if (t.fileName.isEmpty()) "phone music" else "file"}", size = 12)
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                    if (groups.isNotEmpty()) item {
                        TextButton(onClick = {
                            for (g in groups) for (t in g) player.forget(t.id)
                            val n = store.mergeDuplicates(groups)
                            result = "$n duplicate song${if (n == 1) "" else "s"} removed."
                            groups = store.duplicateGroups()
                        }, modifier = Modifier.padding(8.dp)) { Text("Merge all (keeps one song per group)", color = Theme.accent) }
                        MutedText("Favorites, playlists and play counts are moved to the song that is kept.", Modifier.padding(horizontal = 16.dp), 12)
                    }
                }
            }
        }
    }
}

// ---------- Share to phone ----------
@Composable
fun ShareScreen() {
    val store = vy.store
    val ctx = LocalContext.current
    val server = remember { ShareServer(store) }
    var selected by remember { mutableStateOf(setOf<Int>()) }
    var receive by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    val list = store.tracks(LibKind.All, search).filter { it.fileName.isNotEmpty() }
    DisposableEffect(Unit) { onDispose { server.stop() } }
    val view = LocalView.current
    DisposableEffect(server.running) {
        view.keepScreenOn = server.running
        onDispose { view.keepScreenOn = false }
    }

    Page("Share", onBack = { Nav.pop() }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (server.running) {
                item {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Sharing is on", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        val bmp = remember(server.address) { LocalNet.qr(server.address) }
                        if (bmp != null) {
                            Image(bmp.asImageBitmap(), "QR code", filterQuality = FilterQuality.None,
                                modifier = Modifier.size(230.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(10.dp))
                        }
                        MutedText("Scan this with the other phone's camera", Modifier.padding(top = 8.dp))
                        Text(server.address, fontSize = 14.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 8.dp))
                        TextButton(onClick = { shareText(ctx, server.address) }) { Icon(Icons.Filled.Share, null); Spacer(Modifier.width(6.dp)); Text("Send the link") }
                        MutedText("Keep this screen open while songs move. If the page will not open, turn off mobile data on this phone and try again.", align = TextAlign.Center)
                    }
                    SectionLabel("Progress")
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text("${server.sentCount} song${if (server.sentCount == 1) "" else "s"} sent")
                        if (server.noFileCount > 0) MutedText("${server.noFileCount} song${if (server.noFileCount == 1) "" else "s"} from the phone's music cannot be shared.")
                        for (n in server.received) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = Theme.accent, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(n, fontSize = 13.sp)
                        }
                        if (server.receivedSkipped > 0) MutedText("${server.receivedSkipped} received song${if (server.receivedSkipped == 1) " was" else "s were"} already in your library.")
                    }
                    TextButton(onClick = { server.stop() }, modifier = Modifier.padding(8.dp)) {
                        Icon(Icons.Filled.StopCircle, null, tint = Theme.accent); Spacer(Modifier.width(6.dp)); Text("Stop sharing", color = Theme.accent)
                    }
                }
            } else {
                item {
                    Column(Modifier.padding(16.dp)) {
                        if (store.isAdmin) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Let the other phone send songs to me", Modifier.weight(1f))
                            Switch(checked = receive, onCheckedChange = { receive = it }, colors = SwitchDefaults.colors(checkedTrackColor = Theme.accent))
                        }
                        Spacer(Modifier.height(8.dp))
                        PillButton("Start sharing", Modifier.fillMaxWidth(), icon = Icons.Filled.SettingsInputAntenna, enabled = !(selected.isEmpty() && !(receive && store.isAdmin))) {
                            val chosen = store.tracks(LibKind.All).filter { selected.contains(it.id) }
                            server.start(chosen, receive)
                        }
                        if (server.error.isNotEmpty()) Text(server.error, color = Theme.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                        MutedText(
                            "Works with Android phones and iPhones. The other phone does not need Vyrel: it just opens a link in its browser. Both phones must be on the same Wi-Fi, or one phone can turn on its hotspot and the other joins it.",
                            Modifier.padding(top = 8.dp)
                        )
                    }
                    SectionLabel("Songs to send")
                    SearchField(search, { search = it }, "Search your songs")
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        MutedText("${selected.size} selected", Modifier.weight(1f))
                        TextButton(onClick = { selected = list.map { it.id }.toSet() }) { Text("Select all") }
                        TextButton(onClick = { selected = emptySet() }) { Text("Clear") }
                    }
                }
                items(list, key = { it.id }) { t ->
                    val on = selected.contains(t.id)
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = if (on) selected - t.id else selected + t.id }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null, tint = if (on) Theme.accent else Theme.muted)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(t.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            MutedText(store.displayArtist(t))
                        }
                    }
                }
            }
        }
    }
}
