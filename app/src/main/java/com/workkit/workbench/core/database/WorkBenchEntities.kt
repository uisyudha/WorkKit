package com.workkit.workbench.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quick_access")
data class QuickAccessEntity(
    @PrimaryKey val id: String,
    val label: String,
    val url: String,
    val brandKey: String,
    val sortOrder: Int = 0,
)

@Entity(tableName = "browser_history")
data class BrowserHistoryEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val domain: String,
    val visitedAt: Long,
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val createdAt: Long,
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val filename: String,
    val url: String,
    val source: String,
    val status: String,
    val progress: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val supportsRange: Boolean,
    val targetDir: String,
    val errorMessage: String?,
    val createdAt: Long,
)

@Entity(tableName = "media_tasks")
data class MediaTaskEntity(
    @PrimaryKey val id: String,
    val tool: String,
    val filename: String,
    val detailLabel: String,
    val progress: Int,
    val status: String,
    val errorMessage: String?,
    val createdAt: Long,
)

@Entity(tableName = "app_logs")
data class LogEntryEntity(
    @PrimaryKey val id: String,
    val module: String,
    val eventType: String,
    val message: String,
    val level: String,
    val errorDetail: String?,
    val timestamp: Long,
)
