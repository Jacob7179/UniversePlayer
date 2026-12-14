package com.moriafly.universeplayer.ui.main

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test

class ExternalAudioIntentsTest {
    @Test
    fun readsTheViewedAudioFile() {
        val uri = Uri.parse("content://media/external/audio/media/42")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        assertEquals(listOf(uri), externalAudioUris(intent))
    }

    @Test
    fun readsASharedAudioFile() {
        val uri = Uri.parse("content://com.example.provider/track.flac")
        val intent = Intent(Intent.ACTION_SEND)
            .setType("audio/flac")
            .putExtra(Intent.EXTRA_STREAM, uri)
        assertEquals(listOf(uri), externalAudioUris(intent))
    }

    @Test
    fun readsSharedAudioFilesInOrderWithoutDuplicates() {
        val first = Uri.parse("content://com.example.provider/one.mp3")
        val second = Uri.parse("file:///storage/emulated/0/Music/two.ogg")
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType("audio/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(first, second, first))
        assertEquals(listOf(first, second), externalAudioUris(intent))
    }

    @Test
    fun fallsBackToClipDataWhenNoStreamExtraIsPresent() {
        val uri = Uri.parse("content://com.example.provider/clipped.mp3")
        val intent = Intent(Intent.ACTION_SEND).setType("audio/mpeg")
        intent.clipData = ClipData.newRawUri("track", uri)
        assertEquals(listOf(uri), externalAudioUris(intent))
    }

    @Test
    fun ignoresNonUriStreamsAndFallsBackToClipData() {
        val uri = Uri.parse("content://com.example.provider/track.mp3")
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(Intent()))
        intent.clipData = ClipData.newRawUri("track", uri)
        assertEquals(listOf(uri), externalAudioUris(intent))
    }

    @Test
    fun ignoresLauncherAndRemoteIntents() {
        assertEquals(emptyList<Uri>(), externalAudioUris(null))
        assertEquals(emptyList<Uri>(), externalAudioUris(Intent(Intent.ACTION_MAIN)))
        val remote = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/track.mp3"))
        assertEquals(emptyList<Uri>(), externalAudioUris(remote))
    }
}
