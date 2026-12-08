package com.vyrel.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class LyricLine(val id: Int, val time: Double, val text: String)

object LyricsTools {
    const val stampPattern = """\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]"""
    private const val metaPattern = """^\s*\[[A-Za-z#]+:.*\]\s*$"""

    data class Parsed(val lines: List<LyricLine>, val synced: Boolean)
    data class Playback(val lines: List<LyricLine>, val synced: Boolean, val estimated: Boolean)

    fun parse(raw: String): Parsed {
        if (raw.isEmpty()) return Parsed(emptyList(), false)
        val re = Rx.re(stampPattern, false)
        var res = ArrayList<LyricLine>()
        var synced = false
        val text = raw.replace("\r\n", "\n").replace("\r", "\n")
        for (line in text.split("\n")) {
            val ms = re.findAll(line).toList()
            if (ms.isNotEmpty()) {
                val txt = re.replace(line, "").trim()
                for (m in ms) {
                    val mm = m.groupValues[1].toDoubleOrNull() ?: 0.0
                    val ss = m.groupValues[2].toDoubleOrNull() ?: 0.0
                    var t = mm * 60 + ss
                    val frac = m.groups[3]?.value
                    if (!frac.isNullOrEmpty()) t += ("0.$frac").toDoubleOrNull() ?: 0.0
                    res.add(LyricLine(0, t, txt))
                }
                synced = true
            } else if (!Rx.matches(line, metaPattern, false)) {
                res.add(LyricLine(0, -1.0, line.trimEnd(' ', '\t')))
            }
        }
        if (synced) {
            res = ArrayList(res.filter { it.time >= 0 }.sortedBy { it.time })
        } else {
            while (res.isNotEmpty() && res.first().text.isEmpty()) res.removeAt(0)
            while (res.isNotEmpty() && res.last().text.isEmpty()) res.removeAt(res.size - 1)
        }
        return Parsed(res.mapIndexed { i, l -> l.copy(id = i) }, synced)
    }

    fun parseForPlayback(raw: String, durSec: Double): Playback {
        val p = parse(raw)
        if (p.synced) return Playback(p.lines, true, false)
        val lines = ArrayList<LyricLine>()
        val gap = ArrayList<Boolean>()
        var pendingBreak = false
        for (l in p.lines) {
            val tx = l.text.trim()
            if (tx.isEmpty()) {
                pendingBreak = true
            } else if (Rx.matches(tx, """^[\[\(][^\]\)]{1,40}[\]\)]$""") &&
                Rx.matches(tx, """verse|chorus|hook|bridge|intro|outro|refrain|pre-?chorus|interlude|instrumental|break|drop|skit""")) {
                pendingBreak = true
            } else {
                lines.add(l)
                gap.add(pendingBreak && lines.size > 1)
                pendingBreak = false
            }
        }
        if (lines.isEmpty()) return Playback(p.lines, false, false)

        var total = 0.0
        for (i in lines.indices) total += lines[i].text.length + 12 + (if (gap[i]) 26 else 0)

        var dur = durSec
        var estimated = false
        if (dur < 20) {
            dur = maxOf(60.0, minOf(480.0, total * 0.14 + 30))
            estimated = true
        }
        var startT = maxOf(4.0, minOf(dur * 0.07, 15.0))
        var endT = dur - maxOf(6.0, dur * 0.04)
        if (endT <= startT + 10) {
            startT = 2.0
            endT = maxOf(startT + 10, dur - 2)
        }
        var acc = 0.0
        val out = ArrayList<LyricLine>()
        for (i in lines.indices) {
            if (gap[i]) acc += 26
            val t = startT + acc / total * (endT - startT)
            acc += lines[i].text.length + 12
            out.add(LyricLine(i, t, lines[i].text))
        }
        return Playback(out, true, estimated)
    }

    fun currentIndex(lines: List<LyricLine>, pos: Double): Int {
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].time <= pos) idx = i else break
        }
        return idx
    }
}

object LyricsService {
    private suspend fun results(query: String): List<JSONObject> {
        val j = Net.json("https://lrclib.net/api/search?$query", 8000)
        return Net.array(if (j is JSONArray) j else JSONArray())
    }

    private fun dur(d: JSONObject): Double = Net.str(d, "duration").toDoubleOrNull() ?: 0.0

    private fun titleMatches(want: String, got: String): Boolean {
        if (want.isEmpty() || got.length < 3) return false
        return want.contains(got) || got.contains(want)
    }

    suspend fun fetchOnlineThrowing(artistIn: String, titleIn: String, durSec: Int, strict: Boolean): String {
        var title = TextTools.cleanTitle(titleIn)
        var artist = TextTools.tidyName(artistIn)
        if (artist == "Unknown artist") artist = ""
        if (artist.isEmpty()) {
            val (a, t) = TextTools.splitArtistTitle(artist, title)
            artist = a; title = t
        }
        if (title.isEmpty()) return ""
        val main = TextTools.primaryArtist(artist)

        val all = ArrayList<JSONObject>()
        if (artist.isNotEmpty()) {
            all.addAll(results("track_name=${Net.enc(title)}&artist_name=${Net.enc(artist)}"))
            if (main != artist) all.addAll(results("track_name=${Net.enc(title)}&artist_name=${Net.enc(main)}"))
            if (all.isEmpty()) all.addAll(results("q=${Net.enc("$main $title")}"))
        }
        if (all.isEmpty()) all.addAll(results("q=${Net.enc(title)}"))

        val want = TextTools.norm(title)
        var best: JSONObject? = null
        var bestScore = -1
        for (d in all) {
            val hasSync = Net.str(d, "syncedLyrics").isNotEmpty()
            val hasPlain = Net.str(d, "plainLyrics").isNotEmpty()
            if (!hasSync && !hasPlain) continue
            if (strict && !titleMatches(want, TextTools.norm(Net.str(d, "trackName")))) continue
            val nearLen = durSec > 0 && Math.abs(dur(d) - durSec) <= 3
            if (strict && durSec > 0 && !nearLen) continue
            val score = (if (hasSync) 2 else 1) + (if (nearLen) 4 else 0)
            if (score > bestScore) { best = d; bestScore = score }
        }
        val b = best
        if (b != null) {
            val s = Net.str(b, "syncedLyrics")
            return if (s.isEmpty()) Net.str(b, "plainLyrics") else s
        }

        if (strict && artist.isNotEmpty()) {
            val wantA = TextTools.norm(main)
            for (d in all) {
                val gotT = TextTools.norm(Net.str(d, "trackName"))
                val gotA = TextTools.norm(Net.str(d, "artistName"))
                if (gotT != want || wantA.isEmpty() || gotA.isEmpty()) continue
                if (!(gotA.contains(wantA) || wantA.contains(gotA))) continue
                var plain = Net.str(d, "plainLyrics")
                if (plain.isEmpty() && Net.str(d, "syncedLyrics").isNotEmpty()) {
                    plain = Rx.replace(Net.str(d, "syncedLyrics"), LyricsTools.stampPattern, "", false)
                }
                if (plain.trim().isNotEmpty()) return plain.trim()
            }
        }
        return ""
    }

    suspend fun fetchOnline(artist: String, title: String, durSec: Int, strict: Boolean): String =
        try { fetchOnlineThrowing(artist, title, durSec, strict) } catch (e: CancellationException) { throw e } catch (e: Exception) { "" }
}

class LyricsAuto {
    var running by mutableStateOf(false)
        private set
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var found by mutableIntStateOf(0)
        private set
    private var cancelled = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun cancel() { cancelled = true }

    fun run(store: Store) {
        if (running) return
        val todo = store.data.tracks.filter { it.lyrics.isEmpty() && !it.lyricsTried }
        if (todo.isEmpty()) return
        running = true
        cancelled = false
        done = 0
        found = 0
        total = todo.size
        scope.launch {
            for (t in todo) {
                if (cancelled) break
                try {
                    val text = LyricsService.fetchOnlineThrowing(t.artist, t.title, t.durationSec, true)
                    if (text.isEmpty()) store.markLyricsTried(t.id) else { store.saveAutoLyrics(t.id, text); found++ }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (Net.isOfflineError(e)) break
                    store.markLyricsTried(t.id)
                }
                done++
                delay(250)
            }
            running = false
        }
    }
}
