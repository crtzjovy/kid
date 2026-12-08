package com.vyrel.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class Store(ctx: Context) {
    var data by mutableStateOf(AppData())
        private set
    var currentUser by mutableStateOf<Account?>(null)
        private set
    var showWelcome by mutableStateOf(false)
    var previousLogin by mutableStateOf<Long?>(null)

    private var book: ArtistBook? = null
    private val displayCache = HashMap<Int, String>()
    private var sessionID: String? = null

    val supportDir: File = File(ctx.filesDir, "Vyrel").apply { mkdirs() }
    val libraryDir: File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "Vyrel Library").apply { mkdirs() }
    val listenDir: File = File(supportDir, "listen").apply { mkdirs() }

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val dataFile: File get() = File(supportDir, "data.json")
    private val saver = Executors.newSingleThreadExecutor()
    private val savePending = AtomicBoolean(false)
    @Volatile private var snapshot = AppData()

    init {
        load()
        val saved = Prefs.userID
        if (saved > 0) {
            val a = data.accounts.firstOrNull { it.id == saved }
            if (a != null) {
                currentUser = a
                startSession()
            }
        }
        repairNames()
    }

    private fun load() {
        try {
            if (dataFile.exists()) data = json.decodeFromString(AppData.serializer(), dataFile.readText())
        } catch (e: Exception) {
            // keep an unreadable file as a backup instead of overwriting it
            try { dataFile.copyTo(File(supportDir, "data.broken.json"), overwrite = true) } catch (_: Exception) {}
        }
    }

    private fun save() {
        snapshot = data
        if (savePending.compareAndSet(false, true)) {
            saver.execute {
                savePending.set(false)
                try {
                    val tmp = File(supportDir, "data.json.tmp")
                    tmp.writeText(json.encodeToString(AppData.serializer(), snapshot))
                    tmp.renameTo(dataFile)
                } catch (e: Exception) {
                    android.util.Log.e("Vyrel", "could not save", e)
                }
            }
        }
    }

    private fun mutate(tracksChanged: Boolean = false, f: (AppData) -> AppData) {
        data = f(data)
        if (tracksChanged) { book = null; displayCache.clear() }
        save()
    }

    // ---------- accounts ----------
    fun hash(password: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        var d = (salt + password).toByteArray(Charsets.UTF_8)
        repeat(5000) { d = md.digest(d) }
        return d.joinToString("") { "%02x".format(it) }
    }

    val isAdmin: Boolean get() = currentUser?.isAdmin ?: false
    val userCount: Int get() = data.accounts.size
    private val uid: Int get() = currentUser?.id ?: -1

    fun register(username: String, fullName: String, password: String): String {
        val u = username.trim()
        if (u.length < 3 || u.length > 50) return "Username must be 3 to 50 characters."
        if (!Rx.matches(u, "^[A-Za-z0-9_.-]+$", false)) return "Username may use letters, numbers, . _ - only."
        if (password.length < 4) return "Password must be at least 4 characters."
        if (data.accounts.any { it.username.equals(u, ignoreCase = true) }) return "That username is taken."
        val salt = UUID.randomUUID().toString()
        val acc = Account(
            id = data.nextAccountID, username = u, fullName = fullName.trim(), salt = salt,
            hash = hash(password, salt), isAdmin = data.accounts.isEmpty(), createdAt = System.currentTimeMillis()
        )
        mutate { it.copy(accounts = it.accounts + acc, nextAccountID = it.nextAccountID + 1) }
        return ""
    }

    fun signIn(username: String, password: String): Boolean {
        val u = username.trim().lowercase()
        val i = data.accounts.indexOfFirst { it.username.lowercase() == u }
        if (i < 0) return false
        val a = data.accounts[i]
        if (hash(password, a.salt) != a.hash) return false
        previousLogin = a.lastLogin
        val now = System.currentTimeMillis()
        mutate { d -> d.copy(accounts = d.accounts.mapIndexed { n, x -> if (n == i) x.copy(lastLogin = now) else x }) }
        currentUser = data.accounts[i]
        Prefs.userID = a.id
        startSession()
        showWelcome = true
        return true
    }

    fun signOut() {
        touchSession()
        sessionID = null
        currentUser = null
        showWelcome = false
        Prefs.clearUser()
    }

    // ---------- time spent ----------
    private fun startSession() {
        if (currentUser == null) return
        val now = System.currentTimeMillis()
        val s = UsageSession(UUID.randomUUID().toString(), uid, now, now)
        sessionID = s.id
        mutate { it.copy(sessions = it.sessions + s) }
    }

    fun touchSession() {
        if (currentUser == null) return
        val sid = sessionID
        if (sid == null || data.sessions.none { it.id == sid }) { startSession(); return }
        val now = System.currentTimeMillis()
        mutate { d -> d.copy(sessions = d.sessions.map { if (it.id == sid) it.copy(end = now) else it }) }
    }

    fun usageMinutes(days: Int): List<Int> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val res = IntArray(days)
        for (s in data.sessions) {
            if (s.userID != uid) continue
            val day = Instant.ofEpochMilli(s.start).atZone(zone).toLocalDate()
            val diff = ChronoUnit.DAYS.between(day, today).toInt()
            if (diff in 0 until days) res[days - 1 - diff] += Math.round((s.end - s.start) / 60000.0).toInt()
        }
        return res.toList()
    }

    fun usageTotalMinutes(): Int {
        var ms = 0L
        for (s in data.sessions) if (s.userID == uid) ms += (s.end - s.start)
        return Math.round(ms / 60000.0).toInt()
    }

    data class Stats(val songs: Int, val playlists: Int, val favorites: Int)

    fun userStats() = Stats(data.tracks.size, playlists().size, data.favorites.count { it.userID == uid })

    // ---------- reading ----------
    private fun artistBook(): ArtistBook {
        book?.let { return it }
        val b = ArtistBook(data.tracks)
        book = b
        displayCache.clear()
        return b
    }

    fun displayArtist(t: Track): String {
        if (t.id > 0) displayCache[t.id]?.let { return it }
        val r = artistBook().displayArtist(t)
        if (t.id > 0) displayCache[t.id] = r
        return r
    }

    fun favoriteIDs(): Set<Int> = data.favorites.filter { it.userID == uid }.map { it.trackID }.toSet()
    fun playlists(): List<Playlist> = data.playlists.filter { it.userID == uid }
    fun track(id: Int): Track? = data.tracks.firstOrNull { it.id == id }

    private val ci = String.CASE_INSENSITIVE_ORDER

    fun tracks(kind: LibKind, search: String = ""): List<Track> {
        var list = data.tracks
        when (kind) {
            LibKind.All, LibKind.Top, LibKind.Recent -> {}
            LibKind.Fav -> { val f = favoriteIDs(); list = list.filter { it.id in f } }
            is LibKind.PlaylistK -> {
                val pl = playlists().firstOrNull { it.id == kind.id }
                if (pl != null) {
                    val byID = HashMap<Int, Track>()
                    for (t in data.tracks) if (!byID.containsKey(t.id)) byID[t.id] = t
                    list = pl.trackIDs.mapNotNull { byID[it] }
                } else list = emptyList()
            }
            is LibKind.ArtistK -> {
                val b = artistBook()
                val want = ArtistBook.norm(kind.name)
                list = list.filter { t -> b.pageArtists(t.artist, t.title).any { ArtistBook.norm(it) == want } }
            }
            is LibKind.GenreK -> list = list.filter { it.category == kind.name }
        }

        val words = search.replace("_", " ").lowercase().split(" ").filter { it.isNotEmpty() && it.trim('-').isNotEmpty() }
        if (words.isNotEmpty()) {
            list = list.filter { t ->
                val hay = listOf(t.title, t.artist, t.album, t.genre).map { it.replace("_", " ").lowercase() }
                words.all { w -> hay.any { it.contains(w) } }
            }
        }

        return when (kind) {
            LibKind.Top -> list.sortedWith(compareByDescending<Track> { it.playCount }.thenBy(ci) { it.title })
            LibKind.Recent -> list.sortedWith(compareByDescending<Track> { it.addedOn }.thenByDescending { it.id })
            is LibKind.PlaylistK -> list
            is LibKind.ArtistK, is LibKind.GenreK -> list.sortedWith(compareByDescending<Track> { it.playCount }.thenBy(ci) { it.title })
            else -> list.sortedWith(compareBy<Track, String>(ci) { it.artist }.thenBy(ci) { it.album }.thenBy(ci) { it.title })
        }
    }

    fun artists(): List<NameCount> {
        val b = artistBook()
        val counts = HashMap<String, Int>()
        val disp = HashMap<String, String>()
        for (t in data.tracks) {
            for (a in b.pageArtists(t.artist, t.title)) {
                var key = ArtistBook.norm(a)
                if (key.isEmpty()) key = a.lowercase()
                counts[key] = (counts[key] ?: 0) + 1
                if (!disp.containsKey(key)) disp[key] = a
            }
        }
        val keys = counts.keys.sortedWith { x, y -> ci.compare(disp[x] ?: "", disp[y] ?: "") }
        return keys.map { NameCount(disp[it] ?: it, counts[it] ?: 0) }
    }

    fun genres(): List<NameCount> {
        val counts = HashMap<String, Int>()
        for (t in data.tracks) if (t.category.isNotEmpty()) counts[t.category] = (counts[t.category] ?: 0) + 1
        return counts.map { NameCount(it.key, it.value) }.sortedWith { a, b ->
            when {
                (a.name == "Other") != (b.name == "Other") -> if (b.name == "Other") -1 else 1
                a.count != b.count -> b.count.compareTo(a.count)
                else -> a.name.compareTo(b.name)
            }
        }
    }

    // ---------- favourites, playlists, following ----------
    fun isFav(id: Int): Boolean = data.favorites.any { it.userID == uid && it.trackID == id }

    fun setFav(id: Int, on: Boolean) {
        val u = uid
        mutate { d ->
            val rest = d.favorites.filterNot { it.userID == u && it.trackID == id }
            d.copy(favorites = if (on) rest + FavoriteRow(u, id) else rest)
        }
    }

    fun createPlaylist(name: String): Int {
        val n = name.trim()
        val id = data.nextPlaylistID
        val p = Playlist(id, uid, if (n.isEmpty()) "New playlist" else n)
        mutate { it.copy(playlists = it.playlists + p, nextPlaylistID = it.nextPlaylistID + 1) }
        return id
    }

    fun renamePlaylist(id: Int, name: String) {
        val u = uid
        mutate { d -> d.copy(playlists = d.playlists.map { if (it.id == id && it.userID == u) it.copy(name = name.trim()) else it }) }
    }

    fun deletePlaylist(id: Int) {
        val u = uid
        mutate { d -> d.copy(playlists = d.playlists.filterNot { it.id == id && it.userID == u }) }
    }

    fun addToPlaylist(pid: Int, trackID: Int) {
        val u = uid
        val p = data.playlists.firstOrNull { it.id == pid && it.userID == u } ?: return
        if (p.trackIDs.contains(trackID)) return
        mutate { d -> d.copy(playlists = d.playlists.map { if (it.id == pid && it.userID == u) it.copy(trackIDs = it.trackIDs + trackID) else it }) }
    }

    fun removeFromPlaylist(pid: Int, trackID: Int) {
        val u = uid
        mutate { d -> d.copy(playlists = d.playlists.map { if (it.id == pid && it.userID == u) it.copy(trackIDs = it.trackIDs.filter { x -> x != trackID }) else it }) }
    }

    fun isFollowing(artist: String): Boolean {
        val k = ArtistBook.norm(artist)
        return data.follows.any { it.userID == uid && ArtistBook.norm(it.artist) == k }
    }

    fun setFollowing(artist: String, on: Boolean) {
        val u = uid
        val k = ArtistBook.norm(artist)
        mutate { d ->
            val rest = d.follows.filterNot { it.userID == u && ArtistBook.norm(it.artist) == k }
            d.copy(follows = if (on) rest + FollowRow(u, artist) else rest)
        }
    }

    // ---------- adding / removing songs (admin only) ----------
    private fun dupKey(t: Track) = TextTools.norm(TextTools.primaryArtist(t.artist)) + "|" + TextTools.norm(TextTools.cleanTitle(t.title))

    fun findDuplicate(t: Track): Track? {
        val key = dupKey(t)
        for (o in data.tracks) {
            if (t.fileName.isNotEmpty() && o.fileName == t.fileName) return o
            if (t.mediaID.isNotEmpty() && o.mediaID == t.mediaID) return o
            val k2 = dupKey(o)
            if (key == k2 && key != "|" && (t.durationSec == 0 || o.durationSec == 0 || Math.abs(t.durationSec - o.durationSec) <= 3)) return o
        }
        return null
    }

    fun hasFile(fileName: String) = data.tracks.any { it.fileName == fileName }
    fun hasMedia(mediaID: String) = data.tracks.any { it.mediaID == mediaID }

    fun addTrack(t: Track, allowDuplicate: Boolean = false): Boolean {
        if (!isAdmin) return false
        if (!allowDuplicate && findDuplicate(t) != null) return false
        var n = t.copy(id = data.nextTrackID, addedOn = System.currentTimeMillis())
        if (n.category.isEmpty()) n = n.copy(category = GenreTools.fromTags(n.genre))
        mutate(true) { it.copy(tracks = it.tracks + n, nextTrackID = it.nextTrackID + 1) }
        return true
    }

    fun deleteTrack(id: Int) {
        if (!isAdmin) return
        val t = track(id) ?: return
        if (t.fileName.isNotEmpty()) File(libraryDir, t.fileName).delete()
        mutate(true) { d ->
            d.copy(
                tracks = d.tracks.filterNot { it.id == id },
                favorites = d.favorites.filterNot { it.trackID == id },
                playlists = d.playlists.map { it.copy(trackIDs = it.trackIDs.filter { x -> x != id }) }
            )
        }
    }

    fun fileFor(t: Track): File? {
        if (t.fileName.isEmpty()) return null
        val f = File(libraryDir, t.fileName)
        return if (f.exists()) f else null
    }

    // ---------- plays, lyrics, styles ----------
    private fun updateTrack(id: Int, f: (Track) -> Track) {
        if (data.tracks.none { it.id == id }) return
        mutate { d -> d.copy(tracks = d.tracks.map { if (it.id == id) f(it) else it }) }
    }

    fun incPlays(id: Int) = updateTrack(id) { it.copy(playCount = it.playCount + 1) }

    fun setLyrics(id: Int, text: String) {
        if (!isAdmin) return
        updateTrack(id) { it.copy(lyrics = text, lyricsTried = true) }
    }

    fun saveAutoLyrics(id: Int, text: String) = updateTrack(id) { it.copy(lyrics = text, lyricsTried = true) }
    fun markLyricsTried(id: Int) = updateTrack(id) { it.copy(lyricsTried = true) }
    fun lyricsFor(id: Int): String = track(id)?.lyrics ?: ""

    fun classifyByTags() {
        var changed = false
        val tr = data.tracks.map { t ->
            if (t.category.isEmpty() && t.genre.isNotEmpty()) {
                val c = GenreTools.fromTags(t.genre)
                if (c.isNotEmpty()) { changed = true; t.copy(category = c) } else t
            } else t
        }
        if (changed) mutate(true) { it.copy(tracks = tr) }
    }

    fun pendingGenreArtists(): List<String> {
        val seen = HashSet<String>()
        val res = ArrayList<String>()
        for (t in data.tracks) if (t.category.isEmpty() && seen.add(t.artist)) res.add(t.artist)
        return res
    }

    fun setCategoryForArtist(artist: String, category: String) {
        mutate(true) { d -> d.copy(tracks = d.tracks.map { if (it.artist == artist && it.category.isEmpty()) it.copy(category = category) else it }) }
    }

    private fun repairNames() {
        var changed = false
        val tr = data.tracks.map { t ->
            if (t.artist.isEmpty() || t.artist == "Unknown artist") {
                val old = t.title
                val (a, ti) = TextTools.splitArtistTitle("", TextTools.noEmoji(TextTools.tidyName(old)))
                val title = if (ti.isEmpty()) old else ti
                val newArtist = if (a.isEmpty()) t.artist else a
                if (title != old || newArtist != t.artist) { changed = true; t.copy(title = title, artist = newArtist) } else t
            } else t
        }
        if (changed) mutate(true) { it.copy(tracks = tr) }
    }

    // ---------- duplicates ----------
    fun duplicateGroups(): List<List<Track>> {
        val buckets = LinkedHashMap<String, MutableList<Track>>()
        for (t in data.tracks) {
            val key = dupKey(t)
            if (key == "|") continue
            buckets.getOrPut(key) { ArrayList() }.add(t)
        }
        val groups = ArrayList<List<Track>>()
        for ((_, list) in buckets) {
            if (list.size < 2) continue
            var remaining: List<Track> = list.sortedBy { it.id }
            while (remaining.isNotEmpty()) {
                val first = remaining.first()
                val g = arrayListOf(first)
                val rest = ArrayList<Track>()
                for (o in remaining.drop(1)) {
                    if (first.durationSec == 0 || o.durationSec == 0 || Math.abs(o.durationSec - first.durationSec) <= 3) g.add(o) else rest.add(o)
                }
                remaining = rest
                if (g.size > 1) groups.add(g)
            }
        }
        return groups.sortedBy { it.firstOrNull()?.title ?: "" }
    }

    fun mergeDuplicates(groups: List<List<Track>>): Int {
        if (!isAdmin) return 0
        var removed = 0
        for (g in groups) {
            val ordered = g.sortedWith(
                compareBy<Track> { if (it.fileName.isEmpty()) 1 else 0 }.thenByDescending { it.playCount }.thenBy { it.id }
            )
            val keep = ordered.firstOrNull() ?: continue
            for (other in ordered.drop(1)) {
                val oid = other.id
                val kid = keep.id
                mutate(true) { d ->
                    val favs = d.favorites.map { if (it.trackID == oid) it.copy(trackID = kid) else it }.distinct()
                    val pls = d.playlists.map { it.copy(trackIDs = it.trackIDs.map { x -> if (x == oid) kid else x }.distinct()) }
                    val trs = d.tracks.filterNot { it.id == oid }.map {
                        if (it.id == kid) it.copy(playCount = it.playCount + other.playCount, lyrics = if (it.lyrics.isEmpty()) other.lyrics else it.lyrics) else it
                    }
                    d.copy(favorites = favs, playlists = pls, tracks = trs)
                }
                if (other.fileName.isNotEmpty() && other.fileName != keep.fileName) File(libraryDir, other.fileName).delete()
                removed++
            }
        }
        return removed
    }

    // ---------- Listen clips ----------
    fun clips(): List<ListenItem> = data.clips.filter { it.userID == uid }.sortedByDescending { it.created }
    fun pendingClipCount(): Int = data.clips.count { it.status == "pending" || it.status == "config" }
    fun pendingClips(): List<ListenItem> = data.clips.filter { it.status == "pending" }

    fun addClip(file: String): Int {
        val id = data.nextClipID
        val c = ListenItem(id, uid, System.currentTimeMillis(), file)
        mutate { it.copy(clips = it.clips + c, nextClipID = it.nextClipID + 1) }
        return id
    }

    fun updateClip(id: Int, f: (ListenItem) -> ListenItem) {
        if (data.clips.none { it.id == id }) return
        mutate { d -> d.copy(clips = d.clips.map { if (it.id == id) f(it) else it }) }
    }

    fun removeClip(id: Int) {
        data.clips.firstOrNull { it.id == id }?.let { if (it.clipFile.isNotEmpty()) File(listenDir, it.clipFile).delete() }
        mutate { d -> d.copy(clips = d.clips.filterNot { it.id == id }) }
    }

    fun clearFinishedClips() {
        val u = uid
        val done = data.clips.filter { it.userID == u && it.status != "pending" && it.status != "config" }
        for (c in done) if (c.clipFile.isNotEmpty()) File(listenDir, c.clipFile).delete()
        mutate { d -> d.copy(clips = d.clips.filterNot { it.userID == u && it.status != "pending" && it.status != "config" }) }
    }
}
