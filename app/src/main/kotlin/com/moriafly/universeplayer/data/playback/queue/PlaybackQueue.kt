package com.moriafly.universeplayer.data.playback.queue

import androidx.annotation.StringRes
import com.moriafly.universeplayer.R
import com.moriafly.universeplayer.data.library.Song

internal enum class RepeatMode(@StringRes val label: Int) {
    OFF(R.string.repeat_off),
    ALL(R.string.repeat_all),
    ONE(R.string.repeat_one),
}

internal data class QueueEntry(val key: Long, val song: Song, val fromAutoplay: Boolean = false)

internal const val RestartOnPreviousThresholdMillis = 3_000L

internal sealed interface PreviousAction {
    val entry: QueueEntry

    data class Restart(override val entry: QueueEntry) : PreviousAction
    data class Select(val index: Int, override val entry: QueueEntry) : PreviousAction
}

internal data class PlaybackQueue(
    val entries: List<QueueEntry> = emptyList(),
    val index: Int = -1,
    val repeat: RepeatMode = RepeatMode.OFF,
    val shuffled: Boolean = false,
    val sleepUntil: Long? = null,
    val loopAll: Boolean = repeat == RepeatMode.ALL,
) {
    val current: QueueEntry? get() = entries.getOrNull(index)

    fun nextIndex(automatic: Boolean): Int? = when {
        current == null -> null
        automatic && repeat == RepeatMode.ONE -> index
        index + 1 < entries.size -> index + 1
        repeat == RepeatMode.ALL -> 0
        else -> null
    }

    fun previousAction(positionMillis: Long, restartOnPrevious: Boolean): PreviousAction? {
        val active = current ?: return null
        val previousIndex = index - 1
        return if (previousIndex < 0 || (restartOnPrevious && positionMillis > RestartOnPreviousThresholdMillis)) {
            PreviousAction.Restart(active)
        } else {
            PreviousAction.Select(previousIndex, entries[previousIndex])
        }
    }
}
