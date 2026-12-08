package com.vyrel.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.launch

@Composable
fun MiniPlayerBar() {
    val player = vy.player
    val store = vy.store
    val t = player.current ?: return
    Column(Modifier.fillMaxWidth().background(Theme.panel).clickable { player.showNowPlaying = true }) {
        val dur = maxOf(player.durationSec, 1.0)
        LinearProgressIndicator(
            progress = { (player.positionSec / dur).toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(2.dp), color = Theme.accent, trackColor = Theme.raised
        )
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverView(t.artist + t.title, 42.dp, icon = if (t.isVideo) Icons.Filled.Movie else Icons.Filled.MusicNote)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MutedText(store.displayArtist(t), size = 12)
            }
            IconButton(onClick = { player.toggle() }) {
                Icon(if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play or pause", modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = { player.next() }) { Icon(Icons.Filled.SkipNext, "Next", modifier = Modifier.size(28.dp)) }
        }
    }
}

@Composable
fun NowPlayingDialog() {
    val player = vy.player
    if (!player.showNowPlaying) return
    Dialog(
        onDismissRequest = { player.showNowPlaying = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = Theme.bg) { NowPlayingContent() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingContent() {
    val player = vy.player
    val store = vy.store
    val ctx = LocalContext.current
    var showLyrics by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(0f) }
    var showQueue by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 22.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { player.showNowPlaying = false }) { Icon(Icons.Filled.KeyboardArrowDown, "Close", modifier = Modifier.size(30.dp)) }
            Text("Now playing", Modifier.weight(1f), textAlign = TextAlign.Center, color = Theme.muted, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { showQueue = true }) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Queue") }
        }
        val t = player.current
        if (t == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { MutedText("Nothing is playing", size = 16) }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (showLyrics) {
                    LyricsPane(t)
                } else if (t.isVideo) {
                    AndroidView(
                        factory = { c -> PlayerView(c).apply { this.player = vy.exo; useController = false } },
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    CoverView(t.artist + t.title, 280.dp, 14.dp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(store.displayArtist(t), fontSize = 16.sp, color = Theme.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (t.id > 0) {
                    val fav = store.isFav(t.id)
                    IconButton(onClick = { store.setFav(t.id, !fav) }) {
                        Icon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite", tint = if (fav) Theme.accent else Theme.text, modifier = Modifier.size(28.dp))
                    }
                }
            }
            val dur = maxOf(player.durationSec, 1.0).toFloat()
            Slider(
                value = if (dragging) dragPos else player.positionSec.toFloat().coerceIn(0f, dur),
                onValueChange = { dragging = true; dragPos = it },
                onValueChangeFinished = { player.seek(dragPos.toDouble()); dragging = false },
                valueRange = 0f..dur,
                colors = SliderDefaults.colors(thumbColor = Theme.accent, activeTrackColor = Theme.accent, inactiveTrackColor = Theme.raised)
            )
            Row(Modifier.fillMaxWidth()) {
                MutedText(TextTools.mmss(if (dragging) dragPos.toDouble() else player.positionSec), size = 12)
                Spacer(Modifier.weight(1f))
                MutedText(TextTools.mmss(player.durationSec), size = 12)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { player.shuffle = !player.shuffle }) { Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (player.shuffle) Theme.accent else Theme.muted) }
                IconButton(onClick = { player.previous() }, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.SkipPrevious, "Previous", modifier = Modifier.size(38.dp)) }
                IconButton(onClick = { player.toggle() }, modifier = Modifier.size(76.dp)) {
                    Icon(if (player.isPlaying) Icons.Filled.PauseCircleFilled else Icons.Filled.PlayCircleFilled, "Play or pause", tint = Theme.accent, modifier = Modifier.size(72.dp))
                }
                IconButton(onClick = { player.next() }, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.SkipNext, "Next", modifier = Modifier.size(38.dp)) }
                IconButton(onClick = { player.repeatAll = !player.repeatAll }) { Icon(Icons.Filled.Repeat, "Repeat", tint = if (player.repeatAll) Theme.accent else Theme.muted) }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { showLyrics = !showLyrics }) {
                    Icon(Icons.Filled.FormatQuote, null, tint = if (showLyrics) Theme.accent else Theme.text)
                    Spacer(Modifier.width(6.dp))
                    Text("Lyrics", color = if (showLyrics) Theme.accent else Theme.text)
                }
                if (t.id > 0) {
                    TextButton(onClick = { showPicker = true }) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = Theme.text)
                        Spacer(Modifier.width(6.dp))
                        Text("Playlist", color = Theme.text)
                    }
                    val f = store.fileFor(t)
                    if (f != null) TextButton(onClick = { shareFile(ctx, f) }) {
                        Icon(Icons.Filled.Share, null, tint = Theme.text)
                        Spacer(Modifier.width(6.dp))
                        Text("Share", color = Theme.text)
                    }
                }
            }
            if (player.message.isNotEmpty()) MutedText(player.message, Modifier.fillMaxWidth(), color = Theme.accent, align = TextAlign.Center)
        }
    }
    if (showQueue) QueueSheet { showQueue = false }
    if (showPicker) player.current?.let { PlaylistPickerDialog(it.id) { showPicker = false } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(onDismiss: () -> Unit) {
    val player = vy.player
    val store = vy.store
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Theme.panel) {
        Text("Up next", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        LazyColumn(Modifier.fillMaxWidth()) {
            itemsIndexed(player.queue) { i, t ->
                Row(Modifier.fillMaxWidth().clickable { player.jump(i) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView(t.artist + t.title, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (i == player.qIndex) Theme.accent else Theme.text)
                        MutedText(store.displayArtist(t), size = 12)
                    }
                    if (i == player.qIndex) Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = Theme.accent)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun LyricsPane(track: Track) {
    val store = vy.store
    val player = vy.player
    val scope = rememberCoroutineScope()
    val raw = if (track.id > 0) store.lyricsFor(track.id) else ""
    val dur = player.durationSec
    val parsed = remember(track.id, raw.length, dur.toInt()) { LyricsTools.parseForPlayback(raw, dur) }
    val lines = parsed.lines
    var searching by remember { mutableStateOf(false) }
    var note by remember(track.id) { mutableStateOf("") }
    var showEdit by remember { mutableStateOf(false) }

    if (lines.isEmpty()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Filled.FormatQuote, null, tint = Theme.muted, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(10.dp))
            MutedText(if (track.id > 0) "No lyrics for this song yet." else "Lyrics are not available for previews.", size = 15)
            if (track.id > 0) {
                Spacer(Modifier.height(12.dp))
                PillButton(if (searching) "Searching..." else "Find lyrics online", Modifier.widthIn(max = 260.dp), enabled = !searching) {
                    searching = true
                    note = ""
                    scope.launch {
                        try {
                            val text = LyricsService.fetchOnlineThrowing(track.artist, track.title, track.durationSec, false)
                            if (text.isEmpty()) { store.markLyricsTried(track.id); note = "No lyrics were found for this song." }
                            else store.saveAutoLyrics(track.id, text)
                        } catch (e: Exception) { note = Net.friendlyError(e) }
                        searching = false
                    }
                }
                if (store.isAdmin) TextButton(onClick = { showEdit = true }) { Text("Type or paste lyrics", color = Theme.accent) }
            }
            if (note.isNotEmpty()) MutedText(note, Modifier.padding(top = 8.dp), align = TextAlign.Center)
        }
    } else {
        val cur = LyricsTools.currentIndex(lines, player.positionSec)
        val state = rememberLazyListState()
        LaunchedEffect(cur) {
            if (cur >= 0) state.animateScrollToItem(cur, -state.layoutInfo.viewportSize.height / 3)
        }
        Column(Modifier.fillMaxSize()) {
            LazyColumn(state = state, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 40.dp)) {
                itemsIndexed(lines, key = { _, l -> l.id }) { _, l ->
                    Text(
                        if (l.text.isEmpty()) " " else l.text,
                        fontSize = if (l.id == cur) 24.sp else 20.sp, fontWeight = FontWeight.Bold,
                        color = if (l.id == cur) Theme.accent else if (l.id < cur) Theme.muted.copy(alpha = 0.7f) else Theme.text,
                        modifier = Modifier.fillMaxWidth().clickable { if (l.time >= 0) player.seek(l.time) }.padding(vertical = 7.dp)
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (parsed.estimated || !parsed.synced || true) MutedText("Lines are timed automatically", size = 12)
                Spacer(Modifier.weight(1f))
                if (store.isAdmin) TextButton(onClick = { showEdit = true }) { Text("Edit", color = Theme.accent) }
            }
        }
    }
    if (showEdit) LyricsEditDialog(track) { showEdit = false }
}

@Composable
fun LyricsEditDialog(track: Track, onDismiss: () -> Unit) {
    val store = vy.store
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(store.lyricsFor(track.id)) }
    var searching by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 320.dp))
                MutedText("Tip: lines like [01:23.40] Hello world make the lyrics follow the song exactly.", Modifier.padding(top = 6.dp), 12)
                if (note.isNotEmpty()) MutedText(note, color = Theme.accent)
                Row {
                    TextButton(enabled = !searching, onClick = {
                        searching = true; note = ""
                        scope.launch {
                            try {
                                val r = LyricsService.fetchOnlineThrowing(track.artist, track.title, track.durationSec, false)
                                if (r.isEmpty()) note = "No lyrics were found for this song." else text = r
                            } catch (e: Exception) { note = Net.friendlyError(e) }
                            searching = false
                        }
                    }) { Text(if (searching) "Searching..." else "Find online") }
                    TextButton(onClick = { text = "" }) { Text("Clear") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { store.setLyrics(track.id, text); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
