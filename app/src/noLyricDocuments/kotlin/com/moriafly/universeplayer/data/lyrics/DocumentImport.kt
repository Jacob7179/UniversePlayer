package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri

// The default player has no document formats, parser dependencies or staging logic.
@Suppress("UNUSED_PARAMETER")
internal fun supportsDocumentLyrics(name: String): Boolean = false

@Suppress("UNUSED_PARAMETER")
internal suspend fun readDocumentLyrics(context: Context, uri: Uri, name: String): String? = null
