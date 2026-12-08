package com.vyrel.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.launch

@Composable
fun MiniPlayerBar() {
    val player = vy.player
    val store = vy.store
    val t = player.current ?: return
    val dur = maxOf(player.durationSec, 1.0)
    val frac = (player.positionSec / dur).toFloat().coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().background(Theme.panel)) {
        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth(), color = Theme.accent, trackColor = Theme.raised)
        Row(
            Modifier.fillMaxWidth().clickable { player.showNowPlaying = true }.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverView(t.artist + t.title, 42.dp, icon = if (t.isVideo) Icons.Filled.Movie else Icons.Filled.MusicNote)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MutedText(store.displayArtist(t), size = 12, maxLines = 1)
            }
            IconButton(onClick = { player.toggle() }) {
                Icon(if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play or pause", modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = { player.next() }) { Icon(Icons.Filled.SkipNext, "Next") }
        }
    }
}

@Composable
fun PositionBar() {
    val player = vy.player
    var dragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(0f) }
    val dur = maxOf(player.durationSec, 1.0).toFloat()
    val pos = if (dragging) dragPos else player.positionSec.toFloat().coerceIn(0f, dur)
    Column {
        Slider(
            value = pos,
            onValueChange = { dragging = true; dragPos = it },
            onValueChangeFinished = { player.seek(dragPos.toDouble()); dragging = false },
            valueRange = 0f..dur,
            colors = SliderDefaults.colors(thumbColor = Theme.accent, activeTrackColor = Theme.accent, inactiveTrackColor = Theme.raised)
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            MutedText(TextTools.mmss(pos.toDouble()), size = 12)
            Spacer(Modifier.weight(1f))
            MutedText(TextTools.mmss(player.durationSec), size = 12)
        }
    }
}

@Composable
fun NowPlayingView() {
    val player = vy.player
    val store = vy.store
    val ctx = LocalContext.current
    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    BackHandler { player.showNowPlaying = false }

    Column(Modifier.fillMaxSize().background(Theme.bg).systemBarsPadding().padding(horizontal = 22.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { player.showNowPlaying = false }) { Icon(Icons.Filled.KeyboardArrowDown, "Close", modifier = Modifier.size(30.dp)) }
            Spacer(Modifier.weight(1f))
            MutedText("Now playing", size = 14)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showQueue = true }) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Queue") }
        }
        val t = player.current
        if (t == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { MutedText("Nothing is playing", size = 15) }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (showLyrics) {
                    LyricsView(t)
                } else if (t.isVideo) {
                    AndroidView(
                        factory = { c -> PlayerView(c).apply { this.player = vy.exo; useController = false } },
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    CoverView(t.artist + t.title, 280.dp, 14.dp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    MutedText(store.displayArtist(t), size = 16, maxLines = 1)
                }
                if (t.id > 0) {
                    val fav = store.isFav(t.id)
                    IconButton(onClick = { store.setFav(t.id, !fav) }) {
                        Icon(
                            if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite",
                            tint = if (fav) Theme.accent else Theme.text, modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
            PositionBar()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = { player.shuffle = !player.shuffle }) {
                    Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (player.shuffle) Theme.accent else Theme.muted)
                }
                IconButton(onClick = { player.previous() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipPrevious, "Previous", modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = { player.toggle() }, modifier = Modifier.size(76.dp)) {
                    Icon(
                        if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Play or pause",
                        tint = Color.White, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(50)).background(Theme.accent).padding(10.dp)
                    )
                }
                IconButton(onClick = { player.next() }, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipNext, "Next", modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = { player.repeatAll = !player.repeatAll }) {
                    Icon(Icons.Filled.Repeat, "Repeat", tint = if (player.repeatAll) Theme.accent else Theme.muted)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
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
                    if (f != null) {
                        TextButton(onClick = { shareFile(ctx, f) }) {
                            Icon(Icons.Filled.Share, null, tint = Theme.text)
                            Spacer(Modifier.width(6.dp))
                            Text("Share", color = Theme.text)
                        }
                    }
                }
            }
            if (player.message.isNotEmpty()) {
                Text(player.message, color = Theme.accent, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            if (showPicker) PlaylistPicker(t.id) { showPicker = false }
        }
    }
    if (showQueue) QueueSheet { showQueue = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(onClose: () -> Unit) {
    val player = vy.player
    val store = vy.store
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Theme.panel) {
        Text("Up next", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
            itemsIndexed(player.queue) { i, t ->
                Row(
                    Modifier.fillMaxWidth().clickable { player.jump(i) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverView(t.artist + t.title, 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            t.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (i == player.qIndex) Theme.accent else Theme.text
                        )
                        MutedText(store.displayArtist(t), size = 12, maxLines = 1)
                    }
                    if (i == player.qIndex) Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = Theme.accent)
                }
            }
        }
    }
}

@Composable
fun LyricsView(track: Track) {
    val store = vy.store
    val player = vy.player
    val scope = rememberCoroutineScope()
    val raw = if (track.id > 0) store.lyricsFor(track.id) else ""
    val dur = player.durationSec.toInt()
    val parsed = remember(track.id, raw.length, dur) { LyricsTools.parseForPlayback(raw, player.durationSec) }
    var searching by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var showEdit by remember { mutableStateOf(false) }
    val lines = parsed.lines

    if (lines.isEmpty()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Icons.Filled.FormatQuote, null, tint = Theme.muted, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(10.dp))
            MutedText(if (track.id > 0) "No lyrics for this song yet." else "Lyrics are not available for previews.", size = 15)
            if (track.id > 0) {
                Spacer(Modifier.height(12.dp))
                PillButton(if (searching) "Searching..." else "Find lyrics online", enabled = !searching) {
                    searching = true
                    note = ""
                    scope.launch {
                        val r = attempt { LyricsService.fetchOnlineThrowing(track.artist, track.title, track.durationSec, false) }
                        r.onSuccess { text ->
                            if (text.isEmpty()) { store.markLyricsTried(track.id); note = "No lyrics were found for this song." }
                            else store.saveAutoLyrics(track.id, text)
                        }
                        r.onFailure { note = Net.friendlyError(it) }
                        searching = false
                    }
                }
                if (store.isAdmin) TextButton(onClick = { showEdit = true }) { Text("Type or paste lyrics", color = Theme.accent) }
            }
            if (note.isNotEmpty()) MutedText(note, Modifier.padding(top = 8.dp), align = TextAlign.Center)
        }
    } else {
        val cur = LyricsTools.currentIndex(lines, player.positionSec)
        val listState = rememberLazyListState()
        LaunchedEffect(cur) { if (cur >= 0) listState.animateScrollToItem(maxOf(cur - 2, 0)) }
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(lines, key = { _, l -> l.id }) { _, l ->
                    Text(
                        if (l.text.isEmpty()) " " else l.text,
                        fontSize = if (l.id == cur) 24.sp else 20.sp, fontWeight = FontWeight.Bold,
                        color = if (l.id == cur) Theme.accent else if (l.id < cur) Theme.muted.copy(alpha = 0.7f) else Theme.text,
                        modifier = Modifier.fillMaxWidth().clickable { if (l.time >= 0) player.seek(l.time) }
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (parsed.estimated || !parsed.synced) MutedText("Lines are timed automatically", size = 12)
                Spacer(Modifier.weight(1f))
                if (store.isAdmin) TextButton(onClick = { showEdit = true }) { Text("Edit", color = Theme.accent) }
            }
        }
    }
    if (showEdit) LyricsEditDialog(track) { showEdit = false }
}

@Composable
fun LyricsEditDialog(track: Track, onClose: () -> Unit) {
    val store = vy.store
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(store.lyricsFor(track.id)) }
    var searching by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                OutlinedTextField(value = text, onValueChange = { text = it }, minLines = 8, maxLines = 12, modifier = Modifier.fillMaxWidth())
                MutedText("Tip: lines like [01:23.40] Hello world make the lyrics follow the song exactly.", Modifier.padding(top = 6.dp), size = 12)
                if (note.isNotEmpty()) Text(note, color = Theme.accent, fontSize = 13.sp)
                Row {
                    TextButton(enabled = !searching, onClick = {
                        searching = true
                        note = ""
                        scope.launch {
                            val r = attempt { LyricsService.fetchOnlineThrowing(track.artist, track.title, track.durationSec, false) }
                            r.onSuccess { s -> if (s.isEmpty()) note = "No lyrics were found for this song." else text = s }
                            r.onFailure { note = Net.friendlyError(it) }
                            searching = false
                        }
                    }) { Text(if (searching) "Searching..." else "Find online") }
                    TextButton(onClick = { text = "" }) { Text("Clear") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { store.setLyrics(track.id, text); onClose() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}
