package com.moriafly.universeplayer.lyrics

import java.io.StringReader
import java.nio.ByteBuffer
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

private const val MARKUP_MAX_BYTES = 2 * 1024 * 1024
private const val MARKUP_MAX_DEPTH = 64

internal fun decodeGenericMarkupLyrics(bytes: ByteArray, extension: String): String? = try {
    if (bytes.size !in 1..MARKUP_MAX_BYTES) null else when (extension.lowercase().removePrefix(".")) {
        "rtf" -> decodePresentationRtf(bytes)
        "svg" -> decodeLyricXml(bytes, svg = true)
        "xml" -> decodeLyricXml(bytes, svg = false)
        else -> null
    }
} catch (_: Exception) {
    null
}

private val xmlLyricRoots = setOf("lyrics", "lyric", "songlyrics", "song-lyrics", "lyrictext", "lyric-text")
private val xmlLyricLines = setOf("lyrics", "lyric", "line", "l", "verse", "chorus", "stanza", "p", "br", "lines")
private val xmlQuietElements = setOf(
    "metadata", "meta", "head", "title", "desc", "description", "author", "artist",
    "copyright", "script", "style", "properties", "credits", "ccli", "notes", "keywords",
    "album", "language", "comment", "timestamp", "start", "end", "time", "duration", "offset"
)
private val svgTextContainers = setOf("svg", "g", "a", "text", "tspan", "textpath")
private val svgTextElements = setOf("text", "tspan", "textpath", "a")

private fun decodeLyricXml(bytes: ByteArray, svg: Boolean): String? {
    val unicode = strictMarkupXml(bytes).removePrefix("\uFEFF")
    // Parser capabilities vary across Android/JVM. Reject DOCTYPE before handing text to SAX.
    if (unicode.contains("<!DOCTYPE", ignoreCase = true) || unicode.contains("<!ENTITY", ignoreCase = true)) return null
    val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
    val reader = factory.newSAXParser().xmlReader.apply {
        for (feature in listOf(
            "http://xml.org/sax/features/external-general-entities",
            "http://xml.org/sax/features/external-parameter-entities",
            "http://apache.org/xml/features/nonvalidating/load-external-dtd"
        )) {
            // DOCTYPE rejection and the resolver also protect parsers lacking these features.
            runCatching { setFeature(feature, false) }
        }
        entityResolver = org.xml.sax.EntityResolver { _, _ -> throw SAXException("External markup entity") }
    }
    val handler = VisibleMarkupHandler(svg)
    reader.contentHandler = handler
    reader.errorHandler = handler
    reader.parse(InputSource(StringReader(unicode)))
    return handler.finish()
}

private fun strictMarkupXml(bytes: ByteArray): String {
    fun byte(index: Int) = bytes.getOrNull(index)?.toInt()?.and(255)
    val charset = when {
        byte(0) == 0xff && byte(1) == 0xfe -> Charsets.UTF_16LE
        byte(0) == 0xfe && byte(1) == 0xff -> Charsets.UTF_16BE
        byte(0) == 0 && byte(1) == 0x3c -> Charsets.UTF_16BE
        byte(0) == 0x3c && byte(1) == 0 -> Charsets.UTF_16LE
        else -> Charsets.UTF_8
    }
    return charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
}

private data class MarkupLyricFrame(val blocked: Boolean, val active: Boolean, val breakAfter: Boolean)

private class VisibleMarkupHandler(private val svg: Boolean) : DefaultHandler() {
    private val frames = ArrayDeque<MarkupLyricFrame>()
    private val text = VisibleMarkupText()
    private var elements = 0
    private var rootSeen = false

    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
        val name = localName.orEmpty().ifBlank { qName.orEmpty().substringAfter(':') }.lowercase()
        require(frames.size < MARKUP_MAX_DEPTH && ++elements <= 32_768)
        if (!rootSeen) {
            rootSeen = true
            if (svg && (name != "svg" || !uri.isNullOrEmpty() && uri != "http://www.w3.org/2000/svg")) {
                throw SAXException("Expected SVG root")
            }
        }
        val parent = frames.lastOrNull()
        val blocked = parent?.blocked == true || name in xmlQuietElements ||
            svg && (name !in svgTextContainers || hiddenSvgElement(attributes) ||
                !uri.isNullOrEmpty() && uri != "http://www.w3.org/2000/svg")
        val active = !blocked && if (svg) {
            name == "text" || parent?.active == true && name in svgTextElements
        } else {
            name in xmlLyricRoots || parent?.active == true
        }
        val separate = active && if (svg) {
            name == "text" || name == "tspan" && (
                attributes.getValue("y") != null || attributes.getValue("dy") != null ||
                    attributes.getValue("http://sodipodi.sourceforge.net/DTD/sodipodi-0.dtd", "role") == "line"
                )
        } else {
            name in xmlLyricLines
        }
        if (separate) text.line()
        frames.addLast(MarkupLyricFrame(blocked, active, separate))
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        if (frames.lastOrNull()?.active != true || length == 0) return
        if (svg) {
            for (i in start until start + length) {
                val value = ch[i]
                text.add(if (value == '\n' || value == '\r' || value == '\t') ' ' else value)
            }
        } else {
            text.add(String(ch, start, length))
        }
    }

    override fun endElement(uri: String?, localName: String?, qName: String?) {
        if (frames.removeLast().breakAfter) text.line()
    }

    fun finish(): String? = text.finish()
}

private fun hiddenSvgElement(attributes: Attributes): Boolean {
    fun hidden(property: String, value: String?): Boolean {
        val normalized = value?.trim()?.substringBefore('!')?.trim()?.lowercase()
        return when (property) {
            "display" -> normalized == "none"
            "visibility" -> normalized == "hidden" || normalized == "collapse"
            "opacity", "fill-opacity" -> normalized?.removeSuffix("%")?.toDoubleOrNull() == 0.0
            else -> false
        }
    }
    val style = attributes.getValue("style").orEmpty()
        .split(';')
        .mapNotNull { rule ->
            val colon = rule.indexOf(':')
            if (colon <= 0) null else rule.substring(0, colon).trim().lowercase() to rule.substring(colon + 1)
        }.toMap()
    return listOf("display", "visibility", "opacity", "fill-opacity").any { property ->
        hidden(property, style[property] ?: attributes.getValue(property))
    }
}
