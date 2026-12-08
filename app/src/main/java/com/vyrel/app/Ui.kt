package com.vyrel.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import java.io.File

val vy: VyrelApp get() = VyrelApp.I

// ---------- navigation ----------
sealed interface Screen
data class SongListS(val kind: LibKind, val title: String) : Screen
data object ArtistListS : Screen
data class ArtistDetailS(val name: String) : Screen
data object GenreListS : Screen
data object DownloadsS : Screen
data object ShareS : Screen
data class OnlineSearchS(val query: String) : Screen
data object FreeMusicS : Screen

object Nav {
    // tabs: 0 Library, 1 Trending, 2 Explore, 3 Listen, 4 Profile
    val stacks = List(5) { mutableStateListOf<Screen>() }
    var tab by mutableIntStateOf(0)
    fun push(s: Screen) { stacks[tab].add(s) }
    fun pop() { val st = stacks[tab]; if (st.isNotEmpty()) st.removeAt(st.size - 1) }
    fun reset() { stacks.forEach { it.clear() }; tab = 0 }
}

// ---------- shared pieces ----------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().background(Theme.bg)) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
            navigationIcon = {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Theme.bg, titleContentColor = Theme.text)
        )
        content()
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, onSearch: (() -> Unit)? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Filled.Close, "Clear") } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

@Composable
fun MutedText(text: String, modifier: Modifier = Modifier, size: Int = 13, color: Color = Theme.muted, align: TextAlign? = null) {
    Text(text, color = color, fontSize = size.sp, modifier = modifier, textAlign = align)
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text.uppercase(), color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp)
    )
}

@Composable
fun NavRow(title: String, icon: ImageVector, detail: String = "", onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Theme.accent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (detail.isNotEmpty()) MutedText(detail)
        Icon(Icons.Filled.ChevronRight, null, tint = Theme.muted)
    }
}

@Composable
fun EmptyBlock(icon: ImageVector, title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = Theme.muted, modifier = Modifier.size(42.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        MutedText(body, align = TextAlign.Center)
    }
}

@Composable
fun Loading(text: String) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Theme.accent)
        Spacer(Modifier.width(12.dp))
        MutedText(text, size = 15)
    }
}

@Composable
fun InfoDialog(text: String?, onDismiss: () -> Unit, title: String = "Library") {
    if (text != null) {
        AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(text) },
            confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } })
    }
}

@Composable
fun TextPromptDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, placeholder = { Text("Name") }) },
        confirmButton = { TextButton(onClick = { onConfirm(text) }, enabled = text.trim().isNotEmpty()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ConfirmDialog(title: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = { TextButton(onClick = { onConfirm() }) { Text(confirm, color = Theme.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

fun shareFile(ctx: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = if (Importer.isVideo(file.name)) "video/*" else "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, "Share song").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {}
}

fun shareText(ctx: Context, text: String) {
    val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
    ctx.startActivity(Intent.createChooser(i, "Send the link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun openLink(ctx: Context, url: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
}

@Composable
fun ArtistAvatar(name: String, size: androidx.compose.ui.unit.Dp = 48.dp) {
    val url = vy.images.url(name)
    Box(Modifier.size(size).clip(CircleShape), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.linearGradient(listOf(Theme.seedColor(name), Theme.seedColor(name, 0.7f, 0.42f, 0.08f)))
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                name.trim().take(1).ifEmpty { "?" }.uppercase(), color = Color.White.copy(alpha = 0.9f),
                fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold
            )
        }
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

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
        Modifier.fillMaxWidth().clickable { player.play(list, index) }.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverView(track.artist + track.title, 46.dp, icon = if (track.isVideo) Icons.Filled.Movie else Icons.Filled.MusicNote)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) Theme.accent else Theme.text
            )
            MutedText(store.displayArtist(track))
        }
        if (isCurrent && player.isPlaying) Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = Theme.accent, modifier = Modifier.size(18.dp))
        IconButton(onClick = { store.setFav(track.id, !fav) }) {
            Icon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favorite", tint = if (fav) Theme.accent else Theme.muted)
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
                if (f != null) DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; shareFile(ctx, f) })
                if (store.isAdmin) {
                    DropdownMenuItem(text = { Text("Delete from library", color = Theme.accent) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
    }
    if (showPicker) PlaylistPickerDialog(track.id) { showPicker = false }
    if (confirmDelete) {
        ConfirmDialog("Delete \"${track.title}\" from the library?", "Delete", { confirmDelete = false }) {
            confirmDelete = false
            player.forget(track.id)
            store.deleteTrack(track.id)
        }
    }
}

// ---------- add to playlist ----------
@Composable
fun PlaylistPickerDialog(trackID: Int, onDismiss: () -> Unit) {
    val store = vy.store
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            Column {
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
                            onDismiss()
                        }
                    ) { Text("Create") }
                }
                Spacer(Modifier.height(10.dp))
                val pls = store.playlists()
                if (pls.isEmpty()) MutedText("No playlists yet.", size = 14)
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(pls, key = { it.id }) { p ->
                        Row(
                            Modifier.fillMaxWidth().clickable { store.addToPlaylist(p.id, trackID); onDismiss() }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(p.name, modifier = Modifier.weight(1f))
                            if (p.trackIDs.contains(trackID)) Icon(Icons.Filled.Check, null, tint = Theme.accent)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

// ---------- a list of songs (all, favourites, top, recent, playlist, genre) ----------
@Composable
fun SongListScreen(kind: LibKind, title: String) {
    val store = vy.store
    val player = vy.player
    var search by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pid = (kind as? LibKind.PlaylistK)?.id
    val list = store.tracks(kind, search)

    Page(title, onBack = { Nav.pop() }, actions = {
        if (pid != null) {
            var m by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { m = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(expanded = m, onDismissRequest = { m = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { m = false; renaming = true })
                    DropdownMenuItem(text = { Text("Delete playlist", color = Theme.accent) }, onClick = { m = false; confirmDelete = true })
                }
            }
        }
    }) {
        SearchField(search, { search = it }, "Search songs")
        LazyColumn(Modifier.fillMaxSize()) {
            if (list.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PillButton("Play", Modifier.weight(1f), icon = Icons.Filled.PlayArrow) { player.shuffle = false; player.play(list, 0) }
                        PillButton("Shuffle", Modifier.weight(1f), filled = false, icon = Icons.Filled.Shuffle) {
                            player.shuffle = true; player.play(list, list.indices.random())
                        }
                    }
                }
            } else {
                item {
                    MutedText(
                        if (search.isEmpty()) "No songs here yet." else "No songs match your search.",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp), size = 15, align = TextAlign.Center
                    )
                }
            }
            itemsIndexed(list, key = { _, t -> t.id }) { i, t -> TrackRow(t, list, i, pid) }
        }
    }
    if (renaming && pid != null) {
        TextPromptDialog("Rename playlist", title, "Save", { renaming = false }) { n -> store.renamePlaylist(pid, n); renaming = false; Nav.pop() }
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
fun ArtistListScreen() {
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
fun ArtistDetailScreen(name: String) {
    val store = vy.store
    val player = vy.player
    val list = store.tracks(LibKind.ArtistK(name))
    val following = store.isFollowing(name)
    Page(name, onBack = { Nav.pop() }) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ArtistAvatar(name, 130.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(name, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    MutedText("${list.size} song${if (list.size == 1) "" else "s"}", size = 14)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
fun GenreListScreen() {
    val g = vy.store.genres()
    Page("Styles", onBack = { Nav.pop() }) {
        LazyColumn(Modifier.fillMaxSize()) {
            if (g.isEmpty()) {
                item {
                    MutedText(
                        "Styles appear here once your songs have been grouped (needs the genre tag or an internet connection).",
                        modifier = Modifier.padding(16.dp), size = 15
                    )
                }
            }
            items(g, key = { it.name }) { x ->
                Row(
                    Modifier.fillMaxWidth().clickable { Nav.push(SongListS(LibKind.GenreK(x.name), x.name)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverView(x.name, 46.dp, icon = Icons.Filled.Style)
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
fun LibraryHomeScreen() {
    val store = vy.store
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var newPlaylist by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var addMenu by remember { mutableStateOf(false) }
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

    fun runImport(uris: List<Uri>) {
        busy = true
        scope.launch {
            val r = Importer.importUris(ctx, uris, store)
            busy = false
            info = "${r.added} song${if (r.added == 1) "" else "s"} added" +
                (if (r.skipped > 0) ", ${r.skipped} skipped (duplicates or not music)" else "") + "."
            background()
        }
    }

    fun importDevice() {
        busy = true
        scope.launch {
            val r = Importer.importDeviceMusic(ctx, store)
            busy = false
            info = "${r.added} song${if (r.added == 1) "" else "s"} added from this phone" +
                (if (r.skipped > 0) ", ${r.skipped} skipped (duplicates)" else "") + "."
            background()
        }
    }

    fun scanFolder() {
        busy = true
        scope.launch {
            val n = Importer.scanLibraryFolder(store)
            busy = false
            info = if (n == 0) "No new songs found in the Vyrel Library folder." else "$n new song${if (n == 1) "" else "s"} found and added."
            background()
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) runImport(uris)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) importDevice()
        else info = "Vyrel is not allowed to read the music on this phone. Allow it in Settings > Apps > Vyrel > Permissions."
    }
    fun audioPermission() = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO
    else android.Manifest.permission.READ_EXTERNAL_STORAGE

    LaunchedEffect(Unit) { background() }

    Page("Library", actions = {
        if (store.isAdmin) {
            Box {
                IconButton(onClick = { addMenu = true }) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Theme.accent)
                    else Icon(Icons.Filled.AddCircle, "Add songs", tint = Theme.accent)
                }
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    DropdownMenuItem(text = { Text("Import from Files") }, leadingIcon = { Icon(Icons.Filled.FolderOpen, null) },
                        onClick = { addMenu = false; filePicker.launch(arrayOf("audio/*", "video/mp4")) })
                    DropdownMenuItem(text = { Text("Import music on this phone") }, leadingIcon = { Icon(Icons.Filled.MusicNote, null) },
                        onClick = {
                            addMenu = false
                            if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, audioPermission()) == android.content.pm.PackageManager.PERMISSION_GRANTED) importDevice()
                            else permission.launch(audioPermission())
                        })
                    DropdownMenuItem(text = { Text("Scan Vyrel Library folder") }, leadingIcon = { Icon(Icons.Filled.Sync, null) },
                        onClick = { addMenu = false; scanFolder() })
                }
            }
        }
    }) {
        SearchField(search, { search = it }, "Search your songs")
        LazyColumn(Modifier.fillMaxSize()) {
            if (search.isNotEmpty()) {
                val found = store.tracks(LibKind.All, search)
                if (found.isEmpty()) item { MutedText("No songs match your search.", Modifier.padding(16.dp), 15) }
                itemsIndexed(found, key = { _, t -> t.id }) { i, t -> TrackRow(t, found, i) }
            } else {
                item {
                    NavRow("All songs", Icons.Filled.LibraryMusic, "${stats.songs}") { Nav.push(SongListS(LibKind.All, "All songs")) }
                    NavRow("Favorites", Icons.Filled.Favorite, "${stats.favorites}") { Nav.push(SongListS(LibKind.Fav, "Favorites")) }
                    NavRow("Top played", Icons.Filled.BarChart) { Nav.push(SongListS(LibKind.Top, "Top played")) }
                    NavRow("Recently added", Icons.Filled.History) { Nav.push(SongListS(LibKind.Recent, "Recently added")) }
                    NavRow("Artists", Icons.Filled.People, "${store.artists().size}") { Nav.push(ArtistListS) }
                    NavRow("Styles", Icons.Filled.Style, "${store.genres().size}") { Nav.push(GenreListS) }
                    val active = vy.downloads.activeCount
                    NavRow("Downloads", Icons.Filled.Download, if (active > 0) "$active active" else "") { Nav.push(DownloadsS) }
                    NavRow("Share to phone", Icons.Filled.SettingsInputAntenna) { Nav.push(ShareS) }
                    SectionLabel("Playlists")
                }
                items(store.playlists(), key = { "pl" + it.id }) { p ->
                    Row(
                        Modifier.fillMaxWidth().clickable { Nav.push(SongListS(LibKind.PlaylistK(p.id), p.name)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverView(p.name, 42.dp, icon = Icons.AutoMirrored.Filled.PlaylistAdd)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            MutedText("${p.trackIDs.size} songs", size = 12)
                        }
                    }
                }
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { newPlaylist = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AddCircle, null, tint = Theme.accent)
                        Spacer(Modifier.width(12.dp))
                        Text("New playlist", color = Theme.accent, fontWeight = FontWeight.SemiBold)
                    }
                    if (stats.songs == 0) {
                        EmptyBlock(
                            Icons.Filled.MusicNote, "Your library is empty",
                            if (store.isAdmin) "Use the + button to import songs from the Files app or from the music on this phone, or download free music from Explore."
                            else "Only the admin account can add songs to the library."
                        )
                    }
                }
            }
        }
    }
    InfoDialog(info, { info = null })
    if (newPlaylist) TextPromptDialog("New playlist", "", "Create", { newPlaylist = false }) { n -> store.createPlaylist(n); newPlaylist = false }
}
