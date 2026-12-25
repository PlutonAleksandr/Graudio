package com.audiobook.player.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ProgressDao {

    @Query("SELECT * FROM playback_progress WHERE book_id = :bookId LIMIT 1")
    fun observeProgress(bookId: String): Flow<ProgressEntity?>

    @Query("SELECT * FROM playback_progress WHERE book_id = :bookId LIMIT 1")
    suspend fun getProgress(bookId: String): ProgressEntity?

    @Upsert
    suspend fun upsertProgress(progress: ProgressEntity)

    @Query(
        "UPDATE playback_progress SET is_completed = :completed, updated_at = :updatedAt WHERE book_id = :bookId",
    )
    suspend fun updateCompleted(bookId: String, completed: Boolean, updatedAt: Long): Int

    @Query(
        "UPDATE playback_progress " +
            "SET current_track_id = :firstTrackId, position_ms = 0, is_completed = 0, updated_at = :updatedAt " +
            "WHERE book_id = :bookId",
    )
    suspend fun resetProgress(bookId: String, firstTrackId: String, updatedAt: Long): Int

    @Query("SELECT * FROM bookmarks WHERE book_id = :bookId ORDER BY created_at DESC")
    fun observeBookmarks(bookId: String): Flow<List<BookmarkEntity>>

    @Upsert
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: String)
}
