package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.moriafly.universeplayer.data.library.readLocalBytes
import com.moriafly.universeplayer.data.library.readLocalText
import com.moriafly.universeplayer.lyrics.decodeKaraokeFile
import com.moriafly.universeplayer.lyrics.decodeScoreFile
import com.moriafly.universeplayer.lyrics.karaokeFileLimit
import com.moriafly.universeplayer.lyrics.scoreFileLimit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun readImportedLyrics(context: Context, uri: Uri): String? {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment
    val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
    val audioWithoutExtension = extension.isEmpty() && context.contentResolver.getType(uri)?.startsWith("audio/") == true
    if (extension in embeddedAudioExtensions || audioWithoutExtension) {
        return readEmbeddedAudioLyrics(context.contentResolver, uri)
    }
    when (extension) {
        "exe", "dll", "so", "elf", "wim", "esd", "iso", "img", "vhd", "vpc", "vhdx", "vmdk", "vdi", "qcow2", "dmg" ->
            return readInspectionLyrics(context, uri, name.orEmpty(), extension)
    }
    if (name != null && (extension == "zip" || extension == "gz")) {
        return readLocalBytes(context, uri)?.let { readLyricArchive(it, name) }
    }
    val scoreLimit = name?.let(::scoreFileLimit)
    val limit = when (extension) {
        "ewpx", "ewsx" -> 128L * 1024 * 1024
        else -> scoreLimit ?: name?.let(::karaokeFileLimit)
    }
    if (name == null || limit == null) {
        return readLocalText(context, uri)?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
    }
    val task = currentCoroutineContext()
    return context.contentResolver.openInputStream(uri)?.use { input ->
        withMusicProject(input, context.cacheDir, limit, { task.ensureActive() }) { file ->
            when {
                scoreLimit != null -> decodeScoreFile(file, name)
                extension == "ewpx" -> readEasyWorshipPresentationLyrics(file, context.cacheDir)
                extension == "ewsx" -> readEasyWorshipScheduleLyrics(file, context.cacheDir)
                else -> decodeKaraokeFile(file, name)
            }
        }
    }?.takeIf { it.isNotBlank() && '\u0000' !in it && lyricSourceFits(it) }
}
