package com.audiobook.player.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    @Transaction
    @Query("SELECT * FROM books ORDER BY COALESCE(last_played_at, added_at) DESC, added_at DESC")
    fun observeBooksWithRelations(): Flow<List<BookWithRelations>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBook(bookId: String): Flow<BookEntity?>

    @Query("SELECT * FROM tracks WHERE book_id = :bookId ORDER BY sort_order ASC")
    fun observeTracks(bookId: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM chapters WHERE book_id = :bookId ORDER BY order_index ASC")
    fun observeChapters(bookId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBook(bookId: String): BookEntity?

    @Query("SELECT * FROM books WHERE root_uri = :rootUri LIMIT 1")
    suspend fun getBookByRootUri(rootUri: String): BookEntity?

    @Query("SELECT * FROM tracks WHERE book_id = :bookId ORDER BY sort_order ASC")
    suspend fun getTracks(bookId: String): List<TrackEntity>

    @Query("SELECT * FROM chapters WHERE book_id = :bookId ORDER BY order_index ASC")
    suspend fun getChapters(bookId: String): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBook(book: BookEntity)

    @Update
    suspend fun updateBook(book: BookEntity): Int

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTracks(tracks: List<TrackEntity>)

    @Query("DELETE FROM tracks WHERE book_id = :bookId")
    suspend fun deleteTracksByBookId(bookId: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE book_id = :bookId")
    suspend fun deleteChaptersByBookId(bookId: String)

    @Query("UPDATE books SET playback_speed = :speed WHERE id = :bookId")
    suspend fun updatePlaybackSpeed(bookId: String, speed: Float)

    @Query("UPDATE books SET last_played_at = :timestampMs WHERE id = :bookId")
    suspend fun updateLastPlayedAt(bookId: String, timestampMs: Long)

    @Query("UPDATE books SET cover_path = :coverPath WHERE id = :bookId")
    suspend fun updateCoverPath(bookId: String, coverPath: String?)
}
