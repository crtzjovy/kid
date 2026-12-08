package com.vyrel.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

object Rx {
    private val cache = HashMap<String, Regex>()

    fun re(pattern: String, ignoreCase: Boolean = true): Regex = synchronized(cache) {
        cache.getOrPut(pattern + (if (ignoreCase) "/i" else "/c")) {
            try {
                if (ignoreCase) Regex(pattern, RegexOption.IGNORE_CASE) else Regex(pattern)
            } catch (e: Exception) {
                Regex("(?!)")
            }
        }
    }

    fun replace(s: String, pattern: String, with: String = " ", ignoreCase: Boolean = true): String =
        re(pattern, ignoreCase).replace(s, with)

    fun matches(s: String, pattern: String, ignoreCase: Boolean = true): Boolean =
        re(pattern, ignoreCase).containsMatchIn(s)

    fun split(s: String, pattern: String, ignoreCase: Boolean = true): List<String> {
        val out = ArrayList<String>()
        var last = 0
        for (m in re(pattern, ignoreCase).findAll(s)) {
            out.add(s.substring(last, maxOf(last, m.range.first)))
            last = m.range.last + 1
        }
        out.add(s.substring(minOf(last, s.length)))
        return out
    }

    fun group1(s: String, pattern: String, ignoreCase: Boolean = true): String? {
        val m = re(pattern, ignoreCase).find(s) ?: return null
        return m.groups[1]?.value
    }
}

object TextTools {
    fun tidyName(s: String): String {
        val orig = s
        var x = s.replace("_", " ")
        x = Rx.replace(x, """[\(\[][^\)\]]*\b(official|lyrics?|audio|video|visuali[sz]er|hd|hq|4k|mp3|download|clip)\b[^\)\]]*[\)\]]""")
        x = Rx.replace(x, """(https?://\S+|www\.\S+)""")
        x = Rx.replace(x, """\b\S+\.(com|net|org|ug|ng|ke)\b""")
        x = Rx.replace(x, """\b(official\s+(music\s+)?(video|audio)|lyric\s+video|free\s+download|320\s*kbps|128\s*kbps)\b""")
        x = Rx.replace(x, """\s+""")
        val res = x.trim(' ', '-', '.', '|')
        if (res.isEmpty()) return orig.replace("_", " ").trim()
        return res
    }

    fun splitArtistTitle(artist: String, title: String): Pair<String, String> {
        if (artist.isNotEmpty() && artist != "Unknown artist") return Pair(artist, title)
        val i = title.indexOf(" - ")
        if (i > 0 && i + 3 < title.length) {
            return Pair(title.substring(0, i).trim(), title.substring(i + 3).trim())
        }
        return Pair(artist, title)
    }

    fun primaryArtist(name: String): String = ArtistBook.parts(name).firstOrNull() ?: name.trim()

    fun cleanTitle(s: String): String {
        var x = tidyName(s)
        x = Rx.replace(x, """[\(\[].*?[\)\]]""")
        x = Rx.replace(x, """\b(slowed|reverb|sped\s*up|speed\s*up|nightcore|remastered|remaster)\b""")
        x = Rx.replace(x, """\s+""")
        return x.trim(' ', '-', '.')
    }

    fun norm(s: String): String = Rx.replace(s.lowercase(), "[^a-z0-9]", "", false)

    fun mmss(sec: Double): String {
        if (sec.isNaN() || sec.isInfinite() || sec < 0) return "0:00"
        val t = sec.toInt()
        return "%d:%02d".format(t / 60, t % 60)
    }

    private fun isEmojiCp(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp in 0x2300..0x23FF ||
            cp in 0xFE00..0xFE0F || cp == 0x200D || cp == 0x20E3 || cp in 0x2190..0x21FF

    fun noEmoji(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (!isEmojiCp(cp)) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString().trim()
    }
}

class ArtistBook(tracks: List<Track>) {
    private val solo: Map<String, String>

    init {
        val names = LinkedHashSet<String>()
        for (t in tracks) {
            names.add(t.artist)
            names.addAll(featNames(t.title))
        }
        solo = buildSolo(names.toList())
    }

    fun credits(s: String): List<String> {
        val k = norm(s)
        if (s.isEmpty() || k.isEmpty() || solo[k] != null) return listOf(solo[k] ?: s)
        val ps: List<String> = if (hasSep(s)) parts(s) else listOf(s)
        val found = ArrayList<String>()
        val seen = HashSet<String>()
        for (part in ps) {
            val pk = norm(part)
            if (pk.isEmpty()) continue
            val names = ArrayList<String>()
            val nm = solo[pk]
            if (nm != null) {
                names.add(nm)
            } else {
                val w = pk.split(" ").filter { it.isNotEmpty() }
                val o = ArrayList<String>()
                if (w.size >= 2 && decompose(w, 0, solo, pk, o)) names.addAll(o) else names.add(part)
            }
            for (n in names) if (seen.add(norm(n))) found.add(n)
        }
        return if (found.isEmpty()) listOf(s) else found
    }

    fun creditsAll(artist: String, title: String): List<String> {
        val res = ArrayList(credits(artist))
        val seen = res.map { norm(it) }.toMutableSet()
        for (f in featNames(title)) {
            val k = norm(f)
            if (k.isEmpty() || !seen.add(k)) continue
            res.add(solo[k] ?: f)
        }
        return res
    }

    fun pageArtists(artist: String, title: String): List<String> {
        val all = creditsAll(artist, title)
        return if (all.size > 1) listOf(all[0]) else all
    }

    fun displayArtist(t: Track): String {
        if (t.artist.isEmpty() && t.title.isEmpty()) return t.artist
        val r = creditsAll(t.artist, t.title).joinToString(", ")
        return if (r.isEmpty()) t.artist else r
    }

    companion object {
        const val sepPattern = """\s*(?:,|;|&|/|\+)\s*|\s+(?:feat(?:uring)?\.?|ft\.?|with|and|vs\.?|x)\s+"""
        const val featPattern = """(?<![\p{L}\p{N}])(?:feat(?:uring)?\.?|ft\.?)\s+([^()\[\]]+)"""

        val wholeNames: Set<String> by lazy {
            listOf(
                "Earth, Wind & Fire", "Tyler, The Creator", "Florence and the Machine", "Mumford & Sons", "Hall & Oates",
                "Simon & Garfunkel", "Crosby, Stills & Nash", "Brooks & Dunn", "Years & Years", "Of Monsters and Men",
                "Kool & The Gang", "Sly & The Family Stone", "Peter, Paul and Mary", "Chase & Status", "Coheed and Cambria",
                "Bell Biv DeVoe", "Gladys Knight & The Pips", "Diana Ross & The Supremes", "Marvin Gaye & Tammi Terrell",
                "Florence + The Machine", "Nathaniel Rateliff & The Night Sweats", "Prince & The Revolution",
                "Bob Marley & The Wailers", "Tom Petty and the Heartbreakers", "Huey Lewis and the News", "Rae Sremmurd",
                "Black Coffee", "Sofi Tukker", "Majid Jordan", "P-Square", "Jedward", "Bone Thugs-N-Harmony", "Emerson, Lake & Palmer"
            ).map { norm(it) }.toSet()
        }

        fun norm(s: String): String {
            var x = Rx.replace(s.lowercase(), """[^\p{L}\p{N}]+""", " ", false).trim()
            if (x.startsWith("the ")) x = x.substring(4)
            return x
        }

        fun clean(s: String): String =
            s.replace("(", " ").replace(")", " ").replace("[", " ").replace("]", " ")

        fun hasSep(s: String): Boolean {
            if (wholeNames.contains(norm(s))) return false
            return Rx.matches(clean(s), sepPattern)
        }

        fun parts(s: String): List<String> {
            if (!hasSep(s)) {
                val t = s.trim()
                return if (t.isEmpty()) emptyList() else listOf(t)
            }
            return Rx.split(clean(s), sepPattern).map { it.trim() }.filter { it.isNotEmpty() }
        }

        fun featNames(title: String): List<String> {
            if (title.isEmpty()) return emptyList()
            var v = Rx.group1(title, featPattern) ?: return emptyList()
            val i = v.indexOf(" - ")
            if (i >= 0) v = v.substring(0, i)
            val out = ArrayList<String>()
            for (p in Rx.split(v, sepPattern)) {
                val t = p.trim('.', '-', ' ').trim()
                if (t.length >= 2) out.add(t)
            }
            return out
        }

        fun decompose(words: List<String>, start: Int, known: Map<String, String>, selfKey: String, found: MutableList<String>): Boolean {
            if (start >= words.size) return true
            var n = words.size - start
            while (n >= 1) {
                val cand = words.subList(start, start + n).joinToString(" ")
                val nm = known[cand]
                if (cand != selfKey && cand.length >= 3 && nm != null) {
                    val keep = found.size
                    found.add(nm)
                    if (decompose(words, start + n, known, selfKey, found)) return true
                    while (found.size > keep) found.removeAt(found.size - 1)
                }
                n--
            }
            return false
        }

        fun buildSolo(names: List<String>): Map<String, String> {
            val bas = LinkedHashMap<String, String>()
            for (n in names) {
                if (n.isNotEmpty() && !hasSep(n)) {
                    val k = norm(n)
                    if (k.isNotEmpty() && !bas.containsKey(k)) bas[k] = n
                }
            }
            for (n in names) {
                if (n.isNotEmpty() && hasSep(n)) {
                    for (part in parts(n)) {
                        val pk = norm(part)
                        if (pk.isNotEmpty() && !bas.containsKey(pk)) bas[pk] = part
                    }
                }
            }
            val solo = LinkedHashMap(bas)
            for (k in bas.keys) {
                val words = k.split(" ").filter { it.isNotEmpty() }
                if (words.size >= 2) {
                    val found = ArrayList<String>()
                    if (decompose(words, 0, bas, k, found) && found.size >= 2) solo.remove(k)
                }
            }
            return solo
        }
    }
}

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
        val toks = Rx.split(s, "[^a-z0-9]+", false).filter { it.isNotEmpty() }.toSet()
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
            val i = s.indexOf(sp, ignoreCase = true)
            if (i > 0 && i < cut) cut = i
        }
        return s.substring(0, cut).trim()
    }

    suspend fun lookupArtist(artist: String): String {
        val name = firstArtist(artist)
        if (name.isEmpty() || name.lowercase().startsWith("unknown")) return "Other"
        try {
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
            return best
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ""
        }
    }
}
