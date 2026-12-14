package com.moriafly.universeplayer.lyrics

import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ScoreFileTest {
    @Test fun extensionAloneCannotTurnArbitraryBytesIntoLyrics() {
        val extensions = """
        abc cap capx ds dspx dv gj gp gp3 gp4 gp5 gpif gtp hum ily kern krn ly mei mscx mscz msq mtp mus
        musedata musicxml musx mxl nep nn nwc nwctxt nwz ove ppsf ps_project s5p scw sk svip svip3 svp tlp
        tlpx tsmsln tssln tssprj ufdata ust ustx vcp vfp vog vpr vprx vsq vsqx
        """.trimIndent().split(Regex("\\s+"))
        val file = File.createTempFile("music", ".tmp")
        try {
            file.writeBytes(byteArrayOf(0, 1, 2, 3, 4, 5, 6, 7))
            for (suffix in extensions) {
                val name = "Test." + suffix.uppercase()
                assertNotNull(name, scoreFileLimit(name))
                assertNull(name, decodeScoreFile(file, name))
            }
            assertNull(scoreFileLimit("song.anything"))
        } finally {
            file.delete()
        }
    }
}
