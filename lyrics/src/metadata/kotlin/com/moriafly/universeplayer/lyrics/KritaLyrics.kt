package com.moriafly.universeplayer.lyrics

import java.io.StringReader
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

private const val KRITA_MIMETYPE = "application/x-krita"
// Krita's comics translation scraper resolves shape layers from maindoc.xml.
// Strip only a declaration without an internal subset; no DTD is ever loaded.
private val kritaDoctype = Regex("""<!DOCTYPE (?:DOC|svg)\s+(?:PUBLIC\s+["'][^"'<>\[\]]{1,128}["']\s+)?(?:SYSTEM\s+)?["'][^"'<>\[\]]{1,256}["']\s*>""")

internal fun readKritaLyrics(zip: ZipFile): String? {
    if (zip.size() !in 1..8192) return null
    fun read(path: String, limit: Int): ByteArray? {
        val entry = zip.getEntry(path)?.takeUnless { it.isDirectory || it.size > limit } ?: return null
        return zip.getInputStream(entry).use { it.readBoundedMetadata(limit) }
    }
    if (read("mimetype", 128)?.decodeToString()?.trim() != KRITA_MIMETYPE) return null
    val layers = linkedSetOf<String>()
    var depth = 0
    var nodes = 0
    val xml = safeKritaMarkup(read("maindoc.xml", 2 * 1024 * 1024) ?: return null) ?: return null
    val handler = object : DefaultHandler() {
        var imageName: String? = null
        override fun startElement(uri: String?, local: String, qName: String, attrs: Attributes) {
            if (++depth > 80 || ++nodes > 30_000) throw SAXException("Krita document too complex")
            if (depth == 1 && local != "DOC") throw SAXException("Not a Krita document")
            if (depth == 2 && local == "IMAGE" && attrs.getValue("mime") == "application/x-kra") {
                imageName = attrs.getValue("name")?.takeIf(::safeKritaSegment)
            }
            val image = imageName ?: return
            if (local != "layer" || attrs.getValue("nodetype") != "shapelayer") return
            val file = attrs.getValue("filename")?.takeIf(::safeKritaSegment) ?: return
            if (layers.size >= 512) throw SAXException("Too many Krita vector layers")
            layers += "$image/layers/$file.shapelayer/content.svg"
        }
        override fun endElement(uri: String?, local: String?, qName: String?) {
            if (depth == 2) imageName = null
            depth--
        }
    }
    try {
        SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader.apply {
            entityResolver = org.xml.sax.EntityResolver { _, _ -> throw SAXException("External Krita entity") }
            contentHandler = handler
            errorHandler = handler
            parse(InputSource(StringReader(xml)))
        }
    } catch (_: SAXException) {
        return null
    }
    var readBytes = 0
    return buildString {
        for (path in layers) {
            val data = read(path, 2 * 1024 * 1024) ?: continue
            readBytes += data.size
            if (readBytes > 16 * 1024 * 1024) return null
            val svg = safeKritaMarkup(data) ?: continue
            val text = readKritaVectorText(svg) ?: continue
            if (text.length > DESIGN_MAX_TEXT - length - 1) return null
            if (isNotEmpty()) append('\n')
            append(text)
        }
    }.takeIf(String::isNotBlank)
}

private fun safeKritaSegment(value: String): Boolean =
    value.length in 1..255 && value !in setOf(".", "..") && value.none { it in "/\\:" || it < ' ' }

private fun safeKritaMarkup(bytes: ByteArray): String? {
    val source = try {
        bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    } catch (_: java.nio.charset.CharacterCodingException) {
        return null
    }
    val clean = source.replace(kritaDoctype, "")
    return clean.takeIf { !it.contains("<!DOCTYPE", true) && !it.contains("<!ENTITY", true) && '\u0000' !in it }
}

private val hiddenSvg = Regex("""(?:^|;)\s*(?:display\s*:\s*none|visibility\s*:\s*hidden)\s*(?:;|$)""", RegexOption.IGNORE_CASE)

private fun readKritaVectorText(svg: String): String? {
    val output = StringBuilder()
    val handler = object : DefaultHandler() {
        var nodes = 0
        var depth = 0
        var textDepth = 0
        var hidden = 0
        override fun startElement(uri: String?, local: String, qName: String, attrs: Attributes) {
            if (++depth > 64 || ++nodes > 32_768) throw SAXException("SVG layer too complex")
            if (depth == 1 && local != "svg") throw SAXException("Not SVG")
            if (hidden != 0) return
            if (local in setOf("defs", "script", "style", "metadata", "foreignObject", "title", "desc") ||
                attrs.getValue("display") == "none" || attrs.getValue("visibility") == "hidden" ||
                hiddenSvg.containsMatchIn(attrs.getValue("style").orEmpty())
            ) hidden = depth
            else if (local == "text" && textDepth == 0) textDepth = depth
            else if (textDepth != 0 && local != "tspan" && local != "textPath") hidden = depth
        }
        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (hidden != 0 || textDepth == 0) return
            if (length > DESIGN_MAX_TEXT - output.length) throw SAXException("Too much SVG text")
            output.append(ch, start, length)
        }
        override fun endElement(uri: String?, local: String?, qName: String?) {
            if (hidden == depth) hidden = 0
            if (textDepth == depth) {
                output.append('\n')
                textDepth = 0
            }
            depth--
        }
    }
    return try {
        SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader.apply {
            entityResolver = org.xml.sax.EntityResolver { _, _ -> throw SAXException("External SVG entity") }
            contentHandler = handler
            errorHandler = handler
            parse(InputSource(StringReader(svg)))
        }
        output.toString().trim().takeIf(String::isNotEmpty)
    } catch (_: SAXException) {
        null
    }
}
