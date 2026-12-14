package com.moriafly.universeplayer.lyrics

import java.nio.ByteBuffer

private const val MaxBytes = 1024 * 1024
private const val MaxTime = 30L * 24 * 60 * 60 * 1000

/** DVD subpictures in a local MPEG program stream. Without a disc CLUT, retain their alpha shape in gray. */
internal fun decodeVideoBitmapLyricCues(records: ByteArray): List<BitmapSubtitleCue> {
    if (records.size !in 30..MaxBytes || records[0] != 7.toByte()) return emptyList()
    val input = ByteBuffer.wrap(records)
    val cues = ArrayList<BitmapSubtitleCue>()
    var pixelBudget = 8_000_000
    var count = 0
    while (input.hasRemaining()) {
        if (++count > 512 || input.remaining() < 21 || input.get() != 7.toByte()) return emptyList()
        val time = input.long
        val duration = input.long
        val size = input.int
        if (time !in 0..2 * MaxTime || duration !in 0..MaxTime || size !in 9..minOf(65535, input.remaining())) {
            return emptyList()
        }
        val packet = ByteArray(size).also { input.get(it) }
        val cue = readEmbeddedDvdSpu(packet, time, pixelBudget) ?: continue
        pixelBudget -= cue.pixels.size
        cues += cue
        if (pixelBudget <= 0 && input.hasRemaining()) return emptyList()
    }
    return cues
}
