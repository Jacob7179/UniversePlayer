package com.moriafly.universeplayer.ui.screen.player

import android.view.RoundedCorner
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import io.github.neoruaa.glasmio.glass.GlassSurface
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun rubberBand(delta: Float, maxOffset: Float): Float {
    if (delta == 0f || maxOffset <= 0f) return 0f
    val distance = abs(delta)
    return sign(delta) * maxOffset * (1f - 1f / (1f + distance / maxOffset))
}

@Composable
internal fun rememberPlayerExpansion(): PlayerExpansion {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    fun create(open: Boolean) = PlayerExpansion(scope, density, open)
    return rememberSaveable(
        saver = Saver(save = { it.open }, restore = { create(it) }),
    ) { create(false) }
}

internal class PlayerExpansion(
    private val scope: CoroutineScope,
    private val density: Float,
    initiallyOpen: Boolean,
) {
    var dock by mutableStateOf(Rect.Zero)
    var thumbnail by mutableStateOf(Rect.Zero)
    var content: LayoutCoordinates? = null
    var miniContent: GraphicsLayer? = null
    var open by mutableStateOf(initiallyOpen)
        private set
    var progress by mutableFloatStateOf(if (initiallyOpen) 1f else 0f)
        private set
    private var pull by mutableFloatStateOf(0f)
    private var settling: Job? = null
    private var pulling = false
    private var startProgress = progress

    val visible by derivedStateOf { open || progress > 0f }
    val expanded by derivedStateOf { progress == 1f }
    val showGlass by derivedStateOf { progress < 0.85f }
    val top: Float get() = (dock.top * (1f - progress) + pull).coerceAtMost(dock.top)

    // The panel moves vertically. Horizontal coordinates remain relative to the window.
    val coverStart: Rect get() = thumbnail.translate(0f, -dock.top)

    val reveal: Float get() = fade(0.38f, 0.83f)
    val backdropAlpha: Float get() = fade(0.04f, 0.85f)
    val miniAlpha: Float get() = 1f - fade(0f, 0.43f)
    val navigationProgress: Float get() = fade(0f, 0.32f)

    private fun fade(start: Float, end: Float): Float {
        val t = ((progress - start) / (end - start)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun beginDrag() {
        settling?.cancel()
        startProgress = progress
        pulling = expanded || (open && !showGlass)
    }

    fun dragBy(delta: Float) {
        // 下拉时整页平移，手指抬起前不改变封面、控件和背景的相对位置
        if (pulling) {
            pull = (pull + delta).coerceIn(0f, dock.top.coerceAtLeast(0f))
        } else {
            progress = (progress - delta / dock.top.coerceAtLeast(1f)).coerceIn(0f, 1f)
        }
    }

    fun release(velocity: Float) {
        val directed = if (pulling) pull else (startProgress - progress) * dock.top
        val expand = when {
            velocity < -360f * density -> true
            velocity > 360f * density -> false
            directed > 8f * density -> false
            directed < -8f * density -> true
            else -> open
        }
        settle(expand, velocity)
    }

    fun expand() = settle(true)
    fun collapse() = settle(false)

    private fun settle(expand: Boolean, velocity: Float = 0f) {
        settling?.cancel()
        open = expand
        val target = if (expand) 1f else 0f
        settling = scope.launch {
            if (pull > 0f) {
                launch {
                    animate(
                        initialValue = pull,
                        targetValue = 0f,
                        initialVelocity = if (expand) velocity.coerceIn(-pull * 10f, 0f) else 0f,
                        animationSpec = spring(stiffness = 200f, visibilityThreshold = 0.5f),
                    ) { value, _ -> pull = value.coerceAtLeast(0f) }
                }
            }
            if (progress != target) {
                animate(
                    initialValue = progress,
                    targetValue = target,
                    initialVelocity = if (pulling) 0f else (-velocity / dock.top.coerceAtLeast(1f)).coerceIn(-4f, 4f),
                    animationSpec = spring(stiffness = 300f, visibilityThreshold = 0.0004f),
                ) { value, _ -> progress = value.coerceIn(0f, 1f) }
            }
        }
    }
}

// The outline is local to the translated page. A full-size page retains the display's corner radius.
internal data class PlayerWindow(val dock: Rect, val progress: Float, val screenRadius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        if (dock.isEmpty) return Outline.Rectangle(Rect(Offset.Zero, size))
        val radius = lerp(dock.height / 2, screenRadius, progress)
        val bounds = Rect(
            left = lerp(dock.left, 0f, progress),
            top = 0f,
            right = lerp(dock.right, size.width, progress),
            bottom = lerp(dock.height, size.height, progress),
        )
        return Outline.Rounded(RoundRect(bounds, CornerRadius(radius)))
    }
}

@Composable
internal fun ExpansionLayer(expansion: PlayerExpansion, content: @Composable BoxScope.() -> Unit) {
    DisposableEffect(expansion) {
        onDispose { expansion.content = null }
    }
    val insets = LocalView.current.rootWindowInsets
    val radius = maxOf(
        insets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0,
        insets?.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0,
    ).toFloat()
    val displayShape = remember(radius) { RoundedCornerShape(radius) }
    Box(
        Modifier.fillMaxSize().dragPlayer(expansion).graphicsLayer {
            translationY = expansion.top
            clip = expansion.progress < 1f || translationY > 0f
            shape = if (expansion.expanded) displayShape else PlayerWindow(expansion.dock, expansion.progress, radius)
        },
    ) {
        if (expansion.showGlass) {
            GlassSurface(modifier = Modifier.matchParentSize(), shape = RectangleShape) {}
            Box(
                Modifier.fillMaxWidth().height(MiniPlayerHeight)
                    .graphicsLayer {
                        translationX = expansion.dock.left
                        alpha = expansion.miniAlpha
                    }
                    .drawBehind {
                        val hole = expansion.thumbnail.translate(-expansion.dock.topLeft)
                        clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference) {
                            expansion.miniContent?.let { drawLayer(it) }
                        }
                    },
            )
        }
        Box(Modifier.fillMaxSize().onPlaced { expansion.content = it }, content = content)
    }
}

@Composable
internal fun Modifier.dragPlayer(expansion: PlayerExpansion): Modifier = draggable(
    state = rememberDraggableState(expansion::dragBy),
    orientation = Orientation.Vertical,
    onDragStarted = { expansion.beginDrag() },
    onDragStopped = { expansion.release(it) },
)

@Composable
internal fun Modifier.coverTravel(
    expansion: PlayerExpansion,
    radius: Dp,
    elevation: Dp = 0.dp,
    zoom: () -> Float = { 1f },
): Modifier {
    var destination by remember { mutableStateOf(Rect.Zero) }
    return onGloballyPositioned { coordinates ->
        val parent = expansion.content
        if (parent != null && parent.isAttached) {
            destination = Rect(parent.localPositionOf(coordinates, Offset.Zero), coordinates.size.toSize())
        }
    }.graphicsLayer {
        val start = expansion.coverStart
        val end = destination
        val t = if (start.isEmpty || end.isEmpty) 1f else expansion.progress
        val full = zoom()
        transformOrigin = TransformOrigin.Center
        scaleX = if (t == 1f) full else lerp(start.width / end.width, full, t)
        scaleY = scaleX
        translationX = (start.center.x - end.center.x) * (1f - t)
        translationY = (start.center.y - end.center.y) * (1f - t)
        shadowElevation = elevation.toPx() * t
        shape = RoundedCornerShape(lerp(5.dp.toPx(), radius.toPx() * full, t) / scaleX.coerceAtLeast(0.001f))
        clip = true
    }
}
