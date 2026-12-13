package com.moriafly.universeplayer.ui.screen.player.lyrics

import com.moriafly.universeplayer.lyrics.LyricLine
import com.moriafly.universeplayer.lyrics.LyricWord
import com.moriafly.universeplayer.playback.DsdOutput
import com.moriafly.universeplayer.playback.PlaybackPhase
import com.moriafly.universeplayer.playback.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricClockTest {
    private val initial = PlaybackState(
        phase = PlaybackPhase.PLAYING,
        dsdOutput = DsdOutput.D2P,
        positionMillis = 1_000,
        positionSampleNanos = 1_000_000_000,
    )
    private val lines = listOf(
        LyricLine(1_000, "A", words = listOf(LyricWord(1_000, 0, 1)), endMillis = 1_240),
        LyricLine(1_300, "B", words = listOf(LyricWord(1_300, 0, 1))),
    )

    @Test
    fun tapSyncAlignsTheFirstSyllableAtTheCurrentSpeedWithinACueTrack() {
        val sample = initial.copy(positionMillis = 62_300, playbackSpeed = 2f)
        val line = LyricLine(1_700, "A", words = listOf(LyricWord(2_000, 0, 1)))
        assertTrue(sample.canCalibrateLyrics(trackStartMillis = 60_000))
        val delay = sample.lyricDelayForTap(line, trackStartMillis = 60_000, tapNanos = 1_050_000_000)
        assertEquals(400L, delay)
        val clock = LyricClock(listOf(line), 60_000 + checkNotNull(delay), sample)
        clock.seek(62_400)
        assertEquals(2_000, clock.wordTime)
    }

    @Test
    fun tapSyncUsesThePositionAfterSeekingWhilePausedButSkipsAnUnplayedCueTrack() {
        val ready = initial.copy(phase = PlaybackPhase.READY, positionMillis = 60_000, positionSampleNanos = 0)
        assertFalse(ready.canCalibrateLyrics(trackStartMillis = 60_000))

        val afterSeek = ready.copy(positionMillis = 61_400)
        assertTrue(afterSeek.canCalibrateLyrics(trackStartMillis = 60_000))
        assertEquals(400L, afterSeek.lyricDelayForTap(lines.first(), 60_000, 2_000_000_000))
        assertFalse(afterSeek.copy(phase = PlaybackPhase.PREPARING).canCalibrateLyrics(trackStartMillis = 60_000))
    }

    @Test
    fun pausedTapUsesLineStartAndRoundsToTheManualStep() {
        val paused = initial.copy(phase = PlaybackPhase.PAUSED, positionMillis = 1_040)
        assertTrue(paused.canCalibrateLyrics(trackStartMillis = 0))
        val line = LyricLine(1_300, "Hello world", words = listOf(LyricWord(1_800, 6, 11)))
        assertEquals(-300L, paused.lyricDelayForTap(line, 0, 2_000_000_000))
        assertEquals(0L, paused.lyricDelayForTap(LyricLine(1_000, "A"), 0, 2_000_000_000))
    }

    @Test
    fun tapSyncRejectsBlankUntimedAndDistantLinesWithoutClamping() {
        val sample = initial.copy(positionMillis = 12_000)
        fun delayFor(line: LyricLine) = sample.lyricDelayForTap(line, 0, sample.positionSampleNanos)
        assertNull(initial.lyricDelayForTap(LyricLine(-1, "Plain"), 0, initial.positionSampleNanos))
        assertNull(delayFor(LyricLine(12_000, " ")))
        assertNull(delayFor(LyricLine(1_999, "Too early")))
        assertEquals(10_000L, delayFor(LyricLine(2_000, "Earlier")))
        assertEquals(-10_000L, delayFor(LyricLine(22_000, "Later")))
        assertNull(delayFor(LyricLine(22_001, "Too late")))
    }

    @Test
    fun tapSyncLimitsPredictionToTheOutputSampleWindowAndTrackEnd() {
        val line = LyricLine(1_000, "A")
        assertEquals(200L, initial.lyricDelayForTap(line, 0, 2_000_000_000))
        assertEquals(100L, initial.copy(durationMillis = 1_100).lyricDelayForTap(line, 0, 2_000_000_000))
        assertEquals(0L, initial.copy(positionSampleNanos = 0).lyricDelayForTap(line, 0, 2_000_000_000))
    }

    @Test
    fun everyRefreshAdvancesAt120HzWithSparsePlayerSamples() {
        val clock = LyricClock(lines, 0, initial)
        clock.advance(initial, initial.positionSampleNanos)
        var sample = initial
        for (frame in 1..120) {
            val now = initial.positionSampleNanos + frame * 1_000_000_000L / 120
            if (now - sample.positionSampleNanos >= 80_000_000) {
                sample = sample.copy(
                    positionMillis = sample.positionMillis + 80,
                    positionSampleNanos = sample.positionSampleNanos + 80_000_000,
                )
            }
            val before = clock.wordTime
            assertTrue(clock.advance(sample, now))
            assertTrue(clock.wordTime - before in 8..9)
        }
        assertEquals(2_000, clock.wordTime)
    }

    @Test
    fun jitterDoesNotReverseOrJumpAndDriftIsCorrected() {
        val clock = LyricClock(lines, 0, initial)
        clock.advance(initial, 1_075_000_000)
        val late = initial.copy(positionMillis = 1_068, positionSampleNanos = 1_080_000_000)
        repeat(16) { frame ->
            val before = clock.wordTime
            clock.advance(late, 1_075_000_000 + (frame + 1) * 8_333_333L)
            assertTrue(clock.wordTime - before in 7..9)
        }
        assertEquals(1_196, clock.wordTime)
    }

    @Test
    fun speedChangesUseTheLatestOutputRateAndNotTheFrameCount() {
        val clock = LyricClock(lines, 0, initial)
        clock.advance(initial.copy(playbackSpeed = 0.5f), 1_080_000_000)
        assertEquals(1_040, clock.wordTime)
        val faster = initial.copy(positionMillis = 1_040, positionSampleNanos = 1_080_000_000, playbackSpeed = 2f)
        clock.advance(faster, 1_130_000_000)
        assertEquals(1_140, clock.wordTime)
    }

    @Test
    fun waitForTheFirstWordAndResumeBeforeTheNextLineAfterAGap() {
        val clock = LyricClock(lines, 0, initial)
        clock.seek(200)
        assertEquals(-1, clock.animationLine(1f))
        clock.seek(905)
        assertEquals(0, clock.animationLine(1f))
        assertEquals(-1, clock.activeIndex)
        clock.seek(1_240)
        assertEquals(-1, clock.activeIndex)
        assertEquals(1, clock.animationLine(1f))
        assertEquals(-1, clock.animationLine(0.5f))
        clock.seek(1_300)
        assertEquals(1, clock.activeIndex)
        assertEquals(1, clock.animationLine(1f))
        clock.seek(2_000)
        assertEquals(1, clock.activeIndex)
        assertEquals(-1, clock.animationLine(1f))
    }

    @Test
    fun noFrameLoopForLineTimedOrUntimedLyrics() {
        val untimed = LyricClock(listOf(LyricLine(-1, "plain")), 0, initial)
        assertEquals(-1, untimed.anchorIndex)
        assertEquals(-1, untimed.animationLine(1f))
        val timed = LyricClock(listOf(LyricLine(1_000, "line")), 0, initial)
        assertEquals(0, timed.activeIndex)
        assertEquals(-1, timed.animationLine(1f))
    }

    @Test
    fun trackStartAndDelayApplyAtExactLineBoundariesAndBackwardSeeks() {
        val clock = LyricClock(lines, 60_200, initial.copy(positionMillis = 61_199))
        assertEquals(-1, clock.activeIndex)
        assertEquals(0, clock.anchorIndex)
        clock.seek(61_200)
        assertEquals(0, clock.activeIndex)
        clock.seek(61_440)
        assertEquals(-1, clock.activeIndex)
        assertEquals(0, clock.anchorIndex)
        clock.seek(61_500)
        assertEquals(1, clock.activeIndex)
        assertEquals(1, clock.anchorIndex)
        clock.seek(61_300)
        assertEquals(0, clock.activeIndex)
        assertEquals(1_100, clock.wordTime)
    }

    @Test
    fun pauseAndSeekResetPredictionAndStaleOutputCannotRunIndefinitely() {
        val clock = LyricClock(lines, 0, initial)
        clock.advance(initial, 1_060_000_000)
        assertFalse(clock.advance(initial.copy(phase = PlaybackPhase.PAUSED), 1_070_000_000))
        assertEquals(1_000, clock.wordTime)
        val seek = initial.copy(phase = PlaybackPhase.PREPARING, positionMillis = 5_000)
        assertFalse(clock.advance(seek, 1_100_000_000))
        assertEquals(5_000, clock.wordTime)
        val resumed = initial.copy(positionSampleNanos = 5_000_000_000)
        assertTrue(clock.advance(resumed, 5_010_000_000))
        assertEquals(1_010, clock.wordTime)
        assertFalse(clock.advance(resumed, 8_000_000_000))
        assertEquals(1_200, clock.wordTime)
        assertFalse(clock.advance(resumed.copy(durationMillis = 1_150), 8_100_000_000))
        assertEquals(1_150, clock.wordTime)
    }
}
