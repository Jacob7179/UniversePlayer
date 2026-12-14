package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.decodeVideoLyricSource
import com.moriafly.universeplayer.playback.readVideoLyricRecords
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Only the document explicitly chosen in the lyric picker; never invoked by the media scanner. */
internal suspend fun readVideoLyrics(context: Context, uri: Uri): String? {
    if (uri.scheme != "content" && uri.scheme != "file") return null
    val work = currentCoroutineContext()
    val source = context.contentResolver.openFileDescriptor(uri, "r")?.use { selected ->
        if (selected.statSize !in 1..(256L * 1024 * 1024)) return null
        work.ensureActive()
        readVideoLyricRecords(File("/proc/self/fd/${selected.fd}"))?.let(::decodeVideoLyricSource)
    }
    work.ensureActive()
    return source?.takeIf { lyricSourceFits(it) && canSaveLyrics(it) }
}
