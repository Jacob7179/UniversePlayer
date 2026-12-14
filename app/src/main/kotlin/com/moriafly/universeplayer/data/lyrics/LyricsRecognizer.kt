package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes

internal class LyricsRecognizer(
    @StringRes val label: Int,
    val read: suspend (Context, List<Uri>) -> String?,
)

internal class RecognitionError(@StringRes val messageId: Int) : IllegalArgumentException()

internal val lyricsRecognizers = listOfNotNull(audioRecognizer, imageRecognizer)

internal fun recognitionFileName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
}.getOrNull() ?: uri.lastPathSegment
