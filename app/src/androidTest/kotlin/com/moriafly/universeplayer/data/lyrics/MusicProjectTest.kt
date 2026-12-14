package com.moriafly.universeplayer.data.lyrics

import java.nio.file.Files
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicProjectTest {
    @Test fun boundedSnapshotIsAlwaysRemoved() {
        val scratch = Files.createTempDirectory("music-import").toFile()
        try {
            val input = "line".encodeToByteArray()
            assertEquals("line", withMusicProject(input.inputStream(), scratch, 4, {}) { it.readText() })
            assertNull(withMusicProject(input.inputStream(), scratch, 3, {}) { error("over limit") })
            val error = runCatching {
                withMusicProject(input.inputStream(), scratch, 4, { throw CancellationException() }) { null }
            }.exceptionOrNull()
            assertTrue(error is CancellationException)
            assertTrue(scratch.listFiles()!!.isEmpty())
        } finally {
            scratch.delete()
        }
    }
}
