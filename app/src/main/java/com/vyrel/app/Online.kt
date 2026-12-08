package com.vyrel.app

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class OnlineItem(val id: String, val title: String, val creator: String, val license: String)

data class FreeEntry(
    val artist: String, val title: String, val license: String, val source: String,
    val genre: String, val url: String, val item: OnlineItem?, val key: String
)

data class TrendSong(val rank: Int, val title: String, val artist: String, val preview: String)

data class FreePick(val artist: String, val genre: String, val item: OnlineItem)

object OnlineMusic {
    private val noise = setOf("official", "video", "audio", "lyrics", "lyric", "mp3", "download", "hd", "hq", "ft", "feat", "featuring", "explicit")
    private const val TOKEN_SPLIT = """[^\p{L}\p{N}]+"""

    fun queryWords(query: String): List<String> {
        val all = ArrayList<String>()
        val kept = ArrayList<String>()
        for (w in Rx.split(query.lowercase(), TOKEN_SPLIT, false)) {
            if (w.isEmpty()) continue
            all.add(w)
            if (!noise.contains(w)) kept.add(w)
        }
        return if (kept.isEmpty()) all else kept
    }

    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    fun wordScore(w: String, tokens: List<String>): Double {
        var best = 0.0
        for (t in tokens) {
            if (t == w) return 1.0
            if (w.length >= 3 && (t.startsWith(w) || (t.length >= 3 && w.startsWith(t)))) best = maxOf(best, 0.9)
            if (w.length >= 4 && t.length >= 4) {
                val d = editDistance(w, t)
                if (d <= 1) best = maxOf(best, 0.85)
                else if (d == 2 && w.length >= 7) best = maxOf(best, 0.7)
            }
        }
        return best
    }

    private fun licenseText(lic: String, other: String): String {
        if (lic.contains("publicdomain")) return "Public domain"
        if (lic.contains("creativecommons")) return "Creative Commons"
        return other
    }

    private suspend fun runQuery(q: String, res: MutableList<OnlineItem>, seen: MutableSet<String>) {
        val url = "https://archive.org/advancedsearch.php?q=${Net.enc(q)}&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=licenseurl&rows=100&page=1&output=json"
        val j = Net.json(url, 25000)
        val root = Net.dict(j)
        for (d in Net.array(Net.dict(root?.opt("response"))?.opt("docs"))) {
            val id = Net.str(d, "identifier")
            if (id.isEmpty() || seen.contains(id)) continue
            seen.add(id)
            res.add(OnlineItem(id, Net.str(d, "title"), Net.str(d, "creator"), licenseText(Net.str(d, "licenseurl"), "see item page")))
        }
    }

    suspend fun search(query: String): List<OnlineItem> {
        val words = queryWords(query)
        if (words.isEmpty()) return emptyList()
        val res = ArrayList<OnlineItem>()
        val seen = HashSet<String>()

        val parts = ArrayList<String>()
        for ((i, w) in words.withIndex()) {
            var ww = w
            if (i == words.size - 1 && w.length >= 2) ww += "*"
            parts.add("(title:$ww OR creator:$ww)")
        }
        var firstErr: Exception? = null
        try {
            runQuery("(" + parts.joinToString(" AND ") + ") AND mediatype:audio", res, seen)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { firstErr = e }

        if (res.size < 15) {
            val anyTerms = words.filter { it.length >= 2 }.map { if (it.length >= 4) "$it~" else it }
            if (anyTerms.isNotEmpty()) {
                val terms = anyTerms.joinToString(" OR ")
                try {
                    runQuery("(title:($terms) OR creator:($terms)) AND mediatype:audio", res, seen)
                    firstErr = null
                } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
                    if (res.isEmpty() && firstErr == null) firstErr = e
                    try {
                        val plain = words.filter { it.length >= 2 }.joinToString(" OR ")
                        if (plain.isNotEmpty()) runQuery("(title:($plain) OR creator:($plain)) AND mediatype:audio", res, seen)
                        firstErr = null
                    } catch (e2: kotlinx.coroutines.CancellationException) { throw e2 } catch (e2: Exception) {
                        if (res.isEmpty()) firstErr = e2
                    }
                }
            }
        }
        if (res.isEmpty() && firstErr != null) throw firstErr

        val phrase = words.joinToString(" ")
        val scored = ArrayList<Pair<Double, OnlineItem>>()
        for (it in res) {
            val tokens = Rx.split((it.title + " " + it.creator).lowercase(), TOKEN_SPLIT, false).filter { t -> t.isNotEmpty() }
            var sum = 0.0
            for (w in words) sum += wordScore(w, tokens)
            var sc = sum / words.size
            if (tokens.joinToString(" ").contains(phrase)) sc += 0.15
            scored.add(Pair(sc, it))
        }
        val ordered = scored.sortedByDescending { it.first }
        val good = ordered.count { it.first >= 0.5 }
        val out = ArrayList<OnlineItem>()
        for ((s, it) in ordered) {
            if (good > 0 && s < 0.5) break
            if (s <= 0) continue
            out.add(it)
            if (out.size >= 100) break
        }
        return out
    }

    suspend fun audioFiles(id: String): List<String> {
        val j = Net.json("https://archive.org/metadata/${Net.enc(id)}", 20000)
        val root = Net.dict(j)
        val mp3 = ArrayList<String>()
        val mp3Low = ArrayList<String>()
        val other = ArrayList<String>()
        for (d in Net.array(root?.opt("files"))) {
            val n = Net.str(d, "name")
            val ln = n.lowercase()
            val fmt = Net.str(d, "format").lowercase()
            if (Net.str(d, "source").lowercase() == "metadata") continue
            if (ln.endsWith(".mp3") && fmt.contains("mp3")) {
                if (fmt.contains("64kbps")) mp3Low.add(n) else mp3.add(n)
            } else if (ln.endsWith(".m4a") || ln.endsWith(".flac") || ln.endsWith(".wav") || ln.endsWith(".aac")) {
                other.add(n)
            }
        }
        if (mp3.isNotEmpty()) return mp3
        if (mp3Low.isNotEmpty()) return mp3Low
        return other
    }

    fun downloadURL(id: String, file: String): String {
        val path = file.split("/").joinToString("/") { Net.enc(it) }
        return "https://archive.org/download/${Net.enc(id)}/$path"
    }
}

object TrendingData {
    val countries: List<Pair<String, String>> = listOf(
        "world" to "Worldwide", "ug" to "Uganda", "ke" to "Kenya", "tz" to "Tanzania", "ng" to "Nigeria", "gh" to "Ghana",
        "za" to "South Africa", "us" to "United States", "gb" to "United Kingdom", "ca" to "Canada", "fr" to "France",
        "de" to "Germany", "br" to "Brazil", "in" to "India", "au" to "Australia"
    )

    suspend fun chartSongs(): List<TrendSong> {
        val res = ArrayList<TrendSong>()
        val j = Net.json("https://api.deezer.com/chart/0/tracks?limit=25")
        var n = 0
        for (d in Net.array(Net.dict(j)?.opt("data"))) {
            val title = Net.str(d, "title")
            if (title.isEmpty()) continue
            n++
            res.add(TrendSong(n, title, Net.str(Net.dict(d.opt("artist")), "name"), Net.str(d, "preview")))
        }
        return res
    }

    private suspend fun appleChart(cc: String): List<TrendSong> {
        val url = "https://rss.marketingtools.apple.com/api/v2/${cc.lowercase()}/music/most-played/25/songs.json"
        val j = Net.json(url)
        val rows = Net.array(Net.dict(Net.dict(j)?.opt("feed"))?.opt("results"))
        val res = ArrayList<TrendSong>()
        var n = 0
        for (d in rows) {
            val title = Net.str(d, "name")
            if (title.isEmpty()) continue
            n++
            res.add(TrendSong(n, title, Net.str(d, "artistName"), ""))
        }
        return res
    }

    suspend fun chartFor(country: String): Pair<List<TrendSong>, String> {
        var note = ""
        if (country != "world") {
            val a = try { appleChart(country) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
            if (a != null && a.isNotEmpty()) return Pair(a, "")
            note = "No chart for that country right now - showing the worldwide chart."
        }
        return Pair(chartSongs(), note)
    }

    suspend fun findPreview(artist: String, title: String): String {
        val t = Rx.replace(title, """\s*[\(\[].*?[\)\]]""", "").trim()
        val a = (Rx.split(artist, """\s*(?:&|,| feat\.? | ft\.? | x )\s*""").firstOrNull() ?: artist).trim()
        for (q in listOf("artist:\"$a\" track:\"$t\"", "$a $t")) {
            try {
                val rows = Net.json("https://api.deezer.com/search?q=${Net.enc(q)}&limit=1")
                for (d in Net.array(Net.dict(rows)?.opt("data"))) {
                    val p = Net.str(d, "preview")
                    if (p.isNotEmpty()) return p
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { }
        }
        return ""
    }

    private fun termsFor(genre: String): List<String> {
        val g = genre.lowercase()
        val t = ArrayList<String>()
        fun add(s: String) { if (!t.contains(s)) t.add(s) }
        if (g.contains("hip") || g.contains("rap")) add("hip hop")
        if (g.contains("electro") || g.contains("dance") || g.contains("house") || g.contains("techno")) add("electronic")
        if (g.contains("pop")) add("pop")
        if (g.contains("rock") || g.contains("metal") || g.contains("punk") || g.contains("indie")) add("rock")
        if (g.contains("reggae") || g.contains("dancehall")) add("reggae")
        if (g.contains("jazz") || g.contains("blues")) add("jazz")
        if (g.contains("soul") || g.contains("r&b") || g.contains("rnb")) add("soul")
        if (g.contains("afro") || g.contains("african") || g.contains("world") || g.contains("latin")) add("world")
        if (g.contains("classical") || g.contains("folk") || g.contains("acoustic")) add("acoustic")
        if (g.contains("gospel") || g.contains("ambient") || g.contains("chill")) add("ambient")
        return t
    }

    suspend fun netlabelItems(term: String, limit: Int, avoid: Set<String>): List<FreePick> {
        val res = ArrayList<FreePick>()
        val seen = HashSet<String>()
        val baseQ = "collection:netlabels AND mediatype:audio AND subject:(\"$term\")"
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        cal.add(Calendar.MONTH, -18)
        val since = f.format(cal.time)
        val toDate = f.format(Date(System.currentTimeMillis() + 2 * 86400000L))
        var got = 0
        for (pass in 1..2) {
            val q = if (pass == 1) "$baseQ AND publicdate:[$since TO $toDate]" else baseQ
            val srt = if (pass == 1) "downloads+desc" else "publicdate+desc"
            val url = "https://archive.org/advancedsearch.php?q=${Net.enc(q)}&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=licenseurl&rows=30&page=1&output=json&sort%5B%5D=$srt"
            try {
                val root = Net.json(url, 20000)
                for (d in Net.array(Net.dict(Net.dict(root)?.opt("response"))?.opt("docs"))) {
                    val creator = Net.str(d, "creator")
                    val id = Net.str(d, "identifier")
                    if (creator.isEmpty() || id.isEmpty() || seen.contains(creator.lowercase()) || avoid.contains(creator.lowercase())) continue
                    seen.add(creator.lowercase())
                    val lic = Net.str(d, "licenseurl")
                    val license = if (lic.contains("publicdomain")) "Public domain" else if (lic.contains("creativecommons")) "Creative Commons" else "Free (netlabel)"
                    res.add(FreePick(creator, term, OnlineItem(id, Net.str(d, "title"), creator, license)))
                    got++
                    if (got >= limit) break
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { }
            if (got > 0) break
        }
        return res
    }

    suspend fun freePicks(libraryGenres: List<String>, libraryArtists: List<String>): Pair<List<FreePick>, String> {
        var termList = ArrayList<String>()
        for (g in libraryGenres) for (t in termsFor(g)) if (!termList.contains(t)) termList.add(t)
        val note: String
        if (termList.isEmpty()) {
            termList = arrayListOf("electronic", "hip hop", "pop", "rock")
            note = "Popular free music (add more songs and this will follow your taste)"
        } else {
            note = "From the genres in your library: " + termList.take(5).joinToString(", ")
        }
        val mine = libraryArtists.map { it.lowercase() }.toSet()
        val res = ArrayList<FreePick>()
        for (t in termList.take(5)) {
            if (res.size >= 12) break
            res.addAll(netlabelItems(t, 4, mine))
        }
        return Pair(res, note)
    }
}

object FreeMusicData {
    data class Genre(val name: String, val cc: String, val ia: String)

    val genres: List<Genre> = listOf(
        Genre("Hip hop", "hip_hop", "hip hop"), Genre("Electronic", "electronic", "electronic"), Genre("Pop", "pop", "pop"),
        Genre("Rock", "rock", "rock"), Genre("Chill / Ambient", "chill", "ambient"), Genre("R&B / Soul", "soul", "soul"),
        Genre("Reggae", "reggae", "reggae"), Genre("Jazz", "jazz", "jazz"), Genre("Acoustic", "acoustic", "acoustic"),
        Genre("Instrumental", "instrumental", "instrumental"), Genre("Afro / World", "world", "world")
    )

    suspend fun ccMixter(tag: String, genre: String, maxCount: Int): List<FreeEntry> {
        val url = "https://ccmixter.org/api/query?f=json&reqtags=remix&tags=${Net.enc(tag)}&sort=date&ord=desc&limit=60"
        val j = Net.json(url)
        val res = ArrayList<FreeEntry>()
        val perArtist = HashMap<String, Int>()
        for (d in Net.array(j)) {
            var mp3 = ""
            for (f in Net.array(d.opt("files"))) {
                val du = Net.str(f, "download_url")
                val q = du.indexOf('?')
                val clean = if (q >= 0) du.substring(0, q) else du
                if (du.isNotEmpty() && clean.lowercase().endsWith(".mp3")) { mp3 = du; break }
            }
            if (mp3.isEmpty()) continue
            val title = Net.str(d, "upload_name")
            var artist = Net.str(d, "user_real_name")
            if (artist.isEmpty()) artist = Net.str(d, "user_name")
            if (title.isEmpty() || artist.isEmpty()) continue
            val lic = Net.str(d, "license_name")
            val n = perArtist[artist.lowercase()] ?: 0
            if (n >= 2) continue
            perArtist[artist.lowercase()] = n + 1
            res.add(FreeEntry(artist, title, if (lic.isEmpty()) "Creative Commons" else "CC $lic", "ccMixter", genre, mp3, null, "cc:$mp3"))
            if (res.size >= maxCount) break
        }
        return res
    }

    suspend fun netlabel(term: String, genre: String): List<FreeEntry> {
        val picks = TrendingData.netlabelItems(term, 14, emptySet())
        return picks.map {
            FreeEntry(it.artist, it.item.title, it.item.license, "Internet Archive", genre, "", it.item, "ia:" + it.item.id)
        }
    }

    suspend fun load(genreIndex: Int): List<FreeEntry> {
        val g = genres[genreIndex]
        var a: List<FreeEntry> = emptyList()
        var firstErr: Exception? = null
        try { a = ccMixter(g.cc, g.name, 14) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { firstErr = e }
        val b = netlabel(g.ia, g.name)
        if (a.isEmpty() && b.isEmpty() && firstErr != null) throw firstErr
        val res = ArrayList<FreeEntry>()
        var i = 0
        while (i < a.size || i < b.size) {
            if (i < a.size) res.add(a[i])
            if (i < b.size) res.add(b[i])
            i++
        }
        return res
    }
}
