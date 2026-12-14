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
    val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
    val audioWithoutExtension = extension.isEmpty() && context.contentResolver.getType(uri)?.startsWith("audio/") == true
    if (extension in embeddedAudioExtensions || audioWithoutExtension) {
        return readEmbeddedAudioLyrics(context.contentResolver, uri)
    }
    if (name != null && (extension == "zip" || extension == "gz")) {
        return readLocalBytes(context, uri)?.let { readLyricArchive(it, name) }
    }
    return readLocalText(context, uri)?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
}
