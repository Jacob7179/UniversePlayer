package com.moriafly.universeplayer.data.lyrics

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moriafly.universeplayer.lyrics.LyricCompanionKind
import com.moriafly.universeplayer.lyrics.LyricSyncDocument
import com.moriafly.universeplayer.lyrics.LyricsFormat
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.decodeLyricFile
import com.moriafly.universeplayer.lyrics.exportedLyricSource
import com.moriafly.universeplayer.lyrics.replaceEditableLyricSource
import com.moriafly.universeplayer.lyrics.lyricsFormat
import com.moriafly.universeplayer.lyrics.parseLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdditionalLyricsFormatsTest {
    @Test
    fun splPreservesWordBoundsAndBothKindsOfTranslation() {
        val source = """
            [00:01.000000]<00:01.250>你[00:02.000]好[00:03.000]
            [awlrc:lrc:SGk=]
            Hello
            [00:01.000]Hi
            [00:04.000]下一句
            [00:05.000]
            [00:05.000]不产生空歌词
        """.trimIndent()
        assertEquals(LyricsFormat.SPL, lyricsFormat(source))
        assertTrue(canSaveLyrics(source))
        val lines = parseLyrics(source)
        assertEquals(listOf("你好", "下一句", "不产生空歌词"), lines.map { it.text })
        assertEquals(listOf(3000L, 5000L, null), lines.map { it.endMillis })
        assertEquals(listOf(1250L, 2000L), lines.first().words.map { it.timeMillis })
        assertEquals(listOf(2000L, 3000L), lines.first().words.map { it.endMillis })
        assertEquals(listOf("你", "好"), lines.first().words.map { lines.first().text.substring(it.start, it.end) })
        assertEquals(listOf("Hello", "Hi"), lines.first().companions.map { it.text })
        assertTrue(lines.first().companions.all { it.kind == LyricCompanionKind.TRANSLATION })
    }

    @Test
    fun splIgnoresDecreasingWordMarkersAndKeepsRepeatedLineTimes() {
        val source = """
            [offset:+100]
            [00:01.000]A[00:02.000]B[00:01.500]C[00:03.000]
            [00:10.000][00:12.000]Again
        """.trimIndent()
        val lines = parseLyrics(source)
        assertEquals(listOf(1100L, 10100L, 12100L), lines.map { it.timeMillis })
        assertEquals(listOf("ABC", "Again", "Again"), lines.map { it.text })
        assertEquals(listOf(1100L, 2100L), lines.first().words.map { it.timeMillis })
        assertEquals(3100L, lines.first().endMillis)
    }

    @Test
    fun lrcInterludesKeepTheirMillisecondsSyncPageAndExportExtension() {
        for ((source, first) in listOf(
            "[00:01:23]A\n[00:03:21]\n[00:05:00]B" to 1230L,
            "[00:01.00]A\n[00:03.00]\n[00:05.00]B" to 1000L,
        )) {
            for (name in listOf("test.lrc", null)) {
                val imported = requireNotNull(decodeLyricFile(source.encodeToByteArray(), name))
                assertEquals(source, imported)
                assertEquals(LyricsFormat.LRC, lyricsFormat(imported))
                assertTrue(lyricsFormat(imported).supportsLrcSynchronization)
                val lines = parseLyrics(imported).filter { it.text.isNotBlank() }
                assertEquals(listOf(first, 5000L), lines.map { it.timeMillis })
                val document = LyricSyncDocument(imported)
                assertEquals(listOf("A", "B"), document.rows.map { it.text })
                val stamped = requireNotNull(document.stamp(document.rows.first(), 1500L))
                assertEquals(1500L, parseLyrics(stamped).first().timeMillis)
                assertEquals("lrc", lyricsFormat(stamped).extension)
                assertEquals(stamped, exportedLyricSource(stamped))
            }
        }
    }

    @Test
    fun explicitSplInterludesSurviveStorageWithoutChangingTheExport() {
        val original = "[00:01.00]A\n[00:03.00]\n[00:05.00]B"
        val saved = requireNotNull(decodeLyricFile(original.encodeToByteArray(), "test.SPL"))
        assertEquals(LyricsFormat.SPL, lyricsFormat(saved))
        assertFalse(lyricsFormat(saved).supportsLrcSynchronization)
        assertEquals(3000L, parseLyrics(saved).first().endMillis)
        assertEquals(listOf("A", "B"), parseLyrics(saved).map { it.text })
        assertEquals(original, exportedLyricSource(saved))
        assertEquals("spl", lyricsFormat(saved).extension)
    }

    @Test
    fun editingVisibleSourcePreservesExplicitSplWithoutShowingItsHint() {
        val original = "[00:01.00]A\n[00:03.00]\n[00:05.00]B"
        val saved = requireNotNull(decodeLyricFile(original.encodeToByteArray(), "song.spl"))
        assertEquals(original, exportedLyricSource(saved))
        val edited = original.replace("]A", "]Edited")
        val updated = replaceEditableLyricSource(saved, edited)
        assertEquals(LyricsFormat.SPL, lyricsFormat(updated))
        assertEquals("Edited", parseLyrics(updated).first().text)
        assertEquals(3000L, parseLyrics(updated).first().endMillis)
        assertEquals(edited, exportedLyricSource(updated))
        assertEquals("", replaceEditableLyricSource(updated, ""))
        assertEquals(edited, replaceEditableLyricSource(original, edited))
    }

    @Test
    fun lrcRepeatedTagsRemainLrcEvenWhenSeparatedByWhitespace() {
        val source = "[00:01.10] [00:05.00]Again"
        assertEquals(LyricsFormat.LRC, lyricsFormat(source))
        assertEquals(listOf(1100L, 5000L), parseLyrics(source).map { it.timeMillis })
    }

    @Test
    fun preservesLrcSourceMetadataAndDoesNotChangeLiteralSquareBrackets() {
        val source = "[format:spl]\n[00:01.00]A[00:02.00]B"
        val decoded = requireNotNull(decodeLyricFile(source.encodeToByteArray(), "test.LRC"))
        assertEquals(LyricsFormat.LRC, lyricsFormat(decoded))
        assertEquals("A[00:02.00]B", parseLyrics(decoded).single().text)
        assertEquals(source, exportedLyricSource(decoded))
        assertEquals(source, exportedLyricSource(source))
        assertEquals(LyricsFormat.SPL, lyricsFormat(source))
    }

    @Test
    fun acceptsUnicodeAndLegacyLrcButRejectsInvalidOrOversizedInput() {
        val source = "[00:01.00]你好"
        for (encoding in listOf(Charsets.UTF_8, Charsets.UTF_16, charset("GB18030"))) {
            assertEquals(source, decodeLyricFile(source.toByteArray(encoding), "test.lrc"))
        }
        assertEquals(null, decodeLyricFile(byteArrayOf(0, 1, 2), "test.lrc"))
        assertEquals(null, decodeLyricFile(ByteArray(1_048_577) { 65 }, "test.lrc"))
    }

    @Test
    fun ttmlDetectionSkipsCommentsAndChecksTheActualRoot() {
        val source = """
            <?xml version="1.0"?>
            <!-- created by editor -->
            <tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="1s" end="3s">Hi</p></div></body></tt>
        """.trimIndent()
        assertEquals(LyricsFormat.TTML, lyricsFormat(source))
        val line = parseLyrics(source).single()
        assertEquals("Hi", line.text)
        assertEquals(1000L, line.timeMillis)
        assertEquals(3000L, line.endMillis)
        val prefixed = """<?editor v="1"?><t:tt xmlns:t="http://www.w3.org/ns/ttml"/>"""
        assertEquals(LyricsFormat.TTML, lyricsFormat(prefixed))
        assertNotEquals(LyricsFormat.TTML, lyricsFormat("<!-- <tt> --><other/>"))
    }

    @Test
    fun pastingAnotherFormatReplacesTheImportedTimestampHint() {
        val xml = """<tt><body><div><p begin="1s" end="3s">Hi</p></div></body></tt>"""
        for ((name, original) in listOf(
            "song.spl" to "[00:01.00]A\n[00:03.00]\n[00:05.00]B",
            "song.lrc" to "[00:01.00]A[00:02.00]B",
        )) {
            val saved = requireNotNull(decodeLyricFile(original.encodeToByteArray(), name))
            assertNotEquals(original, saved)
            val edited = replaceEditableLyricSource(saved, original.replace("]A", "]Edited"))
            assertEquals(lyricsFormat(saved), lyricsFormat(edited))
            val updated = replaceEditableLyricSource(edited, xml)
            assertEquals(xml, updated)
            assertEquals(LyricsFormat.TTML, lyricsFormat(updated))
            assertTrue(canSaveLyrics(updated))
            val format = lyricsFormat(updated)
            assertEquals("ttml", format.extension)
            val bytes = exportedLyricSource(updated).encodeToByteArray()
            val reloaded = requireNotNull(decodeLyricFile(bytes, "song.${format.extension}"))
            val line = parseLyrics(reloaded).single()
            assertEquals("Hi", line.text)
            assertEquals(1000L, line.timeMillis)
            val yrc = "[2200,1000](2250,100,0)Sing (2600,350,0)again"
            assertEquals(yrc, replaceEditableLyricSource(saved, yrc))
        }
    }

    @Test
    fun keepsPlainTextLrcEnhancedLrcAndTtmlWorking() {
        assertEquals("Hello [00:04] world", parseLyrics("Hello [00:04] world").single().text)
        val enhanced = "[00:04.001]<00:04.001>Hel<00:04.250>lo"
        assertEquals(LyricsFormat.LRC, lyricsFormat(enhanced))
        assertEquals(listOf(4001L, 4250L), parseLyrics(enhanced).single().words.map { it.timeMillis })
        val xml = "\uFEFF<tt><body><div><p begin='1s' end='2s'>Hi</p></div></body></tt>"
        assertEquals(LyricsFormat.TTML, lyricsFormat(xml))
        assertEquals("Hi", parseLyrics(xml).single().text)
        assertTrue(canSaveLyrics(xml))
    }
}
