package com.example.english.data.database

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object AutoBackup {
    internal val lock = Mutex()
    suspend fun saveIfEnabled(database: AppDatabase, directory: File): File? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (database.settingsDao().getSettings().first()?.isAutoBackup != true) return@withLock null
            val file = File(directory, "auto_${System.currentTimeMillis()}.db")
            DatabaseBackup.export(database, file)
            val automatic = Regex("""auto_[0-9]+\.db""")
            directory.listFiles().orEmpty().filter { it.isFile && automatic.matches(it.name) }
                .sortedByDescending { it.name }.drop(3).forEach { it.delete() }
            file
        }
    }
}
