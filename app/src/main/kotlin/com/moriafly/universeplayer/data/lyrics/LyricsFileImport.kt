package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.moriafly.universeplayer.data.library.readLocalBytes
import com.moriafly.universeplayer.lyrics.decodeLyricFile

internal suspend fun readImportedLyrics(context: Context, uri: Uri): String? {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment
    if (name != null && supportsDocumentLyrics(name)) {
        return readDocumentLyrics(context, uri, name)?.takeIf(::lyricSourceFits)
    }
    val bytes = readLocalBytes(context, uri) ?: return null
    return decodeLyricFile(bytes, name)?.takeIf(::lyricSourceFits)
}
