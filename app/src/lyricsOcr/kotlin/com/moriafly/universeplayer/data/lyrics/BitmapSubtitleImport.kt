package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.AtomicFile
import com.googlecode.tesseract.android.TessBaseAPI
import com.moriafly.universeplayer.R
import com.moriafly.universeplayer.data.library.MAX_LOCAL_TEXT_BYTES
import com.moriafly.universeplayer.lyrics.LyricLine
import com.moriafly.universeplayer.lyrics.BitmapSubtitleCue
import com.moriafly.universeplayer.lyrics.bitmapSubtitleCues
import com.moriafly.universeplayer.lyrics.cdgSubtitleCues
import com.moriafly.universeplayer.lyrics.vobSubCues
import java.io.File
import java.security.MessageDigest
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val MAX_BITMAP_SUBTITLE_BYTES = 32 * 1024 * 1024

private const val MAX_MODEL_BYTES = 12 * 1024 * 1024

private fun readLocalBytes(context: Context, uri: Uri, maxBytes: Int = MAX_LOCAL_TEXT_BYTES): ByteArray? =
    context.contentResolver.openInputStream(uri)?.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            require(count in 1..(maxBytes - output.size()))
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }

// Apache-2.0 tessdata_fast 4.1.0; accept only these published local model files.
private val subtitleModels = mapOf(
    "eng" to "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2",
    "chi_sim" to "a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730",
    "chi_tra" to "529c5b5797d64b126065cd55f2bb4c7fd7b15790798091b1ff259941a829330b",
    "jpn" to "1f5de9236d2e85f5fdf4b3c500f2d4926f8d9449f28f5394472d9e8d83b91b4d",
    "kor" to "6b85e11d9bbf07863b97b3523b1b112844c43e713df8b66418a081fd1060b3b2",
)

private fun loadSubtitleModels(context: Context, models: List<Uri>): Pair<File, String> {
    require(models.size <= 2)
    val root = File(context.noBackupFilesDir, "subtitle-ocr")
    val data = File(root, "tessdata")
    val selected = models.map { uri ->
        val filename = recognitionFileName(context, uri).orEmpty()
        require(filename.endsWith(".traineddata"))
        val lang = filename.removeSuffix(".traineddata")
        val expected = subtitleModels[lang] ?: throw RecognitionError(R.string.lyrics_ocr_rejected)
        val bytes = requireNotNull(readLocalBytes(context, uri, MAX_MODEL_BYTES))
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            (it.toInt() and 0xff).toString(16).padStart(2, '0')
        }
        if (hash != expected) throw RecognitionError(R.string.lyrics_ocr_rejected)
        check(data.isDirectory || data.mkdirs())
        val target = AtomicFile(File(data, "$lang.traineddata"))
        val stream = target.startWrite()
        try {
            stream.write(bytes)
            target.finishWrite(stream)
        } catch (error: Exception) {
            target.failWrite(stream)
            throw error
        }
        lang
    }.distinct()
    val cached = if (selected.isNotEmpty()) selected else subtitleModels.keys
        .filter { File(data, "$it.traineddata").length() in 1L..MAX_MODEL_BYTES.toLong() }
        .sortedWith(compareByDescending<String> { File(data, "$it.traineddata").lastModified() }.thenBy { it })
        .take(2)
    if (cached.isEmpty()) throw RecognitionError(R.string.lyrics_ocr_model)
    return root to cached.joinToString("+")
}

/** Images never leave the device. Returned text is ordinary, editable TTML. */
internal suspend fun readBitmapSubtitleLyrics(
    context: Context,
    uri: Uri,
    partner: Uri?,
    extension: String,
    modelDocuments: List<Uri>,
): String? {
    val cues = when (extension) {
        "sup" -> bitmapSubtitleCues(readLocalBytes(context, uri, MAX_BITMAP_SUBTITLE_BYTES) ?: return null)
        "cdg" -> cdgSubtitleCues(readLocalBytes(context, uri, MAX_BITMAP_SUBTITLE_BYTES) ?: return null)
        "idx" -> {
            val paired = partner ?: return null
            val indexName = recognitionFileName(context, uri)?.substringBeforeLast('.') ?: return null
            val subName = recognitionFileName(context, paired) ?: return null
            if (!subName.endsWith(".sub", ignoreCase = true) ||
                !indexName.equals(subName.substringBeforeLast('.'), ignoreCase = true)
            ) return null
            val idx = readLocalBytes(context, uri)?.decodeToString(throwOnInvalidSequence = true)
                ?.removePrefix("\uFEFF") ?: return null
            val sub = readLocalBytes(context, paired, MAX_BITMAP_SUBTITLE_BYTES) ?: return null
            vobSubCues(idx, sub)
        }
        else -> return null
    }
    return recognizeTimedBitmapLyrics(context, cues, modelDocuments)
}

internal suspend fun recognizeTimedBitmapLyrics(
    context: Context,
    cues: List<BitmapSubtitleCue>,
    modelDocuments: List<Uri>,
): String? {
    if (cues.isEmpty()) return null
    val (root, languages) = loadSubtitleModels(context, modelDocuments)
    val engine = TessBaseAPI()
    try {
        check(engine.init(root.absolutePath, languages))
        engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
        val lines = mutableListOf<LyricLine>()
        var chars = 0
        for (cue in cues.sortedBy(BitmapSubtitleCue::startMillis)) {
            currentCoroutineContext().ensureActive()
            if (cue.startMillis < 0 || cue.width !in 1..4096 || cue.height !in 1..2160 ||
                cue.width.toLong() * cue.height != cue.pixels.size.toLong()
            ) continue
            val text = recognizeCue(engine, cue).lineSequence().map(String::trim)
                .filter(String::isNotBlank).joinToString("\n")
            if (text.isBlank()) continue
            if (text.length > MAX_LOCAL_TEXT_BYTES - chars) return null
            chars += text.length
            lines += LyricLine(cue.startMillis, text, endMillis = cue.endMillis)
        }
        return recognitionTimeline(lines)
    } finally {
        engine.recycle()
    }
}

private fun recognizeCue(engine: TessBaseAPI, cue: BitmapSubtitleCue): String {
    val bitmap = prepareCueBitmap(cue)
    try {
        engine.setImage(bitmap)
        return engine.getUTF8Text().orEmpty()
    } finally {
        engine.clear()
        bitmap.recycle()
    }
}

private fun prepareCueBitmap(cue: BitmapSubtitleCue): Bitmap {
    // Put light and dark subtitle artwork on a contrasting opaque background.
    var sum = 0L
    var weight = 0L
    for (pixel in cue.pixels) {
        val alpha = Color.alpha(pixel)
        if (alpha < 160) continue
        sum += (54L * Color.red(pixel) + 183L * Color.green(pixel) + 19L * Color.blue(pixel)) * alpha
        weight += alpha
    }
    val light = weight == 0L || sum > 128L * 256 * weight
    val base = if (light) 0 else 255
    val pad = 8
    val width = cue.width + pad * 2
    val height = cue.height + pad * 2
    val colors = IntArray(width * height) { if (light) Color.BLACK else Color.WHITE }
    for (y in 0 until cue.height) {
        for (x in 0 until cue.width) {
            val color = cue.pixels[y * cue.width + x]
            val a = Color.alpha(color)
            val gray = (54 * Color.red(color) + 183 * Color.green(color) + 19 * Color.blue(color)) / 256
            val value = (gray * a + base * (255 - a) + 127) / 255
            colors[(y + pad) * width + x + pad] = Color.rgb(value, value, value)
        }
    }
    val raw = Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888)
    val scale = minOf(3.0, 72.0 / height, 2048.0 / width)
    if (scale <= 1.05) return raw
    val enlarged = Bitmap.createScaledBitmap(raw, (width * scale).roundToInt(), (height * scale).roundToInt(), true)
    if (enlarged !== raw) raw.recycle()
    return enlarged
}

/** Document-like OCR loads its language models lazily, and never retains the caller's bitmap. */
internal suspend fun withLyricDocumentOcr(
    context: Context,
    modelDocuments: List<Uri>,
    read: suspend ((Bitmap) -> String) -> String?,
): String? {
    var engine: TessBaseAPI? = null
    try {
        return read { bitmap ->
            val reader = engine ?: run {
                val (root, languages) = loadSubtitleModels(context, modelDocuments)
                TessBaseAPI().also { created ->
                    engine = created
                    check(created.init(root.absolutePath, languages))
                    created.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                }
            }
            try {
                reader.setImage(bitmap)
                reader.getUTF8Text().orEmpty()
            } finally {
                reader.clear()
            }
        }
    } finally {
        engine?.recycle()
    }
}

/** Load OCR models only if the system PDF reader encounters a page without visible text. */
internal suspend fun readPdfDocumentLyrics(context: Context, file: File, modelDocuments: List<Uri>): String? =
    withLyricDocumentOcr(context, modelDocuments) { recognize -> readPdfLyrics(file, recognize = recognize) }
