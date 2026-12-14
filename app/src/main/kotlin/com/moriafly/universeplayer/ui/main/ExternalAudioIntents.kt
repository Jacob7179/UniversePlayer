package com.moriafly.universeplayer.ui.main

import android.content.Intent
import android.net.Uri
import android.os.BadParcelableException
import androidx.core.content.IntentCompat

/**
 * Audio files handed to the player by another app: a file manager opening a
 * track (ACTION_VIEW) or a share sheet sending one or more tracks
 * (ACTION_SEND / ACTION_SEND_MULTIPLE). Anything else returns an empty list.
 */
internal fun externalAudioUris(intent: Intent?): List<Uri> {
    if (intent == null) return emptyList()
    val uris = try {
        when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
            )
            Intent.ACTION_SEND_MULTIPLE -> {
                // Older Android versions do not validate the element types of a parcelable list.
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    .orEmpty().filterIsInstance<Uri>()
            }
            else -> emptyList()
        }
    } catch (_: BadParcelableException) {
        emptyList()
    }
    return uris.ifEmpty { intent.clipDataUris() }
        .filter { it.scheme == "content" || it.scheme == "file" }
        .distinct()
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
