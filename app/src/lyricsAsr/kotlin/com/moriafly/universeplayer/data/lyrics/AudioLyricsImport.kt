package com.moriafly.universeplayer.data.lyrics

import android.content.Context
import android.net.Uri
import com.moriafly.universeplayer.R
import java.util.Locale

// Explicitly requested transcription, separate from importing existing tags or sidecars.
internal val audioRecognizer = LyricsRecognizer(R.string.lyrics_transcribe, ::recognizeAudio)
private val audioExtensions = setOf("mp3", "flac", "wav", "ogg", "opus", "aac", "ape", "wma", "aiff")
private val audioModelNames = OfflineLyricsLanguage.entries.associateBy(OfflineLyricsLanguage::archiveName)

private suspend fun recognizeAudio(context: Context, files: List<Uri>): String? {
    if (files.size !in 1..2) return null
    val names = files.associateWith { recognitionFileName(context, it)?.lowercase(Locale.ROOT) }
    val source = files.singleOrNull { names[it]?.substringAfterLast('.', "") in audioExtensions } ?: return null
    val model = files.singleOrNull { it != source }
    val preference = context.getSharedPreferences("offline_lyrics_model", Context.MODE_PRIVATE)
    val language = if (model != null) {
        val selected = names[model]?.let(audioModelNames::get)
            ?: throw RecognitionError(R.string.lyrics_audio_model_bad)
        if (!installOfflineLyricsModel(context, model, selected)) throw RecognitionError(R.string.lyrics_audio_model_bad)
        preference.edit().putString("language", selected.name).apply()
        selected
    } else {
        val previous = OfflineLyricsLanguage.entries.firstOrNull { it.name == preference.getString("language", null) }
        val default = if (Locale.getDefault().language == "zh") OfflineLyricsLanguage.CHINESE else OfflineLyricsLanguage.ENGLISH
        (listOfNotNull(previous, default) + OfflineLyricsLanguage.entries).distinct()
            .firstOrNull { hasOfflineLyricsModel(context, it) } ?: throw RecognitionError(R.string.lyrics_audio_model_needed)
    }
    val result = transcribeOfflineLyrics(context, source, language)
    return recognitionTimeline(result.lines, result.limited)
}
