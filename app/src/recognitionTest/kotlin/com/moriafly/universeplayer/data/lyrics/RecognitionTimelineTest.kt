package com.moriafly.universeplayer.data.lyrics

import com.moriafly.universeplayer.lyrics.LyricLine
import com.moriafly.universeplayer.lyrics.parseLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecognitionTimelineTest {
    @Test fun recognizedTextRoundTripsWithoutBecomingMarkup() {
        val lines = listOf(LyricLine(250, "<first> & last", endMillis = 800), LyricLine(1230, "歌声"))
        assertEquals(lines, parseLyrics(requireNotNull(recognitionTimeline(lines))))
        assertNull(recognitionTimeline(emptyList()))
        assertNull(recognitionTimeline(listOf(LyricLine(0, "&".repeat(300_000)))))
    }
}
