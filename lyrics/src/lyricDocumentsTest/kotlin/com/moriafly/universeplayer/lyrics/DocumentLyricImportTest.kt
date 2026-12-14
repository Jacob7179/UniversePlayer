package com.moriafly.universeplayer.lyrics

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CancellationException
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class DocumentLyricImportTest {
    @Test fun recoveryUsesTheSamePositiveChecksThroughThePickerAsThroughTheByteDecoder() {
        val timed = "[ti:demo]\n[00:01.25]A line"
        for (ext in recoveryLyricExtensions + wrapperNames) {
            withInput(timed.encodeToByteArray()) { file ->
                val result = readDocumentLyricFile(file, "song.${ext.uppercase()}")
                assertEquals(ext, timed, result)
                assertEquals(ext, 1250L, parseLyrics(requireNotNull(result)).single().timeMillis)
            }
            for (invalid in listOf("private note", "[custom:value]\nprivate note", "MZ\n$timed", "[99:99]not timed")) {
                withInput(invalid.encodeToByteArray()) { file ->
                    assertNull(ext, readDocumentLyricFile(file, "song.$ext"))
                }
            }
        }
    }

    @Test fun gzipDoesNotTurnArbitraryTextIntoARecoveryCandidate() {
        withInput(gzip("unrelated text")) {
            assertNull(readDocumentLyricFile(it, "song.backup"))
            assertNull(readDocumentLyricFile(it, "song.json.gz"))
        }
        withInput(gzip("""{"lyrics":"A new verse"}""")) {
            assertEquals("A new verse", readDocumentLyricFile(it, "song.JSON.GZ"))
            assertEquals("A new verse", readDocumentLyricFile(it, "song.project"))
        }
        assertNull(documentLyricLimit("song.gz"))
        assertNull(documentLyricLimit("song.zip"))
        assertNull(documentLyricLimit("song.lyricsfile.yaml"))
        assertNull(documentLyricLimit("song.ttml"))
    }

    @Test fun cancellationDoesNotReturnAPartialSongAndOversizedInputsAreRefused() {
        withInput("x".repeat(1_048_577).encodeToByteArray()) { assertNull(readDocumentLyricFile(it, "song.md")) }
        withInput("first\n".repeat(20_000).encodeToByteArray()) { file ->
            var calls = 0
            try {
                readDocumentLyricFile(file, "song.md") {
                    if (++calls == 3) throw CancellationException()
                }
                fail("Cancellation must propagate")
            } catch (_: CancellationException) {
                assertEquals(3, calls)
            }
        }
    }

    @Test fun repeatedTimesAlignTranslationsByOccurrenceNotCartesianProduct() {
        val source = LyricSheet("Original", listOf(listOf("start_ms", "lyrics"),
            listOf("800", "One"), listOf("800", "Two")))
        val translation = LyricSheet("翻译", listOf(listOf("start_ms", "翻译"),
            listOf("800", "一"), listOf("800", "二")))
        val lines = mapLyricSheets(listOf(source, translation))
        assertEquals(listOf("一", "二"), lines.map { it.companions.single().text })
    }

    private fun gzip(data: String): ByteArray = ByteArrayOutputStream().apply {
        GZIPOutputStream(this).use { it.write(data.encodeToByteArray()) }
    }.toByteArray()

    private fun withInput(bytes: ByteArray, check: (File) -> Unit) {
        val file = File.createTempFile("song-", ".snapshot")
        try {
            file.writeBytes(bytes)
            check(file)
        } finally {
            file.delete()
        }
    }
}
