package com.moriafly.universeplayer.ui.screen.player

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import android.view.TextureView
import com.moriafly.universeplayer.data.artwork.ArtworkPreferences

internal class ArtworkView(
    context: Context,
    private val uri: Uri,
    private val settings: ArtworkPreferences,
    private val onVisible: ((Boolean) -> Unit)? = null,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var session: Session? = null
    private var videoRatio = 0f
    private var showingVideo = false

    init {
        if (onVisible == null) alpha = 0f
        surfaceTextureListener = this
    }

    private fun showVideo(visible: Boolean) {
        if (showingVideo == visible) return
        showingVideo = visible
        if (onVisible != null) {
            onVisible.invoke(visible)
        } else {
            alpha = if (visible) 1f else 0f
        }
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        session = Session().also { it.open(Surface(texture)) }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = crop()

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        if (session != null && videoRatio > 0f) {
            showVideo(true)
        }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        close()
        return true
    }

    private fun crop() {
        if (videoRatio <= 0f || width == 0 || height == 0) return
        val ratio = videoRatio * height / width
        setTransform(Matrix().apply {
            setScale(maxOf(1f, ratio), maxOf(1f, 1f / ratio), width / 2f, height / 2f)
        })
    }

    fun close() {
        session?.release()
        session = null
        videoRatio = 0f
        showVideo(false)
    }

    // Opening a document can block. Keep every MediaPlayer operation, including release,
    // on the same looper and ignore callbacks from a surface that has since been replaced.
    private inner class Session {
        private val thread = HandlerThread("ArtworkVideo").apply { start() }
        private val handler = Handler(thread.looper)
        private var player: MediaPlayer? = null

        private fun updateView(block: () -> Unit) {
            post { if (session === this) block() }
        }

        fun open(surface: Surface) {
            handler.post {
                try {
                    val current = MediaPlayer()
                    player = current
                    current.setOnErrorListener { _, _, _ ->
                        updateView { close() }
                        true
                    }
                    current.setOnVideoSizeChangedListener { _, width, height ->
                        if (width > 0 && height > 0) {
                            updateView {
                                videoRatio = width.toFloat() / height
                                crop()
                            }
                        }
                    }
                    current.setOnPreparedListener { play(checkTracks = true) }
                    current.setOnInfoListener { _, what, _ ->
                        if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                            updateView { showVideo(true) }
                        }
                        false
                    }
                    current.setDataSource(context, uri)
                    current.setSurface(surface)
                    current.setVolume(0f, 0f)
                    current.isLooping = !settings.loopPause
                    if (settings.loopPause) {
                        current.setOnCompletionListener { handler.postDelayed({ play() }, 1_000L) }
                    }
                    current.prepareAsync()
                } catch (_: Exception) {
                    updateView { close() }
                } finally {
                    surface.release()
                }
            }
        }

        private fun play(checkTracks: Boolean = false) {
            val current = player ?: return
            try {
                if (checkTracks && current.trackInfo.none { it.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO }) {
                    updateView { close() }
                    return
                }
                current.start()
                if (settings.speedPercent != 100) {
                    current.playbackParams = current.playbackParams.setSpeed(settings.speedPercent / 100f)
                }
            } catch (_: RuntimeException) {
                updateView { close() }
            }
        }

        fun release() {
            handler.post {
                player?.release()
                player = null
                thread.quit()
            }
        }
    }
}
