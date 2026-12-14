package com.moriafly.universeplayer.data.lyrics

import java.io.File
import java.io.InputStream

/** A content URI may not be seekable. Never use a provider-supplied name on disk. */
internal fun withMusicProject(
    input: InputStream,
    scratch: File,
    limit: Long,
    checkActive: () -> Unit,
    read: (File) -> String?,
): String? {
    val file = File.createTempFile("song-import-", ".tmp", scratch)
    try {
        file.outputStream().use { output ->
            val buffer = ByteArray(32 * 1024)
            var remaining = limit
            while (true) {
                checkActive()
                val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining + 1).toInt())
                if (n < 0) break
                if (n == 0 || n > remaining) return null
                output.write(buffer, 0, n)
                remaining -= n
            }
        }
        checkActive()
        return read(file)
    } finally {
        file.delete()
    }
}
