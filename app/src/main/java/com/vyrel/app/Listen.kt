package com.vyrel.app

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object Listen {
    const val SECONDS = 8.0
}

data class ListenResult(
    val status: String = "failed", val title: String = "", val artist: String = "",
    val album: String = "", val link: String = "", val message: String = ""
)

object SongRecognizer {
    private const val ENDPOINT = "https://api.audd.io/"

    val token: String get() = Prefs.auddToken
    fun saveToken(t: String) { Prefs.auddToken = t }

    suspend fun identify(clip: File): ListenResult = withContext(Dispatchers.IO) {
        val tok = token
        if (tok.isEmpty()) return@withContext ListenResult("config", message = "Add your AudD token to identify songs.")
        val data = try { clip.readBytes() } catch (e: Exception) {
            return@withContext ListenResult("failed", message = "The recording could not be read.")
        }
        val boundary = "----vyrel" + UUID.randomUUID().toString().replace("-", "")
        val body = ByteArrayOutputStream()
        fun add(s: String) = body.write(s.toByteArray(Charsets.UTF_8))
        add("--$boundary\r\nContent-Disposition: form-data; name=\"api_token\"\r\n\r\n$tok\r\n")
        add("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"clip.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
        body.write(data)
        add("\r\n--$boundary--\r\n")
        val payload = body.toByteArray()

        try {
            val c = URL(ENDPOINT).openConnection() as HttpURLConnection
            c.connectTimeout = 30000
            c.readTimeout = 30000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("User-Agent", Net.USER_AGENT)
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.setFixedLengthStreamingMode(payload.size)
            c.outputStream.use { it.write(payload) }
            val code = c.responseCode
            if (code >= 500 || code == 429) {
                c.disconnect()
                return@withContext ListenResult("retry", message = "The service is busy - the clip is saved and will be tried again.")
            }
            if (code >= 400) {
                c.disconnect()
                return@withContext ListenResult("failed", message = "The service refused the clip (HTTP $code).")
            }
            val text = c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
            c.disconnect()
            val root = try { JSONObject(text) } catch (e: Exception) {
                return@withContext ListenResult("retry", message = "The service answered with something unexpected.")
            }
            if (Net.str(root, "status") == "success") {
                val r = root.optJSONObject("result") ?: return@withContext ListenResult("nomatch", message = "No match found.")
                val title = Net.str(r, "title")
                if (title.isEmpty()) return@withContext ListenResult("nomatch", message = "No match found.")
                return@withContext ListenResult(
                    "found", title, Net.str(r, "artist"), Net.str(r, "album"), Net.str(r, "song_link"), ""
                )
            }
            val er = root.optJSONObject("error")
            val ec = Net.str(er, "error_code").toIntOrNull() ?: 0
            var msg = Net.str(er, "error_message")
            if (msg.isEmpty()) msg = "The service reported an error."
            ListenResult(if (ec == 900 || ec == 901 || ec == 902) "config" else "failed", message = msg)
        } catch (e: Exception) {
            if (e is java.io.IOException) ListenResult("retry", message = "Offline - the clip is saved and will be identified when you are online.")
            else ListenResult("failed", message = e.message ?: "Something went wrong.")
        }
    }
}

class ListenManager(private val ctx: Context, private val store: Store) {
    enum class Phase { IDLE, RECORDING, IDENTIFYING }

    var phase by mutableStateOf(Phase.IDLE)
        private set
    var elapsed by mutableDoubleStateOf(0.0)
        private set
    var last by mutableStateOf<ListenItem?>(null)
    var message by mutableStateOf("")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    @Volatile private var cancelFlag = false
    private var currentClip: File? = null
    private var processing = false
    private var online = false

    init {
        try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch {
                        val was = online
                        online = true
                        if (!was) processPending()
                    }
                }

                override fun onLost(network: Network) {
                    scope.launch { online = false }
                }
            })
        } catch (_: Exception) {}
    }

    // Call after the microphone permission was granted.
    fun start() {
        if (phase != Phase.IDLE) return
        message = ""
        last = null
        cancelFlag = false
        val file = File(store.listenDir, "clip-" + UUID.randomUUID() + ".wav")
        currentClip = file
        phase = Phase.RECORDING
        elapsed = 0.0
        job = scope.launch {
            val ok = withContext(Dispatchers.IO) { record(file) }
            if (cancelFlag || !ok) {
                file.delete()
                currentClip = null
                phase = Phase.IDLE
                if (!ok && !cancelFlag) message = "The microphone could not be started."
                return@launch
            }
            phase = Phase.IDENTIFYING
            val id = store.addClip(file.name)
            identify(id)
            currentClip = null
            phase = Phase.IDLE
        }
    }

    fun cancel() {
        cancelFlag = true
    }

    @SuppressLint("MissingPermission")
    private fun record(file: File): Boolean {
        val rate = 44100
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return false
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 4)
        } catch (e: Exception) { return false }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        val raf = RandomAccessFile(file, "rw")
        try {
            raf.setLength(0)
            raf.write(ByteArray(44))
            val buf = ByteArray(minBuf)
            var bytes = 0L
            val target = (Listen.SECONDS * rate * 2).toLong()
            rec.startRecording()
            while (!cancelFlag && bytes < target) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) break
                raf.write(buf, 0, n)
                bytes += n
                elapsed = bytes / (rate * 2.0)
            }
            rec.stop()
            if (cancelFlag) return true
            // WAV header
            val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()); h.putInt((36 + bytes).toInt()); h.put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(1)
            h.putInt(rate); h.putInt(rate * 2); h.putShort(2); h.putShort(16)
            h.put("data".toByteArray()); h.putInt(bytes.toInt())
            raf.seek(0)
            raf.write(h.array())
            return bytes > 0
        } catch (e: Exception) {
            return false
        } finally {
            try { rec.release() } catch (_: Exception) {}
            try { raf.close() } catch (_: Exception) {}
        }
    }

    private suspend fun identify(id: Int) {
        val item = store.clips().firstOrNull { it.id == id } ?: return
        val r = SongRecognizer.identify(File(store.listenDir, item.clipFile))
        apply(r, id)
        store.clips().firstOrNull { it.id == id }?.let { last = it }
        if (r.status == "retry" || r.status == "config") message = r.message
    }

    private fun apply(r: ListenResult, id: Int) {
        store.updateClip(id) { c ->
            when (r.status) {
                "found" -> {
                    if (c.clipFile.isNotEmpty()) File(store.listenDir, c.clipFile).delete()
                    c.copy(status = "found", title = r.title, artist = r.artist, album = r.album, link = r.link, message = "", clipFile = "")
                }
                "nomatch" -> {
                    if (c.clipFile.isNotEmpty()) File(store.listenDir, c.clipFile).delete()
                    c.copy(status = "nomatch", message = r.message, clipFile = "")
                }
                "retry" -> c.copy(status = "pending", message = r.message)
                "config" -> c.copy(status = "config", message = r.message)
                else -> c.copy(status = "failed", message = r.message)
            }
        }
    }

    fun processPending() {
        if (processing || SongRecognizer.token.isEmpty()) return
        val todo = store.pendingClips()
        if (todo.isEmpty()) return
        processing = true
        scope.launch {
            for (c in todo) {
                if (phase == Phase.RECORDING) break
                identify(c.id)
            }
            processing = false
        }
    }

    fun tokenChanged() {
        for (c in store.clips()) if (c.status == "config") store.updateClip(c.id) { it.copy(status = "pending") }
        processPending()
    }
}
