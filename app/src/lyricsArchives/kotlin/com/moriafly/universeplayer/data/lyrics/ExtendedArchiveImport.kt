package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.decodeExtendedLyricArchive
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal val extendedArchiveExtensions = setOf("7z", "rar", "tar", "bz2", "xz", "zst", "cab", "deb", "rpm", "apk")

/** Only the document explicitly chosen in the lyric picker; never invoked by the media scanner. */
internal suspend fun readExtendedArchiveLyrics(context: Context, uri: Uri, name: String): String? {
    val work = currentCoroutineContext()
    val cache = context.cacheDir
    val limit = 128L * 1024 * 1024
    val staged = File.createTempFile("lyrics-", ".import", cache)
    val source = try {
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
    work.ensureActive()
    return source?.takeIf { lyricSourceFits(it) && canSaveLyrics(it) }
}
