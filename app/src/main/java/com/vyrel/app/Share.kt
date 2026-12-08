package com.vyrel.app

import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLEncoder

object LocalNet {
    // The phone's address on Wi-Fi, or on its own hotspot.
    fun ipv4(): String? {
        val found = LinkedHashMap<String, String>()
        try {
            val en = NetworkInterface.getNetworkInterfaces()
            while (en != null && en.hasMoreElements()) {
                val ni = en.nextElement()
                if (!ni.isUp || ni.isLoopback) continue
                val addrs = ni.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress && !a.isLinkLocalAddress) {
                        val h = a.hostAddress
                        if (h != null) found[ni.name] = h
                    }
                }
            }
        } catch (_: Exception) {}
        for (n in listOf("wlan0", "ap0", "swlan0", "wlan1", "softap0")) found[n]?.let { return it }
        for ((n, a) in found) {
            if (n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("eth")) return a
        }
        for ((n, a) in found) {
            if (!n.startsWith("rmnet") && !n.startsWith("ccmni") && !n.startsWith("tun") && !n.startsWith("v4-") && a.startsWith("192.168.")) return a
        }
        return null
    }

    fun qr(text: String): Bitmap? {
        return try {
            val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512)
            val bmp = Bitmap.createBitmap(m.width, m.height, Bitmap.Config.ARGB_8888)
            for (x in 0 until m.width) for (y in 0 until m.height) bmp.setPixel(x, y, if (m.get(x, y)) AColor.BLACK else AColor.WHITE)
            bmp
        } catch (e: Exception) { null }
    }
}

class SharedFile(val id: Int, val name: String, val title: String, val artist: String, val file: File, val size: Long)

// ---------- the sharing server ----------
class ShareServer(private val store: Store) {
    var running by mutableStateOf(false)
        private set
    var address by mutableStateOf("")
        private set
    var error by mutableStateOf("")
    var sentCount by mutableIntStateOf(0)
        private set
    val received = mutableStateListOf<String>()
    var receivedSkipped by mutableIntStateOf(0)
        private set
    var noFileCount by mutableIntStateOf(0)
        private set

    @Volatile private var token = ""
    @Volatile private var files: List<SharedFile> = emptyList()
    @Volatile private var allowReceive = false
    private var http: Http? = null
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun start(tracks: List<Track>, receive: Boolean) {
        stop()
        val ip = LocalNet.ipv4()
        if (ip == null) {
            error = "No Wi-Fi found. Join the same Wi-Fi as the other phone, or turn on the hotspot here and connect the other phone to it."
            return
        }
        val list = ArrayList<SharedFile>()
        var missing = 0
        for (t in tracks) {
            val f = store.fileFor(t)
            if (f == null) { missing++; continue }
            list.add(SharedFile(t.id, f.name, t.title, store.displayArtist(t), f, f.length()))
        }
        files = list
        noFileCount = missing
        allowReceive = receive && store.isAdmin
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        token = (0 until 6).map { alphabet.random() }.joinToString("")
        sentCount = 0
        received.clear()
        receivedSkipped = 0
        error = ""

        var server: Http? = null
        try {
            val s = Http(8080)
            s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            server = s
        } catch (e: Exception) {
            try {
                val s = Http(0)
                s.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
                server = s
            } catch (e2: Exception) { }
        }
        if (server == null) { error = "Could not start sharing."; return }
        http = server
        address = "http://$ip:${server.listeningPort}/$token/"
        running = true
    }

    fun stop() {
        try { http?.stop() } catch (_: Exception) {}
        http = null
        running = false
        address = ""
    }

    private fun noteSent() { main.post { sentCount += 1 } }

    // a file arrived in the Vyrel Library folder: add it to the library
    private fun noteReceived(fileName: String) {
        scope.launch {
            val t = Importer.makeTrack(store, fileName)
            if (store.addTrack(t)) received.add(t.title) else {
                File(store.libraryDir, fileName).delete()
                receivedSkipped += 1
            }
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun sizeText(b: Long): String = when {
        b >= 1_000_000_000L -> "%.1f GB".format(b / 1e9)
        b >= 1_000_000L -> "%.1f MB".format(b / 1e6)
        b >= 1000L -> "%.0f KB".format(b / 1e3)
        else -> "$b B"
    }

    private fun urlPath(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun page(): String {
        val fl = files
        val rows = StringBuilder()
        for (f in fl) {
            val link = "f/${f.id}/" + urlPath(f.name)
            rows.append("<a class=\"song\" href=\"$link\" download><div><b>${esc(f.title)}</b><small>${esc(f.artist)} &middot; ${sizeText(f.size)}</small></div><span>Get</span></a>\n")
        }
        val songs = if (fl.isEmpty()) "<p class=\"muted\">No songs are being shared right now.</p>"
        else "<button class=\"big\" onclick=\"all()\">Download all (${fl.size})</button>\n$rows"
        val send = if (allowReceive) SEND_HTML else ""
        return PAGE_HEAD + "<h2>Songs to download</h2>\n" + songs + "\n" + send + PAGE_TAIL
    }

    private inner class Http(port: Int) : NanoHTTPD(port) {
        override fun serve(session: IHTTPSession): Response {
            val prefix = "/$token"
            var path = session.uri ?: "/"
            if (path == prefix) return redirect("$prefix/")
            if (!path.startsWith("$prefix/")) return text(Response.Status.NOT_FOUND, "Not found")
            path = path.substring(prefix.length)

            if (session.method == Method.GET && path == "/") {
                val r = newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page())
                r.addHeader("Cache-Control", "no-store")
                return r
            }
            if (session.method == Method.GET && path.startsWith("/f/")) {
                val seg = path.split("/").filter { it.isNotEmpty() }
                val id = seg.getOrNull(1)?.toIntOrNull()
                val f = files.firstOrNull { it.id == id } ?: return text(Response.Status.NOT_FOUND, "Not found")
                return try {
                    val ascii = f.name.map { if (it.code in 32..126 && it != '"' && it != '\\') it else '_' }.joinToString("")
                    val utf = URLEncoder.encode(f.name, "UTF-8").replace("+", "%20")
                    val r = newFixedLengthResponse(Response.Status.OK, "application/octet-stream", FileInputStream(f.file), f.file.length())
                    r.addHeader("Content-Disposition", "attachment; filename=\"$ascii\"; filename*=UTF-8''$utf")
                    noteSent()
                    r
                } catch (e: Exception) {
                    text(Response.Status.NOT_FOUND, "Not found")
                }
            }
            if (session.method == Method.PUT && path == "/up") return upload(session)
            return text(Response.Status.NOT_FOUND, "Not found")
        }

        private fun upload(session: IHTTPSession): Response {
            if (!allowReceive) return text(Response.Status.FORBIDDEN, "Receiving is switched off on this phone.")
            val name = (session.parameters["name"]?.firstOrNull() ?: "song.mp3").substringAfterLast('/').substringAfterLast('\\')
            if (!Importer.isMedia(name)) return text(Response.Status.UNSUPPORTED_MEDIA_TYPE, "Only music and video files can be sent.")
            val tmpFiles = HashMap<String, String>()
            try {
                session.parseBody(tmpFiles)
            } catch (e: Exception) {
                return text(Response.Status.BAD_REQUEST, "Could not save the file.")
            }
            val tmp = tmpFiles["content"] ?: return text(Response.Status.BAD_REQUEST, "Could not save the file.")
            val ext = name.substringAfterLast('.', "").lowercase()
            val unique = Importer.uniqueName(store, name.substringBeforeLast('.'), ext)
            return try {
                File(tmp).copyTo(File(store.libraryDir, unique), overwrite = false)
                noteReceived(unique)
                text(Response.Status.OK, "OK")
            } catch (e: Exception) {
                text(Response.Status.INTERNAL_ERROR, "Could not save the file.")
            }
        }

        private fun text(status: Response.IStatus, body: String): Response =
            newFixedLengthResponse(status, "text/plain", body)

        private fun redirect(to: String): Response {
            val r = newFixedLengthResponse(Response.Status.REDIRECT, "text/plain", "")
            r.addHeader("Location", to)
            return r
        }
    }

    companion object {
        private const val PAGE_HEAD = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Vyrel Share</title>
<style>
body{margin:0;font-family:-apple-system,Roboto,Helvetica,Arial,sans-serif;background:#000;color:#fff;padding:18px;max-width:640px;margin:auto}
h1{font-size:26px;margin:6px 0 2px}h1 i{color:#e5283b;font-style:normal}h2{font-size:18px;margin:26px 0 10px}
.muted{color:#b3b3b3}.song{display:flex;align-items:center;justify-content:space-between;gap:12px;background:#121212;border-radius:12px;padding:12px 14px;margin:8px 0;color:#fff;text-decoration:none}
.song div{min-width:0}.song b{display:block;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.song small{color:#b3b3b3}
.song span{background:#e5283b;border-radius:20px;padding:7px 16px;font-weight:700}
.big{display:block;width:100%;box-sizing:border-box;text-align:center;background:#e5283b;color:#fff;border:0;border-radius:26px;padding:14px;font-size:16px;font-weight:700;margin:10px 0}
.row{background:#121212;border-radius:10px;padding:10px 12px;margin:6px 0;font-size:14px}.bar{height:5px;background:#242424;border-radius:3px;margin-top:6px}.bar i{display:block;height:5px;width:0;background:#e5283b;border-radius:3px}
</style></head><body>
<h1><i>Vyrel</i> Share</h1><div class="muted">Music from a nearby phone</div>
"""

        private const val SEND_HTML = """<h2>Send to this phone</h2>
<label class="big pick">Choose songs to send<input id="pick" type="file" accept="audio/*,video/mp4,.mp3,.m4a,.wav,.aac,.flac,.aif,.aiff,.caf,.mp4,.m4v,.mov" multiple hidden onchange="send(this.files)"></label>
<div id="log"></div>
"""

        private const val PAGE_TAIL = """<script>
function all(){var l=[].slice.call(document.querySelectorAll('a.song'));l.forEach(function(a,i){setTimeout(function(){a.click()},i*900)})}
function up(f){return new Promise(function(res){
  var r=document.createElement('div');r.className='row';r.innerHTML='<span></span><div class="bar"><i></i></div>';
  r.firstChild.textContent=f.name;document.getElementById('log').appendChild(r);
  var x=new XMLHttpRequest();x.open('PUT','up?name='+encodeURIComponent(f.name));
  x.upload.onprogress=function(e){if(e.lengthComputable)r.querySelector('i').style.width=(e.loaded/e.total*100)+'%'};
  x.onload=function(){r.firstChild.textContent=f.name+(x.status==200?' - sent':' - '+x.responseText);if(x.status==200)r.querySelector('i').style.width='100%';res()};
  x.onerror=function(){r.firstChild.textContent=f.name+' - failed';res()};
  x.send(f)})}
async function send(fs){for(var i=0;i<fs.length;i++){await up(fs[i])}}
</script></body></html>
"""
    }
}
