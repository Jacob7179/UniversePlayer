package com.moriafly.universeplayer.ui.screen.player

import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.moriafly.universeplayer.data.artwork.ArtworkPreferences
import com.moriafly.universeplayer.data.artwork.findArtworkVideo
import com.moriafly.universeplayer.data.library.Song
import com.moriafly.universeplayer.ui.component.ArtworkVideoAccess
import com.moriafly.universeplayer.ui.component.LocalArtworkVideoAccess

private val LocalArtwork = compositionLocalOf<GraphicsLayer?> { null }
private val LocalArtworkSettings = compositionLocalOf<ArtworkPreferences?> { null }
private val LocalPlayingUri = compositionLocalOf<String?> { null }

// Keep one decoder and one TextureView mounted outside the navigation destinations.
// Each cover draws the same live layer, including during the expansion transition.
@Composable
internal fun ArtworkLayout(
    song: Song?,
    settings: ArtworkPreferences,
    modifier: Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    val access = remember { ArtworkVideoAccess() }
    if (settings.enabled) {
        val context = LocalContext.current
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { access.refresh(context) }
    }
    BoxWithConstraints(modifier) {
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val active = settings.enabled && lifecycle.isAtLeast(Lifecycle.State.STARTED)
        CompositionLocalProvider(
            LocalArtworkVideoAccess provides access,
        ) {
            val layer = if (song != null && active) artworkSource(song, settings) else null
            CompositionLocalProvider(
                LocalArtwork provides layer,
                LocalPlayingUri provides song?.uri,
                LocalArtworkSettings provides settings.takeIf { active },
            ) { content() }
        }
    }
}

@Composable
private fun artworkSource(
    song: Song,
    settings: ArtworkPreferences,
): GraphicsLayer? {
    val uri = rememberVideo(song, settings.names) ?: return null
    return key(uri, settings.loopPause, settings.speedPercent) {
        val layer = rememberGraphicsLayer()
        var available by remember { mutableStateOf(false) }
        AndroidView(
            factory = { context ->
                ArtworkView(context, uri, settings) { available = it }
            },
            modifier = Modifier.requiredSize(360.dp).drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
            },
            onRelease = { it.close() },
        )
        layer.takeIf { available }
    }
}

@Composable
private fun rememberVideo(
    song: Song,
    names: String,
): Uri? {
    val context = LocalContext.current
    // Reset the previous result immediately, even while the new query is suspended.
    val source = remember(song.uri) { song.uri.toUri() }
    val revision = if (DocumentsContract.isTreeUri(source)) 0 else LocalArtworkVideoAccess.current.revision
    return key(source, song.fileName, names, revision) {
        produceState<Uri?>(null) {
            value = findArtworkVideo(context, source, song.fileName, names)
        }.value
    }
}

@Composable
internal fun AlbumVideo(
    song: Song,
    modifier: Modifier,
) {
    val settings = LocalArtworkSettings.current ?: return
    if (song.uri == LocalPlayingUri.current) {
        AnimatedArtwork(modifier)
    } else {
        // Other albums have their own muted preview while the header is mounted.
        val uri = rememberVideo(song, settings.names) ?: return
        key(uri, settings.loopPause, settings.speedPercent) {
            AndroidView(
                factory = { ArtworkView(it, uri, settings) },
                modifier = modifier,
                onRelease = { it.close() },
            )
        }
    }
}

@Composable
internal fun AnimatedArtwork(modifier: Modifier) {
    val layer = LocalArtwork.current ?: return
    Canvas(modifier) {
        val source = layer.size
        if (source.width > 0 && source.height > 0) {
            scale(size.width / source.width, size.height / source.height, Offset.Zero) {
                drawLayer(layer)
            }
        }
    }
}
