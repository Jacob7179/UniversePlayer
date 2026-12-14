package com.moriafly.universeplayer.lyrics

import java.io.File
import java.io.IOException

private val notationFiles = setOf("musicxml", "mxl", "mscx", "mscz", "abc", "ly", "ily", "hum", "krn", "kern", "mei")
private val singingJson = setOf("ds", "dspx", "nn", "s5p", "svp", "ppsf")
private val singingBinary = setOf("dv", "sk", "mtp", "svip3")
private val singingProjects = setOf(
    "tlp", "tlpx", "ust", "ustx", "ufdata", "tssln", "tsmsln", "tssprj", "vog", "vfp", "vsq", "vsqx", "vpr", "vprx",
)

fun scoreFileLimit(name: String): Long? = when (name.substringAfterLast('.', "").lowercase()) {
    "nep" -> 128L * 1024 * 1024
    "svip", "vcp", in singingProjects -> 16L * 1024 * 1024
    in legacyScoreLyricExtensions, "musx", "ove", "scw", "cap" -> 24L * 1024 * 1024
    in notationFiles, in singingJson, in singingBinary, "gj", "ps_project", "msq", "nwc", "nwz",
    "gp3", "gtp", "mus" -> 8L * 1024 * 1024
    else -> null
}

/** Project assets are not loaded. Only accept lyrics that can be saved in the existing editor. */
fun decodeScoreFile(file: File, name: String): String? {
    val limit = scoreFileLimit(name) ?: return null
    if (!file.isFile || file.length() !in 1..limit) return null
    return try {
        when (val extension = name.substringAfterLast('.').lowercase()) {
            "nep" -> decodeNEditorProjectLyrics(file)
            in notationFiles -> decodeNotationScoreLyrics(file, extension)
            else -> decodeScoreBytes(file.inputStream().use { readBoundedScore(it, limit.toInt()) } ?: return null, name)
        }?.takeIf { it.encodeToByteArray().size <= 1_048_576 && canSaveLyrics(it) }
    } catch (_: IOException) {
        null
    }
}

internal fun decodeScoreBytes(bytes: ByteArray, name: String): String? {
    val limit = scoreFileLimit(name) ?: return null
    if (bytes.size.toLong() !in 1..limit) return null
    return when (val extension = name.substringAfterLast('.').lowercase()) {
        in singingJson -> decodeSingingSynthALyrics(bytes, extension)
        in singingBinary -> decodeSingingSynthANativeLyrics(bytes, extension)
        in singingProjects -> decodeSingingSynthBLyrics(bytes, extension)
        "nep" -> decodeNEditorProjectLyrics(bytes)
        "vcp" -> decodeCantorVcpLyrics(bytes)
        "gj" -> decodeGjgjLyrics(bytes)
        "svip" -> decodeXStudioNrbfLyrics(bytes)
        "ps_project" -> decodePocketSingerLyrics(bytes)
        "msq" -> synthAUtf8(bytes)?.let(::decodeMikotoSequenceLyrics)
        in legacyScoreLyricExtensions -> decodeLegacyScoreLyrics(bytes, extension)
        "musx" -> decodeFinaleScoreLyrics(bytes)
        "cap" -> decodeCapellaBinaryScoreLyrics(bytes)
        "nwc", "nwz" -> decodeNoteWorthyBinaryScoreLyrics(bytes)
        "ove", "scw" -> decodeOvertureScoreLyrics(bytes)
        "mus" -> decodeNativeFinaleMusLyrics(bytes)
        "gtp" -> decodeNativeGtpLyrics(bytes)
        "gp3" -> decodeGuitarPro3Lyrics(bytes)
        else -> null
    }
}
