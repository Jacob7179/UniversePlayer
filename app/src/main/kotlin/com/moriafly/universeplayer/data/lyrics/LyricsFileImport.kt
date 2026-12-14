package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.moriafly.universeplayer.data.library.readLocalText
import com.moriafly.universeplayer.lyrics.decodeScoreFile
import com.moriafly.universeplayer.lyrics.scoreFileLimit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun readImportedLyrics(context: Context, uri: Uri): String? {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment
    val limit = name?.let(::scoreFileLimit)
    if (name == null || limit == null) {
        return readLocalText(context, uri)?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
    }
    val task = currentCoroutineContext()
    return context.contentResolver.openInputStream(uri)?.use { input ->
        withMusicProject(input, context.cacheDir, limit, { task.ensureActive() }) { file ->
            decodeScoreFile(file, name)
        }
    }?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
}
