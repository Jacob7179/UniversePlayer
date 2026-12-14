package com.moriafly.universeplayer.data.lyrics

import com.moriafly.universeplayer.data.library.MAX_LOCAL_TEXT_BYTES
import com.moriafly.universeplayer.lyrics.LyricsFormat
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.lyricsFormat
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

private const val MAX_ENTRIES = 128
private const val MAX_TOTAL_BYTES = 4 * MAX_LOCAL_TEXT_BYTES

/** Only explicit lyric imports. Never unpack to disk or open nested archives. */
internal fun readLyricArchive(bytes: ByteArray, name: String): String? {
    if (bytes.size !in 1..MAX_LOCAL_TEXT_BYTES) return null
    val stem = name.substringAfterLast('/').substringBeforeLast('.')
    return try {
        when {
            name.endsWith(".gz", true) -> GZIPInputStream(bytes.inputStream()).use { input ->
                val content = input.readMember(MAX_LOCAL_TEXT_BYTES) ?: return null
                decodeMember(content, stem.substringAfterLast('.', "").lowercase())
            }
            name.endsWith(".zip", true) -> ZipInputStream(bytes.inputStream()).use { it.readLyrics(stem) }
            else -> null
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        // ZipInputStream can reject malformed entry names before producing an entry.
        null
    }
}

private fun ZipInputStream.readLyrics(stem: String): String? {
    var remaining = MAX_TOTAL_BYTES
    var count = 0
    var bestScore = 0
    var result: String? = null
    while (true) {
        val entry = nextEntry ?: break
        if (++count > MAX_ENTRIES) return null
        val path = entry.name.removeSuffix("/")
        if (path.length > 1024 || '\\' in path || ':' in path || path.any(Char::isISOControl) ||
            path.split('/').any { it.isEmpty() || it == "." || it == ".." }
        ) return null
        // Draining via closeEntry() would inflate skipped entries without a limit.
        val limit = minOf(remaining, MAX_LOCAL_TEXT_BYTES)
        if (entry.size > limit) return null
        val content = readMember(limit) ?: return null
        remaining -= content.size
        if (entry.isDirectory || path.startsWith("__MACOSX/")) continue
        val leaf = path.substringAfterLast('/')
        val base = leaf.substringBeforeLast('.')
        val extension = leaf.substringAfterLast('.', "").lowercase()
        val score = when {
            base.equals(stem, true) -> 6
            base.equals("lyrics", true) || base == "歌词" -> 4
            extension == "txt" -> continue // e.g. README.txt, license.txt
            else -> 2
        } + when (extension) {
            "lrc", "ttml" -> 1
            "txt" -> 0
            else -> continue
        }
        if (score < bestScore) continue
        val source = decodeMember(content, extension) ?: continue
        // Do not attach an arbitrary track from a multi-song archive.
        result = if (score > bestScore || result == source) source else null
        bestScore = score
    }
    return result
}

private fun InputStream.readMember(limit: Int): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > limit) return null
        output.write(buffer, 0, count)
    }
}

private fun decodeMember(content: ByteArray, extension: String): String? {
    val bom = if (content.size < 2) 0 else ByteBuffer.wrap(content).short.toInt() and 0xffff
    val charset = if (bom == 0xfeff || bom == 0xfffe) Charsets.UTF_16 else Charsets.UTF_8
    val source = try {
        charset.newDecoder().decode(ByteBuffer.wrap(content)).toString().removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        return null
    }
    if ('\u0000' in source || !lyricSourceFits(source)) return null
    val format = lyricsFormat(source)
    when (extension) {
        "lrc" -> if (format != LyricsFormat.LRC) return null
        "ttml" -> if (format != LyricsFormat.TTML) return null
        "txt" -> Unit
        else -> if (format == LyricsFormat.TEXT) return null // unnamed .gz must carry timing
    }
    return source.takeIf(::canSaveLyrics)
}
