package com.moriafly.universeplayer.lyrics

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailLyricsTest {
    @Test fun mimeAndMboxDecodeNamedLyricAttachment() {
        val song = "[00:01.23]Moon mail fixture"
        val base64 = Base64.getEncoder().encodeToString(song.toByteArray())
        val message = """
            From: sender@example.invalid
            Subject: Review
            MIME-Version: 1.0
            Content-Type: multipart/mixed; boundary="inner"

            --inner
            Content-Type: text/plain; charset=utf-8

            Ordinary message goes here.
            --inner
            Content-Type: application/octet-stream
            Content-Disposition: attachment;
             filename*=UTF-8''Moon%20song.lrc
            Content-Transfer-Encoding: base64

            $base64
            --inner--
        """.trimIndent()
        assertEquals(song, decodeEmailLyrics(message.toByteArray(), "eml")?.trim())
        val header = "From sender@example.invalid Sun Dec 13 10:11:12 2026\n"
        val mbox = header + "Subject: Unrelated\n\nNothing to import.\n" + header + message
        assertEquals(song, decodeEmailLyrics(mbox.toByteArray(), "mbox")?.trim())
        assertNull(decodeEmailLyrics(message.substringBefore("--inner--").toByteArray(), "eml"))
        assertNull(decodeEmailLyrics(message.replace("Moon%20song.lrc", "notes.txt").toByteArray(), "eml"))
    }

    @Test fun importsVisibleMarkedBodiesNotArbitraryEmailText() {
        assertNull(decodeEmailLyrics("From: sender@example.invalid\nSubject: Meeting\n\nMeet at 10".toByteArray(), "eml"))
        val html = """
            Subject: Lyrics: Moon
            Content-Type: text/html; charset=UTF-8

            <div>First verse</div><div>Second verse &amp; chorus</div>
            <p hidden>Hidden lyric</p><div style='display : none !important'>Invisible</div>
            <script>Script comment</script><blockquote>Quoted reply</blockquote>
        """.trimIndent()
        val text = decodeEmailLyrics(html.toByteArray(), "eml")
        assertNotNull(text)
        assertTrue(text.orEmpty().contains("First verse\nSecond verse & chorus"))
        for (hidden in listOf("Hidden lyric", "Invisible", "Script comment", "Quoted reply"))
            assertFalse(text.orEmpty().contains(hidden))
        val qp = "Subject: Export\nContent-Type: text/plain; charset=UTF-8\nContent-Transfer-Encoding: quoted-printable\n\nLyrics: =E6=9C=88=\n=E4=BA=AE"
        assertEquals("月亮", decodeEmailLyrics(qp.toByteArray(), "eml"))
    }
}
