package com.audiobook.player.domain.model

enum class BookStatus {
    NEW,
    IN_PROGRESS,
    COMPLETED,
}

enum class BookFilter {
    ALL,
    IN_PROGRESS,
    NEW,
    COMPLETED,
    ;

    fun matches(status: BookStatus): Boolean = when (this) {
        ALL -> true
        IN_PROGRESS -> status == BookStatus.IN_PROGRESS
        NEW -> status == BookStatus.NEW
        COMPLETED -> status == BookStatus.COMPLETED
    }
}
