package com.moriafly.universeplayer.ui.screen.player

import android.view.RoundedCorner
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val HeadingLineHeightFactor = 1.25f

internal data class HeadingMetrics(
    val lineLeft: Float = 0f,
    val lineWidth: Float = 0f,
    val baseline: Float = 0f,
    val ellipsized: Boolean = false,
) {
    val isValid: Boolean get() = lineWidth > 0f && baseline > 0f
}

internal fun TextLayoutResult.toHeadingMetrics(): HeadingMetrics {
    if (lineCount <= 0) return HeadingMetrics()
    val left = getLineLeft(0)
    val right = getLineRight(0)
    return HeadingMetrics(
        lineLeft = left,
        lineWidth = (right - left).coerceAtLeast(0f),
        baseline = firstBaseline,
        ellipsized = isLineEllipsized(0),
    )
}

internal fun playerHeadingStyle(base: TextStyle, fontSizeSp: Float, bold: Boolean = false): TextStyle {
    val baseSize = base.fontSize.value.takeIf { it > 0f } ?: fontSizeSp
    val ratio = fontSizeSp / baseSize
    val scaledSpacing = if (base.letterSpacing != TextUnit.Unspecified && base.letterSpacing.isSp) {
        (base.letterSpacing.value * ratio).sp
    } else {
        base.letterSpacing
    }
    return base.copy(
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * HeadingLineHeightFactor).sp,
        letterSpacing = scaledSpacing,
        fontWeight = if (bold) FontWeight.Bold else base.fontWeight,
        textMotion = TextMotion.Animated,
    )
}

internal fun smoothStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

internal fun quadraticBezier(start: Float, control: Float, end: Float, t: Float): Float {
    val u = 1f - t
    return u * u * start + 2f * u * t * control + t * t * end
}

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
    var trackSlotBounds by mutableStateOf(Rect.Zero)
    var thumbnail by mutableStateOf(Rect.Zero)
    var titleDock by mutableStateOf(Rect.Zero)
    var artistDock by mutableStateOf(Rect.Zero)
    var titleMetrics by mutableStateOf(HeadingMetrics())
    var artistMetrics by mutableStateOf(HeadingMetrics())
    var titleReady by mutableStateOf(false)
    var artistReady by mutableStateOf(false)
    var content: LayoutCoordinates? = null
    var miniContent: GraphicsLayer? = null
    var miniShell: GraphicsLayer? = null
    var miniShellSize: Size = Size.Zero
    var miniShellPadding: Float = 0f
    var miniShellIsDark: Boolean = false
    var open by mutableStateOf(initiallyOpen)
        private set
    var progress by mutableFloatStateOf(if (initiallyOpen) 1f else 0f)
        private set
    private var settling: Job? = null
    private var startProgress = progress

    val visible by derivedStateOf { open || progress > 0f }
    val expanded by derivedStateOf { progress == 1f }
    val showGlass by derivedStateOf { progress < 0.48f }
    val top: Float get() = dock.top * (1f - progress)

    // The panel moves vertically. Horizontal coordinates remain relative to the window.
    val coverStart: Rect get() = thumbnail.translate(0f, -dock.top)
    val titleStart: Rect get() = titleDock.translate(0f, -dock.top)
    val artistStart: Rect get() = artistDock.translate(0f, -dock.top)

    val reveal: Float get() = fade(0.38f, 0.83f)
    val backdropAlpha: Float get() = fade(0.02f, 0.48f)
    val miniAlpha: Float get() = 1f - fade(0f, 0.24f)
    // Smoothly veil the frozen blurred backdrop inside the morphing pill as it lifts off the dock
    // so stretched background smudges never linger while the real exterior shadow stays intact.
    val blurFadeOut: Float get() = fade(0f, 0.14f)
    val shellShadowFade: Float get() = 1f - fade(0.28f, 0.48f)
    val headingColorProgress: Float get() = fade(0.08f, 0.42f)
    val coverShadowAlpha: Float get() = fade(0.45f, 1.0f)
    val navigationProgress: Float get() = fade(0f, 0.32f)

    fun hasValidMiniShell(isDark: Boolean): Boolean =
        miniShell != null && !miniShellSize.isEmpty() && !dock.isEmpty && miniShellIsDark == isDark &&
            abs(miniShellSize.width - dock.width) <= 2f && abs(miniShellSize.height - dock.height) <= 2f

    private fun fade(start: Float, end: Float): Float = smoothStep((progress - start) / (end - start))

    fun beginDrag() {
        settling?.cancel()
        startProgress = progress
    }

    fun dragBy(delta: Float) {
        // Drive progress continuously with the finger so collapsing morphs directly into the dock.
        progress = (progress - delta / dock.top.coerceAtLeast(1f)).coerceIn(0f, 1f)
    }

    fun release(velocity: Float) {
        val directed = (startProgress - progress) * dock.top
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
            if (progress != target) {
                animate(
                    initialValue = progress,
                    targetValue = target,
                    initialVelocity = (-velocity / dock.top.coerceAtLeast(1f)).coerceIn(-4f, 4f),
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
    val colors = GlasmioTheme.colors
    Box(Modifier.fillMaxSize()) {
        // Draw the captured real MiniPlayer GlassSurface as a 9-patch bubble behind the clipped page
        // so its exact blur, tint, rim bevel, and exterior shadow expand as one single layer at 0 shader cost.
        if (expansion.showGlass) {
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer {
                        // All 9 clipped patches are strictly disjoint, so ModulateAlpha avoids a 1080x2400 offscreen layer.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        alpha = expansion.shellShadowFade
                    }
                    .drawBehind {
                        if (!expansion.hasValidMiniShell(colors.isDark)) return@drawBehind
                        val shell = expansion.miniShell ?: return@drawBehind
                        val t = expansion.progress
                        val bounds = windowBoundsFor(expansion.dock, size, t).translate(0f, expansion.top)
                        val corner = lerp(expansion.dock.height / 2f, radius, t)
                        drawNinePatchShell(
                            layer = shell,
                            srcSize = expansion.miniShellSize,
                            pad = expansion.miniShellPadding,
                            dstBounds = bounds,
                            dstCornerRadius = corner,
                            drawCenter = expansion.blurFadeOut < 0.999f,
                        )
                    },
            )
        }
        Box(
            Modifier.fillMaxSize().dragPlayer(expansion).graphicsLayer {
                translationY = expansion.top
                clip = expansion.progress < 1f || translationY > 0f
                shape = if (expansion.expanded) displayShape else PlayerWindow(expansion.dock, expansion.progress, radius)
            },
        ) {
            if (expansion.showGlass) {
                Box(
                    Modifier.matchParentSize().drawBehind {
                        val veilAlpha = if (expansion.hasValidMiniShell(colors.isDark)) expansion.blurFadeOut else 1f
                        if (veilAlpha <= 0f) return@drawBehind
                        val bounds = windowBoundsFor(expansion.dock, size, expansion.progress)
                        val rect = if (bounds.isEmpty) Rect(Offset.Zero, size) else bounds
                        drawRect(colors.elevatedBackground.copy(alpha = veilAlpha), rect.topLeft, rect.size)
                    },
                )
                Box(
                    Modifier.fillMaxWidth().height(MiniPlayerHeight)
                        .graphicsLayer {
                            translationX = expansion.dock.left
                            alpha = expansion.miniAlpha
                        }
                        .drawBehind {
                            val layer = expansion.miniContent ?: return@drawBehind
                            val origin = expansion.dock.topLeft
                            drawClippedMiniContent(
                                layer = layer,
                                coverHole = expansion.thumbnail.takeIf { !it.isEmpty }?.translate(-origin),
                                titleHole = expansion.titleDock.takeIf { expansion.titleReady && !it.isEmpty }?.translate(-origin),
                                artistHole = expansion.artistDock.takeIf { expansion.artistReady && !it.isEmpty }?.translate(-origin),
                            )
                        },
                )
            }
            Box(Modifier.fillMaxSize().onPlaced { expansion.content = it }, content = content)
        }
    }
}

private fun DrawScope.drawNinePatchShell(
    layer: GraphicsLayer,
    srcSize: Size,
    pad: Float,
    dstBounds: Rect,
    dstCornerRadius: Float,
    drawCenter: Boolean,
) {
    val srcW = srcSize.width
    val srcH = srcSize.height
    val srcCap = (minOf(srcW, srcH) / 2f).coerceAtLeast(1f)
    val dstCap = dstCornerRadius.coerceIn(1f, minOf(dstBounds.width, dstBounds.height) / 2f)
    val padDst = pad * (dstCap / srcCap)

    val srcX1 = pad + srcCap
    val srcX2 = (pad + srcW - srcCap).coerceAtLeast(srcX1)
    val midX0 = if (srcX2 - srcX1 > 2f) srcX1 else pad + srcW / 2f - 1f
    val midX1 = if (srcX2 - srcX1 > 2f) srcX2 else pad + srcW / 2f + 1f
    val dstX0 = dstBounds.left - padDst
    val dstX1 = dstBounds.left + dstCap
    val dstX2 = (dstBounds.right - dstCap).coerceAtLeast(dstX1)
    val dstX3 = dstBounds.right + padDst

    val srcY1 = pad + srcCap
    val srcY2 = (pad + srcH - srcCap).coerceAtLeast(srcY1)
    val midY0 = if (srcY2 - srcY1 > 2f) srcY1 else pad + srcH / 2f - 1f
    val midY1 = if (srcY2 - srcY1 > 2f) srcY2 else pad + srcH / 2f + 1f
    val dstY0 = dstBounds.top - padDst
    val dstY1 = dstBounds.top + dstCap
    val dstY2 = (dstBounds.bottom - dstCap).coerceAtLeast(dstY1)
    val dstY3 = dstBounds.bottom + padDst

    fun row(sT: Float, sB: Float, dT: Float, dB: Float, center: Boolean) {
        drawLayerPatch(layer, 0f, sT, srcX1, sB, dstX0, dT, dstX1, dB)
        if (center) drawLayerPatch(layer, midX0, sT, midX1, sB, dstX1, dT, dstX2, dB)
        drawLayerPatch(layer, srcX2, sT, srcW + pad * 2f, sB, dstX2, dT, dstX3, dB)
    }
    row(0f, srcY1, dstY0, dstY1, center = true)
    if (dstY2 - dstY1 > 0.25f) row(midY0, midY1, dstY1, dstY2, center = drawCenter)
    row(srcY2, srcH + pad * 2f, dstY2, dstY3, center = true)
}

private fun DrawScope.drawLayerPatch(
    layer: GraphicsLayer,
    srcL: Float,
    srcT: Float,
    srcR: Float,
    srcB: Float,
    dstL: Float,
    dstT: Float,
    dstR: Float,
    dstB: Float,
) {
    val srcW = srcR - srcL
    val srcH = srcB - srcT
    val dstW = dstR - dstL
    val dstH = dstB - dstT
    if (srcW <= 0.01f || srcH <= 0.01f || dstW <= 0.01f || dstH <= 0.01f) return
    val sx = dstW / srcW
    val sy = dstH / srcH
    clipRect(dstL, dstT, dstR, dstB) {
        translate(dstL - srcL * sx, dstT - srcT * sy) {
            scale(sx, sy, pivot = Offset.Zero) { drawLayer(layer) }
        }
    }
}

private fun DrawScope.drawClippedMiniContent(
    layer: GraphicsLayer,
    coverHole: Rect?,
    titleHole: Rect?,
    artistHole: Rect?,
) {
    fun DrawScope.punch(hole: Rect?, block: DrawScope.() -> Unit) =
        if (hole == null) block() else clipRect(hole.left, hole.top, hole.right, hole.bottom, ClipOp.Difference, block)
    punch(coverHole) { punch(titleHole) { punch(artistHole) { drawLayer(layer) } } }
}

@Composable
internal fun Modifier.dragPlayer(expansion: PlayerExpansion): Modifier = draggable(
    state = rememberDraggableState(expansion::dragBy),
    orientation = Orientation.Vertical,
    onDragStarted = { expansion.beginDrag() },
    onDragStopped = { expansion.release(it) },
)

internal data class CoverFrame(
    val center: Offset,
    val width: Float,
    val height: Float,
)

internal fun coverFrame(
    source: Rect,
    destination: Rect,
    progress: Float,
    arc: Boolean,
    zoom: Float = 1f,
    windowBounds: Rect? = null,
): CoverFrame {
    val t = progress.coerceIn(0f, 1f)
    val sizeT = if (arc) lerp(t, smoothStep(t), 0.85f) else t
    val yBias = if (arc) 0.25f else 0.50f
    val width = lerp(source.width, destination.width * zoom, sizeT)
    val height = lerp(source.height, destination.height * zoom, sizeT)
    // Keep horizontal center progress locked to size progress so cover.left and cover.right
    // interpolate monotonically between endpoints instead of swinging toward the left screen edge.
    var cx = lerp(source.center.x, destination.center.x, sizeT)
    var cy = quadraticBezier(source.center.y, lerp(source.center.y, destination.center.y, yBias), destination.center.y, t)
    if (windowBounds != null && !windowBounds.isEmpty) {
        val halfW = width / 2f
        val halfH = height / 2f
        if (windowBounds.width >= width) cx = cx.coerceIn(windowBounds.left + halfW, windowBounds.right - halfW)
        if (windowBounds.height >= height) cy = cy.coerceIn(windowBounds.top + halfH, windowBounds.bottom - halfH)
    }
    return CoverFrame(center = Offset(cx, cy), width = width, height = height)
}

internal fun windowBoundsFor(dock: Rect, screenSize: Size, progress: Float): Rect {
    if (dock.isEmpty || screenSize.isEmpty()) return Rect.Zero
    val t = progress.coerceIn(0f, 1f)
    return Rect(
        left = lerp(dock.left, 0f, t),
        top = 0f,
        right = lerp(dock.right, screenSize.width, t),
        bottom = lerp(dock.height, screenSize.height, t),
    )
}

private fun Modifier.trackDestination(
    expansion: PlayerExpansion,
    onBounds: (Rect) -> Unit,
): Modifier = onGloballyPositioned { coordinates ->
    val parent = expansion.content
    if (parent != null && parent.isAttached) {
        onBounds(Rect(parent.localPositionOf(coordinates, Offset.Zero), coordinates.size.toSize()))
    }
}

private fun GraphicsLayerScope.applyCoverTransform(
    expansion: PlayerExpansion,
    destination: Rect,
    arc: Boolean,
    zoom: Float,
): Float {
    val start = expansion.coverStart
    val t = if (start.isEmpty || destination.isEmpty) 1f else expansion.progress
    transformOrigin = TransformOrigin.Center
    if (t < 1f) {
        val parentSize = expansion.content?.takeIf { it.isAttached }?.size?.toSize() ?: Size.Zero
        val window = windowBoundsFor(expansion.dock, parentSize, t).takeIf { !it.isEmpty }
        val frame = coverFrame(start, destination, t, arc = arc, zoom = zoom, windowBounds = window)
        scaleX = (frame.width / destination.width).coerceAtLeast(0.001f)
        scaleY = (frame.height / destination.height).coerceAtLeast(0.001f)
        translationX = frame.center.x - destination.center.x
        translationY = frame.center.y - destination.center.y
    } else {
        scaleX = zoom
        scaleY = zoom
    }
    return t
}

@Composable
internal fun Modifier.coverTravel(
    expansion: PlayerExpansion,
    radius: Dp,
    arc: Boolean = false,
    zoom: () -> Float = { 1f },
): Modifier {
    var destination by remember { mutableStateOf(Rect.Zero) }
    return trackDestination(expansion) { destination = it }.graphicsLayer {
        val full = zoom()
        val t = applyCoverTransform(expansion, destination, arc, full)
        shape = RoundedCornerShape(lerp(5.dp.toPx(), radius.toPx() * full, t) / scaleX.coerceAtLeast(0.001f))
        clip = true
    }
}

@Composable
internal fun CoverShadowLayer(
    expansion: PlayerExpansion,
    radius: Dp,
    elevation: Dp,
    modifier: Modifier = Modifier,
    arc: Boolean = false,
    zoom: () -> Float = { 1f },
) {
    val fixedShape = remember(radius) { RoundedCornerShape(radius) }
    val fill = GlasmioTheme.colors.groupedBackground
    var destination by remember { mutableStateOf(Rect.Zero) }
    Box(
        modifier = modifier
            .trackDestination(expansion) { destination = it }
            .padding(2.dp)
            .graphicsLayer {
                val fade = expansion.coverShadowAlpha
                if (fade <= 0f) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val t = applyCoverTransform(expansion, destination, arc, zoom())
                if (t < 1f && destination.isEmpty) {
                    alpha = 0f
                    return@graphicsLayer
                }
                shape = fixedShape
                shadowElevation = elevation.toPx()
                alpha = fade
            }
            .background(fill, fixedShape),
    )
}

internal data class HeadingFrame(
    val startX: Float,
    val anchorY: Float,
    val scaleX: Float,
    val scaleY: Float,
    val clipWidth: Float? = null,
)

private fun headingAnchorX(rect: Rect, metrics: HeadingMetrics, rtl: Boolean): Float = when {
    rtl && metrics.isValid -> rect.left + metrics.lineLeft + metrics.lineWidth
    rtl -> rect.right
    metrics.isValid -> rect.left + metrics.lineLeft
    else -> rect.left
}

private fun headingAnchorY(rect: Rect, metrics: HeadingMetrics): Float =
    if (metrics.baseline > 0f) rect.top + metrics.baseline else rect.center.y

private fun headingScaleX(
    source: Rect,
    destination: Rect,
    progress: Float,
    fontScale: Float?,
    sourceMetrics: HeadingMetrics,
    destinationMetrics: HeadingMetrics,
): Pair<Float, Float> {
    val startScaleY = (fontScale ?: if (destination.height > 0f) source.height / destination.height else 1f)
        .coerceIn(0.5f, 1.25f)
    val startScaleX = if (
        sourceMetrics.isValid && destinationMetrics.isValid &&
        !sourceMetrics.ellipsized && !destinationMetrics.ellipsized
    ) {
        (sourceMetrics.lineWidth / destinationMetrics.lineWidth).coerceIn(startScaleY * 0.85f, startScaleY * 1.15f)
    } else {
        startScaleY
    }
    return lerp(startScaleX, 1f, progress) to lerp(startScaleY, 1f, progress)
}

private fun headingClipWidth(
    progress: Float,
    slotWidth: Float,
    contentWidth: Float,
    scaleX: Float,
): Float? {
    if (progress >= 1f || slotWidth <= 0f || contentWidth <= 0f) return null
    val release = smoothStep((progress - 0.24f) / 0.22f)
    val visualMax = lerp(slotWidth, maxOf(slotWidth, contentWidth), release)
    return visualMax.takeIf { contentWidth * scaleX > it + 0.5f }
}

internal fun headingFrame(
    source: Rect,
    destination: Rect,
    progress: Float,
    rtl: Boolean,
    besideCover: Boolean,
    isArtist: Boolean = false,
    fontScale: Float? = null,
    availableWidth: Float = source.width,
    sourceMetrics: HeadingMetrics = HeadingMetrics(),
    destinationMetrics: HeadingMetrics = HeadingMetrics(),
): HeadingFrame {
    val t = progress.coerceIn(0f, 1f)
    val startAnchorX = headingAnchorX(source, sourceMetrics, rtl)
    val endAnchorX = headingAnchorX(destination, destinationMetrics, rtl)
    val startAnchorY = headingAnchorY(source, sourceMetrics)
    val endAnchorY = headingAnchorY(destination, destinationMetrics)
    val xBias = if (besideCover) 0.48f else 0.0f
    val yBias = if (besideCover) 0.50f else if (isArtist) 0.65f else 0.64f
    val (scaleX, scaleY) = headingScaleX(source, destination, t, fontScale, sourceMetrics, destinationMetrics)
    val contentWidth = if (destinationMetrics.isValid) destinationMetrics.lineWidth else destination.width
    return HeadingFrame(
        startX = quadraticBezier(startAnchorX, lerp(startAnchorX, endAnchorX, xBias), endAnchorX, t),
        anchorY = quadraticBezier(startAnchorY, lerp(startAnchorY, endAnchorY, yBias), endAnchorY, t),
        scaleX = scaleX,
        scaleY = scaleY,
        clipWidth = headingClipWidth(t, maxOf(availableWidth, source.width), contentWidth, scaleX),
    )
}

@Composable
internal fun Modifier.headingTravel(
    expansion: PlayerExpansion,
    isArtist: Boolean,
    besideCover: Boolean,
    fontScale: Float? = null,
    destinationMetrics: () -> HeadingMetrics = { HeadingMetrics() },
): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var destination by remember { mutableStateOf(Rect.Zero) }
    DisposableEffect(expansion, isArtist) {
        onDispose {
            if (isArtist) expansion.artistReady = false else expansion.titleReady = false
        }
    }
    fun availableSlotWidth(source: Rect): Float {
        val dockRect = if (isArtist) expansion.artistDock else expansion.titleDock
        val slot = expansion.trackSlotBounds
        if (slot.isEmpty || dockRect.isEmpty) return source.width
        val span = if (rtl) dockRect.right - slot.left else slot.right - dockRect.left
        return maxOf(span, source.width)
    }
    return trackDestination(expansion) { bounds ->
        destination = bounds
        if (isArtist) expansion.artistReady = !bounds.isEmpty else expansion.titleReady = !bounds.isEmpty
    }
        .graphicsLayer {
            val t = expansion.progress
            if (t >= 1f) return@graphicsLayer
            val source = if (isArtist) expansion.artistStart else expansion.titleStart
            val end = destination
            when {
                !source.isEmpty && end.isEmpty -> alpha = 0f
                !source.isEmpty -> {
                    val sourceMetrics = if (isArtist) expansion.artistMetrics else expansion.titleMetrics
                    val endMetrics = destinationMetrics()
                    val frame = headingFrame(
                        source, end, t, rtl, besideCover, isArtist, fontScale,
                        availableSlotWidth(source), sourceMetrics, endMetrics,
                    )
                    val endAnchorX = headingAnchorX(end, endMetrics, rtl)
                    val endAnchorY = headingAnchorY(end, endMetrics)
                    val pivotX = if (end.width > 0f) ((endAnchorX - end.left) / end.width).coerceIn(0f, 1f) else if (rtl) 1f else 0f
                    val pivotY = if (end.height > 0f) ((endAnchorY - end.top) / end.height).coerceIn(0f, 1f) else 0.5f
                    transformOrigin = TransformOrigin(pivotX, pivotY)
                    scaleX = frame.scaleX
                    scaleY = frame.scaleY
                    translationX = frame.startX - endAnchorX
                    translationY = frame.anchorY - endAnchorY
                }
                else -> {
                    translationY = (1f - expansion.reveal) * 10.dp.toPx()
                    alpha = expansion.reveal
                }
            }
        }
        .drawWithContent {
            val source = if (isArtist) expansion.artistStart else expansion.titleStart
            val end = destination
            val endMetrics = destinationMetrics()
            val sourceMetrics = if (isArtist) expansion.artistMetrics else expansion.titleMetrics
            val slotWidth = if (!source.isEmpty) availableSlotWidth(source) else 0f
            val contentWidth = if (endMetrics.isValid) endMetrics.lineWidth else end.width
            // Avoid subscribing to expansion.progress in Draw phase for titles that already fit the mini slot.
            val mayClip = !source.isEmpty && !end.isEmpty && slotWidth > 0f && contentWidth > 0f &&
                (sourceMetrics.ellipsized || contentWidth > slotWidth + 0.5f)
            val clipWidth = if (mayClip) {
                val t = expansion.progress
                val (scaleX, _) = headingScaleX(source, end, t.coerceIn(0f, 1f), fontScale, sourceMetrics, endMetrics)
                headingClipWidth(t, slotWidth, contentWidth, scaleX)?.let { it / scaleX.coerceAtLeast(0.01f) }
            } else {
                null
            }
            if (clipWidth != null) {
                val left = if (rtl) (size.width - clipWidth).coerceAtLeast(0f) else 0f
                val right = if (rtl) size.width else clipWidth.coerceAtMost(size.width)
                clipRect(left = left, top = -size.height, right = right, bottom = size.height * 2f) {
                    this@drawWithContent.drawContent()
                }
            } else {
                drawContent()
            }
        }
}
