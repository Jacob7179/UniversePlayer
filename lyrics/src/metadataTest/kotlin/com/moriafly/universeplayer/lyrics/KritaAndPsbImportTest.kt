package com.moriafly.universeplayer.lyrics

import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KritaAndPsbImportTest {
    @Test fun kritaImportsReferencedVectorTextOnly() {
        val file = Files.createTempFile("lyrics", ".kra").toFile()
        try {
            fun write(document: String) {
                ZipOutputStream(file.outputStream()).use { zip ->
                    val svg = """<svg xmlns="http://www.w3.org/2000/svg"><defs><text>Ignore</text></defs><text>First<tspan style="display:none">Hidden</tspan> &amp; last</text></svg>"""
                    for ((path, body) in linkedMapOf(
                        "mimetype" to "application/x-krita",
                        "maindoc.xml" to document,
                        "Song/layers/layer2.shapelayer/content.svg" to svg,
                        "Song/layers/layer3.shapelayer/content.svg" to svg.replace("First", "Decoy"),
                    )) {
                        zip.putNextEntry(ZipEntry(path)); zip.write(body.encodeToByteArray()); zip.closeEntry()
                    }
                }
            }
            val doc = """<DOC><IMAGE mime="application/x-kra" name="Song"><layers>
              <layer nodetype="grouplayer"><layers><layer nodetype="shapelayer" filename="layer2"/></layers></layer>
              <layer nodetype="paintlayer" filename="layer3"/>
            </layers></IMAGE></DOC>"""
            write("""<!DOCTYPE DOC PUBLIC '-//KDE//DTD krita 1.0//EN' 'http://www.koffice.org/DTD/krita-1.0.dtd'>""" + doc)
            assertEquals("First & last", decodeDesignPackageLyrics(file, "kra"))
            write("""<!DOCTYPE DOC [<!ENTITY probe SYSTEM "file:///never">]>""" + doc)
            assertNull(decodeDesignPackageLyrics(file, "kra"))
        } finally {
            file.delete()
        }
    }

    @Test fun psbVersionAndWideLayerSizesAreChecked() {
        fun int(value: Int) = ByteBuffer.allocate(4).putInt(value).array()
        fun short(value: Int) = ByteBuffer.allocate(2).putShort(value.toShort()).array()
        fun wide(value: ByteArray) = ByteBuffer.allocate(8).putLong(value.size.toLong()).array() + value
        val text = "Wide layers"
        val descriptor = ByteArray(8) + "TxLr".encodeToByteArray() + int(1) + int(0) +
            "Txt TEXT".encodeToByteArray() + int(text.length) + text.toByteArray(Charsets.UTF_16BE)
        val tysh = short(1) + ByteArray(48) + short(50) + int(16) + descriptor
        val extra = ByteArray(12) + "8BIMTySh".encodeToByteArray() + int(tysh.size) + tysh
        val layer = ByteArray(16) + short(1) + ByteArray(10) + "8BIMnorm".encodeToByteArray() + ByteArray(4) +
            int(extra.size) + extra
        val sections = ByteArray(12) + "8BIMLr16".encodeToByteArray() + wide(short(1) + layer)
        val psb = "8BPS".encodeToByteArray() + short(2) + ByteArray(28) + wide(sections)
        assertEquals(text, decodeMetadataBytes(psb, "lyrics.psb"))
        assertNull(decodeMetadataBytes(psb, "lyrics.psd"))
        assertNull(decodeMetadataBytes(psb.copyOf(psb.size - 1), "lyrics.psb"))
    }
}
