package com.moriafly.universeplayer.ui.screen.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moriafly.universeplayer.R
import com.moriafly.universeplayer.data.library.Song
import com.moriafly.universeplayer.player.PlaybackService
import com.moriafly.universeplayer.ui.component.Cover
import com.moriafly.universeplayer.ui.component.PlayerText
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal val MiniPlayerHeight = 44.dp

@Composable
internal fun MiniPlayer(
    song: Song,
    service: PlaybackService,
    compactProgress: State<Float>,
    transition: PlayerExpansion,
    modifier: Modifier = Modifier,
) {
    val queue by service.queue.collectAsStateWithLifecycle()
    val currentKey = queue.current?.key ?: song.id
    val nextIndex = queue.nextIndex(automatic = false)
    val nextSong = nextIndex?.let { queue.entries.getOrNull(it)?.song }
    val prevIndex = (queue.index - 1).takeIf { it >= 0 }
    val previousSong = prevIndex?.let { queue.entries.getOrNull(it)?.song }
    val next = nextIndex != null
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val limit = with(density) { 48.dp.toPx() }
    val maxEdge = with(density) { 20.dp.toPx() }
    val flingVelocity = with(density) { 420.dp.toPx() }
    var slotWidth by remember { mutableFloatStateOf(0f) }
    var rawEdgeDrag by remember(currentKey) { mutableFloatStateOf(0f) }
    val swipeOffset = remember(currentKey) { Animatable(0f) }
    var swipeSettleJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(currentKey) {
        onDispose { swipeSettleJob?.cancel() }
    }
    val showPrevious by remember(swipeOffset) { derivedStateOf { swipeOffset.value > 0.5f } }
    val showNext by remember(swipeOffset) { derivedStateOf { swipeOffset.value < -0.5f } }
    val swipe = rememberDraggableState { delta ->
        val width = slotWidth.coerceAtLeast(1f)
        val candidate = swipeOffset.value + delta
        val target = when {
            candidate < 0f && nextSong == null -> {
                rawEdgeDrag = (rawEdgeDrag + delta).coerceAtMost(0f)
                rubberBand(rawEdgeDrag, maxEdge)
            }
            candidate > 0f && previousSong == null -> {
                rawEdgeDrag = (rawEdgeDrag + delta).coerceAtLeast(0f)
                rubberBand(rawEdgeDrag, maxEdge)
            }
            else -> {
                rawEdgeDrag = 0f
                candidate.coerceIn(-width, width)
            }
        }
        scope.launch { swipeOffset.snapTo(target) }
    }
    val row = rememberGraphicsLayer()
    DisposableEffect(transition, row) {
        transition.miniContent = row
        onDispose { transition.miniContent = null }
    }
    GlassSurface(
        shape = CircleShape,
        modifier = modifier.height(MiniPlayerHeight)
            .onGloballyPositioned { transition.dock = it.boundsInRoot() }
            .graphicsLayer { alpha = if (transition.visible) 0f else 1f }
            .dragPlayer(transition),
    ) {
        Row(
            Modifier.fillMaxSize().drawWithContent {
                row.record { this@drawWithContent.drawContent() }
                drawLayer(row)
            }.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.weight(1f).height(MiniPlayerHeight)
                    .onSizeChanged { slotWidth = it.width.toFloat() }
                    .clipToBounds()
                    .draggable(
                        state = swipe,
                        orientation = Orientation.Horizontal,
                        onDragStarted = {
                            rawEdgeDrag = 0f
                            swipeSettleJob?.cancel()
                            scope.launch { swipeOffset.stop() }
                        },
                        onDragStopped = { velocity ->
                            rawEdgeDrag = 0f
                            val width = slotWidth
                            val current = swipeOffset.value
                            val threshold = (width * 0.28f).coerceIn(limit, width.coerceAtLeast(limit))
                            val commitNext = nextSong != null && width > 0f &&
                                (current <= -threshold || (current < -6f && velocity <= -flingVelocity))
                            val commitPrev = prevIndex != null && previousSong != null && width > 0f &&
                                (current >= threshold || (current > 6f && velocity >= flingVelocity))
                            val startKey = queue.current?.key
                            val target = when {
                                commitNext -> -width
                                commitPrev -> width
                                else -> 0f
                            }
                            val initialVelocity = when {
                                commitNext -> velocity.coerceAtMost(0f)
                                commitPrev -> velocity.coerceAtLeast(0f)
                                else -> velocity
                            }
                            swipeSettleJob?.cancel()
                            swipeSettleJob = scope.launch {
                                swipeOffset.animateTo(
                                    targetValue = target,
                                    animationSpec = spring(dampingRatio = 1f, stiffness = 460f, visibilityThreshold = 0.5f),
                                    initialVelocity = initialVelocity,
                                )
                                if (commitNext || commitPrev) {
                                    // Abort skip if playback already advanced while the slide animation was in flight.
                                    if (service.queue.value.current?.key != startKey) return@launch
                                    if (commitNext) service.next() else if (prevIndex != null) service.select(prevIndex)
                                    if (service.queue.value.current?.key == startKey) swipeOffset.snapTo(0f)
                                }
                            }
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = stringResource(R.string.now_playing),
                    ) { transition.expand() },
                contentAlignment = Alignment.CenterStart,
            ) {
                MiniTrackRow(song, { swipeOffset.value }, transition)
                if (showPrevious && previousSong != null) {
                    MiniTrackRow(previousSong, { swipeOffset.value - slotWidth })
                }
                if (showNext && nextSong != null) {
                    MiniTrackRow(nextSong, { swipeOffset.value + slotWidth })
                }
            }
            PlaybackToggle(service, small = true)
            MiniNextButton(compactProgress = compactProgress, enabled = next, onClick = service::next)
        }
    }
}

@Composable
private fun MiniTrackRow(
    song: Song,
    translationX: () -> Float,
    transition: PlayerExpansion? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { this.translationX = translationX() }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Cover(
            song,
            Modifier.size(28.dp).let { base ->
                if (transition != null) base.onGloballyPositioned { transition.thumbnail = it.boundsInRoot().translate(-translationX(), 0f) }
                else base
            },
            radius = 5.dp,
            pixels = 144,
        )
        Column {
            PlayerText(
                song.title, style = GlasmioTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 16.sp),
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (song.artist.isNotBlank()) {
                PlayerText(
                    song.artist, color = GlasmioTheme.colors.secondaryContent,
                    style = GlasmioTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MiniNextButton(
    compactProgress: State<Float>,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.next)
    val contentColor = GlasmioTheme.colors.content
    val tint = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val room = 1f - compactProgress.value.coerceIn(0f, 1f)
                val fullSize = 40.dp.roundToPx()
                val width = (fullSize * room).roundToInt()
                if (width <= 0) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(
                        constraints.copy(minWidth = fullSize, maxWidth = fullSize, minHeight = fullSize, maxHeight = fullSize),
                    )
                    val eased = room * room * (3f - 2f * room)
                    layout(width, placeable.height) {
                        placeable.placeRelativeWithLayer(0, 0) {
                            alpha = eased
                            val scale = 0.78f + 0.22f * room
                            scaleX = scale
                            scaleY = scale
                        }
                    }
                }
            }
            .size(40.dp)
            .clip(CircleShape)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon("forward.fill", null, tint = tint, size = 19.dp)
    }
}
