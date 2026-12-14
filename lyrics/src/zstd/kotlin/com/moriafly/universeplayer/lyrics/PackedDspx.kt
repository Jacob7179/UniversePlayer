package com.moriafly.universeplayer.lyrics

import com.github.luben.zstd.ZstdInputStreamNoFinalizer
import java.io.ByteArrayInputStream

internal val packedDspxEnabled = true
internal fun expandDspx(bytes: ByteArray): ByteArray? =
    ZstdInputStreamNoFinalizer(ByteArrayInputStream(bytes)).use {
        it.setLongMax(23)
        readBoundedScore(it)
    }
