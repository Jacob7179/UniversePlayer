package com.moriafly.universeplayer.ui.screen.artist

import android.content.Context
import com.moriafly.universeplayer.ui.component.library.ProfileMedia
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.moriafly.universeplayer.data.library.Song
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal fun pictureNames(input: String) = input.split(',', ';', '\n')
    .map { it.trim().lowercase() }
    .filter { it.isNotEmpty() && it != "." && it != ".." && '/' !in it && '\\' !in it }
    .distinct()

@Composable
internal fun artistPicture(tracks: List<Song>, names: List<String>, pixels: Int): ProfileMedia? {
    if (names.isEmpty()) return null
    val context = LocalContext.current
    return key(tracks, names, pixels) {
        produceState<ProfileMedia?>(null) {
            value = withContext(Dispatchers.IO) {
                val lookup = PictureLookup(context, names)
                for (song in tracks) {
                    ensureActive()
                    runCatching { lookup.addTrack(song) }
                }
                val candidates = lookup.candidates
                for (name in names) {
                    for (uri in candidates[name].orEmpty()) {
                        ensureActive()
                        val bitmap = runCatching { context.decodePicture(uri, name, pixels) }.getOrNull()
                        if (bitmap != null) return@withContext ProfileMedia(bitmap, uri.takeIf { name.isVideo() })
                    }
                }
                null
            }
        }.value
    }
}

private class PictureLookup(private val context: Context, private val names: List<String>) {
    private val resolver = context.contentResolver
    private val paths by lazy { com.moriafly.universeplayer.data.library.SharedPlaylistPaths(context) }
    private val trees = resolver.persistedUriPermissions.mapNotNull {
        val uri = it.uri
        if (it.isReadPermission && uri.authority == "com.android.externalstorage.documents" &&
            DocumentsContract.isTreeUri(uri)
        ) uri else null
    }
    private val visited = mutableSetOf<String>()
    val candidates = mutableMapOf<String, MutableSet<Uri>>()

    private fun add(label: String, uri: Uri) {
        val name = label.lowercase()
        if (name in names) candidates.getOrPut(name) { linkedSetOf() }.add(uri)
    }

    fun addTrack(song: Song) {
        val uri = Uri.parse(song.uri)
        val artist = song.artist.trim()
        if (uri.authority == MediaStore.AUTHORITY) {
            val columns = arrayOf(MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
            resolver.query(uri, columns, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    search(cursor.getString(0), cursor.getString(1) ?: song.folder, artist)
                }
            }
        } else {
            paths.forUri(uri)?.parent()?.let { search(it.volume, it.path.toString(), artist) }
            if (DocumentsContract.isTreeUri(uri)) {
                val root = DocumentsContract.getTreeDocumentId(uri)
                val parent = DocumentsContract.getDocumentId(uri).substringBeforeLast('/', root)
                scanTree(uri, parent)
            }
            if (uri.scheme == "file") {
                val parent = File(uri.path ?: return).parentFile ?: return
                generateSequence(parent) { it.parentFile }.firstOrNull { it.name.equals(artist, true) }?.let(::scanFile)
                scanFile(parent)
            }
        }
    }

    private fun search(volume: String, folder: String, artist: String) {
        val parts = folder.trim('/').split('/')
        if (parts.any { it.isBlank() || it == ".." || it == "." }) return
        val index = parts.indexOfLast { it.equals(artist, true) }
        if (index >= 0) scan(volume, parts.take(index + 1).joinToString("/"))
        scan(volume, parts.joinToString("/"))
    }

    private fun scan(volume: String, folder: String) {
        if (!visited.add("$volume:$folder")) return
        val disk = if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "primary" else volume
        for (tree in trees) {
            val root = DocumentsContract.getTreeDocumentId(tree)
            if (!root.substringBefore(':').equals(disk, true)) continue
            val base = root.substringAfter(':').trimEnd('/')
            if (base.isEmpty() || folder == base || folder.startsWith("$base/")) {
                scanTree(tree, root.substringBefore(':') + ":" + folder)
            }
        }
        if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) {
            scanFile(File(android.os.Environment.getExternalStorageDirectory(), folder))
        }
        runCatching {
            val files = MediaStore.Files.getContentUri(volume)
            val columns = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns._ID)
            resolver.query(files, columns, "relative_path = ?", arrayOf("$folder/"), null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    add(cursor.getString(0).orEmpty(), android.content.ContentUris.withAppendedId(files, cursor.getLong(1)))
                }
            }
        }
    }

    private fun scanTree(tree: Uri, id: String) {
        if (!visited.add(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id).toString())) return
        runCatching {
            context.listChildren(tree, id) { name, child ->
                add(name, DocumentsContract.buildDocumentUriUsingTree(tree, child))
            }
        }
    }

    private fun scanFile(folder: File) {
        if (!visited.add(folder.path)) return
        runCatching { folder.listFiles()?.forEach { add(it.name, Uri.fromFile(it)) } }
    }
}

private fun Context.decodePicture(uri: Uri, name: String, pixels: Int): Bitmap? {
    if (name.isVideo()) {
        return MediaMetadataRetriever().use {
            it.setDataSource(this, uri)
            it.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, pixels, pixels)
        }
    }
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
        val longest = maxOf(info.size.width, info.size.height)
        decoder.setTargetSampleSize((longest / pixels).coerceAtLeast(1))
    }
}

private fun Context.listChildren(tree: Uri, id: String, visit: (String, String) -> Unit) {
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
    val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID)
    contentResolver.query(children, columns, null, null, null)?.use { cursor ->
        while (cursor.moveToNext()) visit(cursor.getString(0).orEmpty(), cursor.getString(1))
    }
}

private fun String.isVideo() = substringAfterLast('.') in listOf("mp4", "webm", "mkv", "mov", "m4v")
