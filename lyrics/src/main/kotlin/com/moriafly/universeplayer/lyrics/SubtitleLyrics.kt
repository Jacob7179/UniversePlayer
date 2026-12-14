package com.moriafly.universeplayer.lyrics

private val vttHeader = Regex("""^WEBVTT(?:[ \t].*)?$""")
private val srtTiming = Regex("""^(\d{2,6}:\d\d:\d\d[,.]\d{3})\s+-->\s+(\d{2,6}:\d\d:\d\d[,.]\d{3})(?:[ \t].*)?$""")
private val vttTiming = Regex("""^((?:\d{2,6}:)?\d\d:\d\d\.\d{3})\s+-->\s+((?:\d{2,6}:)?\d\d:\d\d\.\d{3})(?:[ \t].*)?$""")
private val assStamp = Regex("""\d{1,6}:\d\d:\d\d\.\d{2}""")
private val section = Regex("""^\[[^\]]+]$""")
private val subtitleMarkup = Regex(
    """</?(?:b|i|u|s|font|c|v|lang|ruby|rt)(?=[\s.>/])[^<>]*>|<(?:(?:\d{2,6}:)?\d\d:\d\d\.\d{3})>""",
    RegexOption.IGNORE_CASE,
)
private val breakTag = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val entity = Regex("""&(?:amp|lt|gt|quot|apos|nbsp|lrm|rlm|#\d{1,7}|#x[\da-fA-F]{1,6});""")
private val assOverride = Regex("""\{[^{}]*\}""")
private val drawingMode = Regex("""\\p(\d+)""")

internal fun detectSubtitleFormat(source: String): LyricsFormat? {
    val lines = source.lineSequence().dropWhile(String::isBlank).iterator()
    if (!lines.hasNext()) return null
    val first = lines.next().trim()
    if (vttHeader.matches(first)) {
        // A title beginning with “WEBVTT” alone must not swallow timed LRC.
        for (raw in lines) {
            val line = raw.trim()
            if (vttTiming.matches(line)) return LyricsFormat.WEBVTT
            if (lrcLineTimings(line).any { lrcTime(it.groupValues[1]) != null }) return null
        }
        return if (first == "WEBVTT") LyricsFormat.WEBVTT else null
    }
    if (srtTiming.matches(first)) return LyricsFormat.SRT
    if (first.all(Char::isDigit) && lines.hasNext() && srtTiming.matches(lines.next().trim())) {
        return LyricsFormat.SRT
    }
    if (first.equals("[Script Info]", true) || first.equals("[Events]", true) ||
        first.equals("[V4 Styles]", true) || first.equals("[V4+ Styles]", true)
    ) {
        // [Events] can occur in plain lyrics. Require an event declaration or row.
        var events = first.equals("[Events]", true)
        var ssa = first.equals("[V4 Styles]", true)
        for (raw in lines) {
            val line = raw.trim()
            if (section.matches(line)) {
                events = line.equals("[Events]", true)
                if (line.equals("[V4 Styles]", true)) ssa = true
            } else if (line.startsWith("ScriptType:", true)) {
                ssa = line.substringAfter(':').trim().equals("v4.00", true)
            } else if (events && (line.startsWith("Dialogue:", true) || line.startsWith("Format:", true))) {
                val declaration = line.substringAfter(':')
                if (declaration.count { it == ',' } < 2) continue
                val field = declaration.substringBefore(',').trim()
                return if (ssa || field.equals("Marked", true) || field.startsWith("Marked=", true)) {
                    LyricsFormat.SSA
                } else {
                    LyricsFormat.ASS
                }
            }
        }
    }
    return null
}

internal fun readSubtitles(source: String, format: LyricsFormat): List<LyricLine> = when (format) {
    LyricsFormat.SRT -> readCueBlocks(source, false)
    LyricsFormat.WEBVTT -> readCueBlocks(source, true)
    LyricsFormat.ASS, LyricsFormat.SSA -> readAss(source)
    else -> emptyList()
}.sortedBy(LyricLine::timeMillis)

private fun cueTime(value: String): Long? {
    val parts = value.replace(',', '.').split(':', '.')
    val fraction = parts.last().toLongOrNull() ?: return null
    val seconds = parts[parts.lastIndex - 1].toLongOrNull()?.takeIf { it in 0..59 } ?: return null
    val minutes = parts[parts.lastIndex - 2].toLongOrNull()?.takeIf { it in 0..59 } ?: return null
    val hours = if (parts.size == 4) parts.first().toLongOrNull() ?: return null else 0L
    return hours * 3_600_000 + minutes * 60_000 + seconds * 1000 + if (parts.last().length == 2) fraction * 10 else fraction
}

private fun readCueBlocks(source: String, webVtt: Boolean): List<LyricLine> = buildList {
    val timing = if (webVtt) vttTiming else srtTiming
    val block = mutableListOf<String>()
    fun flush() {
        if (block.isEmpty()) return
        val first = block.first().trim()
        val metadata = webVtt && (vttHeader.matches(first) || first == "NOTE" || first.startsWith("NOTE ") ||
            first.startsWith("NOTE\t") || first == "STYLE" || first == "REGION")
        if (!metadata) {
            val firstTiming = timing.matchEntire(first)
            val timingIndex = if (firstTiming == null) 1 else 0
            val match = firstTiming ?: block.getOrNull(1)?.trim()?.let(timing::matchEntire)
            if (match != null) {
                val start = cueTime(match.groupValues[1])
                val end = cueTime(match.groupValues[2])
                if (start != null && end != null && end > start) {
                    val payload = block.drop(timingIndex + 1).joinToString("\n")
                    val text = cleanCueText(payload)
                    if (text.isNotBlank()) add(LyricLine(start, text, endMillis = end))
                }
            }
        }
        block.clear()
    }
    for (line in source.lineSequence()) {
        if (line.isBlank()) flush() else block += line
    }
    flush()
}

private fun cleanCueText(source: String): String {
    // Strip pronunciation annotations in one pass, retaining the base ruby text.
    val payload = breakTag.replace(source, "\n")
    val text = buildString {
        var start = 0
        var annotation = false
        for (tag in subtitleMarkup.findAll(payload)) {
            if (!annotation) append(payload, start, tag.range.first)
            if (tag.value.equals("<rt>", true)) annotation = true
            if (tag.value.equals("</rt>", true)) annotation = false
            start = tag.range.last + 1
        }
        if (!annotation) append(payload, start, payload.length)
    }
    return entity.replace(text) { match ->
        val name = match.value.substring(1, match.value.lastIndex)
        when (name) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> "\u00a0"
            "lrm" -> "\u200e"
            "rlm" -> "\u200f"
            else -> {
                val code = if (name.startsWith("#x")) name.drop(2).toIntOrNull(16) else name.drop(1).toIntOrNull()
                if (code != null && code in 1..0x10ffff && code !in 0xd800..0xdfff) {
                    String(Character.toChars(code))
                } else match.value
            }
        }
    }.trim()
}

private fun readAss(source: String): List<LyricLine> = buildList {
    // ASS Layer and SSA Marked occupy the same column in the default schema.
    var inEvents = false
    var fieldCount = 10
    var startIndex = 1
    var endIndex = 2
    for (raw in source.lineSequence()) {
        val line = raw.trim()
        if (section.matches(line)) {
            inEvents = line.equals("[Events]", true)
            fieldCount = 10
            startIndex = 1
            endIndex = 2
        } else if (inEvents && line.startsWith("Format:", true)) {
            // Resolve the column positions once per Format, not per Dialogue.
            val fields = line.substringAfter(':').split(',').map(String::trim)
            fieldCount = if (fields.last().equals("Text", true)) fields.size else 0
            startIndex = fields.indexOfFirst { it.equals("Start", true) }
            endIndex = fields.indexOfFirst { it.equals("End", true) }
        } else if (inEvents && line.startsWith("Dialogue:", true)) {
            if (fieldCount == 0 || startIndex < 0 || endIndex < 0) continue
            // The final Text field may itself contain commas.
            val values = line.substringAfter(':').split(',', limit = fieldCount)
            if (values.size != fieldCount) continue
            val start = values[startIndex].trim().takeIf(assStamp::matches)?.let(::cueTime) ?: continue
            val end = values[endIndex].trim().takeIf(assStamp::matches)?.let(::cueTime) ?: continue
            if (end <= start) continue
            val text = cleanAssText(values.last())
            if (text.isNotBlank()) add(LyricLine(start, text, endMillis = end))
        }
    }
}

private fun cleanAssText(payload: String): String = buildString {
    var cursor = 0
    var drawing = false
    for (match in assOverride.findAll(payload)) {
        if (!drawing) append(payload, cursor, match.range.first)
        drawingMode.findAll(match.value).lastOrNull()?.let { drawing = it.groupValues[1].any { digit -> digit != '0' } }
        cursor = match.range.last + 1
    }
    if (!drawing) append(payload, cursor, payload.length)
}.replace("\\N", "\n").replace("\\n", "\n").replace("\\h", "\u00a0").trim()
