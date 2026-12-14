package com.moriafly.universeplayer.data.lyrics

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.moriafly.universeplayer.lyrics.LyricLine
import com.moriafly.universeplayer.lyrics.LyricTimeline
import com.moriafly.universeplayer.lyrics.LyricsFormat
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.lyricsFormat
import com.moriafly.universeplayer.lyrics.parseLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextSubtitleLyricsTest {
    @Test
    fun subRipKeepsBoundsMultilineLyricsAndPlaybackGap() {
        val source = "\uFEFF" + """
            1
            00:00:01,250 --> 00:00:02,500
            <i>你</i>
            好 &amp; Hi

            2
            00:00:03,000 --> 00:00:04,000
            Next
        """.trimIndent().replace("\n", "\r\n")
        assertEquals(LyricsFormat.SRT, lyricsFormat(source))
        assertTrue(canSaveLyrics(source))
        assertFalse(lyricsFormat(source).supportsLrcSynchronization)
        assertEquals("srt", lyricsFormat(source).extension)
        val lines = parseLyrics(source)
        assertEquals(listOf(1250L, 3000L), lines.map { it.timeMillis })
        assertEquals(listOf(2500L, 4000L), lines.map { it.endMillis })
        assertEquals("你\n好 & Hi", lines.first().text)
        assertEquals(0, LyricTimeline(lines).activeIndex(2499))
        assertEquals(-1, LyricTimeline(lines).activeIndex(2500))
        assertFalse(canSaveLyrics("1\n00:00:05,000 --> 00:00:01,000\nBroken"))
    }

    @Test
    fun subRipResumesLongerCueWhenOverlappingCueEnds() {
        val source = """
            1
            00:00:01,000 --> 00:00:05,000
            A

            2
            00:00:02,000 --> 00:00:03,000
            B
        """.trimIndent()
        val timeline = LyricTimeline(parseLyrics(source))
        assertEquals(0, timeline.activeIndex(1_999))
        assertEquals(1, timeline.activeIndex(2_000))
        assertEquals(1, timeline.activeIndex(2_999))
        assertEquals(0, timeline.activeIndex(3_000))
        assertEquals(0, timeline.activeIndex(3_500))
        assertEquals(1, timeline.anchorIndex(3_500))
        assertEquals(0, timeline.activeIndex(4_999))
        assertEquals(-1, timeline.activeIndex(5_000))
        assertEquals(1, timeline.activeIndex(3_500, delayMillis = 501))
        assertEquals(0, timeline.activeIndex(3_500, delayMillis = 500))
    }

    @Test
    fun nestedCuesSkipExpiredAndUntimedLinesWithoutRevivingImplicitEnds() {
        val timeline = LyricTimeline(
            listOf(
                LyricLine(0, "Intro"),
                LyricLine(1_000, "Long", endMillis = 7_000),
                LyricLine(-1, "Note"),
                LyricLine(2_000, "Short", endMillis = 3_000),
                LyricLine(2_000, "Later in file", endMillis = 5_000),
                LyricLine(2_500, "Inner", endMillis = 4_000),
                LyricLine(8_000, "Next"),
            ),
        )
        assertEquals(4, timeline.activeIndex(2_000))
        assertEquals(5, timeline.activeIndex(3_000))
        assertEquals(4, timeline.activeIndex(4_000))
        assertEquals(1, timeline.activeIndex(5_000))
        assertEquals(8_000L, timeline.nextTime(timeline.anchorIndex(5_000)))
        assertEquals(-1, timeline.activeIndex(7_000))
        assertEquals(6, timeline.activeIndex(8_000))
    }

    @Test
    fun webVttSkipsMetadataAndIdentifiersWhileKeepingCueBounds() {
        val source = """
            WEBVTT - lyrics
            Kind: captions

            NOTE this should not become a lyric
            00:00.000 --> 00:09.000

            STYLE
            ::cue { color: red; }

            chorus
            00:01.125 --> 00:02.225 align:start
            <v Singer><c.name>Hey</c> <00:01.800>there</v>
        """.trimIndent()
        assertEquals(LyricsFormat.WEBVTT, lyricsFormat(source))
        assertEquals("vtt", lyricsFormat(source).extension)
        assertFalse(lyricsFormat(source).supportsLrcSynchronization)
        val cue = parseLyrics(source).single()
        assertEquals(1125L, cue.timeMillis)
        assertEquals(2225L, cue.endMillis)
        assertEquals("Hey there", cue.text)
        assertFalse(canSaveLyrics("WEBVTT\n\nNOTE no cues"))
    }

    @Test
    fun assAndSsaRespectDialogueFieldsIgnoreDrawingsAndKeepCommas() {
        val ass = """
            [Script Info]
            ScriptType: v4.00+
            [Events]
            Format: Layer, End, Start, Text
            Comment: 0,0:00:06.00,0:00:05.00,Comment
            Dialogue: 0,0:00:04.02,0:00:02.35,{\i1}Hey, there\NNext
            Dialogue: 0,0:00:06.00,0:00:05.00,{\p1}m 0 0 l 1 1
        """.trimIndent()
        assertEquals(LyricsFormat.ASS, lyricsFormat(ass))
        val cue = parseLyrics(ass).single()
        assertEquals(2350L, cue.timeMillis)
        assertEquals(4020L, cue.endMillis)
        assertEquals("Hey, there\nNext", cue.text)

        val ssa = """
            [Script Info]
            ScriptType: v4.00
            [Events]
            Dialogue: Marked=0,0:00:01.03,0:00:02.00,Default,,0000,0000,0000,,Hello
        """.trimIndent()
        assertEquals(LyricsFormat.SSA, lyricsFormat(ssa))
        assertEquals(LyricsFormat.SSA, lyricsFormat(ssa.substringAfter("v4.00")))
        assertFalse(lyricsFormat(ssa).supportsLrcSynchronization)
        assertEquals(1030L, parseLyrics(ssa).single().timeMillis)
        assertTrue(canSaveLyrics(ssa))
    }

    @Test
    fun skipMalformedCuesAndPreserveSourceOrderAtEqualStartTimes() {
        val source = """
            WEBVTT

            00:04.000 --> 00:05.000
            Last

            00:02.000 --> 00:01.000
            Reversed

            00:01.000 --> 00:02.500
            <ruby>風<rt>かぜ</rt></ruby> &#x1F3B5;

            00:01.000 --> 00:03.000
            Wind
        """.trimIndent()
        val lines = parseLyrics(source)
        assertEquals(listOf("風 🎵", "Wind", "Last"), lines.map { it.text })
        assertEquals(listOf(2500L, 3000L, 5000L), lines.map { it.endMillis })
        assertFalse(canSaveLyrics("[Events]\nFormat: Start, End, Text\nDialogue: 0:00:61.00,0:00:62.00,Bad"))
    }

    @Test
    fun ambiguousTitlesAndEmptyInterludesRemainEditableLyrics() {
        for (title in listOf("[Events]", "[Script Info]", "WEBVTT is a title", "WEBVTT\n", "1")) {
            val source = "$title\n[00:01:23]A\n[00:03:21]\n[00:05:00]B"
            assertEquals(LyricsFormat.LRC, lyricsFormat(source))
            assertTrue(lyricsFormat(source).supportsLrcSynchronization)
            assertEquals(listOf(1230L, 3210L, 5000L), parseLyrics(source).filter { it.timeMillis >= 0 }.map { it.timeMillis })
        }
        assertEquals(LyricsFormat.TEXT, lyricsFormat("[Events]\nNo dialogue"))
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
