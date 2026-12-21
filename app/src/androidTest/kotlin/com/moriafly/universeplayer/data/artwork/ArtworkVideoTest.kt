package com.moriafly.universeplayer.data.artwork

import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.UUID

class ArtworkVideoTest {
    @Test
    fun prefersTheSongThenConfiguredNamesInOrder() {
        val track = Uri.parse("content://test/track")
        val cover = Uri.parse("content://test/cover")
        val folder = Uri.parse("content://test/folder")
        val files = mapOf("01.song.mp4" to track, "cover.mp4" to cover, "folder.mp4" to folder)
        val names = " missing\r\n \n FoLDer \nCOVER.MP4"
        assertEquals(track, selectArtworkVideo("01.Song.FLAC", names, files))
        assertEquals(folder, selectArtworkVideo("Other.m4a", names, files))
        assertEquals(cover, selectArtworkVideo("Other.m4a", "COVER.MP4", files))
        assertNull(selectArtworkVideo("Other.m4a", "", files))
        assertNull(selectArtworkVideo("Cover.mp4", "cover", files))
    }

    @Test
    fun mediaStoreOnlyUsesVideosInTheSongsFolder() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val volume = MediaStore.VOLUME_EXTERNAL_PRIMARY
        val root = "Download/artwork-${UUID.randomUUID()}"
        val created = mutableListOf<Uri>()
        fun insert(folder: String, name: String, mime: String): Uri {
            val values = ContentValues().apply {
                put(MediaColumns.DISPLAY_NAME, name)
                put(MediaColumns.RELATIVE_PATH, "$root/$folder/")
                put(MediaColumns.MIME_TYPE, mime)
            }
            return checkNotNull(resolver.insert(MediaStore.Files.getContentUri(volume), values)).also { created.add(it) }
        }
        try {
            val audio = insert("album", "Song.flac", "audio/flac")
            insert("other", "Song.mp4", "video/mp4")
            assertNull(findArtworkVideo(context, audio, "Song.flac", "cover"))
            val cover = insert("album", "Cover.MP4", "video/mp4")
            val videos = MediaStore.Video.Media.getContentUri(volume)
            assertEquals(
                ContentUris.withAppendedId(videos, ContentUris.parseId(cover)),
                findArtworkVideo(context, audio, "Song.flac", "cover"),
            )
        } finally {
            created.forEach { resolver.delete(it, null, null) }
        }
    }
}
