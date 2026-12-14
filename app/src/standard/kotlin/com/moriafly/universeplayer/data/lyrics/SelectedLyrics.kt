package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import com.moriafly.universeplayer.data.library.readLocalText

internal suspend fun readSelectedLyrics(context: Context, uris: List<Uri>, draft: Boolean): String? =
    uris.singleOrNull()?.let { readLocalText(context, it) }
