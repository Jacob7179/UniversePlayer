package com.moriafly.universeplayer.ui.screen.player

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackControlsTest {
    @Test
    fun scrubbingClampsBothEndsAndHonorsDirection() {
        assertEquals(0.25f, scrubPosition(80f, 320, false), 0f)
        assertEquals(0.75f, scrubPosition(80f, 320, true), 0f)
        assertEquals(1f, scrubPosition(-4f, 320, true), 0f)
        assertEquals(1f, scrubPosition(350f, 320, false), 0f)
        assertEquals(0f, scrubPosition(-4f, 320, false), 0f)
        assertEquals(0f, scrubPosition(350f, 320, true), 0f)
        assertEquals(0f, scrubPosition(0f, 0, false), 0f)
    }

    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val motion = PlayerExpansion(scope, density = 3f, initiallyOpen = true).apply {
        dock = Rect(60f, 2218f, 1140f, 2350f)
        thumbnail = Rect(96f, 2242f, 180f, 2326f)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun outline() = PlayerWindow(motion.dock, motion.progress, screenRadius = 170f)
        .createOutline(Size(1200f, 2608f), LayoutDirection.Ltr, Density(3f)) as Outline.Rounded

    @Test
    fun pullingDownKeepsContentOpaqueAndAtFullSizeUntilRelease() {
        motion.beginDrag()
        for (i in 1..82) {
            motion.dragBy(10f)
            assertEquals(i * 10f, motion.top, 0f)
            assertEquals(1f, motion.progress, 0f)
            assertEquals(1f, motion.backdropAlpha, 0f)
            assertEquals(1f, motion.reveal, 0f)
            assertEquals(0f, motion.miniAlpha, 0f)
            assertEquals(Rect(0f, 0f, 1200f, 2608f), outline().bounds)
            assertEquals(170f, outline().roundRect.topLeftCornerRadius.x, 0f)
        }
        motion.release(0f)
        clock.sendFrame(0L)
        assertEquals(820f, motion.top, 0.1f)
        clock.sendFrame(100_000_000L)
        assertEquals(0.48f, motion.progress, 0.02f)
        assertTrue(motion.top in 1540f..1680f)
        clock.sendFrame(1_000_000_000L)
        assertFalse(motion.visible)
        assertEquals(2218f, motion.top, 0.1f)
        assertEquals(Rect(60f, 0f, 1140f, 132f), outline().bounds)
        assertEquals(66f, outline().roundRect.topLeftCornerRadius.x, 0f)
        assertEquals(Rect(96f, 24f, 180f, 108f), motion.coverStart)
    }

    @Test
    fun reversingThePullRestoresTheFullPlayerWithoutShrinking() {
        motion.beginDrag()
        motion.dragBy(600f)
        motion.dragBy(-450f)
        motion.release(-1600f)
        clock.sendFrame(0L)
        clock.sendFrame(80_000_000L)
        assertTrue(motion.top in 0f..149f)
        assertEquals(1f, motion.progress, 0f)
        clock.sendFrame(1_000_000_000L)
        assertTrue(motion.expanded)
        assertEquals(0f, motion.top, 0f)
    }

    @Test
    fun swipingUpFromDockAndRegrabbingUsesTheCurrentVisualPosition() {
        motion.collapse()
        clock.sendFrame(0L)
        clock.sendFrame(1_000_000_000L)
        motion.beginDrag()
        motion.dragBy(-1109f)
        assertEquals(0.5f, motion.progress, 0.001f)
        assertEquals(1109f, motion.top, 0.1f)
        motion.release(0f)
        clock.sendFrame(2_000_000_000L)
        clock.sendFrame(2_080_000_000L)
        val height = motion.top
        motion.beginDrag()
        motion.dragBy(50f)
        clock.sendFrame(3_000_000_000L)
        assertEquals(height + 50f, motion.top, 0.1f)
    }

    @Test
    fun rubberBandIsSymmetricBoundedAndMonotonic() {
        val maxOffset = 42f
        assertEquals(0f, rubberBand(0f, maxOffset), 1e-6f)
        assertEquals(-rubberBand(60f, maxOffset), rubberBand(-60f, maxOffset), 1e-5f)
        val small = rubberBand(20f, maxOffset)
        val medium = rubberBand(120f, maxOffset)
        val huge = rubberBand(2000f, maxOffset)
        assertTrue(small > 0f && small < medium && medium < huge && huge < maxOffset)
    }
}
