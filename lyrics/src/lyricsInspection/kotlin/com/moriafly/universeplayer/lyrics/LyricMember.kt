package com.moriafly.universeplayer.lyrics

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** Only accept native editor formats. Never reinterpret an invalid timed document as arbitrary text. */
fun decodeLyricMember(bytes: ByteArray, name: String?): String? {
    if (bytes.size !in 1..1_048_576) return null
    val charset = when (ByteBuffer.wrap(bytes).run { if (remaining() < 2) 0 else short.toInt() and 65535 }) {
        0xFEFF, 0xFFFE -> Charsets.UTF_16
        else -> Charsets.UTF_8
    }
    val text = try {
        charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    } catch (_: CharacterCodingException) {
        return null
    }
    if (text.any { it < ' ' && it !in "\r\n\t" } || text.encodeToByteArray().size > 1_048_576) return null
    val format = lyricsFormat(text)
    when (name?.substringAfterLast('.', "")?.lowercase()) {
        "txt" -> Unit
        "lrc", "lrcutf8", "elrc" -> if (format != LyricsFormat.LRC) return null
        "ttml", "ttml2" -> if (format != LyricsFormat.TTML) return null
        null -> if (format == LyricsFormat.TEXT) return null
        else -> return null
    }
    return text.takeIf(::canSaveLyrics)
}
