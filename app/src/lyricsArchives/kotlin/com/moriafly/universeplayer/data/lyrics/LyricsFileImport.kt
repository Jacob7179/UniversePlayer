package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.moriafly.universeplayer.data.library.readLocalText
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.decodeExtendedLyricArchive
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Only the document explicitly chosen in the lyric picker; never invoked by the media scanner. */
internal suspend fun readImportedLyrics(context: Context, uri: Uri): String? {
    val name = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: IllegalArgumentException) {
        null
    } ?: uri.lastPathSegment.orEmpty()
    val work = currentCoroutineContext()
    val extension = name.substringAfterLast('.', "").lowercase()
    val source = when (extension) {
        "7z", "rar", "tar", "bz2", "xz", "zst", "cab", "deb", "rpm", "apk" -> {
            val cache = context.cacheDir
            val limit = 128L * 1024 * 1024
            val staged = File.createTempFile("lyrics-", ".import", cache)
            try {
                val stream = context.contentResolver.openInputStream(uri) ?: return null
                stream.use { input ->
                    staged.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            work.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0 || total + count > limit) return null
                            if (cache.usableSpace < count + 16L * 1024 * 1024) return null
                            output.write(buffer, 0, count)
                            total += count
                        }
                    }
                }
                decodeExtendedLyricArchive(staged, name) { work.ensureActive() }
            } finally {
                staged.delete()
            }
        }
        else -> return readLocalText(context, uri)?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
    }
    work.ensureActive()
    return source?.takeIf { lyricSourceFits(it) && canSaveLyrics(it) }
}
