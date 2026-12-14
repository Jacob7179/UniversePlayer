package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.moriafly.universeplayer.data.library.readLocalBytes
import com.moriafly.universeplayer.data.library.readLocalText

internal fun readImportedLyrics(context: Context, uri: Uri): String? {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment
    if (name != null && (name.endsWith(".zip", true) || name.endsWith(".gz", true))) {
        return readLocalBytes(context, uri)?.let { readLyricArchive(it, name) }
    }
    return readLocalText(context, uri)?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
}
