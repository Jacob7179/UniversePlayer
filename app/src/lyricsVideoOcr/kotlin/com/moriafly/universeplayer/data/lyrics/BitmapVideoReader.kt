package com.moriafly.universeplayer.data.lyrics

import com.moriafly.universeplayer.playback.readVideoLyricRecords
import java.io.File

internal val bitmapVideoReader: ((File) -> ByteArray?)? = ::readVideoLyricRecords
