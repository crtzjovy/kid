package com.vyrel.app

import kotlinx.coroutines.delay

object GenreTools {
    val cats: List<String> = listOf(
        "Latin", "Reggae & Dancehall", "Amapiano", "Afrobeats", "Hip Hop", "R&B & Soul", "Gospel",
        "Jazz & Blues", "Classical", "Country & Folk", "Rock", "Dance & Electronic", "Pop"
    )
    private val words: List<String> = listOf(
        "latin|latino|reggaeton|salsa|bachata|cumbia|merengue",
        "reggae|dancehall|ragga|dub|ska|roots",
        "amapiano|kwaito|gqom|bacardi",
        "afro|afrobeat|afrobeats|afropop|afrofusion|naija|gengetone|bongo|highlife|african|africa|azonto|afroswing|alte",
        "hip|hop|hiphop|rap|trap|drill|grime",
        "rnb|soul|funk|neosoul|motown",
        "gospel|christian|worship|praise|religious|spiritual|inspirational",
        "jazz|blues|swing|bebop",
        "classical|orchestral|opera|symphony|baroque",
        "country|folk|bluegrass",
        "rock|metal|punk|grunge|alternative|indie|emo|hardcore",
        "dance|electro|electronic|edm|house|techno|trance|dubstep|disco|club",
        "pop|kpop|synthpop"
    )

    fun fromTags(g: String): String {
        val s = g.lowercase().trim()
        if (s.isEmpty()) return ""
        val rb = s.contains("r&b") || s.contains("r and b") || s.contains("rhythm and blues")
        val toks = HashSet<String>()
        for (part in Rx.split(s, "[^a-z0-9]+", false)) if (part.isNotEmpty()) toks.add(part)
        for (i in cats.indices) {
            if (cats[i] == "R&B & Soul" && rb) return cats[i]
            for (w in words[i].split("|")) if (toks.contains(w)) return cats[i]
        }
        return ""
    }

    private fun letters(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    fun firstArtist(a: String): String {
        val s = a.trim()
        val seps = listOf(" & ", ",", " feat", " ft.", " ft ", " x ", " with ", " and ", ";", " / ")
        var cut = s.length
        for (sp in seps) {
            val idx = s.indexOf(sp, 0, ignoreCase = true)
            if (idx > 0 && idx < cut) cut = idx
        }
        return s.substring(0, cut).trim()
    }

    // "" means the lookup failed (offline etc.), "Other" means no usable answer.
    suspend fun lookupArtist(artist: String): String {
        val name = firstArtist(artist)
        if (name.isEmpty() || name.lowercase().startsWith("unknown")) return "Other"
        return try {
            val j1 = Net.json("https://api.deezer.com/search/artist?q=${Net.enc(name)}&limit=1")
            val found = Net.array(Net.dict(j1)?.opt("data"))
            delay(150)
            val first = found.firstOrNull() ?: return "Other"
            val a1 = letters(name)
            val a2 = letters(Net.str(first, "name"))
            if (a1.isEmpty() || a2.isEmpty() || !(a1 == a2 || a1.contains(a2) || a2.contains(a1))) return "Other"
            val aid = Net.str(first, "id")
            val j2 = Net.json("https://api.deezer.com/artist/$aid/top?limit=6")
            val tops = Net.array(Net.dict(j2)?.opt("data"))
            delay(150)
            val albums = ArrayList<String>()
            for (t in tops) {
                val id = Net.str(Net.dict(t.opt("album")), "id")
                if (id.isNotEmpty() && !albums.contains(id)) albums.add(id)
                if (albums.size >= 3) break
            }
            val votes = HashMap<String, Int>()
            for (alb in albums) {
                val j3 = Net.json("https://api.deezer.com/album/$alb")
                val gs = Net.array(Net.dict(Net.dict(j3)?.opt("genres"))?.opt("data"))
                delay(150)
                for (gi in gs) {
                    val c = fromTags(Net.str(gi, "name"))
                    if (c.isNotEmpty()) votes[c] = (votes[c] ?: 0) + 1
                }
            }
            var best = "Other"
            var bestN = 0
            for ((k, v) in votes) if (v > bestN) { best = k; bestN = v }
            best
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ""
        }
    }
}
