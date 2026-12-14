package com.moriafly.universeplayer.data.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.core.net.toUri
import com.kyant.taglib.TagLib
import com.moriafly.universeplayer.data.library.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PLAYER_PALETTE_THUMBNAIL = 144

private data class ArtworkKey(val uri: String, val revision: Long, val pixels: Int)

private val cache = object : LruCache<ArtworkKey, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: ArtworkKey, value: Bitmap): Int = value.allocationByteCount
}

private val paletteCache = LruCache<ArtworkKey, ArtworkPalette>(128)

internal fun cachedArtworkPalette(song: Song): ArtworkPalette? =
    paletteCache.get(ArtworkKey(song.uri, song.artworkRevision, PLAYER_PALETTE_THUMBNAIL))

internal suspend fun loadArtworkPalette(context: Context, song: Song): ArtworkPalette? =
    cachedArtworkPalette(song) ?: loadArtwork(context, song, PLAYER_PALETTE_THUMBNAIL)?.let { artwork ->
        withContext(Dispatchers.Default) {
            val palette = extractArtworkPalette(artwork)
            if (palette != null) {
                paletteCache.put(ArtworkKey(song.uri, song.artworkRevision, PLAYER_PALETTE_THUMBNAIL), palette)
            }
            palette
        }
    }

internal fun cachedArtwork(song: Song?, pixels: Int): Bitmap? =
    song?.let { cache.get(ArtworkKey(it.uri, it.artworkRevision, pixels)) }

internal suspend fun loadArtwork(context: Context, song: Song, pixels: Int): Bitmap? =
    cachedArtwork(song, pixels) ?: withContext(Dispatchers.IO) {
        val uri = song.uri.toUri()
        val bytes = runCatching {
            MediaMetadataRetriever().use { metadata ->
                metadata.setDataSource(context, uri)
                metadata.embeddedPicture
            }
        }.getOrNull() ?: runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use {
                TagLib.getFrontCover(it.detachFd())?.data
            }
        }.getOrNull()
        if (bytes == null || bytes.size > 16 * 1024 * 1024) return@withContext null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) / sample > pixels * 2) sample *= 2
        options.inSampleSize = sample
        options.inJustDecodeBounds = false
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: return@withContext null
        // Sampling alone lands anywhere up to twice the requested size, quadrupling
        // upload and cache cost. Scale to the requested bound here on the IO thread.
        val longest = maxOf(decoded.width, decoded.height)
        val artwork = if (longest > pixels) {
            val scale = pixels.toFloat() / longest
            val scaled = Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== decoded) decoded.recycle()
            scaled
        } else {
            decoded
        }
        artwork.also {
            cache.put(ArtworkKey(song.uri, song.artworkRevision, pixels), it)
        }
    }
