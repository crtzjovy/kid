package com.vyrel.app

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SavedImages(val urls: Map<String, String> = emptyMap(), val fetched: Map<String, Long> = emptyMap())

class ArtistImages(private val store: Store) {
    val urls = mutableStateMapOf<String, String>()
    private val fetched = HashMap<String, Long>()
    private val queue = ArrayList<String>()
    private var running = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val refreshDays = 30.0
    private val retryNoneDays = 7.0
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file: File get() = File(store.supportDir, "artist-images.json")

    init {
        try {
            if (file.exists()) {
                val s = json.decodeFromString(SavedImages.serializer(), file.readText())
                urls.putAll(s.urls)
                fetched.putAll(s.fetched)
            }
        } catch (_: Exception) {}
    }

    private fun save() {
        try { file.writeText(json.encodeToString(SavedImages.serializer(), SavedImages(HashMap(urls), HashMap(fetched)))) } catch (_: Exception) {}
    }

    fun url(name: String): String? {
        val s = urls[ArtistBook.norm(name)]
        return if (s.isNullOrEmpty()) null else s
    }

    fun fetchMissing(names: List<String>) {
        for (n in names) {
            val k = ArtistBook.norm(n)
            if (k.isEmpty() || queue.contains(n)) continue
            val whenMs = fetched[k]
            if (whenMs != null) {
                val age = (System.currentTimeMillis() - whenMs) / 86400000.0
                val has = !(urls[k] ?: "").isEmpty()
                if (has && age < refreshDays) continue
                if (!has && age < retryNoneDays) continue
            }
            queue.add(n)
        }
        if (running || queue.isEmpty()) return
        running = true
        scope.launch { work() }
    }

    private fun letters(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private suspend fun work() {
        while (queue.isNotEmpty()) {
            val name = queue.removeAt(0)
            val k = ArtistBook.norm(name)
            try {
                val q = GenreTools.firstArtist(name)
                val j = Net.json("https://api.deezer.com/search/artist?q=${Net.enc(q)}&limit=5")
                val rows = Net.array(Net.dict(j)?.opt("data"))
                var pic = ""
                val a1 = letters(q)
                for (r in rows) {
                    val a2 = letters(Net.str(r, "name"))
                    if (a1.isEmpty() || a2.isEmpty() || !(a1 == a2 || a1.contains(a2) || a2.contains(a1))) continue
                    var p = Net.str(r, "picture_xl")
                    if (p.isEmpty()) p = Net.str(r, "picture_big")
                    if (p.isEmpty()) p = Net.str(r, "picture_medium")
                    if (p.isNotEmpty() && !p.contains("/artist//")) { pic = p; break }
                }
                urls[k] = pic
                fetched[k] = System.currentTimeMillis()
                save()
            } catch (e: CancellationException) {
                running = false
                throw e
            } catch (e: Exception) {
                if (Net.isOfflineError(e)) { queue.clear(); break }
                if (!urls.containsKey(k)) urls[k] = ""
                fetched[k] = System.currentTimeMillis()
            }
            delay(200)
        }
        running = false
    }
}
