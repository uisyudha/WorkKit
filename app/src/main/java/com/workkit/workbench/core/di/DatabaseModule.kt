package com.workkit.workbench.core.di

import android.content.Context
import androidx.room.Room
import com.workkit.workbench.core.database.BookmarkDao
import com.workkit.workbench.core.database.BrowserHistoryDao
import com.workkit.workbench.core.database.DownloadDao
import com.workkit.workbench.core.database.LogEntryDao
import com.workkit.workbench.core.database.MediaTaskDao
import com.workkit.workbench.core.database.QuickAccessDao
import com.workkit.workbench.core.database.WorkBenchDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): WorkBenchDatabase =
        Room.databaseBuilder(
            context,
            WorkBenchDatabase::class.java,
            "workbench_native.db",
        ).build()

    @Provides
    fun provideQuickAccessDao(db: WorkBenchDatabase): QuickAccessDao = db.quickAccessDao()

    @Provides
    fun provideBrowserHistoryDao(db: WorkBenchDatabase): BrowserHistoryDao = db.browserHistoryDao()

    @Provides
    fun provideBookmarkDao(db: WorkBenchDatabase): BookmarkDao = db.bookmarkDao()

    @Provides
    fun provideDownloadDao(db: WorkBenchDatabase): DownloadDao = db.downloadDao()

    @Provides
    fun provideMediaTaskDao(db: WorkBenchDatabase): MediaTaskDao = db.mediaTaskDao()

    @Provides
    fun provideLogEntryDao(db: WorkBenchDatabase): LogEntryDao = db.logEntryDao()
}
