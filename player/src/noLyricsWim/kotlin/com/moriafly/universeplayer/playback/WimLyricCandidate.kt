package com.moriafly.universeplayer.playback

import java.io.File

/** Do not load JNI or create private staging directories without the WIM option. */
@Suppress("UNUSED_PARAMETER")
fun readWimLyricCandidate(file: File, scratchDirectory: File): Pair<String, ByteArray>? = null
