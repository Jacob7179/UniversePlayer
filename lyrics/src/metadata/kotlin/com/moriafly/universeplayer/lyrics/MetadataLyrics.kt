package com.moriafly.universeplayer.lyrics

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CancellationException

private const val MIB = 1_048_576
private val fonts = setOf("ttf", "otf", "woff", "woff2")
private val scientific = setOf("mat", "h5", "hdf5", "nc", "npy", "npz")
private val annotations = setOf("kml", "kmz", "geojson", "gpx", "pdb", "cif", "mol", "sdf", "fits", "fit", "fts")

/** Only consulted by the user's explicit editor import, never library discovery or playback. */
fun metadataInputLimit(name: String): Int? = when (name.substringAfterLast('.', "").lowercase()) {
    "fig", "sketch", "kra", "blend" -> 256 * MIB
    "har" -> 64 * MIB
    "psd", "psb", "xcf" -> 48 * MIB
    "aep", "kmz", "fits", "fit", "fts" -> 32 * MIB
    "pcap", "pcapng", "prproj", "obj", "dxf" -> 16 * MIB
    "dwg", "uasset", "ai", in fonts, in scientific -> 8 * MIB
    "fcpxml", "unity", "tscn", "tres", "gltf", in annotations -> 2 * MIB
    in sourceCodeLyricExtensions -> MIB
    else -> null
}

fun decodeMetadataLyrics(
    file: File,
    name: String,
    readDwg: ((File) -> ByteArray?)? = null,
    checkActive: () -> Unit = {},
): String? {
    val limit = metadataInputLimit(name) ?: return null
    if (!file.isFile || file.length() !in 1L..limit.toLong()) return null
    val extension = name.substringAfterLast('.').lowercase()
    checkActive()
    return try {
        val source = when (extension) {
            "fig", "sketch", "kra" -> decodeDesignPackageLyrics(file, extension)
            "blend" -> decodeBlendLyrics(file)
            "dwg" -> readDwg?.invoke(file)?.let(::decodeDwgLyricRecords)
            "har", "pcap", "pcapng" -> decodeNetworkLyricFile(file, extension, checkActive)
            in scientific -> decodeScientificLyricFile(file, extension)
            else -> {
                val bytes = file.readMetadataBytes(limit) ?: return null
                checkActive()
                decodeMetadataBytes(bytes, name)
            }
        }
        checkActive()
        source?.takeIf {
            it.length <= MIB && '\u0000' !in it && it.encodeToByteArray().size <= MIB && canSaveLyrics(it)
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun decodeMetadataBytes(bytes: ByteArray, name: String): String? {
    val limit = metadataInputLimit(name) ?: return null
    if (bytes.size !in 1..limit) return null
    val extension = name.substringAfterLast('.').lowercase()
    return when (extension) {
        in fonts -> decodeFontLyrics(bytes, extension)
        in annotations -> decodeGeoAstroLyrics(bytes, extension)
        "aep" -> decodeAfterEffectsProjectLyrics(bytes)
        "prproj" -> decodePremiereProjectLyricSource(bytes)
        "uasset" -> decodeUnrealStringTableLyrics(bytes)
        "fcpxml", "unity", "tscn", "tres" -> decodeEditorProjectLyricSource(bytes, extension)
        "psd", "psb", "xcf" -> decodeRasterDesignLyrics(bytes, extension)
        "ai" -> decodeLegacyIllustratorLyrics(bytes)
        "dxf" -> decodeDxfLyrics(bytes)
        "obj", "gltf" -> metadataText(bytes)?.let { decodeModelMetadataLyrics(it, extension) }
        in sourceCodeLyricExtensions -> metadataText(bytes)?.let { decodeSourceCodeLyrics(it, extension) }
            ?.lineSequence()?.mapNotNull(::markedSourceLine)?.joinToString("\n")?.takeIf(String::isNotBlank)
        else -> null
    }
}

private fun metadataText(bytes: ByteArray): String? {
    val utf16 = bytes.size >= 2 && (
        bytes[0] == (-2).toByte() && bytes[1] == (-1).toByte() ||
            bytes[0] == (-1).toByte() && bytes[1] == (-2).toByte()
        )
    val charset = if (utf16) Charsets.UTF_16 else Charsets.UTF_8
    return try {
        charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF").takeUnless { '\u0000' in it }
    } catch (_: java.nio.charset.CharacterCodingException) {
        null
    }
}

// Do not copy arbitrary comments, configuration strings or source literals into a persistent draft.
private val sourceLabel = Regex("""^(?:lyrics?|lrc|verse|chorus|歌词|歌詞)\s*[:：]\s*(.+)$""", RegexOption.IGNORE_CASE)
private fun markedSourceLine(line: String): String? {
    sourceLabel.matchEntire(line)?.let { return it.groupValues[1] }
    return line.takeIf { lrcLineTimings(it).any { stamp -> lrcTime(stamp.groupValues[1]) != null } }
}

// Read exactly the staged length, once. InputStream.readNBytes is API 33, our minimum is 31.
internal fun File.readMetadataBytes(limit: Int): ByteArray? {
    val length = length().takeIf { it in 1L..limit.toLong() }?.toInt() ?: return null
    return inputStream().use { stream ->
        val bytes = ByteArray(length)
        java.io.DataInputStream(stream).readFully(bytes)
        if (stream.read() < 0) bytes else null
    }
}

fun java.io.InputStream.readBoundedMetadata(maximum: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        if (n == 0 || n > maximum - out.size()) return null
        out.write(buffer, 0, n)
    }
}
