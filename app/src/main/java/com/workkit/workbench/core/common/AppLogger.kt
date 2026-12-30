package com.workkit.workbench.core.common

import com.workkit.workbench.core.database.LogEntryDao
import com.workkit.workbench.core.database.LogEntryEntity
import com.workkit.workbench.domain.model.LogLevel
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppLogger @Inject constructor(
    private val logEntryDao: LogEntryDao,
) {
    suspend fun log(
        module: String,
        eventType: String,
        message: String,
        level: LogLevel = LogLevel.INFO,
        errorDetail: String? = null,
    ) {
        logEntryDao.insert(
            LogEntryEntity(
                id = UUID.randomUUID().toString(),
                module = module,
                eventType = eventType,
                message = message,
                level = level.name,
                errorDetail = errorDetail,
                timestamp = System.currentTimeMillis(),
            )
        )
    }

    suspend fun clearAll() {
        logEntryDao.clearAll()
    }
}
