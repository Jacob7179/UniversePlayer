package com.moriafly.universeplayer.lyrics

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoBitmapLyricsTest {
    @Test fun dvdCuesRequireCompleteBoundedPackets() {
        val payload = "00 24 00 06 90 90 00 00 00 1e 01 03 32 10 04 00 f0 05 00 00 01 00 00 01 06 00 04 00 05 ff 00 5a 00 1e 02 ff"
            .split(' ').map { it.toInt(16).toByte() }.toByteArray()
        val packet = ByteBuffer.allocate(21 + payload.size)
            .put(7).putLong(1234).putLong(0).putInt(payload.size).put(payload).array()
        val cue = decodeVideoBitmapLyricCues(packet).single()
        assertEquals(1234L, cue.startMillis)
        assertEquals(2258L, cue.endMillis)
        assertTrue(decodeVideoBitmapLyricCues(packet + byteArrayOf(1)).isEmpty())
        assertTrue(decodeVideoBitmapLyricCues(packet.copyOf(packet.size - 1)).isEmpty())
        packet[0] = 1
        assertTrue(decodeVideoBitmapLyricCues(packet).isEmpty())
    }
}
