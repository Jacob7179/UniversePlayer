package com.moriafly.universeplayer.data.lyrics

import com.moriafly.universeplayer.data.library.MAX_LOCAL_TEXT_BYTES
import com.moriafly.universeplayer.lyrics.LyricLine

// Produce the editor's native TTML rather than treating raw SRT timecodes as ordinary text.
internal fun recognitionTimeline(lines: List<LyricLine>, limited: Boolean = false): String? {
    if (lines.isEmpty()) return null
    return buildString {
        append("<tt xmlns=\"http://www.w3.org/ns/ttml\">")
        if (limited) append("<!-- Partial offline transcription: duration limit reached -->")
        append("<body><div>")
        for (line in lines) {
            if (line.timeMillis < 0 || line.text.isBlank()) return null
            append("<p begin=\"").append(line.timeMillis).append("ms\"")
            line.endMillis?.takeIf { it > line.timeMillis }?.let { append(" end=\"").append(it).append("ms\"") }
            append('>')
            for (ch in line.text) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '\n' -> append("<br/>")
                    '\t' -> append(' ')
                    else -> if (ch >= ' ' && ch < '\uFFFE') append(ch)
                }
                if (length > MAX_LOCAL_TEXT_BYTES) return null
            }
            append("</p>")
        }
        append("</div></body></tt>")
    }.takeIf(::lyricSourceFits)
}
