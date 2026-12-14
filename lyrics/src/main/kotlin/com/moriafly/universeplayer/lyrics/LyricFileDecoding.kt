package com.moriafly.universeplayer.lyrics

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException

private const val MAX_LYRIC_BYTES = 1_048_576
private val legacyChineseLyrics = setOf("qrc", "lrc", "spl", "lrcx", "trc", "ksc")

/** Convert a local lyric file into the source text used by the editor and player. */
fun decodeLyricFile(bytes: ByteArray, fileName: String? = null): String? {
    if (bytes.isEmpty() || bytes.size > MAX_LYRIC_BYTES) return null
    if (hasBinaryKrcHeader(bytes)) return decodeBinaryKrc(bytes)?.takeIf(::validLyricSource)
    if (hasBinaryQrcHeader(bytes)) return decodeBinaryQrc(bytes)?.takeIf(::validLyricSource)
    val extension = fileName?.substringAfterLast('.', "")?.lowercase()
    if (extension == "zrce") decodeBinaryZrce(bytes)?.takeIf(::validLyricSource)?.let { return it }
    if (extension == "hrc" && hasZlibHeader(bytes)) return readHrcFile(bytes)?.takeIf(::validLyricSource)
    if (isBitmapSubtitle(bytes, extension)) return null
    if (hasEbuStlHeader(bytes)) return decodeEbuStl(bytes)?.takeIf(::validLyricSource)
    val utf16 = bytes.size >= 2 && (
        (bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte()) ||
            (bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte())
        )
    val unicode = strictDecode(bytes, if (utf16) Charsets.UTF_16 else Charsets.UTF_8)
    // Some Migu exports are UTF-16LE without a BOM. Only accept a parsed Migu payload.
    if (extension == "mrc" && !utf16 && bytes.size % 2 == 0 && (unicode == null || '\u0000' in unicode)) {
        return strictDecode(bytes, Charsets.UTF_16LE)?.takeIf {
            validLyricSource(it) && lyricsFormat(it) in setOf(LyricsFormat.MRC, LyricsFormat.QRC) && canSaveLyrics(it)
        }
    }
    val text = when {
        unicode != null -> unicode.removePrefix("\uFEFF")
        utf16 || extension !in legacyChineseLyrics -> return null
        else -> strictDecode(bytes, Charset.forName("GB18030"))
            ?.takeIf { lyricsFormat(it) != LyricsFormat.TEXT } ?: return null
    }
    if (text.isBlank() || '\u0000' in text) return null
    if (text.trimStart().startsWith("# VobSub index file", true)) return null
    if (extension == "mpl" && lyricsFormat(text) != LyricsFormat.MPL2) {
        return readUntimedMpl(text)?.takeIf(::validLyricSource)
    }
    // The database only stores source text. Preserve explicit format information
    // for ambiguous timestamps through draft edits, saves and playback reloads.
    val source = when (extension) {
        "spl", "eslrc" -> if (lyricsFormat(text) == LyricsFormat.LRC) SPL_HINT + text else text
        "dks" -> if (lyricsFormat(text) == LyricsFormat.LRC) DKS_HINT + text else text
        "lrc", "lrcutf8", "elrc", "rlrc", "tlrc" -> if (lyricsFormat(text) in setOf(LyricsFormat.SPL, LyricsFormat.TRC, LyricsFormat.DKS) &&
            text.lineSequence().any { lrcLineTimings(it).isNotEmpty() }
        ) LRC_HINT + text else text
        else -> text
    }
    // A renamed opaque project is never a lyric. Require a compatible timed payload.
    val expected = when (extension) {
        "mrc" -> if (lyricsFormat(source) == LyricsFormat.QRC) LyricsFormat.QRC else LyricsFormat.MRC
        "alrc" -> if (lyricsFormat(source) == LyricsFormat.LRC) LyricsFormat.LRC else LyricsFormat.ALRC
        "lsy" -> LyricsFormat.LYS
        "xtrc", "trc" -> LyricsFormat.TRC
        "hrc" -> LyricsFormat.HRC
        "ksc" -> LyricsFormat.KSC
        "wsy" -> LyricsFormat.WSY
        "zrce" -> LyricsFormat.ZRCE
        "lyl" -> LyricsFormat.LYL
        "lys" -> LyricsFormat.LYS
        "lqe" -> LyricsFormat.LQE
        "lddc" -> LyricsFormat.LDDC
        "lrcv2" -> LyricsFormat.LRCV2
        "lrcx" -> LyricsFormat.LRCX
        "yml", "yaml" -> if (fileName.endsWith(".lyricsfile.$extension", true)) LyricsFormat.LYRICSFILE else null
        else -> null
    }
    if (expected != null && (lyricsFormat(source) != expected || !canSaveLyrics(source))) return null
    if (extension in captionExtensions) {
        val format = lyricsFormat(source)
        val matches = when (extension) {
            "itt", "dfxp", "ttml2" -> format == LyricsFormat.TTML
            "ytt" -> format in setOf(LyricsFormat.SRV1, LyricsFormat.SRV2, LyricsFormat.SRV3)
            "smi" -> format == LyricsFormat.SAMI
            "sml" -> format == LyricsFormat.SMIL || format == LyricsFormat.SMILTEXT
            "js" -> format == LyricsFormat.JSS
            "mpl" -> format == LyricsFormat.MPL2
            "sub" -> format.extension == "sub" || format == LyricsFormat.SBV
            else -> format.extension == extension
        }
        if (!matches || !canSaveLyrics(source)) return null
    }
    return source.takeIf(::validLyricSource)
}

private val captionExtensions = setOf(
    "dfxp", "itt", "ttml2", "cmml", "rt", "sami", "smi", "smil", "sml", "smiltext", "texml", "ttxt",
    "usf", "qttext", "json3", "srv1", "srv2", "srv3", "sbv", "ytt", "bcc", "aqt", "dks", "js", "jss",
    "mpl", "mpl2", "mpsub", "pjs", "sub", "sbt", "sst", "vkt", "zeg", "s2k", "ssts", "vsf", "mcc",
    "scc", "tts", "stl",
)

internal const val DKS_HINT = "[upformat:dks]\n"
internal const val SPL_HINT = "[upformat:spl]\n"
internal const val LRC_HINT = "[upformat:lrc]\n"

fun exportedLyricSource(source: String): String = when {
    source.startsWith(DKS_HINT) -> source.removePrefix(DKS_HINT)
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
        previous.startsWith(DKS_HINT) -> DKS_HINT
        else -> return edited
    }
    val visible = exportedLyricSource(edited)
    return when (lyricsFormat(visible)) {
        LyricsFormat.TEXT, LyricsFormat.LRC, LyricsFormat.SPL, LyricsFormat.TRC, LyricsFormat.DKS -> prefix + visible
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

private fun hasZlibHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 2) return false
    val first = bytes[0].toInt() and 0xff
    val second = bytes[1].toInt() and 0xff
    return first and 0x0f == 8 && first ushr 4 <= 7 && (first * 256 + second) % 31 == 0
}

private fun isBitmapSubtitle(bytes: ByteArray, extension: String?): Boolean {
    // .idx stores VobSub offsets, not lyric text; paired .sub may be bitmap or text.
    if (extension == "idx" || extension == "sup" || extension == "cdg") return true
    if (extension != "sub" || bytes.size < 4) return false
    return bytes[0] == 0.toByte() && bytes[1] == 0.toByte() &&
        bytes[2] == 1.toByte() && bytes[3] == 0xba.toByte()
}

// MPlayer 1 stores video frame numbers, but does not declare a frame rate.
private val mplayerFrameRow = Regex("""^(\d+),(\d+),\d+,(.+)$""")

private fun readUntimedMpl(source: String): String? {
    val text = mutableListOf<String>()
    for (raw in source.lineSequence()) {
        if (raw.isBlank()) continue
        val row = mplayerFrameRow.matchEntire(raw.trim()) ?: return null
        val start = row.groupValues[1].toLongOrNull() ?: return null
        val end = row.groupValues[2].toLongOrNull() ?: return null
        if (end < start) return null
        text += row.groupValues[3].replace('|', '\n')
    }
    return text.joinToString("\n").takeIf(String::isNotBlank)
}
