package com.moriafly.universeplayer.lyrics

import java.io.File
import java.io.IOException

private val webBooks = setOf("html", "htm", "mhtml", "webarchive", "epub", "mobi", "azw3", "fb2", "djvu", "chm")
private val office = setOf("docx", "docm", "odt", "pages")
private val mail = setOf("eml", "msg", "mbox")
private val textDocuments = setOf("md", "tex", "rst", "adoc")
private val projects = setOf("qsch", "sxf", "rlf", "vl")
private val syncMaps = setOf("txth", "txtm", "csvh", "csvm", "txml", "pu")
private const val MIB = 1_048_576

/** Only explicit imports are considered. No scans of library folders or linked resources. */
fun documentLyricLimit(name: String): Long? {
    if (name.endsWith(".lyricsfile.yaml", true) || name.endsWith(".lyricsfile.yml", true)) return null
    return when (name.substringAfterLast('.', "").lowercase()) {
        "xls", "xlsb" -> 16L * MIB
        in office, in tabularExtensions -> 64L * MIB
        in webBooks -> 12L * MIB
        in wrapperNames, in recoveryLyricExtensions -> 16L * MIB
        in mail -> MAX_GENERIC_LYRIC_INPUT_BYTES.toLong()
        "svg", "xml", "rtf" -> 2L * MIB
        in genericNames -> MIB.toLong()
        "doc" -> 16L * MIB
        in textDocuments, in projects, in syncMaps -> MIB.toLong()
        "gz" -> if (name.endsWith(".json.gz", true)) MAX_GENERIC_LYRIC_INPUT_BYTES.toLong() else null
        else -> null
    }
}

fun readDocumentLyricFile(file: File, name: String, checkActive: () -> Unit = {}): String? {
    val limit = documentLyricLimit(name) ?: return null
    if (!file.isFile || file.length() !in 1..limit) return null
    checkActive()
    return try {
        val lyrics = when (val ext = name.substringAfterLast('.').lowercase()) {
            in office -> decodeOfficeLyrics(file, name)
            in tabularExtensions -> decodeTabularLyrics(file, name)
            in webBooks -> decodeWebBookLyrics(file, ext)
            in wrapperNames, in recoveryLyricExtensions, "gz" -> decodeLyricContainer(file, name, checkActive)
            else -> {
                val bytes = file.inputStream().use { readBoundedLyric(it, limit.toInt(), checkActive) } ?: return null
                decodeDocumentLyricFile(bytes, name)
            }
        }
        checkActive()
        lyrics?.takeIf(::usableDocumentLyrics)
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IndexOutOfBoundsException) {
        null
    }
}

private fun usableDocumentLyrics(value: String): Boolean =
    value.length in 1..MIB && value.encodeToByteArray().size <= MIB && canSaveLyrics(value)

fun decodeOfficeLyrics(file: File, fileName: String): String? =
    readOfficeLyrics(file, fileName.substringAfterLast('.', "").lowercase(), ::readStaticVbaLyrics)
        ?.takeIf(::usableDocumentLyrics)

/** Byte route also used for known, bounded lyric members of local containers. */
internal fun decodeDocumentLyricFile(bytes: ByteArray, fileName: String?): String? {
    val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
    if (bytes.isEmpty() || bytes.size > (if (ext == "doc") 16 * MIB else MAX_GENERIC_LYRIC_INPUT_BYTES)) return null
    fun text() = bytes.takeIf { it.size <= MIB }?.let(::genericLyricText)
    val result = when (ext) {
        "doc" -> readBinaryWordLyrics(bytes)
        in textDocuments -> text()?.let { decodeDocumentLyrics(it, ext) }
        in mail -> decodeEmailLyrics(bytes, ext)
        in projects -> decodeSpecialLyricProject(bytes, if (ext == "sxf") text() else null, ext)
        "txth", "txtm" -> text()?.let { karaokeImportSource(readAeneasQuotedLyrics(it, ext == "txth")) }
        "csvh", "csvm" -> text()?.let { karaokeImportSource(readAeneasCsvLyrics(it, ext == "csvh")) }
        "txml" -> text()?.let(::decodeWordfastTxmlLyrics)
        "pu" -> text()?.let(::decodePlantUmlLyrics)
        "csv", "tsv" -> decodeDelimitedLyrics(bytes, ext)
        "pb", "protobuf" -> decodeProtobufLyrics(bytes)
        "json", "yaml", "yml" -> text()?.let { decodeGenericStructuredLyrics(it, ext) }
        "rtf", "svg" -> decodeGenericMarkupLyrics(bytes, ext)
        "xml" -> {
            val xml = genericLyricText(bytes) ?: return null
            if (xml.contains("<!DOCTYPE", true) || xml.contains("<!ENTITY", true)) return null
            if (lyricsFormat(xml) == LyricsFormat.TTML) xml else decodeGenericMarkupLyrics(bytes, ext)
        }
        in recoveryLyricExtensions, in wrapperNames -> decodeRecoveredLyrics(bytes, requireNotNull(fileName))
        "gz" -> decodeGzipLyricBytes(bytes, requireNotNull(fileName))
        else -> decodeLyricFile(bytes, fileName)
    }
    return result?.takeIf(::usableDocumentLyrics)
}
