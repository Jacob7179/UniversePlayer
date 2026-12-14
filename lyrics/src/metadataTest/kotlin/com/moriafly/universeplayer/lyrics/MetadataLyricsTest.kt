package com.moriafly.universeplayer.lyrics

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.concurrent.CancellationException
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MetadataLyricsTest {
    @Test fun casingAndLimitsAreIndependentOfProviderNames() {
        assertNull(metadataInputLimit("song.uexp"))
        assertNull(metadataInputLimit("song.rs.backup"))
        assertNull(metadataInputLimit("audio.mp3"))
        assertEquals(1_048_576, metadataInputLimit("song.Rs"))
        assertNull(ByteArray(8).inputStream().readBoundedMetadata(7))
        assertEquals(8, ByteArray(8).inputStream().readBoundedMetadata(8)?.size)
    }

    @Test fun explicitImportProtectsUnrelatedLiteralsAndIsCancellable() {
        val file = File.createTempFile("notes", ".tmp")
        try {
            file.writeText("val note = \"private\"\n// unrelated")
            assertNull(decodeMetadataLyrics(file, "verse.KT"))
            file.writeText("// Lyrics: 唱到天明\nval other = \"unrelated\"")
            assertEquals("唱到天明", decodeMetadataLyrics(file, "verse.KT"))
            assertNull(decodeMetadataLyrics(file, "other.dwg"))
            assertThrows(CancellationException::class.java) {
                decodeMetadataLyrics(file, "verse.kt") { throw CancellationException() }
            }
        } finally {
            file.delete()
        }
    }

    @Test fun onlyRecognizedOfflineResponsesAreEligible() {
        val body = """{"data":{"lyrics":"[00:01]Song","account":"private"}}""".toByteArray()
        assertEquals("[00:01]Song", readHttpLyricBody(body, "application/json"))
        assertNull(readHttpLyricBody("<html>unrelated</html>".toByteArray(), "application/xml"))
        assertNull(readHttpLyricBody("private note\n[00:02]Song".toByteArray(), "text/plain"))
        assertNull(readHttpLyricBody("[00:02]Song".toByteArray() + 0xff.toByte(), "text/plain"))
        assertNull(readHttpLyricBody("[00:02]Song".toByteArray(), "text/html"))
    }

    @Test fun rejectsTrailingGeoJsonAndCommentBasedGlTF() {
        val data = """{"type":"Feature","properties":{"lyrics":"song"}}"""
        assertEquals("song", decodeMetadataBytes(data.toByteArray(), "x.geojson"))
        assertNull(decodeMetadataBytes((data + "{}").toByteArray(), "x.geojson"))
        val model = """{/* comment */"asset":{"version":"2.0"},"extras":{"lyrics":"song"}}"""
        assertNull(decodeMetadataBytes(model.toByteArray(), "x.gltf"))
    }

    @Test fun onlyReferencedPremiereCaptionBlocksAreImported() {
        // A single run in a small, little-endian formatted text block.
        val bytes = ByteBuffer.allocate(86).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(8, 0x11223344)
            putInt(12, 12)
            for (table in listOf(24, 40, 64)) {
                putShort(table - 8, 6)
                putShort(table - 6, 8)
                putShort(table - 4, 4)
                putInt(table, 8)
            }
            putInt(28, 12)
            putInt(44, 4)
            putInt(48, 1)
            putInt(52, 12)
            putInt(68, 8)
            putInt(76, 5)
            position(80)
            put("Happy".toByteArray())
        }.array()
        val encoded = Base64.getEncoder().encodeToString(bytes)
        val document = """
            <PremiereData>
              <Sequence><TrackGroups><TrackGroup><Second ObjectRef="1"/></TrackGroup></TrackGroups></Sequence>
              <DataTrackGroup ObjectID="1"><TrackGroup><Tracks><Track ObjectRef="2"/></Tracks></TrackGroup></DataTrackGroup>
              <CaptionDataClipTrack ObjectID="2"><DataClipTrack><ClipTrack><ClipItems><TrackItems>
                <TrackItem ObjectRef="3"/>
              </TrackItems></ClipItems></ClipTrack></DataClipTrack></CaptionDataClipTrack>
              <CaptionDataClipTrackItem ObjectID="3"><DataClipTrackItem><ClipTrackItem><TrackItem>
                <Start>254016000000</Start><End>508032000000</End>
              </TrackItem></ClipTrackItem></DataClipTrackItem><BlockVector><BlockVectorItem ObjectRef="4"/></BlockVector></CaptionDataClipTrackItem>
              <Caption ObjectID="4"><FormattedTextData>$encoded</FormattedTextData></Caption>
            </PremiereData>
        """.trimIndent()
        val compressed = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write(document.toByteArray()) }
        }.toByteArray()
        val decoded = requireNotNull(decodeMetadataBytes(compressed, "clip.prproj"))
        val line = parseLyrics(decoded).single()
        assertEquals("Happy", line.text)
        assertEquals(1000L, line.timeMillis)
        assertEquals(2000L, line.endMillis)
        val orphan = document.replace("ObjectRef=\"4\"", "ObjectRef=\"99\"")
        assertNull(decodeMetadataBytes(orphan.toByteArray(), "clip.prproj"))
    }
}
