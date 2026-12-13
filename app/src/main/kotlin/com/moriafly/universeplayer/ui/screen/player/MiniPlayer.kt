package com.moriafly.universeplayer.ui.screen.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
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
    val next = queue.nextIndex(automatic = false) != null
    val limit = with(LocalDensity.current) { 48.dp.toPx() }
    var travel by remember { mutableFloatStateOf(0f) }
    val swipe = rememberDraggableState { travel += it }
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
            Row(
                modifier = Modifier.weight(1f).height(MiniPlayerHeight)
                    .draggable(
                        state = swipe,
                        orientation = Orientation.Horizontal,
                        onDragStarted = { travel = 0f },
                        onDragStopped = {
                            when {
                                travel >= limit -> service.previous()
                                next && travel <= -limit -> service.next()
                            }
                            travel = 0f
                        },
                    )
                    .clickable(onClickLabel = stringResource(R.string.now_playing)) { transition.expand() }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Cover(
                    song, Modifier.size(28.dp).onGloballyPositioned { transition.thumbnail = it.boundsInRoot() },
                    radius = 5.dp, pixels = 144,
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
            PlaybackToggle(service, small = true)
            MiniNextButton(compactProgress = compactProgress, enabled = next, onClick = service::next)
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
