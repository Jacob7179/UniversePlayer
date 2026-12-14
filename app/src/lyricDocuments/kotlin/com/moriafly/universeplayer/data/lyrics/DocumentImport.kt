package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import com.moriafly.universeplayer.lyrics.canSaveLyrics
import com.moriafly.universeplayer.lyrics.documentLyricLimit
import com.moriafly.universeplayer.lyrics.readDocumentLyricFile
import java.io.File
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val databases = setOf("db", "sqlite", "sqlite3")
private val wrappers = setOf("archive", "backup", "project", "bin")

private fun documentLimit(name: String) =
    if (name.substringAfterLast('.', "").lowercase() in databases) MaxDbBytes else documentLyricLimit(name)

internal fun supportsDocumentLyrics(name: String): Boolean = documentLimit(name) != null

/** The picker may supply a non-seekable stream. Only pass an isolated, bounded snapshot to readers. */
internal suspend fun readDocumentLyrics(context: Context, uri: Uri, name: String): String? {
    val limit = documentLimit(name) ?: return null
    val coroutine = currentCoroutineContext()
    val file = File.createTempFile("lyrics-import-", ".data", context.cacheDir)
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output ->
                val chunk = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    coroutine.ensureActive()
                    val count = input.read(chunk)
                    if (count < 0) break
                    total += count
                    if (count == 0 || total > limit) return null
                    output.write(chunk, 0, count)
                }
            }
        } ?: return null
        coroutine.ensureActive()
        val suffix = name.substringAfterLast('.').lowercase()
        if (suffix in databases || suffix in wrappers && hasSqliteHeader(file)) {
            return readSqliteLyrics(file)?.takeIf { lyricSourceFits(it) && canSaveLyrics(it) }
        }
        return readDocumentLyricFile(file, name) { coroutine.ensureActive() }
    } catch (_: IOException) {
        return null
    } finally {
        file.delete()
    }
}
