package com.moriafly.universeplayer.lyrics

import org.junit.Test

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun archive(vararg entries: Pair<String, String>): ByteArray {
    val result = ByteArrayOutputStream()
    ZipOutputStream(result).use { zip ->
        for ((name, text) in entries) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray())
            zip.closeEntry()
        }
    }
    return result.toByteArray()
}
class LyricServiceArchiveTest {
    @Test fun importsOnlyLyricsFromBeatmapAndServiceArchives() {
        val sidecar = "[00:01.00]One line"
        val osu = archive(
            "Readme.txt" to "ignore",
            "chart.osu" to "osu file format v14\n[Metadata]\nTitle:Not lyrics\n[Events]\nSprite,Foreground,Centre,a.png,320,240",
            "../bad.lrc" to "[00:00.00]Bad",
            "nested.zip" to "unused",
            "song/song.lrc" to sidecar
        )
        check(decodeKaraokeBytes(osu, "music.osz") == sidecar)
        check(decodeKaraokeBytes(archive("chart.osu" to "Metadata"), "music.osz") == null)
        val openlpJson = """[
            {"openlp_core":{"lite-service":true}},
            {"serviceitem":{"header":{"plugin":"bibles"},"data":[{"raw_slide":"Skip me"}]}},
            {"serviceitem":{"header":{"plugin":"songs"},"data":[{"raw_slide":"{b}[Am]One{/b}{br}Two"}, {"raw_slide":"Three"} ]}},
            {"serviceitem":{"header":{"name":"songs"},"data":[{"raw_slide":"Four"}]}}
        ]"""
        val openlp = archive("service_data.osj" to openlpJson, "lyrics.txt" to "not this")
        val plain = "One\nTwo\n\nThree\n\nFour"
        check(decodeKaraokeBytes(openlp, "music.oszl") == plain)
        check(decodeKaraokeBytes(archive("legacy.osj" to openlpJson), "music.osz") == plain)
        check(decodeKaraokeBytes(archive("live.osj" to ("[".repeat(80)+"]".repeat(80))), "music.osz") == null)
        check(decodeKaraokeBytes(archive("nested.osz" to "no recursion"), "music.osz") == null)
        val handle = File.createTempFile("test-service", ".oszl")
        try {
            handle.writeBytes(openlp)
            check(decodeKaraokeFile(handle, handle.name) == plain)
            handle.writeBytes(osu)
            check(decodeKaraokeFile(handle, handle.name) == sidecar)
        } finally {
            handle.delete()
        }
    }
}
