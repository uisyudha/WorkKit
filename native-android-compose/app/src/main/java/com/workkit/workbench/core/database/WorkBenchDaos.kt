package com.workkit.workbench.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface QuickAccessDao {
    @Query("SELECT * FROM quick_access ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<QuickAccessEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<QuickAccessEntity>)

    @Query("DELETE FROM quick_access WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM quick_access")
    suspend fun count(): Int
}

@Dao
interface BrowserHistoryDao {
    @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<BrowserHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BrowserHistoryEntity)

    @Query("DELETE FROM browser_history")
    suspend fun clearAll()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DownloadEntity)

    @Query("UPDATE downloads SET status = :status, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, errorMessage: String? = null)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MediaTaskDao {
    @Query("SELECT * FROM media_tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MediaTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaTaskEntity)

    @Query("UPDATE media_tasks SET status = :status, progress = :progress, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateProgress(id: String, status: String, progress: Int, errorMessage: String? = null)
}

@Dao
interface LogEntryDao {
    @Query("SELECT * FROM app_logs ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 250): Flow<List<LogEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: LogEntryEntity)

    @Query("DELETE FROM app_logs")
    suspend fun clearAll()
}
