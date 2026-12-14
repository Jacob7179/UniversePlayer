package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import com.moriafly.universeplayer.data.library.readLocalText
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.decodeVideoLyricSource
import com.moriafly.universeplayer.playback.readVideoLyricRecords
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Only the document explicitly chosen in the lyric picker; never invoked by the media scanner. */
internal suspend fun readImportedLyrics(context: Context, uri: Uri): String? {
    if (uri.scheme != "content" && uri.scheme != "file") return null
    val name = recognitionFileName(context, uri).orEmpty()
    val work = currentCoroutineContext()
    val extension = name.substringAfterLast('.', "").lowercase()
    val source = when (extension) {
        "mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "ts", "m2ts", "mpg" ->
            context.contentResolver.openFileDescriptor(uri, "r")?.use { selected ->
                if (selected.statSize !in 1..(256L * 1024 * 1024)) return null
                work.ensureActive()
                readVideoLyricRecords(File("/proc/self/fd/${selected.fd}"))?.let(::decodeVideoLyricSource)
            }
        else -> return readLocalText(context, uri)?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
    }
    work.ensureActive()
    return source?.takeIf { lyricSourceFits(it) && canSaveLyrics(it) }
}
