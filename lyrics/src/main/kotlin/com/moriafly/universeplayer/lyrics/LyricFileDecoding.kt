package com.moriafly.universeplayer.lyrics

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException

private const val MAX_LYRIC_BYTES = 1_048_576
private val legacyChineseLyrics = setOf("qrc", "lrc", "spl")

/** Convert a local lyric file into the source text used by the editor and player. */
fun decodeLyricFile(bytes: ByteArray, fileName: String? = null): String? {
    if (bytes.isEmpty() || bytes.size > MAX_LYRIC_BYTES) return null
    if (hasBinaryKrcHeader(bytes)) return decodeBinaryKrc(bytes)?.takeIf(::validLyricSource)
    if (hasBinaryQrcHeader(bytes)) return decodeBinaryQrc(bytes)?.takeIf(::validLyricSource)
    val extension = fileName?.substringAfterLast('.', "")?.lowercase()
    val utf16 = bytes.size >= 2 && (
        (bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte()) ||
            (bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte())
        )
    val unicode = strictDecode(bytes, if (utf16) Charsets.UTF_16 else Charsets.UTF_8)
    val text = when {
        unicode != null -> unicode.removePrefix("\uFEFF")
        utf16 || extension !in legacyChineseLyrics -> return null
        else -> strictDecode(bytes, Charset.forName("GB18030"))
            ?.takeIf { lyricsFormat(it) != LyricsFormat.TEXT } ?: return null
    }
    if (text.isBlank() || '\u0000' in text) return null
    // The database only stores source text. Preserve explicit format information
    // for ambiguous timestamps through draft edits, saves and playback reloads.
    val source = when (extension) {
        "spl" -> if (lyricsFormat(text) == LyricsFormat.LRC) SPL_HINT + text else text
        "lrc" -> if (lyricsFormat(text) == LyricsFormat.SPL &&
            text.lineSequence().any { lrcLineTimings(it).isNotEmpty() }
        ) LRC_HINT + text else text
        else -> text
    }
    return source.takeIf(::validLyricSource)
}

internal const val SPL_HINT = "[upformat:spl]\n"
internal const val LRC_HINT = "[upformat:lrc]\n"

fun exportedLyricSource(source: String): String = when {
    source.startsWith(SPL_HINT) -> source.removePrefix(SPL_HINT)
    source.startsWith(LRC_HINT) -> source.removePrefix(LRC_HINT)
    else -> source
}

/** Keep the import hint for ambiguous timestamps, not for a different pasted format. */
fun replaceEditableLyricSource(previous: String, edited: String): String {
    if (edited.isBlank()) return edited
    val prefix = when {
        previous.startsWith(SPL_HINT) -> SPL_HINT
        previous.startsWith(LRC_HINT) -> LRC_HINT
        else -> return edited
    }
    val visible = exportedLyricSource(edited)
    return when (lyricsFormat(visible)) {
        LyricsFormat.TEXT, LyricsFormat.LRC, LyricsFormat.SPL -> prefix + visible
        else -> visible
    }
}

private fun validLyricSource(text: String): Boolean =
    text.isNotBlank() && '\u0000' !in text && text.toByteArray(Charsets.UTF_8).size <= MAX_LYRIC_BYTES

private fun strictDecode(bytes: ByteArray, charset: Charset): String? = try {
    charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
} catch (_: CharacterCodingException) {
    null
}
