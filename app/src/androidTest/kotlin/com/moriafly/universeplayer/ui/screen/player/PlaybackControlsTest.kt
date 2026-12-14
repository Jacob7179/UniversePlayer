package com.moriafly.universeplayer.ui.screen.player

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.moriafly.universeplayer.data.library.Song
import com.moriafly.universeplayer.data.playback.queue.PlaybackQueue
import com.moriafly.universeplayer.data.playback.queue.PreviousAction
import com.moriafly.universeplayer.data.playback.queue.QueueEntry
import java.util.UUID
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
    fun pullingDownShrinksContinuouslyWithTheFingerInsideScreenBounds() {
        motion.beginDrag()
        for (i in 1..82) {
            motion.dragBy(10f)
            assertEquals(i * 10f, motion.top, 0.1f)
            val bounds = outline().bounds
            val screenBottom = motion.top + bounds.bottom
            assertTrue("Window left screen bottom ($screenBottom > 2608)", screenBottom <= 2608.1f)
            assertTrue(motion.progress in 0f..1f)
        }
        assertEquals(1f - 820f / 2218f, motion.progress, 0.001f)
        motion.release(0f)
        clock.sendFrame(0L)
        assertEquals(820f, motion.top, 0.1f)
        clock.sendFrame(1_000_000_000L)
        assertFalse(motion.visible)
        assertEquals(2218f, motion.top, 0.1f)
        assertEquals(Rect(60f, 0f, 1140f, 132f), outline().bounds)
        assertEquals(66f, outline().roundRect.topLeftCornerRadius.x, 0f)
        assertEquals(Rect(96f, 24f, 180f, 108f), motion.coverStart)
    }

    @Test
    fun reversingThePullRestoresTheFullPlayer() {
        motion.beginDrag()
        motion.dragBy(600f)
        motion.dragBy(-450f)
        motion.release(-1600f)
        clock.sendFrame(0L)
        clock.sendFrame(80_000_000L)
        assertTrue(motion.top in 0f..149f)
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
    fun pullingDownReleaseReturnsHeadingWithoutOvershootingDock() {
        val dock = motion.dock
        val titleStart = Rect(207f, 2239f, 795f, 2287f).translate(0f, -dock.top)
        val titleEnd = Rect(78f, 1401f, 858f, 1467f)
        val dockTitleY = dock.top + titleStart.center.y
        motion.beginDrag()
        motion.dragBy(900f)
        motion.release(0f)
        clock.sendFrame(0L)
        var maxScreenY = 0f
        for (ms in 0..600 step 16) {
            clock.sendFrame(ms * 1_000_000L)
            val frame = headingFrame(titleStart, titleEnd, motion.progress, rtl = false, besideCover = false, fontScale = 13f / 17f)
            val screenY = motion.top + frame.anchorY
            if (screenY > maxScreenY) maxScreenY = screenY
        }
        assertTrue(
            "Heading overshot below dock ($maxScreenY > $dockTitleY) during swipe-down collapse",
            maxScreenY <= dockTitleY + 2f,
        )
    }

    @Test
    fun coverAndHeadingClearEachOtherAndStayInsideCompactShortWindow() {
        val screen = Size(360f, 720f)
        val dock = Rect(85f, 645f, 275f, 689f)
        val coverStart = Rect(97f, 653f, 125f, 681f).translate(0f, -dock.top)
        val coverEnd = Rect(32f, 60f, 328f, 356f)
        val titleStart = Rect(134f, 652f, 246f, 668.25f).translate(0f, -dock.top)
        val titleEnd = Rect(26f, 372f, 174f, 393.25f)
        val artistStart = Rect(134f, 668.25f, 203f, 682f).translate(0f, -dock.top)
        val artistEnd = Rect(26f, 393.25f, 130f, 414.5f)
        val slotAvailable = 263f - 134f

        val sourceMetrics = HeadingMetrics(lineLeft = 0f, lineWidth = 112f, baseline = 12.5f, ellipsized = false)
        val destMetrics = HeadingMetrics(lineLeft = 0f, lineWidth = 148f, baseline = 17.5f, ellipsized = false)
        val startFrame = headingFrame(
            source = titleStart,
            destination = titleEnd,
            progress = 0f,
            rtl = false,
            besideCover = false,
            fontScale = 13f / 17f,
            availableWidth = slotAvailable,
            sourceMetrics = sourceMetrics,
            destinationMetrics = destMetrics,
        )
        assertEquals(titleStart.left, startFrame.startX, 1e-3f)
        assertEquals(titleStart.top + sourceMetrics.baseline, startFrame.anchorY, 1e-3f)
        assertEquals(sourceMetrics.lineWidth / destMetrics.lineWidth, startFrame.scaleX, 1e-3f)
        assertEquals(13f / 17f, startFrame.scaleY, 1e-3f)
        assertEquals(null, startFrame.clipWidth)

        // Normal non-ellipsized title/artist within the available track slot must never be clipped mid-transition.
        val unclippedSlot = 210f
        for (step in 0..120) {
            val p = step / 120f
            val f = headingFrame(
                source = titleStart,
                destination = titleEnd,
                progress = p,
                rtl = false,
                besideCover = false,
                fontScale = 13f / 17f,
                availableWidth = unclippedSlot,
                sourceMetrics = sourceMetrics,
                destinationMetrics = destMetrics,
            )
            assertEquals("Non-ellipsized title clipped at t=$p", null, f.clipWidth)
        }

        for (step in 1 until 120) {
            val p = step / 120f
            val window = windowBoundsFor(dock, screen, p)
            val cover = coverFrame(coverStart, coverEnd, p, arc = true, windowBounds = window)
            val coverLeft = cover.center.x - cover.width / 2f
            val coverRight = cover.center.x + cover.width / 2f
            val coverTop = cover.center.y - cover.height / 2f
            val coverBottom = cover.center.y + cover.height / 2f
            assertTrue(
                "Cover clipped by window at t=$p",
                coverLeft >= window.left - 1e-3f && coverRight <= window.right + 1e-3f &&
                    coverTop >= window.top - 1e-3f && coverBottom <= window.bottom + 1e-3f,
            )
            assertTrue(
                "Cover veered past endpoint horizontal bounds at t=$p ($coverLeft..$coverRight)",
                coverLeft >= minOf(coverStart.left, coverEnd.left) - 1e-3f &&
                    coverRight <= maxOf(coverStart.right, coverEnd.right) + 1e-3f,
            )

            val title = headingFrame(titleStart, titleEnd, p, rtl = false, besideCover = false, fontScale = 13f / 17f)
            val artist = headingFrame(artistStart, artistEnd, p, rtl = false, besideCover = false, isArtist = true, fontScale = 11f / 17f)
            val titleTop = title.anchorY - titleEnd.height * title.scaleY / 2f
            val artistBottom = artist.anchorY + artistEnd.height * artist.scaleY / 2f
            assertTrue("Title overlapped cover in 2D at t=$p", title.startX >= coverRight - 1e-3f || titleTop >= coverBottom - 1e-3f)
            assertTrue("Title clipped at top at t=$p", titleTop >= window.top)
            assertTrue("Artist clipped at bottom at t=$p", artistBottom <= window.bottom)
            assertTrue("Artist overtook title at t=$p", artist.anchorY > title.anchorY)
        }

        // Standard portrait phone: cover left edge must stay at least at its 26dp inset and never veer toward x=0.
        val phoneScreen = Size(393f, 873f)
        val phoneDock = Rect(16f, 730f, 377f, 774f)
        val phoneCoverStart = Rect(28f, 738f, 56f, 766f).translate(0f, -phoneDock.top)
        val phoneCoverEnd = Rect(26f, 135f, 367f, 476f)
        for (step in 0..120) {
            val p = step / 120f
            val window = windowBoundsFor(phoneDock, phoneScreen, p)
            val cover = coverFrame(phoneCoverStart, phoneCoverEnd, p, arc = true, windowBounds = window)
            val left = cover.center.x - cover.width / 2f
            val right = cover.center.x + cover.width / 2f
            assertTrue(
                "Portrait cover approached left screen edge ($left) at t=$p",
                left >= minOf(phoneCoverStart.left, phoneCoverEnd.left) - 1e-3f,
            )
            assertTrue(
                "Portrait cover exceeded right bound ($right) at t=$p",
                right <= maxOf(phoneCoverStart.right, phoneCoverEnd.right) + 1e-3f,
            )
        }
    }

    @Test
    fun compactedLongTitleClipsBeforeMiniPlayButton() {
        val dock = Rect(85f, 645f, 275f, 689f)
        val titleStart = Rect(134f, 652f, 263f, 668f).translate(0f, -dock.top) // 129dp slot in compacted dock
        val titleEnd = Rect(26f, 372f, 286f, 394f) // 260dp full-screen width
        val playButtonLeft = titleStart.right // mini play button sits immediately to the right
        val sourceMetrics = HeadingMetrics(lineLeft = 0f, lineWidth = 129f, baseline = 12.5f, ellipsized = true)
        val destMetrics = HeadingMetrics(lineLeft = 0f, lineWidth = 260f, baseline = 17.5f, ellipsized = false)

        for (step in 0..120) {
            val p = step / 120f
            val frame = headingFrame(
                source = titleStart,
                destination = titleEnd,
                progress = p,
                rtl = false,
                besideCover = false,
                fontScale = 13f / 17f,
                sourceMetrics = sourceMetrics,
                destinationMetrics = destMetrics,
            )
            val miniAlpha = 1f - smoothStep((p / 0.24f).coerceIn(0f, 1f))
            if (miniAlpha > 0f) {
                val visibleWidth = minOf(titleEnd.width * frame.scaleX, frame.clipWidth ?: Float.MAX_VALUE)
                val visibleRight = frame.startX + visibleWidth
                assertTrue(
                    "Long title ($visibleRight) overlapped play button ($playButtonLeft) at t=$p",
                    visibleRight <= playButtonLeft + 1e-3f,
                )
            }
        }
    }

    @Test
    fun rubberBandIsSymmetricBoundedAndMonotonic() {
        val maxOffset = 36f
        assertEquals(0f, rubberBand(0f, maxOffset), 0f)
        assertEquals(-rubberBand(40f, maxOffset), rubberBand(-40f, maxOffset), 1e-4f)
        var prev = 0f
        for (i in 1..100) {
            val value = rubberBand(i * 5f, maxOffset)
            assertTrue(value > prev && value < maxOffset)
            prev = value
        }
    }

    @Test
    fun previousSwipeSharesRestartAndPreviousTrackRulesWithPlaybackService() {
        val first = entry(1)
        val second = entry(2)

        // First track always previews and commits a restart regardless of position or setting.
        val atFirst = PlaybackQueue(entries = listOf(first, second), index = 0)
        assertEquals(PreviousAction.Restart(first), atFirst.previousAction(positionMillis = 0L, restartOnPrevious = true))
        assertEquals(PreviousAction.Restart(first), atFirst.previousAction(positionMillis = 5_000L, restartOnPrevious = false))
        assertEquals(
            MiniSwipeAction.Previous(PreviousAction.Restart(first)),
            resolveMiniSwipeCommit(
                plan = MiniSwipePlan(MiniSwipeDirection.PREVIOUS, startKey = first.key, targetKey = first.key),
                queue = atFirst,
                positionMillis = 1_000L,
                restartOnPrevious = true,
            ),
        )

        // Second track past 3s with restartOnPrevious enabled previews and restarts the current track.
        val atSecond = PlaybackQueue(entries = listOf(first, second), index = 1)
        assertEquals(PreviousAction.Restart(second), atSecond.previousAction(positionMillis = 5_000L, restartOnPrevious = true))
        assertEquals(
            MiniSwipeAction.Previous(PreviousAction.Restart(second)),
            resolveMiniSwipeCommit(
                plan = MiniSwipePlan(MiniSwipeDirection.PREVIOUS, startKey = second.key, targetKey = second.key),
                queue = atSecond,
                positionMillis = 5_000L,
                restartOnPrevious = true,
            ),
        )

        // Within 3s (including the 3s boundary) previews and selects the previous track.
        assertEquals(PreviousAction.Select(0, first), atSecond.previousAction(positionMillis = 3_000L, restartOnPrevious = true))
        assertEquals(
            MiniSwipeAction.Previous(PreviousAction.Select(0, first)),
            resolveMiniSwipeCommit(
                plan = MiniSwipePlan(MiniSwipeDirection.PREVIOUS, startKey = second.key, targetKey = first.key),
                queue = atSecond,
                positionMillis = 2_000L,
                restartOnPrevious = true,
            ),
        )

        // With restartOnPrevious disabled, past 3s still previews and selects the previous track.
        assertEquals(PreviousAction.Select(0, first), atSecond.previousAction(positionMillis = 5_000L, restartOnPrevious = false))
        assertEquals(
            MiniSwipeAction.Previous(PreviousAction.Select(0, first)),
            resolveMiniSwipeCommit(
                plan = MiniSwipePlan(MiniSwipeDirection.PREVIOUS, startKey = second.key, targetKey = first.key),
                queue = atSecond,
                positionMillis = 5_000L,
                restartOnPrevious = false,
            ),
        )
    }

    @Test
    fun miniSwipeCommitCancelsWhenCurrentOrPreviewedTargetChangesInFlight() {
        val a = entry(1)
        val b = entry(2)
        val x = entry(3)
        val y = entry(4)

        // Left swipe: playing A, previewed B.
        val nextPlan = MiniSwipePlan(MiniSwipeDirection.NEXT, startKey = a.key, targetKey = b.key)
        assertEquals(
            MiniSwipeAction.Next(1),
            resolveMiniSwipeCommit(nextPlan, PlaybackQueue(listOf(a, b), index = 0), positionMillis = 5_000L, restartOnPrevious = true),
        )
        // Inserting X right after A keeps A as current, but changes the next target -> must cancel.
        assertEquals(
            MiniSwipeAction.Cancel,
            resolveMiniSwipeCommit(nextPlan, PlaybackQueue(listOf(a, x, b), index = 0), positionMillis = 5_000L, restartOnPrevious = true),
        )
        // Current track already advanced -> must cancel.
        assertEquals(
            MiniSwipeAction.Cancel,
            resolveMiniSwipeCommit(nextPlan, PlaybackQueue(listOf(a, b), index = 1), positionMillis = 0L, restartOnPrevious = true),
        )

        // Right swipe: playing B, previewed A.
        val prevPlan = MiniSwipePlan(MiniSwipeDirection.PREVIOUS, startKey = b.key, targetKey = a.key)
        // Reordering X in front of B keeps B as current, but changes the previous target -> must cancel.
        assertEquals(
            MiniSwipeAction.Cancel,
            resolveMiniSwipeCommit(prevPlan, PlaybackQueue(listOf(x, b, a), index = 1), positionMillis = 1_000L, restartOnPrevious = true),
        )
        // Moving B to index 0 flips previous target from A to restarting B -> must cancel.
        assertEquals(
            MiniSwipeAction.Cancel,
            resolveMiniSwipeCommit(prevPlan, PlaybackQueue(listOf(b, a), index = 0), positionMillis = 1_000L, restartOnPrevious = true),
        )
        // Crossing the 3s threshold during animation flips previous target to restarting B -> must cancel.
        assertEquals(
            MiniSwipeAction.Cancel,
            resolveMiniSwipeCommit(prevPlan, PlaybackQueue(listOf(a, b), index = 1), positionMillis = 3_100L, restartOnPrevious = true),
        )
        // Prepending unrelated Y before A shifts indices, but B is still current and A is still previous -> uses updated index 1.
        assertEquals(
            MiniSwipeAction.Previous(PreviousAction.Select(1, a)),
            resolveMiniSwipeCommit(prevPlan, PlaybackQueue(listOf(y, a, b), index = 2), positionMillis = 1_000L, restartOnPrevious = true),
        )

        // Right swipe restarting first track A: inserting X before A within 3s changes target to X -> must cancel.
        val restartPlan = MiniSwipePlan(MiniSwipeDirection.PREVIOUS, startKey = a.key, targetKey = a.key)
        assertEquals(
            MiniSwipeAction.Cancel,
            resolveMiniSwipeCommit(restartPlan, PlaybackQueue(listOf(x, a), index = 1), positionMillis = 1_000L, restartOnPrevious = true),
        )
    }

    private fun entry(key: Long) = QueueEntry(
        key = key,
        song = Song(
            id = UUID(0, key),
            title = "Song $key",
            uri = "content://local/$key",
            folder = "",
            artist = "Artist $key",
            album = "",
            albumId = null,
            trackNumber = 0,
            discNumber = 0,
            durationMillis = 60_000,
            startPositionMillis = 0,
            addedAtEpochMillis = 1,
            isFavorite = false,
            lastPlayedAtEpochMillis = 0,
            playCount = 0,
            artworkRevision = 0,
        ),
    )
}
