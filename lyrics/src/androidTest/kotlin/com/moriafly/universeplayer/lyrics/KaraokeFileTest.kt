package com.moriafly.universeplayer.lyrics

import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KaraokeFileTest {
    @Test fun extensionAloneCannotTurnArbitraryBytesIntoLyrics() {
        val extensions = """
        chart cho chopro chord chordpro chordtxt cpm crd emk ews kai kar kary kbp kfn kleproj kok mid midi
        onsong onsongarchive openlyrics opensong osj ospres osservice ossong ost osz oszl pk2 pkd pro pro4
        pro5 pro6 probundle proplaylist rmi rmid sbp sbpbackup sbs sbsong show sng songpro ultrastar wrd
        yargsong
        """.trimIndent().split(Regex("\\s+"))
        val file = File.createTempFile("music", ".tmp")
        try {
            file.writeBytes(byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7))
            for (suffix in extensions) {
                val name = "Test." + suffix.uppercase()
                assertNotNull(name, karaokeFileLimit(name))
                assertNull(name, decodeKaraokeFile(file, name))
            }
            assertNull(karaokeFileLimit("song.anything"))
        } finally {
            file.delete()
        }
    }
}
