package com.moriafly.universeplayer.ui.main

import android.content.Intent
import android.net.Uri
import android.os.Build

/**
 * Audio files handed to the player by another app: a file manager opening a
 * track (ACTION_VIEW) or a share sheet sending one or more tracks
 * (ACTION_SEND / ACTION_SEND_MULTIPLE). Anything else returns an empty list.
 */
internal fun externalAudioUris(intent: Intent?): List<Uri> {
    if (intent == null) return emptyList()
    val uris = when (intent.action) {
        Intent.ACTION_VIEW -> listOfNotNull(intent.data)
        Intent.ACTION_SEND -> listOfNotNull(intent.streamExtra())
        Intent.ACTION_SEND_MULTIPLE -> intent.streamListExtra()
        else -> emptyList()
    }.ifEmpty { intent.clipDataUris() }
    return uris
        .filter { it.scheme == "content" || it.scheme == "file" }
        .distinct()
}

private fun Intent.streamExtra(): Uri? =
    if (Build.VERSION.SDK_INT >= 33) {
        getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
    }

private fun Intent.streamListExtra(): List<Uri> =
    if (Build.VERSION.SDK_INT >= 33) {
        getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
    } else {
        @Suppress("DEPRECATION")
        getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
    }

private fun Intent.clipDataUris(): List<Uri> {
    if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return emptyList()
    val clip = clipData ?: return emptyList()
    return buildList {
        for (index in 0 until clip.itemCount) {
            clip.getItemAt(index).uri?.let(::add)
        }
    }
}
