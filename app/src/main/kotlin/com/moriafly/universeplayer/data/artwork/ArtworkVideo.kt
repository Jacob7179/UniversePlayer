package com.moriafly.universeplayer.data.artwork

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal suspend fun findArtworkVideo(
    context: Context,
    source: Uri,
    fileName: String,
    names: String,
): Uri? = withContext(Dispatchers.IO) {
    try {
        if (DocumentsContract.isTreeUri(source)) {
            context.treeArtworkVideo(source, fileName, names)
        } else {
            context.mediaArtworkVideo(source, names)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        // The provider or the read grant may have disappeared since the song was indexed.
        null
    }
}

private suspend fun Context.treeArtworkVideo(
    source: Uri,
    fileName: String,
    names: String,
): Uri? {
    val id = DocumentsContract.getDocumentId(source)
    // Only the external storage provider encodes the parent directory in its document IDs.
    val parent = if (source.authority == "com.android.externalstorage.documents") {
        id.substringBeforeLast('/', id.substringBefore(':') + ":")
    } else {
        val path = DocumentsContract.findDocumentPath(contentResolver, source)?.path ?: return null
        path.getOrNull(path.lastIndex - 1) ?: return null
    }
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(source, parent)
    val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
    val files = mutableMapOf<String, Uri>()
    var audio = fileName
    contentResolver.query(children, columns, null, null, null)?.use { cursor ->
        while (cursor.moveToNext()) {
            currentCoroutineContext().ensureActive()
            val child = cursor.getString(0) ?: continue
            val name = cursor.getString(1) ?: continue
            if (child == id) {
                audio = name
            } else if (name.endsWith(".mp4", true) && cursor.getString(2) != Document.MIME_TYPE_DIR) {
                files[name.lowercase()] = DocumentsContract.buildDocumentUriUsingTree(source, child)
            }
        }
    }
    return selectArtworkVideo(audio, names, files)
}

private suspend fun Context.mediaArtworkVideo(
    source: Uri,
    names: String,
): Uri? {
    val media = if (source.authority == MediaStore.AUTHORITY) source else MediaStore.getMediaUri(this, source) ?: return null
    val columns = arrayOf(MediaColumns.VOLUME_NAME, MediaColumns.RELATIVE_PATH, MediaColumns.DISPLAY_NAME)
    val (volume, folder, audio) = contentResolver.query(media, columns, null, null, null)?.use {
        if (!it.moveToFirst()) return null
        Triple(it.getString(0) ?: return null, it.getString(1) ?: return null, it.getString(2) ?: return null)
    } ?: return null
    val videos = MediaStore.Video.Media.getContentUri(volume)
    val files = mutableMapOf<String, Uri>()
    contentResolver.query(
        videos,
        arrayOf(MediaColumns._ID, MediaColumns.DISPLAY_NAME),
        "${MediaColumns.RELATIVE_PATH} = ?",
        arrayOf(folder),
        null,
    )?.use { cursor ->
        while (cursor.moveToNext()) {
            currentCoroutineContext().ensureActive()
            val name = cursor.getString(1) ?: continue
            if (name.endsWith(".mp4", true)) {
                files[name.lowercase()] = ContentUris.withAppendedId(videos, cursor.getLong(0))
            }
        }
    }
    return selectArtworkVideo(audio, names, files)
}

internal fun selectArtworkVideo(
    audio: String,
    names: String,
    files: Map<String, Uri>,
): Uri? {
    val source = audio.lowercase()
    val track = source.substringBeforeLast('.') + ".mp4"
    if (track != source && track in files) {
        return files[track]
    }
    for (line in names.lineSequence()) {
        val name = line.trim().lowercase()
        if (name.isEmpty()) continue
        val candidate = if (name.endsWith(".mp4")) name else "$name.mp4"
        if (candidate != source && candidate in files) {
            return files[candidate]
        }
    }
    return null
}
