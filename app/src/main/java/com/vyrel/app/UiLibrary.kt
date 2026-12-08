package com.vyrel.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// ---------- one song in a list ----------
@Composable
fun TrackRow(track: Track, list: List<Track>, index: Int, playlistID: Int? = null) {
    val store = vy.store
    val player = vy.player
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val isCurrent = player.current?.id == track.id
    val fav = store.isFav(track.id)

    Row(
        Modifier.fillMaxWidth().clickable { player.play(list, index) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverView(track.artist + track.title, 46.dp, icon = if (track.isVideo) Icons.Filled.Movie else Icons.Filled.MusicNote)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) Theme.accent else Theme.text
            )
            MutedText(store.displayArtist(track), maxLines = 1)
        }
        if (isCurrent && player.isPlaying) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = { store.setFav(track.id, !fav) }) {
            Icon(
                if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite",
                tint = if (fav) Theme.accent else Theme.muted
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = Theme.muted) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Play next") }, onClick = { menu = false; player.playNext(track) })
                DropdownMenuItem(text = { Text("Add to queue") }, onClick = { menu = false; player.addToQueue(track) })
                DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; showPicker = true })
                if (playlistID != null) {
                    DropdownMenuItem(text = { Text("Remove from this playlist") }, onClick = { menu = false; store.removeFromPlaylist(playlistID, track.id) })
                }
                val f = store.fileFor(track)
                if (f != null) {
                    DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; shareFile(ctx, f) })
                }
                if (store.isAdmin) {
                    DropdownMenuItem(text = { Text("Delete from library", color = Theme.accent) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
    }
    if (showPicker) PlaylistPicker(track.id) { showPicker = false }
    if (confirmDelete) {
        ConfirmDialog("Delete \"${track.title}\" from the library?", "Delete", { confirmDelete = false }) {
            confirmDelete = false
            player.forget(track.id)
            store.deleteTrack(track.id)
        }
    }
}

// ---------- add to playlist ----------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistPicker(trackID: Int, onClose: () -> Unit) {
    val store = vy.store
    var newName by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Theme.panel) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("Add to playlist", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it }, singleLine = true,
                    placeholder = { Text("New playlist name") }, modifier = Modifier.weight(1f)
                )
                TextButton(
                    enabled = newName.trim().isNotEmpty(),
                    onClick = {
                        val id = store.createPlaylist(newName)
                        store.addToPlaylist(id, trackID)
                        onClose()
                    }
                ) { Text("Create") }
            }
            val pls = store.playlists()
            if (pls.isEmpty()) MutedText("No playlists yet.", Modifier.padding(vertical = 12.dp))
            pls.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { store.addToPlaylist(p.id, trackID); onClose() }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(p.name, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (p.trackIDs.contains(trackID)) Icon(Icons.Filled.Check, null, tint = Theme.accent)
                }
            }
        }
    }
}

// ---------- a list of songs (all, favourites, top, recent, playlist, genre) ----------
@Composable
fun SongListView(kind: LibKind, title: String) {
    val store = vy.store
    val player = vy.player
    var search by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val list = store.tracks(kind, search)
    val pid = (kind as? LibKind.PlaylistK)?.id
    val shownTitle = if (pid != null) store.playlists().firstOrNull { it.id == pid }?.name ?: title else title

    Page(shownTitle, onBack = { Nav.pop() }, actions = {
        if (pid != null) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Delete playlist", color = Theme.accent) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
    }) {
        SearchField(search, { search = it }, "Search songs")
        LazyColumn(Modifier.fillMaxSize()) {
            if (list.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PillButton("Play", Modifier.weight(1f), icon = Icons.Filled.PlayArrow) {
                            player.shuffle = false
                            player.play(list, 0)
                        }
                        PillButton("Shuffle", Modifier.weight(1f), filled = false, icon = Icons.Filled.Shuffle) {
                            player.shuffle = true
                            player.play(list, list.indices.random())
                        }
                    }
                }
            } else {
                item {
                    MutedText(
                        if (search.isEmpty()) "No songs here yet." else "No songs match your search.",
                        Modifier.fillMaxWidth().padding(vertical = 30.dp), size = 15, align = TextAlign.Center
                    )
                }
            }
            itemsIndexed(list, key = { _, t -> t.id }) { i, t -> TrackRow(t, list, i, pid) }
        }
    }
    if (renaming && pid != null) {
        TextPromptDialog("Rename playlist", shownTitle, "Save", { renaming = false }) { name ->
            store.renamePlaylist(pid, name)
            renaming = false
        }
    }
    if (confirmDelete && pid != null) {
        ConfirmDialog("Delete this playlist?", "Delete", { confirmDelete = false }) {
            confirmDelete = false
            store.deletePlaylist(pid)
            Nav.pop()
        }
    }
}

// ---------- artists ----------
@Composable
fun ArtistListView() {
    val store = vy.store
    var search by remember { mutableStateOf("") }
    val all = store.artists()
    val list = if (search.isEmpty()) all else all.filter { it.name.contains(search, ignoreCase = true) }
    LaunchedEffect(all.size) { vy.images.fetchMissing(all.map { it.name }) }
    Page("Artists", onBack = { Nav.pop() }) {
        SearchField(search, { search = it }, "Search artists")
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.name }) { a ->
                Row(
                    Modifier.fillMaxWidth().clickable { Nav.push(ArtistDetailS(a.name)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArtistAvatar(a.name, 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MutedText("${a.count} song${if (a.count == 1) "" else "s"}", size = 12)
                    }
                    if (store.isFollowing(a.name)) Icon(Icons.Filled.CheckCircle, null, tint = Theme.accent)
                }
            }
        }
    }
}

@Composable
fun ArtistDetailView(name: String) {
    val store = vy.store
    val player = vy.player
    val list = store.tracks(LibKind.ArtistK(name))
    val following = store.isFollowing(name)
    Page(name, onBack = { Nav.pop() }) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ArtistAvatar(name, 130.dp)
                    Spacer(Modifier.size(10.dp))
                    Text(name, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    MutedText("${list.size} song${if (list.size == 1) "" else "s"}", size = 14)
                    Spacer(Modifier.size(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PillButton("Play", Modifier.weight(1f), icon = Icons.Filled.PlayArrow) {
                            player.shuffle = false
                            if (list.isNotEmpty()) player.play(list, 0)
                        }
                        PillButton(if (following) "Following" else "Follow", Modifier.weight(1f), filled = false) {
                            store.setFollowing(name, !following)
                        }
                    }
                }
            }
            itemsIndexed(list, key = { _, t -> t.id }) { i, t -> TrackRow(t, list, i) }
        }
    }
}

// ---------- music styles ----------
@Composable
fun GenreListView() {
    val store = vy.store
    val g = store.genres()
    Page("Styles", onBack = { Nav.pop() }) {
        LazyColumn(Modifier.fillMaxSize()) {
            if (g.isEmpty()) {
                item {
                    MutedText(
                        "Styles appear here once your songs have been grouped (needs the genre tag or an internet connection).",
                        Modifier.padding(16.dp), size = 15
                    )
                }
            }
            items(g, key = { it.name }) { x ->
                Row(
                    Modifier.fillMaxWidth().clickable { Nav.push(SongListS(LibKind.GenreK(x.name), x.name)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverView(x.name, 46.dp, icon = Icons.Filled.Category)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(x.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        MutedText("${x.count} song${if (x.count == 1) "" else "s"}", size = 12)
                    }
                }
            }
        }
    }
}

// ---------- library home ----------
@Composable
fun LibraryHomeView() {
    val store = vy.store
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var newPlaylist by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val stats = store.userStats()

    suspend fun background() {
        if (store.isAdmin) Importer.scanLibraryFolder(store)
        store.classifyByTags()
        vy.images.fetchMissing(store.artists().map { it.name })
        for (a in store.pendingGenreArtists()) {
            val c = GenreTools.lookupArtist(a)
            if (c.isEmpty()) break
            store.setCategoryForArtist(a, c)
        }
    }
    LaunchedEffect(Unit) { background() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            busy = true
            scope.launch {
                val r = Importer.importUris(ctx, uris, store)
                busy = false
                info = "${r.added} song${if (r.added == 1) "" else "s"} added" +
                    (if (r.skipped > 0) ", ${r.skipped} skipped (duplicates or not music)" else "") + "."
                background()
            }
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) {
            info = "Vyrel is not allowed to read the music on this phone. Allow it in Settings > Apps > Vyrel > Permissions."
        } else {
            busy = true
            scope.launch {
                val r = Importer.importDeviceMusic(ctx, store)
                busy = false
                info = "${r.added} song${if (r.added == 1) "" else "s"} added from this phone" +
                    (if (r.skipped > 0) ", ${r.skipped} skipped (duplicates)" else "") + "."
                background()
            }
        }
    }
    val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    Page("Library", actions = {
        if (busy) {
            CircularProgressIndicator(Modifier.padding(end = 12.dp).size(22.dp), strokeWidth = 2.dp, color = Theme.accent)
        } else if (store.isAdmin) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.Add, "Add songs", tint = Theme.accent) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Import from Files") }, onClick = {
                        menu = false
                        picker.launch(arrayOf("audio/*", "video/*"))
                    })
                    DropdownMenuItem(text = { Text("Import music on this phone") }, onClick = {
                        menu = false
                        permLauncher.launch(audioPermission)
                    })
                    DropdownMenuItem(text = { Text("Scan Vyrel Library folder") }, onClick = {
                        menu = false
                        busy = true
                        scope.launch {
                            val n = Importer.scanLibraryFolder(store)
                            busy = false
                            info = if (n == 0) "No new songs found in the Vyrel Library folder.\n\n${store.libraryDir.absolutePath}"
                            else "$n new song${if (n == 1) "" else "s"} found and added."
                            background()
                        }
                    })
                }
            }
        }
    }) {
        SearchField(search, { search = it }, "Search your songs")
        LazyColumn(Modifier.fillMaxSize()) {
            if (search.isNotEmpty()) {
                val found = store.tracks(LibKind.All, search)
                if (found.isEmpty()) {
                    item { MutedText("No songs match your search.", Modifier.padding(16.dp), size = 15) }
                }
                itemsIndexed(found, key = { _, t -> t.id }) { i, t -> TrackRow(t, found, i) }
            } else {
                item { NavRow("All songs", Icons.AutoMirrored.Filled.QueueMusic, "${stats.songs}") { Nav.push(SongListS(LibKind.All, "All songs")) } }
                item { NavRow("Favorites", Icons.Filled.Favorite, "${stats.favorites}") { Nav.push(SongListS(LibKind.Fav, "Favorites")) } }
                item { NavRow("Top played", Icons.Filled.BarChart) { Nav.push(SongListS(LibKind.Top, "Top played")) } }
                item { NavRow("Recently added", Icons.Filled.Schedule) { Nav.push(SongListS(LibKind.Recent, "Recently added")) } }
                item { NavRow("Artists", Icons.Filled.People, "${store.artists().size}") { Nav.push(ArtistListS) } }
                item { NavRow("Styles", Icons.Filled.Category, "${store.genres().size}") { Nav.push(GenreListS) } }
                item {
                    val n = vy.downloads.activeCount
                    NavRow("Downloads", Icons.Filled.Download, if (n > 0) "$n active" else "") { Nav.push(DownloadsS) }
                }
                item { NavRow("Share to phone", Icons.Filled.Wifi) { Nav.push(ShareS) } }

                item { SectionLabel("Playlists") }
                items(store.playlists(), key = { "pl" + it.id }) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable { Nav.push(SongListS(LibKind.PlaylistK(p.id), p.name)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverView(p.name, 42.dp, icon = Icons.AutoMirrored.Filled.QueueMusic)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            MutedText("${p.trackIDs.size} songs", size = 12)
                        }
                    }
                }
                item {
                    TextButton(onClick = { newPlaylist = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = Theme.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("New playlist", color = Theme.accent, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (stats.songs == 0) {
                    item {
                        EmptyBlock(
                            Icons.Filled.MusicNote, "Your library is empty",
                            if (store.isAdmin) "Use the + button to import songs from Files or from this phone, or download free music from Explore."
                            else "Only the admin account can add songs to the library."
                        )
                    }
                }
            }
        }
    }
    InfoDialog(info, { info = null })
    if (newPlaylist) {
        TextPromptDialog("New playlist", "", "Create", { newPlaylist = false }) { name ->
            store.createPlaylist(name)
            newPlaylist = false
        }
    }
}
