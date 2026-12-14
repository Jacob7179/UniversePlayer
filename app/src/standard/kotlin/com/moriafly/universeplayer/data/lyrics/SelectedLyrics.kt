package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri

internal suspend fun readSelectedLyrics(context: Context, uris: List<Uri>, draft: Boolean): String? =
    uris.singleOrNull()?.let { readImportedLyrics(context, it) }
