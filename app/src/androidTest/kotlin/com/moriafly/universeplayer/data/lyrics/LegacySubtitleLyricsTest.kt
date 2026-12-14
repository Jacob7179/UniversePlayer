package com.moriafly.universeplayer.data.lyrics

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moriafly.universeplayer.lyrics.LyricLine
import com.moriafly.universeplayer.lyrics.LyricsFormat
import com.moriafly.universeplayer.lyrics.decodeLyricFile
import com.moriafly.universeplayer.lyrics.exportedLyricSource
import com.moriafly.universeplayer.lyrics.replaceEditableLyricSource
import com.moriafly.universeplayer.lyrics.lyricsFormat
import com.moriafly.universeplayer.lyrics.parseLyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.junit.Test

@RunWith(AndroidJUnit4::class)
class LegacySubtitleLyricsTest {
    @Test
    fun aqtitleUsesFfmpegPalFallbackAndEmptyEndMarkers() {
        val lines = read(LyricsFormat.AQT, "-->> 25\nHello\nworld\n-->> 45\n\n-->> 100\nNext\n-->> 125")
        assertCue(lines[0], 1000, 1800, "Hello\nworld")
        assertCue(lines[1], 4000, 5000, "Next")
    }

    @Test
    fun dksUsesFollowingMarkerAndBr() {
        val lines = read(LyricsFormat.DKS, "[00:00:01]One[br]Two\n[00:00:03]\n[00:00:06]Three\n[00:00:08]")
        assertCue(lines[0], 1000, 3000, "One\nTwo")
        assertCue(lines[1], 6000, 8000, "Three")
    }

    @Test
    fun jacosubUsesDeclaredTickRateAndGlobalShift() {
        val lines = read(LyricsFormat.JSS, """
            #TIMERES 100
            #SHIFT -0:00:00.25
            @100 @225 JL One\nTwo
            0:00:03.25 0:00:04.00 JC Three
        """.trimIndent())
        assertCue(lines[0], 750, 2000, "One\nTwo")
        assertCue(lines[1], 3000, 3750, "Three")
    }

    @Test
    fun mpl2ReadsTenthsAndMultipleTextLines() {
        val lines = read(LyricsFormat.MPL2, "[10][23]/One|Two\n[50][]Next")
        assertCue(lines[0], 1000, 2300, "One\nTwo")
        assertCue(lines[1], 5000, null, "Next")
    }

    @Test
    fun mpSubUsesOffsetsRelativeToPriorCueEnd() {
        val timed = read(LyricsFormat.MPSUB, "TITLE=Test\nFORMAT=TIME\n\n1.25 2.00\nOne\n\n0.50 .75\nInvalid\n\n0.50 0.75\nTwo")
        assertCue(timed[0], 1250, 3250, "One")
        assertCue(timed[1], 3750, 4500, "Two")
        val frame = read(LyricsFormat.MPSUB, "FORMAT=25\n\n25 50\nOne\n\n25 25\nTwo")
        assertCue(frame[0], 1000, 3000, "One")
        assertCue(frame[1], 4000, 5000, "Two")
    }

    @Test
    fun pjsUsesTenthsAndQuotedCsvTextNotFrames() {
        val line = read(LyricsFormat.PJS, "10,25,\"Say \"\"hi\"\", friend|again\"").single()
        assertCue(line, 1000, 2500, "Say \"hi\", friend\nagain")
    }

    @Test
    fun microDvdUsesEmbeddedOrFfmpegCompatibleFrameRate() {
        val explicit = read(LyricsFormat.MICRODVD, "{1}{1}25.000\n{25}{50}{y:i}One|Two").single()
        assertCue(explicit, 1000, 2000, "One\nTwo")
        val fallback = read(LyricsFormat.MICRODVD, "{24}{48}Test").single()
        assertCue(fallback, 1001, 2002, "Test")
    }

    @Test
    fun informationHeaderWithoutValidSubViewerTimingPreservesLrc() {
        val source = "[INFORMATION]\n[00:01.00]A\n[00:03.00]B"
        val imported = requireNotNull(decodeLyricFile(source.encodeToByteArray(), "test.lrc"))
        assertEquals(LyricsFormat.LRC, lyricsFormat(imported))
        val timed = parseLyrics(imported).filter { it.timeMillis >= 0 }
        assertEquals(listOf(1000L to "A", 3000L to "B"), timed.map { it.timeMillis to it.text })
        assertNull(decodeLyricFile(source.encodeToByteArray(), "test.sub"))
        assertEquals(LyricsFormat.LRC, lyricsFormat("$source\n00:00:04.00,00:00:65.00"))
        assertEquals(LyricsFormat.LRC, lyricsFormat("$source\n00:00:04.00,00:00:03.00"))
    }

    @Test
    fun subViewerReadsV1DelayAndV2Clock() {
        val v1 = read(LyricsFormat.SUBVIEWER, "[DELAY]\n2\n******** START SCRIPT ********\n[00:00:01]\nOne|Two\n[00:00:03]\n[end]").single()
        assertCue(v1, 3000, 5000, "One\nTwo")
        val v2 = read(LyricsFormat.SUBVIEWER, "[INFORMATION]\n[TITLE]Test\n[END INFORMATION]\n[SUBTITLE]\n00:00:01.25,00:00:03.125\nOne[br]Two").single()
        assertCue(v2, 1250, 3125, "One\nTwo")
    }

    @Test
    fun sbtReadsStartAndEndOnSeparateLines() {
        val lines = read(LyricsFormat.SBT, "00:00:01\n00:00:03\n\nOne\n00:00:05\n00:00:07\nTwo\nThree")
        assertCue(lines[0], 1000, 3000, "One")
        assertCue(lines[1], 5000, 7000, "Two\nThree")
    }

    @Test
    fun sstDecodesPalAndNtscDropFrameButNeverReturnsBitmapPath() {
        val pal = read(LyricsFormat.SST,
            "st_format 2\nTV_Type\tPAL\nTape_Type\tNON_DROP\n1\t00:00:01:05\t00:00:02:00\tOne\n2\t00:00:02:01\t00:00:03:01\tone.bmp").single()
        assertCue(pal, 1200, 2000, "One")
        val ntsc = read(LyricsFormat.SST,
            "st_format 2\nTV_Type\tNTSC\nTape_Type\tDROP\n1\t00:01:00;02\t00:01:01;02\tTwo").single()
        assertCue(ntsc, 60060, 61061, "Two")
    }

    @Test
    fun vktUsesCentisecondsAndEmptyClosingRows() {
        val lines = read(LyricsFormat.VKT, "# <HEAD>\n# FRAME RATE=MP3\n# </HEAD>\n{00125 Hi}\n{00325 }\n{00400 Again}\n{00550 }")
        assertCue(lines[0], 1250, 3250, "Hi")
        assertCue(lines[1], 4000, 5500, "Again")
    }

    @Test
    fun zeroGOnlyUsesRecognizedHeaderAndEventFields() {
        val line = read(LyricsFormat.ZEG, "% Zero G 1.0\nE 1 0:00:02.00 0:00:03.45 Default NTP First \\n <i>second</i>").single()
        assertCue(line, 2000, 3450, "First\nsecond")
        assertEquals(LyricsFormat.TEXT, lyricsFormat("E 1 0:00:02.00 0:00:03.45 Default NTP Not a script"))
    }

    @Test
    fun doesNotMisrecognizeOrdinaryLrcOrOriginalMplFrames() {
        assertEquals(LyricsFormat.LRC, lyricsFormat("[00:01.23]A\n[00:03.21]B"))
        assertEquals(LyricsFormat.LRC, lyricsFormat("[00:01:23]A\n[00:03:21]B"))
        assertEquals(LyricsFormat.TEXT, lyricsFormat("40,75,0,Frame-based without rate"))
    }

    @Test
    fun javascriptSuffixDoesNotChangeJacoSubContentDetection() {
        val source = "#TIMERES 100\n@100 @250 JACOsub"
        val bytes = source.toByteArray()
        val imported = requireNotNull(decodeLyricFile(bytes, "caption.js"))
        assertEquals(LyricsFormat.JSS, lyricsFormat(imported))
        assertCue(parseLyrics(imported).single(), 1000, 2500, "JACOsub")
        assertNull(decodeLyricFile("alert('not lyrics')".toByteArray(), "caption.js"))
    }

    @Test
    fun identicalClocksRespectDksAndLrcThroughSaveAndExport() {
        val raw = "[00:01:23]A\n[00:03:21]\n[00:05:00]B"
        val dks = requireNotNull(decodeLyricFile(raw.encodeToByteArray(), "song.DKS"))
        assertEquals(LyricsFormat.LRC, lyricsFormat(raw))
        assertEquals(listOf(1230L, 3210L, 5000L), parseLyrics(raw).map { it.timeMillis })
        assertEquals(LyricsFormat.DKS, lyricsFormat(dks))
        assertEquals(raw, exportedLyricSource(dks))
        val edited = raw.replace("]A", "]Edited")
        val updated = replaceEditableLyricSource(dks, edited)
        assertEquals(LyricsFormat.DKS, lyricsFormat(updated))
        assertEquals(edited, exportedLyricSource(updated))
        assertEquals("Edited", parseLyrics(updated).first().text)
        assertEquals(listOf(83000L, 300000L), parseLyrics(dks).map { it.timeMillis })
        assertEquals(201000L, parseLyrics(dks).first().endMillis)
        val literal = "[00:01:23]A[br]B\n[00:03:21]"
        val lrc = requireNotNull(decodeLyricFile(literal.encodeToByteArray(), "song.LRC"))
        assertEquals("A[br]B", parseLyrics(lrc).first().text)
        assertEquals(1230L, parseLyrics(lrc).first().timeMillis)
        assertEquals(literal, exportedLyricSource(lrc))
        assertNull(decodeLyricFile("[00:00:65]bad clock".encodeToByteArray(), "test.dks"))
    }

    @Test
    fun longPjsTextAndTruncatedHeadersDoNotBecomeRawLyrics() {
        val body = "a".repeat(32_768)
        val row = "1,10,\"$body\""
        assertEquals(body, parseLyrics(row).single().text)
        assertNull(decodeLyricFile(row.dropLast(1).encodeToByteArray(), "test.pjs"))
        assertEquals(LyricsFormat.TEXT, lyricsFormat("FORMAT=TIME\nNot a caption"))
        assertNull(decodeLyricFile("FORMAT=TIME\nNot a caption".encodeToByteArray(), "test.mpsub"))
    }

    private fun read(format: LyricsFormat, source: String): List<LyricLine> {
        assertEquals(format, lyricsFormat(source))
        return parseLyrics(source)
    }

    private fun assertCue(line: LyricLine, start: Long, end: Long?, text: String) {
        assertEquals(start, line.timeMillis)
        assertEquals(end, line.endMillis)
        assertEquals(text, line.text)
        assertTrue(line.words.isEmpty())
    }
    @Test
    fun originalMplWithoutFrameRateKeepsLyricsWithoutInventingTimestamps() {
        assertEquals("First, line\nSecond line\nNext", decodeLyricFile(
            "40,75,0,First, line|Second line\n100,145,0,Next".encodeToByteArray(), "song.mpl",
        ))
    }
}
