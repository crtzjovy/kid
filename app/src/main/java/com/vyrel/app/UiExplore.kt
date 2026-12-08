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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

object TrendCache {
    var country = ""
    var songs: List<TrendSong> = emptyList()
    var note = ""
    var picks: List<FreePick> = emptyList()
    var picksNote = ""
}

// ---------- Explore ----------
@Composable
fun ExploreView() {
    var query by remember { mutableStateOf("") }
    var recent by remember { mutableStateOf(Prefs.loadRecent()) }

    fun go(q: String) {
        val t = q.trim()
        if (t.isNotEmpty()) Nav.push(OnlineSearchS(t))
    }

    Page("Explore") {
        SearchField(query, { query = it }, "Search free music", onSearch = { go(query) })
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { Nav.push(FreeMusicS) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverView("free", 44.dp, icon = Icons.Filled.CardGiftcard)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Free music by style", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        MutedText("Creative Commons and public-domain songs", size = 12)
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { Nav.push(DownloadsS) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverView("dl", 44.dp, icon = Icons.Filled.Download)
                    Spacer(Modifier.width(12.dp))
                    Text("Downloads", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (recent.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("RECENT SEARCHES", color = Theme.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { Prefs.clearRecent(); recent = emptyList() }) { Text("Clear") }
                    }
                }
                items(recent, key = { "r" + it }) { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { go(r) }.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AccessTime, null, tint = Theme.muted)
                        Spacer(Modifier.width(12.dp))
                        Text(r, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { Prefs.removeRecent(r); recent = Prefs.loadRecent() }) {
                            Icon(Icons.Filled.Close, "Remove", tint = Theme.muted)
                        }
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
fun OnlineSearchView(initialQuery: String) {
    val store = vy.store
    val dl = vy.downloads
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<OnlineItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf(false) }

    fun doSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        Prefs.saveRecent(q)
        loading = true
        error = ""
        searched = true
        scope.launch {
            val r = attempt { OnlineMusic.search(q) }
            r.onSuccess { results = it }
            r.onFailure { results = emptyList(); error = Net.friendlyError(it) }
            loading = false
        }
    }
    LaunchedEffect(Unit) { if (initialQuery.isNotEmpty()) doSearch() }

    Page("Search", onBack = { Nav.pop() }) {
        SearchField(query, { query = it }, "Artist or song", onSearch = { doSearch() })
        LazyColumn(Modifier.fillMaxSize()) {
            if (loading) item { Loading("Searching...") }
            if (error.isNotEmpty()) item { Text(error, color = Theme.accent, modifier = Modifier.padding(16.dp)) }
            if (searched && !loading && results.isEmpty() && error.isEmpty()) {
                item { MutedText("Nothing free was found for \"${query.trim()}\". Try fewer words or another spelling.", Modifier.padding(16.dp), size = 15) }
            }
            if (!store.isAdmin && results.isNotEmpty()) {
                item { MutedText("Only the admin account can download music into the library.", Modifier.padding(16.dp)) }
            }
            items(results, key = { it.id }) { r ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView(r.creator + r.title, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title.ifEmpty { r.id }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        MutedText("${r.creator}  ${r.license}", size = 12, maxLines = 1)
                    }
                    if (store.isAdmin) {
                        IconButton(onClick = { dl.enqueueItem(r) }) { Icon(Icons.Filled.Download, "Download", tint = Theme.accent) }
                    }
                }
            }
        }
    }
}

@Composable
fun FreeMusicView() {
    val store = vy.store
    val dl = vy.downloads
    val player = vy.player
    var index by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<FreeEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    LaunchedEffect(index) {
        loading = true
        error = ""
        entries = emptyList()
        val r = attempt { FreeMusicData.load(index) }
        r.onSuccess { entries = it }
        r.onFailure { error = Net.friendlyError(it) }
        loading = false
    }

    Page("Free music", onBack = { Nav.pop() }) {
        LazyRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Spacer(Modifier.width(8.dp)) }
            itemsIndexed(FreeMusicData.genres) { i, g ->
                val sel = i == index
                Box(
                    Modifier.clip(CircleShape).background(if (sel) Theme.accent else Theme.raised)
                        .clickable { index = i }.padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(g.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (sel) Color.White else Theme.text)
                }
            }
            item { Spacer(Modifier.width(8.dp)) }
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
                        MutedText("${e.artist}  ${e.license}", size = 12, maxLines = 1)
                        MutedText(e.source, size = 11)
                    }
                    if (e.url.isNotEmpty()) {
                        IconButton(onClick = { player.playPreview(e.title, e.artist, e.url, 0) }) {
                            Icon(Icons.Filled.PlayCircleOutline, "Play", tint = Theme.muted)
                        }
                    }
                    if (store.isAdmin) {
                        IconButton(onClick = {
                            val item = e.item
                            if (item != null) dl.enqueueItem(item)
                            else if (e.url.isNotEmpty()) dl.enqueueFile(e.title, e.artist, e.url)
                        }) { Icon(Icons.Filled.Download, "Download", tint = Theme.accent) }
                    }
                }
            }
        }
    }
}

// ---------- Trending ----------
@Composable
fun TrendingView() {
    val store = vy.store
    val player = vy.player
    val dl = vy.downloads
    val scope = rememberCoroutineScope()
    val country = Prefs.country
    val countryName = TrendingData.countries.firstOrNull { it.first == country }?.second ?: "Worldwide"
    var songs by remember { mutableStateOf(if (TrendCache.country == country) TrendCache.songs else emptyList()) }
    var note by remember { mutableStateOf(if (TrendCache.country == country) TrendCache.note else "") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var rowMessage by remember { mutableStateOf("") }
    var picks by remember { mutableStateOf(TrendCache.picks) }
    var picksNote by remember { mutableStateOf(TrendCache.picksNote) }
    var picksLoading by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    suspend fun loadChart() {
        loading = true
        error = ""
        val r = attempt { TrendingData.chartFor(country) }
        r.onSuccess {
            songs = it.first
            note = it.second
            TrendCache.country = country
            TrendCache.songs = it.first
            TrendCache.note = it.second
        }
        r.onFailure { error = Net.friendlyError(it) }
        loading = false
    }

    suspend fun loadPicks() {
        picksLoading = true
        val r = attempt { TrendingData.freePicks(store.genres().map { it.name }, store.artists().map { it.name }) }
        r.onSuccess {
            picks = it.first
            picksNote = it.second
            TrendCache.picks = it.first
            TrendCache.picksNote = it.second
        }
        picksLoading = false
    }

    LaunchedEffect(country) { if (TrendCache.country != country || songs.isEmpty()) loadChart() }
    LaunchedEffect(Unit) { if (picks.isEmpty()) loadPicks() }

    Page("Trending", actions = {
        IconButton(onClick = { scope.launch { loadChart(); loadPicks() } }) { Icon(Icons.Filled.Refresh, "Refresh") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.Public, "Country") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                for ((code, name) in TrendingData.countries) {
                    DropdownMenuItem(
                        text = { Text(name, color = if (code == country) Theme.accent else Theme.text) },
                        onClick = { menu = false; Prefs.setCountry(code) }
                    )
                }
            }
        }
    }) {
        LazyColumn(Modifier.fillMaxSize()) {
            item { SectionLabel("Top songs - $countryName") }
            if (loading && songs.isEmpty()) item { Loading("Loading the chart...") }
            if (error.isNotEmpty()) item { Text(error, color = Theme.accent, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            if (note.isNotEmpty()) item { MutedText(note, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            if (rowMessage.isNotEmpty()) item { Text(rowMessage, color = Theme.accent, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
            items(songs, key = { "s" + it.rank }) { s ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        rowMessage = ""
                        scope.launch {
                            var url = s.preview
                            if (url.isEmpty()) url = TrendingData.findPreview(s.artist, s.title)
                            if (url.isEmpty()) rowMessage = "No preview found for \"${s.title}\"."
                            else player.playPreview(s.title, s.artist, url)
                        }
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${s.rank}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Theme.muted, modifier = Modifier.width(30.dp))
                    CoverView(s.artist + s.title, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MutedText(s.artist, maxLines = 1)
                    }
                    Icon(Icons.Filled.PlayCircleOutline, null, tint = Theme.accent)
                }
            }
            item { MutedText("Tap a song to hear a 30-second preview.", Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }

            item { SectionLabel("Free for you") }
            if (picksLoading && picks.isEmpty()) item { Loading("Finding free music...") }
            items(picks, key = { "p" + it.item.id }) { p ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverView(p.artist, 44.dp, icon = Icons.Filled.CardGiftcard)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.item.title.ifEmpty { p.item.id }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        MutedText("${p.artist}  ${p.item.license}", size = 12, maxLines = 1)
                    }
                    if (store.isAdmin) {
                        IconButton(onClick = { dl.enqueueItem(p.item) }) { Icon(Icons.Filled.Download, "Download", tint = Theme.accent) }
                    }
                }
            }
            item {
                MutedText(
                    if (store.isAdmin) picksNote else "Only the admin account can download music into the library.",
                    Modifier.padding(16.dp)
                )
            }
        }
    }
}

// ---------- Downloads ----------
@Composable
fun DownloadRow(job: DownloadJob) {
    val dl = vy.downloads
    val store = vy.store
    val player = vy.player
    val icon = when (job.status) {
        "Done" -> Icons.Filled.Check
        "Failed" -> Icons.Filled.ErrorOutline
        "Cancelled" -> Icons.Filled.Close
        else -> Icons.Filled.Download
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CoverView(job.title, 46.dp, icon = icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(job.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (job.status == "Downloading") {
                Spacer(Modifier.size(4.dp))
                LinearProgressIndicator(
                    progress = { job.percent / 100f }, modifier = Modifier.fillMaxWidth(),
                    color = Theme.accent, trackColor = Theme.raised
                )
                MutedText("${job.percent}%  ${job.detail}", size = 12, maxLines = 1)
            } else {
                val sub = if (job.status == "Done" || job.status == "Queued") "${job.status}  ${job.detail}" else job.detail.ifEmpty { job.status }
                MutedText(sub, size = 12, color = if (job.status == "Failed") Theme.accent else Theme.muted, maxLines = 2)
            }
        }
        if (job.isActive) {
            IconButton(onClick = { dl.cancel(job) }) { Icon(Icons.Filled.Cancel, "Cancel", tint = Theme.muted) }
        } else if (job.savedIDs.isNotEmpty()) {
            IconButton(onClick = {
                val list = job.savedIDs.mapNotNull { store.track(it) }
                if (list.isNotEmpty()) player.play(list, 0)
            }) { Icon(Icons.Filled.PlayCircle, "Play", tint = Theme.accent) }
        }
    }
}

@Composable
fun DownloadsView() {
    val dl = vy.downloads
    var menu by remember { mutableStateOf(false) }
    Page("Downloads", onBack = { Nav.pop() }, actions = {
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Cancel all") }, onClick = { menu = false; dl.cancelAll() })
                DropdownMenuItem(text = { Text("Clear finished") }, onClick = { menu = false; dl.clearFinished() })
            }
        }
    }) {
        LazyColumn(Modifier.fillMaxSize()) {
            if (dl.jobs.isEmpty()) {
                item {
                    EmptyBlock(
                        Icons.Filled.Download, "No downloads yet",
                        "Songs you download from Search or Free music show up here while they transfer."
                    )
                }
            }
            items(dl.jobs.toList(), key = { it.id }) { j -> DownloadRow(j) }
        }
    }
}
