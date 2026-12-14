package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.moriafly.universeplayer.data.library.readLocalText
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.decodeDiskImageLyrics
import com.moriafly.universeplayer.lyrics.decodeExecutableLyricMetadata
import com.moriafly.universeplayer.lyrics.decodeLyricMember
import com.moriafly.universeplayer.playback.readWimLyricCandidate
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
        "exe", "dll", "so", "elf" -> {
            val selected = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            ParcelFileDescriptor.AutoCloseInputStream(selected).use { input ->
                val size = selected.statSize
                if (size !in 52..(24L * 1024 * 1024)) return null
                val bytes = ByteArray(size.toInt())
                var offset = 0
                while (offset < bytes.size) {
                    work.ensureActive()
                    val n = input.read(bytes, offset, minOf(65536, bytes.size - offset))
                    if (n <= 0) return null
                    offset += n
                }
                if (input.read() != -1) return null
                decodeExecutableLyricMetadata(bytes, extension)
            }
        }
        "wim", "esd" -> context.contentResolver.openFileDescriptor(uri, "r")?.use { selected ->
            work.ensureActive()
            val image = File("/proc/self/fd/${selected.fd}")
            readWimLyricCandidate(image, context.cacheDir)?.let { (member, bytes) ->
                decodeLyricMember(bytes, member)
            }
        }
        "iso", "img", "vhd", "vpc", "vhdx", "vmdk", "vdi", "qcow2", "dmg" -> {
            val selected = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
            ParcelFileDescriptor.AutoCloseInputStream(selected).use { input ->
                if (selected.statSize <= 0) return null
                decodeDiskImageLyrics(input.channel, name) { work.ensureActive() }
            }
        }
        else -> return readLocalText(context, uri)?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
    }
    work.ensureActive()
    return source?.takeIf { lyricSourceFits(it) && canSaveLyrics(it) }
}
