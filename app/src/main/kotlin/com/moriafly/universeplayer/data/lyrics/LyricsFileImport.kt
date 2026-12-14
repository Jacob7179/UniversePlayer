package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.moriafly.universeplayer.data.library.readLocalBytes
import com.moriafly.universeplayer.lyrics.decodeKaraokeFile
import com.moriafly.universeplayer.lyrics.decodeLyricFile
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
    when (extension) {
        "mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "ts", "m2ts", "mpg" ->
            return readVideoLyrics(context, uri)
    }
    val audioWithoutExtension = extension.isEmpty() && context.contentResolver.getType(uri)?.startsWith("audio/") == true
    if (extension in embeddedAudioExtensions || audioWithoutExtension) {
        return readEmbeddedAudioLyrics(context.contentResolver, uri)
    }
    // The document decoder recognizes .json.gz; other gzip files still use the archive reader.
    if (name != null && supportsDocumentLyrics(name)) {
        return readDocumentLyrics(context, uri, name)?.takeIf(::lyricSourceFits)
    }
    when (extension) {
        "exe", "dll", "so", "elf", "wim", "esd", "iso", "img", "vhd", "vpc", "vhdx", "vmdk", "vdi", "qcow2", "dmg" ->
            return readInspectionLyrics(context, uri, name.orEmpty(), extension)
    }
    if (name != null && (extension == "zip" || extension == "gz")) {
        return readLocalBytes(context, uri)?.let { readLyricArchive(it, name) }
    }
    if (name != null && extension in extendedArchiveExtensions) {
        return readExtendedArchiveLyrics(context, uri, name)
    }
    val scoreLimit = name?.let(::scoreFileLimit)
    val limit = when (extension) {
        "ewpx", "ewsx" -> 128L * 1024 * 1024
        else -> scoreLimit ?: name?.let(::karaokeFileLimit)
    }
    if (name == null || limit == null) {
        val bytes = readLocalBytes(context, uri) ?: return null
        return decodeLyricFile(bytes, name)?.takeIf(::lyricSourceFits)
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
