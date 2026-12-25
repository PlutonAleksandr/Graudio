package com.audiobook.player.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookEntity::class,
        TrackEntity::class,
        ChapterEntity::class,
        ProgressEntity::class,
        BookmarkEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun bookDao(): BookDao

    abstract fun progressDao(): ProgressDao

    companion object {
        const val DEFAULT_DB_NAME = "audiobook_player.db"

        fun build(
            context: Context,
            name: String = DEFAULT_DB_NAME,
        ): AppDatabase = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            name,
        ).build()
    }
}
