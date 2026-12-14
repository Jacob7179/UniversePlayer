package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.moriafly.universeplayer.BuildConfig
import com.moriafly.universeplayer.data.library.readLocalText
import com.moriafly.universeplayer.lyrics.MAX_UNREAL_LYRIC_BYTES
import com.moriafly.universeplayer.lyrics.decodeMetadataLyrics
import com.moriafly.universeplayer.lyrics.decodeUnrealStringTableLyrics
import com.moriafly.universeplayer.lyrics.metadataInputLimit
import com.moriafly.universeplayer.lyrics.readBoundedMetadata
import com.moriafly.universeplayer.playback.readDwgLyricRecords
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Explicit local selection only. Extracted text goes to an editable draft, never directly into playback. */
internal suspend fun readSelectedLyrics(context: Context, uris: List<Uri>, draft: Boolean): String? {
    if (uris.size !in 1..2) return null
    val resolver = context.contentResolver
    val names = uris.associateWith { uri ->
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
    }
    val coroutine = currentCoroutineContext()
    if (uris.size == 2) {
        if (!draft) return null
        val header = uris.singleOrNull { names.getValue(it).endsWith(".uasset", true) } ?: return null
        val payload = uris.singleOrNull { names.getValue(it).endsWith(".uexp", true) } ?: return null
        val stem = names.getValue(header).substringBeforeLast('.')
        if (stem.isBlank() || !stem.equals(names.getValue(payload).substringBeforeLast('.'), true)) return null
        fun limitedBytes(uri: Uri): ByteArray? {
            coroutine.ensureActive()
            return resolver.openInputStream(uri)?.use { it.readBoundedMetadata(MAX_UNREAL_LYRIC_BYTES) }
                ?.takeIf { it.size in 1..MAX_UNREAL_LYRIC_BYTES }
        }
        return decodeUnrealStringTableLyrics(limitedBytes(header) ?: return null, limitedBytes(payload) ?: return null)
    }

    val uri = uris.single()
    val name = names.getValue(uri)
    if (name.endsWith(".uexp", true)) return null
    val limit = metadataInputLimit(name) ?: return readLocalText(context, uri)
    if (!draft || name.endsWith(".dwg", true) && !BuildConfig.DWG_LYRICS) return null

    // Never use a provider's filename for a local path, or trust its declared file length.
    val temp = File.createTempFile("selected-lyrics-", ".tmp", context.cacheDir)
    try {
        resolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output ->
                var remaining = limit
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    coroutine.ensureActive()
                    val count = input.read(buffer, 0, minOf(buffer.size, remaining + 1))
                    if (count < 0) break
                    if (count == 0 || count > remaining) return null
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
        } ?: return null
        return decodeMetadataLyrics(temp, name, ::readDwgLyricRecords) { coroutine.ensureActive() }
    } finally {
        temp.delete()
    }
}
