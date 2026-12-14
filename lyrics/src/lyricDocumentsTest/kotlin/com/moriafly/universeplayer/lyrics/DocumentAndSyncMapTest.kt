package com.moriafly.universeplayer.lyrics

import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DocumentAndSyncMapTest {
    @Test fun recoveryUsesPayloadNotSuffixAndNeverInterpretsExecutables() {
        for (extension in recoveryLyricExtensions) {
            assertEquals("One line", parseLyrics(requireNotNull(
                decodeDocumentLyricFile("[00:01.00]One line".encodeToByteArray(), "song.$extension"),
            )).single().text)
            assertNull(decodeDocumentLyricFile("Just some arbitrary text".encodeToByteArray(), "song.$extension"))
            assertNull(decodeDocumentLyricFile("MZ[00:01.00]Not an executable parser".encodeToByteArray(), "song.$extension"))
        }
        val file = Files.createTempFile("recovery", ".backup").toFile()
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("parts/lyrics.lrc"))
                zip.write("[00:02.00]Inside a ZIP".encodeToByteArray())
                zip.closeEntry()
            }
            assertEquals("Inside a ZIP", parseLyrics(requireNotNull(decodeLyricContainer(file, "song.c9c"))).single().text)
        } finally {
            file.delete()
        }
    }

    @Test fun aeneasExportsRetainOwnTimeUnitsAndRawInnerQuotes() {
        val payload = "f000001,00:01:02.500,00:01:04.025,\"Wind, \"come back\"\""
        for ((suffix, data) in listOf("csvh" to payload, "csvm" to payload
            .replace("00:01:02.500", "62.500").replace("00:01:04.025", "64.025"))) {
            val line = parseLyrics(requireNotNull(decodeDocumentLyricFile(data.encodeToByteArray(), "song.$suffix"))).single()
            assertEquals("Wind, \"come back\"", line.text)
            assertEquals(62500L, line.timeMillis)
            assertEquals(64025L, line.endMillis)
        }
        assertNull(decodeDocumentLyricFile(payload.encodeToByteArray(), "song.csvm"))
    }

    @Test fun bilingualTxmlAndLiteralPlantUmlAreImportedWithoutFetchingFiles() {
        val txml = """<txml><translatable><segment><source>[00:02.00]Rain &amp; sun</source>
            <target>雨与阳光</target></segment></translatable></txml>"""
        assertEquals("[00:02.00]Rain & sun\n[00:02.00]雨与阳光", decodeDocumentLyricFile(txml.encodeToByteArray(), "song.txml"))
        assertNull(decodeDocumentLyricFile(("<!DOCTYPE txml SYSTEM 'file:///ignored'>" + txml).encodeToByteArray(), "song.txml"))
        val pu = "@startuml\n!include https://example.invalid/ignored\ntitle One\nnote right of A: Two\n@enduml"
        assertEquals("One\nTwo", decodeDocumentLyricFile(pu.encodeToByteArray(), "song.pu"))
        val machine = "f001 0.500 1.234 \"落雨\""
        val human = "f001 00:00:00.500 00:00:01.234 \"落雨\""
        assertEquals(decodeDocumentLyricFile(machine.encodeToByteArray(), "song.txtm"), decodeDocumentLyricFile(human.encodeToByteArray(), "song.txth"))
        assertNull(decodeDocumentLyricFile(machine.encodeToByteArray(), "song.txth"))
    }
}
