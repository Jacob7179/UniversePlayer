package com.moriafly.universeplayer.data.lyrics

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.moriafly.universeplayer.data.library.MAX_LOCAL_TEXT_BYTES
import com.moriafly.universeplayer.lyrics.parseLyrics
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricArchivesTest {
    private val lrc = "[00:01:23]A\n[00:05.00]B"
    private val ttml = "<tt><body><div><p begin='2s' end='3s'>Hi</p></div></body></tt>"

    @Test fun pickerKeepsZipAndGzipSeparateFromOptionalApkImport() = runBlocking<Unit>(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        suspend fun pick(suffix: String, data: ByteArray): String? {
            val file = File.createTempFile("picked-", suffix, context.cacheDir)
            return try {
                file.writeBytes(data)
                readImportedLyrics(context, Uri.fromFile(file))
            } finally {
                file.delete()
            }
        }

        val bytes = lrc.encodeToByteArray()
        val archive = zip("assets/lyrics.lrc" to bytes)
        assertEquals(lrc, pick(".ZIP", archive))
        assertEquals(lrc, pick(".lrc.GZ", gzip(bytes)))
        // Even with extended archives enabled, a ZIP without a manifest isn't an APK.
        assertNull(pick(".apk", archive))
    }

    @Test fun zipPrefersTheSelectedTitleAndPreservesTiming() {
        val bytes = zip(
            "README.txt" to "instructions".encodeToByteArray(),
            "other.lrc" to "[00:02]Wrong".encodeToByteArray(),
            "folder/Song.LRC" to lrc.toByteArray(Charsets.UTF_16),
        )
        val source = requireNotNull(readLyricArchive(bytes, "song.ZIP"))
        assertEquals(lrc, source)
        assertEquals(listOf(1230L, 5000L), parseLyrics(source).map { it.timeMillis })
    }

    @Test fun zipReadsTtmlAndLyricTextButNotReadmesOrAmbiguousTracks() {
        val first = "one.ttml" to ttml.encodeToByteArray()
        val second = "two.lrc" to lrc.encodeToByteArray()
        val readme = "readme.txt" to "notes".encodeToByteArray()
        assertEquals(ttml, readLyricArchive(zip(first, readme), "album.zip"))
        assertEquals("hello", readLyricArchive(zip("lyrics.txt" to "hello".encodeToByteArray()), "album.zip"))
        assertNull(readLyricArchive(zip(readme), "album.zip"))
        assertNull(readLyricArchive(zip(first, second), "album.zip"))
        assertNull(readLyricArchive(zip(second, first), "album.zip"))
    }

    @Test fun gzipPreservesPlainAndTimedSources() {
        assertEquals(lrc, readLyricArchive(gzip(lrc.encodeToByteArray()), "song.gz"))
        assertEquals(ttml, readLyricArchive(gzip(ttml.encodeToByteArray()), "song.ttml.GZ"))
        assertEquals("歌词", readLyricArchive(gzip("\uFEFF歌词".encodeToByteArray()), "song.txt.gz"))
        assertNull(readLyricArchive(gzip("no timing".encodeToByteArray()), "song.lrc.gz"))
    }

    @Test fun unsafePathsAndNestedArchivesAreNotOpened() {
        for (path in listOf("../song.lrc", "/song.lrc", "a/../song.lrc", "C:/song.lrc", "a\\song.lrc")) {
            assertNull(readLyricArchive(zip(path to lrc.encodeToByteArray()), "song.zip"))
        }
        val nested = zip("song.lrc" to lrc.encodeToByteArray())
        assertNull(readLyricArchive(zip("song.zip" to nested), "song.zip"))
        assertNull(readLyricArchive(gzip(nested), "song.zip.gz"))
    }

    @Test fun malformedAndMismatchedContentIsRejected() {
        val data = gzip(lrc.encodeToByteArray())
        assertNull(readLyricArchive(data, "song.zip"))
        assertNull(readLyricArchive(data.copyOf(data.size - 4), "song.lrc.gz"))
        assertNull(readLyricArchive(zip("song.lrc" to "not timed".encodeToByteArray()), "song.zip"))
        assertNull(readLyricArchive(gzip(byteArrayOf(0, 65)), "song.txt.gz"))
        assertNull(readLyricArchive(gzip(byteArrayOf(0xff.toByte(), 65)), "song.txt.gz"))
    }

    @Test fun boundsCoverSkippedMembersAndUnknownSizes() {
        val valid = "song.lrc" to lrc.encodeToByteArray()
        val large = ByteArray(MAX_LOCAL_TEXT_BYTES + 1) { 65 }
        assertNull(readLyricArchive(gzip(large), "song.txt.gz"))
        assertNull(readLyricArchive(zip(valid, "ignored.bin" to large), "song.zip"))
        val extra = Array(4) { "extra$it.bin" to ByteArray(MAX_LOCAL_TEXT_BYTES) }
        assertNull(readLyricArchive(zip(*extra, valid), "song.zip"))
        val many = Array(128) { "$it.bin" to byteArrayOf() }
        assertNull(readLyricArchive(zip(*many, valid), "song.zip"))
        assertNull(readLyricArchive(large, "song.zip"))
    }

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, data) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { it.write(bytes) }
        return output.toByteArray()
    }
}
