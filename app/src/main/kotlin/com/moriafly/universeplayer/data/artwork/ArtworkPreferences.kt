package com.moriafly.universeplayer.data.artwork

import android.content.SharedPreferences

internal const val AnimatedArtworkKey = "animated_artwork"
internal const val ArtworkLoopPauseKey = "artwork_loop_pause"
internal const val ArtworkSpeedKey = "artwork_speed_percent"
internal const val ArtworkNamesKey = "artwork_names"

private const val DefaultArtworkNames = "cover.mp4\nfolder.mp4\nalbum.mp4\nartwork.mp4\nanimated.mp4"
internal val artworkSpeeds = 50..200 step 25

internal data class ArtworkPreferences(
    val enabled: Boolean = false,
    val loopPause: Boolean = true,
    val speedPercent: Int = 100,
    val names: String = DefaultArtworkNames,
)

internal fun SharedPreferences.readArtworkPreferences() = ArtworkPreferences(
    enabled = getBoolean(AnimatedArtworkKey, false),
    loopPause = getBoolean(ArtworkLoopPauseKey, true),
    speedPercent = getInt(ArtworkSpeedKey, 100).takeIf { it in artworkSpeeds } ?: 100,
    names = getString(ArtworkNamesKey, null) ?: DefaultArtworkNames,
)

internal fun SharedPreferences.Editor.putArtworkPreferences(
    preferences: ArtworkPreferences,
): SharedPreferences.Editor = putBoolean(AnimatedArtworkKey, preferences.enabled)
    .putBoolean(ArtworkLoopPauseKey, preferences.loopPause)
    .putInt(ArtworkSpeedKey, preferences.speedPercent)
    .putString(ArtworkNamesKey, preferences.names)
