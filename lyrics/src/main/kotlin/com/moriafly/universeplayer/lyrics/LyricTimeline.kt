package com.moriafly.universeplayer.lyrics

class LyricTimeline(private val lines: List<LyricLine>) {
    private val timed = lines.indices.filter { lines[it].timeMillis >= 0 }

    // Only cues with explicit ends can outlive the next start. Record their returns
    // once, so seeks into gaps or nested cues need no backwards scan.
    private data class Resume(val start: Long, val index: Int, val end: Long)

    private val resumes = buildList {
        val pending = ArrayDeque<Int>()
        for ((slot, index) in timed.withIndex()) {
            val next = timed.getOrNull(slot + 1)?.let { lines[it].timeMillis } ?: Long.MAX_VALUE
            var current = index
            var end = lines[index].endMillis ?: next
            while (end < next && pending.isNotEmpty()) {
                val earlier = pending.removeLast()
                val earlierEnd = lines[earlier].endMillis ?: continue
                if (earlierEnd <= end) continue
                add(Resume(end, earlier, earlierEnd))
                current = earlier
                end = earlierEnd
            }
            if (end > next) pending.addLast(current)
        }
    }

    fun nextTime(index: Int): Long? {
        val active = timed.binarySearch(index)
        return if (active < 0) null else timed.getOrNull(active + 1)?.let { lines[it].timeMillis }
    }

    fun activeIndex(position: Long, delayMillis: Long = 0): Int {
        val elapsed = position - delayMillis
        val index = indexAt(elapsed) ?: return -1
        val end = lines[index].endMillis ?: return index
        if (elapsed < end) return index
        val result = resumes.binarySearchBy(elapsed) { it.start }
        val resumed = resumes.getOrNull(if (result >= 0) result else -result - 2) ?: return -1
        return if (elapsed < resumed.end) resumed.index else -1
    }

    fun anchorIndex(position: Long, delayMillis: Long = 0): Int =
        indexAt(position - delayMillis) ?: timed.firstOrNull() ?: -1

    private fun indexAt(elapsed: Long): Int? {
        if (elapsed < 0) return null
        // Find the first strictly later start, including when several cues start together.
        val insertion = timed.binarySearch { if (lines[it].timeMillis <= elapsed) -1 else 1 }
        return timed.getOrNull(-insertion - 2)
    }
}
