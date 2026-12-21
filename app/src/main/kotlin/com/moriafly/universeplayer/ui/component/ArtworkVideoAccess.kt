package com.moriafly.universeplayer.ui.component

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal val LocalArtworkVideoAccess = compositionLocalOf<ArtworkVideoAccess> {
    error("ArtworkVideoAccess is not provided")
}

internal class ArtworkVideoAccess {
    enum class Grant { NONE, SELECTED, ALL }

    var grant by mutableStateOf(Grant.NONE)
        private set
    var revision by mutableIntStateOf(0)
        private set

    fun refresh(context: Context) {
        fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

        val current = when {
            Build.VERSION.SDK_INT >= 33 && granted(Manifest.permission.READ_MEDIA_VIDEO) -> Grant.ALL
            Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Grant.SELECTED
            Build.VERSION.SDK_INT < 33 && granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> Grant.ALL
            else -> Grant.NONE
        }
        // The selected video set can change without changing the permission flags.
        if (current != grant || current == Grant.SELECTED) {
            grant = current
            revision++
        }
    }
}
