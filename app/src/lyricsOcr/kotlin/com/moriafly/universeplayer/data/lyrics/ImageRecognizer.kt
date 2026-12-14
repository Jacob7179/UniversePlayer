package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import com.moriafly.universeplayer.R
import com.moriafly.universeplayer.lyrics.MAX_HOSTER_KMA_LYRIC_BYTES
import com.moriafly.universeplayer.lyrics.decodeVideoBitmapLyricCues
import com.moriafly.universeplayer.lyrics.hosterKmaLyricCues
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val ocrGate = Mutex()

internal val imageRecognizer = LyricsRecognizer(R.string.lyrics_ocr) { context, files ->
    // Keep model installation and native recognition serialized even across editors.
    ocrGate.withLock {
        try {
            recognizeImages(context, files)
        } catch (failure: LinkageError) {
            throw java.io.IOException("Offline image recognition unavailable", failure)
        }
    }
}

private suspend fun recognizeImages(context: Context, files: List<Uri>): String? {
    if (files.size !in 1..4 || files.distinct().size != files.size) return null
    val extensions = files.associateWith { recognitionFileName(context, it)?.substringAfterLast('.', "")?.lowercase() }
    val (models, sources) = files.partition { extensions[it] == "traineddata" }
    if (models.size > 2) return null
    if (sources.size == 2) {
        val index = sources.singleOrNull { extensions[it] == "idx" } ?: return null
        return readBitmapSubtitleLyrics(context, index, sources.first { it != index }, "idx", models)
    }
    val source = sources.singleOrNull() ?: return null
    return when (val extension = extensions[source] ?: return null) {
        "sup", "cdg" -> readBitmapSubtitleLyrics(context, source, null, extension, models)
        "kma" -> withOcrFile(context, source, ".kma", MAX_HOSTER_KMA_LYRIC_BYTES) {
            recognizeTimedBitmapLyrics(context, hosterKmaLyricCues(it), models)
        }
        "pdf" -> withOcrFile(context, source, ".pdf", MAX_PDF_LYRIC_BYTES.toLong()) {
            readPdfDocumentLyrics(context, it, models)
        }
        in rasterLyricExtensions -> withOcrFile(context, source, ".raster", MAX_RASTER_LYRIC_BYTES.toLong()) { file ->
            withLyricDocumentOcr(context, models) { recognize -> readRasterImageLyrics(file, extension, recognize) }
        }
        "mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "ts", "m2ts", "mpg" -> {
            val reader = bitmapVideoReader ?: return null
            val records = context.contentResolver.openFileDescriptor(source, "r")?.use { local ->
                if (local.statSize !in 1..(256L * 1024 * 1024)) return null
                currentCoroutineContext().ensureActive()
                reader(File("/proc/self/fd/${local.fd}"))
            } ?: return null
            currentCoroutineContext().ensureActive()
            recognizeTimedBitmapLyrics(context, decodeVideoBitmapLyricCues(records), models)
        }
        else -> null
    }
}

private suspend fun withOcrFile(
    context: Context,
    source: Uri,
    suffix: String,
    maxBytes: Long,
    read: suspend (File) -> String?,
): String? {
    val archive = File.createTempFile("lyrics-import-", suffix, context.cacheDir)
    try {
        val coroutine = currentCoroutineContext()
        context.contentResolver.openInputStream(source)?.use { input ->
            archive.outputStream().buffered().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    coroutine.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (count == 0 || total > maxBytes) return null
                    output.write(buffer, 0, count)
                }
            }
        } ?: return null
        coroutine.ensureActive()
        return read(archive)
    } finally {
        archive.delete()
    }
}
