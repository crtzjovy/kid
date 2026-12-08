package com.vyrel.app

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class FileTags(
    val title: String = "", val artist: String = "", val album: String = "",
    val genre: String = "", val duration: Int = 0
)

object Importer {
    val audioExt = setOf("mp3", "m4a", "wav", "aac", "flac", "aif", "aiff", "caf", "wma", "ogg", "opus")
    val videoExt = setOf("mp4", "m4v", "mov")

    fun isMedia(name: String): Boolean {
        val e = name.substringAfterLast('.', "").lowercase()
        return audioExt.contains(e) || videoExt.contains(e)
    }

    fun isVideo(name: String) = videoExt.contains(name.substringAfterLast('.', "").lowercase())

    fun readTags(file: File): FileTags {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            FileTags(
                title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim() ?: "",
                artist = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: "").trim(),
                album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim() ?: "",
                genre = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.trim() ?: "",
                duration = (ms / 1000).toInt()
            )
        } catch (e: Exception) {
            FileTags()
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }

    fun uniqueName(store: Store, base: String, ext: String): String {
        val safe = base.replace("/", "-").replace(":", "-").replace("\\", "-")
        var name = "$safe.$ext"
        var n = 2
        while (File(store.libraryDir, name).exists()) {
            name = "$safe $n.$ext"
            n++
        }
        return name
    }

    suspend fun makeTrack(store: Store, fileName: String, fallbackArtist: String = ""): Track = withContext(Dispatchers.IO) {
        val f = File(store.libraryDir, fileName)
        val tags = readTags(f)
        val stem = fileName.substringBeforeLast('.')
        var title = if (tags.title.isEmpty()) TextTools.noEmoji(TextTools.tidyName(stem)) else tags.title
        var artist = if (tags.artist.isEmpty()) fallbackArtist else tags.artist
        if (tags.title.isEmpty()) {
            val (a, t) = TextTools.splitArtistTitle(artist, title)
            artist = a; title = t
        }
        if (title.isEmpty()) title = stem
        Track(
            id = 0, title = title, artist = artist, album = tags.album, genre = tags.genre, durationSec = tags.duration,
            fileName = fileName, isVideo = isVideo(fileName), category = GenreTools.fromTags(tags.genre)
        )
    }

    private fun displayName(ctx: Context, uri: Uri): String {
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: ""
            }
        } catch (_: Exception) {}
        return uri.lastPathSegment?.substringAfterLast('/') ?: ""
    }

    data class ImportResult(val added: Int, val skipped: Int)

    // Call from the main thread: file copying runs on a background thread, store changes on the caller.
    suspend fun importUris(ctx: Context, uris: List<Uri>, store: Store): ImportResult {
        var added = 0
        var skipped = 0
        for (u in uris) {
            val name = displayName(ctx, u)
            if (!isMedia(name)) { skipped++; continue }
            val stem = name.substringBeforeLast('.')
            val ext = name.substringAfterLast('.', "").lowercase()
            val unique = uniqueName(store, stem, ext)
            val dest = File(store.libraryDir, unique)
            val ok = withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openInputStream(u)?.use { input -> dest.outputStream().use { input.copyTo(it) } } != null
                } catch (e: Exception) { dest.delete(); false }
            }
            if (!ok) { skipped++; continue }
            val t = makeTrack(store, unique)
            if (store.addTrack(t)) added++ else { dest.delete(); skipped++ }
        }
        return ImportResult(added, skipped)
    }

    suspend fun scanLibraryFolder(store: Store): Int {
        if (!store.isAdmin) return 0
        val files = withContext(Dispatchers.IO) { store.libraryDir.listFiles()?.filter { it.isFile && !it.name.startsWith(".") } ?: emptyList() }
        var added = 0
        for (f in files) {
            if (isMedia(f.name) && !store.hasFile(f.name)) {
                val t = makeTrack(store, f.name)
                if (store.addTrack(t)) added++
            }
        }
        return added
    }

    fun mediaStoreUri(id: String): Uri? {
        val n = id.toLongOrNull() ?: return null
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, n)
    }

    data class DeviceImport(val added: Int, val skipped: Int)

    // Songs that already live on the phone (Music, Downloads ...). They are played in place, not copied.
    suspend fun importDeviceMusic(ctx: Context, store: Store): DeviceImport {
        data class Found(val id: String, val title: String, val artist: String, val album: String, val genre: String, val dur: Int)
        val found = withContext(Dispatchers.IO) {
            val out = ArrayList<Found>()
            val hasGenre = Build.VERSION.SDK_INT >= 30
            val proj = ArrayList(listOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION
            ))
            if (hasGenre) proj.add(MediaStore.Audio.Media.GENRE)
            try {
                ctx.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj.toTypedArray(),
                    "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null
                )?.use { c ->
                    while (c.moveToNext()) {
                        fun clean(s: String?) = if (s == null || s == "<unknown>") "" else s
                        out.add(Found(
                            c.getLong(0).toString(), clean(c.getString(1)).ifEmpty { "Untitled" }, clean(c.getString(2)),
                            clean(c.getString(3)), if (hasGenre) clean(c.getString(5)) else "", (c.getLong(4) / 1000).toInt()
                        ))
                    }
                }
            } catch (_: Exception) {}
            out
        }
        var added = 0
        var skipped = 0
        for (s in found) {
            if (store.hasMedia(s.id)) continue
            var title = TextTools.noEmoji(s.title)
            var artist = s.artist
            if (artist.isEmpty()) {
                val (a, t) = TextTools.splitArtistTitle(artist, title)
                artist = a; title = t
            }
            val t = Track(
                id = 0, title = title, artist = artist, album = s.album, genre = s.genre, durationSec = s.dur,
                mediaID = s.id, category = GenreTools.fromTags(s.genre)
            )
            if (store.addTrack(t)) added++ else skipped++
        }
        return DeviceImport(added, skipped)
    }
}
