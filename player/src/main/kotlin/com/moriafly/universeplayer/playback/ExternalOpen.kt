package com.moriafly.universeplayer.playback

/** What the Rust core decided a file handed over by another app is. */
enum class ExternalOpenKind {
    Audio,
    Playlist,
    Rejected,
}

data class ExternalOpenCandidate(
    val uri: String,
    val mimeType: String?,
    val name: String,
)

data class ExternalOpenDecision(
    val uri: String,
    val kind: ExternalOpenKind,
)

/**
 * Classifies files another app opened or shared with the player. The
 * decision itself lives in the Rust core; this only carries candidates
 * across the JNI boundary and reads the verdicts back, in arrival order
 * and without duplicates.
 */
fun classifyExternalOpen(candidates: List<ExternalOpenCandidate>): List<ExternalOpenDecision> {
    if (candidates.isEmpty()) return emptyList()
    val encoded = candidates.joinToString("\n") { candidate ->
        listOf(candidate.uri, candidate.mimeType.orEmpty(), candidate.name)
            .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
    }
    return NativePlayer.classifyExternalOpen(encoded).lineSequence()
        .mapNotNull { line ->
            val uri = line.substringAfter('\t', missingDelimiterValue = "")
            if (uri.isEmpty()) return@mapNotNull null
            val kind = when (line.firstOrNull()) {
                'A' -> ExternalOpenKind.Audio
                'P' -> ExternalOpenKind.Playlist
                else -> ExternalOpenKind.Rejected
            }
            ExternalOpenDecision(uri, kind)
        }
        .toList()
}
