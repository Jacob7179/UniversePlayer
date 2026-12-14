package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import com.moriafly.universeplayer.data.library.readLocalText

internal fun readImportedLyrics(context: Context, uri: Uri): String? =
    readLocalText(context, uri)?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
