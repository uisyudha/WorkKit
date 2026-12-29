package com.workkit.workbench.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        QuickAccessEntity::class,
        BrowserHistoryEntity::class,
        BookmarkEntity::class,
        DownloadEntity::class,
        MediaTaskEntity::class,
        LogEntryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class WorkBenchDatabase : RoomDatabase() {
    abstract fun quickAccessDao(): QuickAccessDao
    abstract fun browserHistoryDao(): BrowserHistoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun downloadDao(): DownloadDao
    abstract fun mediaTaskDao(): MediaTaskDao
    abstract fun logEntryDao(): LogEntryDao
}
