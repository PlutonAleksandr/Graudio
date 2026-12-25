package com.audiobook.player.domain.logic

import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.Track

data class EmbeddedChapter(
    val title: String,
    val startMs: Long,
    val endMs: Long? = null,
)

class ChapterBuilder(
    private val idGenerator: (track: Track, chapterIndexInTrack: Int) -> String = { track, index ->
        "${track.id}_ch_$index"
    },
) {

    fun build(
        tracks: List<Track>,
        embeddedChaptersByTrackId: Map<String, List<EmbeddedChapter>> = emptyMap(),
    ): List<Chapter> {
        if (tracks.isEmpty()) return emptyList()

        val orderedTracks = tracks.sortedBy { it.sortOrder }
        val result = mutableListOf<Chapter>()
        var globalOrderIndex = 0

        for (track in orderedTracks) {
            val rawEmbedded = embeddedChaptersByTrackId[track.id].orEmpty()
            val trackChapters = buildChaptersForTrack(
                track = track,
                embedded = rawEmbedded,
                startingOrderIndex = globalOrderIndex,
            )
            result.addAll(trackChapters)
            globalOrderIndex += trackChapters.size
        }

        return result
    }

    private fun buildChaptersForTrack(
        track: Track,
        embedded: List<EmbeddedChapter>,
        startingOrderIndex: Int,
    ): List<Chapter> {
        val trackDuration = track.durationMs.coerceAtLeast(0L)
        if (embedded.isEmpty() || trackDuration <= 0L) {
            return listOf(singleTrackChapter(track, trackDuration, startingOrderIndex))
        }

        val candidates = embedded
            .mapNotNull { sanitizeCandidate(it, trackDuration) }
            .sortedBy { it.startMs }

        if (candidates.isEmpty()) {
            return listOf(singleTrackChapter(track, trackDuration, startingOrderIndex))
        }

        val chapters = mutableListOf<Chapter>()
        for (i in candidates.indices) {
            val candidate = candidates[i]
            val nextStart = if (i + 1 < candidates.size) candidates[i + 1].startMs else trackDuration
            val rawEnd = candidate.endMs?.let { minOf(it, trackDuration, nextStart) } ?: nextStart
            if (rawEnd <= candidate.startMs) continue

            val orderIndex = startingOrderIndex + chapters.size
            val localIndex = chapters.size
            chapters.add(
                Chapter(
                    id = idGenerator(track, localIndex),
                    bookId = track.bookId,
                    trackId = track.id,
                    volumeName = track.volumeName,
                    title = candidate.title.ifBlank { "Глава ${orderIndex + 1}" },
                    startMs = candidate.startMs,
                    endMs = rawEnd,
                    orderIndex = orderIndex,
                ),
            )
        }

        return if (chapters.isEmpty()) {
            listOf(singleTrackChapter(track, trackDuration, startingOrderIndex))
        } else {
            chapters
        }
    }

    private fun sanitizeCandidate(
        chapter: EmbeddedChapter,
        trackDuration: Long,
    ): SanitizedCandidate? {
        val start = chapter.startMs.coerceAtLeast(0L)
        if (start >= trackDuration) return null
        val explicitEnd = chapter.endMs?.coerceAtMost(trackDuration)
        if (explicitEnd != null && explicitEnd <= start) return null
        return SanitizedCandidate(
            title = chapter.title.trim(),
            startMs = start,
            endMs = explicitEnd,
        )
    }

    private fun singleTrackChapter(
        track: Track,
        trackDuration: Long,
        orderIndex: Int,
    ): Chapter = Chapter(
        id = idGenerator(track, 0),
        bookId = track.bookId,
        trackId = track.id,
        volumeName = track.volumeName,
        title = track.title.trim().ifBlank { "Глава ${orderIndex + 1}" },
        startMs = 0L,
        endMs = trackDuration,
        orderIndex = orderIndex,
    )

    private data class SanitizedCandidate(
        val title: String,
        val startMs: Long,
        val endMs: Long?,
    )
}
