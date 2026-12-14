package com.moriafly.universeplayer.lyrics

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

private val songbookFiles = setOf("onsong", "onsongarchive", "osj", "ospres", "osservice", "ossong", "sbp", "sbpbackup", "sbs", "songpro")
private val presentationFiles = setOf("pro4", "pro5", "pro6", "ews", "show", "sng")
private val chords = setOf("cho", "chopro", "chordpro", "chord", "pro", "chordtxt", "crd")

fun karaokeFileLimit(name: String): Long? = when (name.substringAfterLast('.', "").lowercase()) {
    "osz", "oszl", "kai", "yargsong" -> 512L * 1024 * 1024
    "mid", "midi", "kar", "rmi", "rmid" -> MAX_MIDI_LYRIC_FILE_BYTES.toLong()
    "pk2", "pkd" -> 16L * 1024 * 1024
    "kleproj", "emk", "kary", "kfn" -> 8L * 1024 * 1024
    "probundle", "proplaylist", in songbookFiles -> 32L * 1024 * 1024
    in presentationFiles -> 2L * 1024 * 1024
    "chart", "ultrastar", "wrd", "kok", "kbp", "ost", "openlyrics", "opensong", "sbsong", "cpm", in chords ->
        1_048_576L
    else -> null
}

/** Song projects are projected into editable text, LRC or TTML. No sequencer or external media required. */
fun decodeKaraokeFile(file: File, name: String): String? {
    val limit = karaokeFileLimit(name) ?: return null
    if (!file.isFile || file.length() !in 1..limit) return null
    return try {
        when (name.substringAfterLast('.').lowercase()) {
            "kai" -> readKaiKaraokeLyrics(file)
            "yargsong" -> file.inputStream().use {
                val members = readYargSongLyricMembers(it.channel)
                sequenceOf("notes.chart", "notes.mid").firstNotNullOfOrNull { path ->
                    members[path]?.let { data -> decodeKaraokeBytes(data, path) }
                }
            }
            "osz", "oszl" -> parseOsuOrOpenLpArchive(file, ::decodeSongSidecar)
            else -> decodeKaraokeBytes(file.readBytes(), name)
        }?.takeIf { it.encodeToByteArray().size <= 1_048_576 && canSaveLyrics(it) }
    } catch (_: IOException) {
        null
    }
}

internal fun decodeKaraokeBytes(bytes: ByteArray, name: String): String? {
    val limit = karaokeFileLimit(name) ?: return null
    if (bytes.size.toLong() !in 1..limit) return null
    return when (val extension = name.substringAfterLast('.').lowercase()) {
        "mid", "midi", "kar", "rmi", "rmid" -> decodeMidiLyricFile(bytes, extension)
        "osz", "oszl" -> parseOsuOrOpenLpArchive(bytes, ::decodeSongSidecar)
        "pk2", "pkd" -> decodePowerKaraokeLyrics(bytes, extension)
        "emk" -> decodeExtremeKaraokeLyrics(bytes)
        "kleproj" -> decodeKleProjectLyrics(bytes)
        "wrd" -> decodeWrdLyrics(bytes)
        "kary" -> decodeKaryLyrics(bytes)
        "kok" -> (songText(bytes) ?: songText(bytes, Charset.forName("windows-1252")))?.let(::decodeDelKokLyrics)
        "kfn" -> karaokeImportSource(readKaraFunLyrics(bytes))
            ?: songText(bytes)?.let { karaokeImportSource(readKaraFunSongIni(it)) }
        "kbp" -> songText(bytes)?.let { karaokeImportSource(readKaraokeBuilderLyrics(it)) }
        "chart", "ultrastar" -> {
            val text = songText(bytes) ?: return null
            val expected = if (extension == "chart") RhythmFormat.CHART else RhythmFormat.ULTRASTAR
            if (detectRhythmLyrics(text) != expected) return null
            karaokeImportSource(readRhythmLyrics(text, expected))
        }
        "ost", "openlyrics", "opensong", "sbsong" -> decodeWorshipSongLyrics(bytes, extension)
        "cpm" -> songText(bytes)?.let(::decodeChordProLyrics)
        in chords -> songText(bytes)?.let { decodeTextChordSheet(it, extension) }
        in songbookFiles -> decodeStagePresentationBLyrics(bytes, extension)
        in presentationFiles -> decodeStagePresentationLyrics(bytes, extension)
        "probundle", "proplaylist" -> decodeProPresenter7LyricSource(bytes, extension)
            ?: decodeStagePresentationLyrics(bytes, extension)
        else -> null
    }
}

private fun decodeSongSidecar(name: String, bytes: ByteArray): String? {
    val source = songText(bytes) ?: return null
    if (!name.equals("lyrics.txt", true) && lyricsFormat(source) == LyricsFormat.TEXT) return null
    return source.takeIf(::canSaveLyrics)
}

private fun songText(bytes: ByteArray, fallback: Charset = Charsets.UTF_8): String? {
    val bom = if (bytes.size < 2) 0 else ByteBuffer.wrap(bytes).short.toInt() and 0xffff
    val charset = if (bom == 0xfeff || bom == 0xfffe) Charsets.UTF_16 else fallback
    return try {
        charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF").takeUnless { '\u0000' in it }
    } catch (_: CharacterCodingException) {
        null
    }
}
