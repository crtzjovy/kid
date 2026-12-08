package com.vyrel.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class DownloadJob(val title: String, detail: String) {
    val id: String = UUID.randomUUID().toString()
    var detail by mutableStateOf(detail)
    var status by mutableStateOf("Queued")
    var percent by mutableIntStateOf(0)
    var lastError by mutableStateOf("")
    val savedIDs = ArrayList<Int>()
    @Volatile var cancelled = false
    var work: (suspend (DownloadJob) -> Unit)? = null

    val isFinished: Boolean get() = status == "Done" || status == "Failed" || status == "Cancelled"
    val isActive: Boolean get() = status == "Queued" || status == "Downloading"
}

class DownloadManager(private val store: Store) {
    val jobs = mutableStateListOf<DownloadJob>()
    private var running = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val activeCount: Int get() = jobs.count { it.isActive }

    private fun enqueue(job: DownloadJob) {
        jobs.add(0, job)
        startNext()
    }

    private fun startNext() {
        if (running) return
        val job = jobs.reversed().firstOrNull { it.status == "Queued" } ?: return
        running = true
        scope.launch {
            job.status = "Downloading"
            try {
                job.work?.invoke(job)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!job.cancelled) fail(job, Net.friendlyError(e))
            }
            if (job.status == "Downloading") job.status = if (job.cancelled) "Cancelled" else "Done"
            running = false
            startNext()
        }
    }

    fun cancel(job: DownloadJob) {
        job.cancelled = true
        if (job.status == "Queued") job.status = "Cancelled"
    }

    fun cancelAll() { for (j in jobs.toList()) if (j.isActive) cancel(j) }
    fun clearFinished() { jobs.removeAll { it.isFinished } }

    fun enqueueItem(item: OnlineItem) {
        val job = DownloadJob(item.title.ifEmpty { item.id }, item.creator)
        job.work = { j -> runItem(item, j) }
        enqueue(job)
    }

    private suspend fun runItem(item: OnlineItem, job: DownloadJob) {
        try {
            val files = OnlineMusic.audioFiles(item.id)
            if (files.isEmpty()) { fail(job, "This release has no audio files that Vyrel can play."); return }
            var saved = 0
            var skipped = 0
            for ((i, f) in files.withIndex()) {
                if (job.cancelled) return
                val url = OnlineMusic.downloadURL(item.id, f)
                val base = f.substringAfterLast('/')
                val stem = base.substringBeforeLast('.')
                val count = files.size
                val r = fetchAndStore(url, stem, base.substringAfterLast('.', "").lowercase(), item.creator, job) { p ->
                    job.percent = (i * 100 + p) / count
                }
                if (r == StoreResult.SAVED) saved++ else if (r == StoreResult.DUPLICATE) skipped++ else if (job.cancelled) return
            }
            job.percent = 100
            job.detail = "$saved song${if (saved == 1) "" else "s"} added" + (if (skipped > 0) ", $skipped already in the library" else "")
            if (saved == 0 && skipped == 0) fail(job, "Nothing could be downloaded.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (job.cancelled) return
            fail(job, Net.friendlyError(e))
        }
    }

    fun enqueueFile(title: String, creator: String, url: String) {
        val job = DownloadJob(title, creator)
        job.work = { j ->
            var ext = url.substringBefore('?').substringAfterLast('/', "").substringAfterLast('.', "").lowercase()
            if (ext.isEmpty() || ext.length > 5) ext = "mp3"
            val r = fetchAndStore(url, "$creator - $title", ext, creator, j) { p -> j.percent = p }
            if (r == StoreResult.SAVED) {
                j.detail = "Added to your library"
            } else if (r == StoreResult.DUPLICATE) {
                j.detail = "Already in your library"
            } else if (!j.cancelled && j.status == "Downloading") {
                fail(j, j.lastError.ifEmpty { "The download failed." })
            }
        }
        enqueue(job)
    }

    enum class StoreResult { SAVED, DUPLICATE, FAILED }

    private fun fail(job: DownloadJob, msg: String) {
        job.lastError = msg
        job.detail = msg
        job.status = "Failed"
    }

    private suspend fun fetchAndStore(
        url: String, stem: String, ext: String, creator: String, job: DownloadJob, progress: (Int) -> Unit
    ): StoreResult {
        val name = Importer.uniqueName(store, TextTools.tidyName(stem), if (ext.isEmpty()) "mp3" else ext)
        val dest = File(store.libraryDir, name)
        try {
            withContext(Dispatchers.IO) {
                val c = Net.open(url, 60000)
                try {
                    val total = c.contentLengthLong
                    var got = 0L
                    var lastPct = -1
                    c.inputStream.use { input ->
                        dest.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (job.cancelled) throw CancellationException("cancelled")
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                got += n
                                if (total > 0) {
                                    val pct = (got * 100 / total).toInt()
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        withContext(Dispatchers.Main) { progress(pct) }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
            }
            val t = Importer.makeTrack(store, name, creator)
            if (store.findDuplicate(t) != null) { dest.delete(); return StoreResult.DUPLICATE }
            if (store.addTrack(t)) {
                store.data.tracks.lastOrNull { it.fileName == name }?.let { job.savedIDs.add(it.id) }
                return StoreResult.SAVED
            }
            dest.delete()
            job.lastError = "Only the admin can add songs to the library."
            return StoreResult.FAILED
        } catch (e: CancellationException) {
            dest.delete()
            if (job.cancelled) { job.lastError = "Cancelled"; return StoreResult.FAILED }
            throw e
        } catch (e: Exception) {
            dest.delete()
            job.lastError = if (job.cancelled) "Cancelled" else Net.friendlyError(e)
            return StoreResult.FAILED
        }
    }
}
