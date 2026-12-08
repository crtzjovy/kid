package com.vyrel.app

object Rx {
    private val cache = HashMap<String, Regex>()

    fun re(p: String, ci: Boolean = true): Regex = synchronized(cache) {
        cache.getOrPut((if (ci) "i:" else "c:") + p) {
            if (ci) Regex(p, RegexOption.IGNORE_CASE) else Regex(p)
        }
    }

    fun replace(s: String, p: String, with: String = " ", ci: Boolean = true): String = re(p, ci).replace(s, with)
    fun matches(s: String, p: String, ci: Boolean = true): Boolean = re(p, ci).containsMatchIn(s)
    fun split(s: String, p: String, ci: Boolean = true): List<String> = re(p, ci).split(s)
    fun group1(s: String, p: String, ci: Boolean = true): String? = re(p, ci).find(s)?.groups?.get(1)?.value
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
        val res = x.trim { it in " -.|" }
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

    fun primaryArtist(name: String): String {
        val parts = ArtistBook.parts(name)
        return parts.firstOrNull() ?: name.trim()
    }

    fun cleanTitle(s: String): String {
        var x = tidyName(s)
        x = Rx.replace(x, """[\(\[].*?[\)\]]""")
        x = Rx.replace(x, """\b(slowed|reverb|sped\s*up|speed\s*up|nightcore|remastered|remaster)\b""")
        x = Rx.replace(x, """\s+""")
        return x.trim { it in " -." }
    }

    fun norm(s: String): String = Rx.replace(s.lowercase(), "[^a-z0-9]", "", false)

    fun mmss(sec: Double): String {
        if (!sec.isFinite() || sec < 0) return "0:00"
        val t = sec.toInt()
        return "%d:%02d".format(t / 60, t % 60)
    }

    fun noEmoji(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            i += Character.charCount(cp)
            val emoji = cp in 0x1F000..0x1FAFF || cp in 0x2190..0x21FF || cp in 0x2300..0x23FF ||
                cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp == 0xFE0F || cp == 0x200D
            if (!emoji) sb.appendCodePoint(cp)
        }
        return sb.toString().trim()
    }
}

class ArtistBook(tracks: List<Track>) {
    val solo: Map<String, String>

    init {
        val names = ArrayList<String>()
        for (t in tracks) {
            names.add(t.artist)
            names.addAll(featNames(t.title))
        }
        solo = buildSolo(names)
    }

    companion object {
        const val sepPattern = """\s*(?:,|;|&|/|\+)\s*|\s+(?:feat(?:uring)?\.?|ft\.?|with|and|vs\.?|x)\s+"""
        const val featPattern = """(?<![\p{L}\p{N}])(?:feat(?:uring)?\.?|ft\.?)\s+([^()\[\]]+)"""

        fun norm(s: String): String {
            var x = Rx.replace(s.lowercase(), """[^\p{L}\p{N}]+""", " ", false).trim()
            if (x.startsWith("the ")) x = x.substring(4)
            return x
        }

        private val wholeNames: Set<String> = listOf(
            "Earth, Wind & Fire", "Tyler, The Creator", "Florence and the Machine", "Mumford & Sons", "Hall & Oates",
            "Simon & Garfunkel", "Crosby, Stills & Nash", "Brooks & Dunn", "Years & Years", "Of Monsters and Men",
            "Kool & The Gang", "Sly & The Family Stone", "Peter, Paul and Mary", "Chase & Status", "Coheed and Cambria",
            "Bell Biv DeVoe", "Gladys Knight & The Pips", "Diana Ross & The Supremes", "Marvin Gaye & Tammi Terrell",
            "Florence + The Machine", "Nathaniel Rateliff & The Night Sweats", "Prince & The Revolution",
            "Bob Marley & The Wailers", "Tom Petty and the Heartbreakers", "Huey Lewis and the News", "Rae Sremmurd",
            "Black Coffee", "Sofi Tukker", "Majid Jordan", "P-Square", "Jedward", "Bone Thugs-N-Harmony", "Emerson, Lake & Palmer"
        ).map { norm(it) }.toSet()

        fun clean(s: String): String = s.replace("(", " ").replace(")", " ").replace("[", " ").replace("]", " ")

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
            val cut = v.indexOf(" - ")
            if (cut >= 0) v = v.substring(0, cut)
            val out = ArrayList<String>()
            for (p in Rx.split(v, sepPattern)) {
                val t = p.trim { it in ".- " }.trim()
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

    fun credits(s: String): List<String> {
        val k = norm(s)
        if (s.isEmpty() || k.isEmpty() || solo.containsKey(k)) return listOf(solo[k] ?: s)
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
            for (x in names) if (seen.add(norm(x))) found.add(x)
        }
        return if (found.isEmpty()) listOf(s) else found
    }

    fun creditsAll(artist: String, title: String): List<String> {
        val res = ArrayList(credits(artist))
        val seen = HashSet(res.map { norm(it) })
        for (f in featNames(title)) {
            val k = norm(f)
            if (k.isEmpty() || !seen.add(k)) continue
            res.add(solo[k] ?: f)
        }
        return res
    }

    fun pageArtists(artist: String, title: String): List<String> {
        val all = creditsAll(artist, title)
        if (all.size > 1) return listOf(all[0])
        return all
    }

    fun displayArtist(t: Track): String {
        if (t.artist.isEmpty() && t.title.isEmpty()) return t.artist
        val r = creditsAll(t.artist, t.title).joinToString(", ")
        return if (r.isEmpty()) t.artist else r
    }
}
