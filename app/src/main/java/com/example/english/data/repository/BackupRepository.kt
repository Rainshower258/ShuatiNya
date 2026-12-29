package com.example.english.data.repository

import android.database.sqlite.SQLiteDatabase
import android.system.Os
import com.example.english.data.database.AppDatabase
import com.example.english.data.database.AutoBackup
import com.example.english.data.database.DatabaseBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class BackupInfo(val name: String, val bytes: Long, val createdAt: Long)

class BackupRepository(private val db: AppDatabase, val directory: File) {
    private suspend fun <T> onDisk(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        AutoBackup.lock.withLock { block() }
    }

    suspend fun list(): List<BackupInfo> = onDisk {
        directory.listFiles().orEmpty().filter { it.extension == "db" && it.isFile }
            .map { BackupInfo(it.name, it.length(), it.lastModified()) }.sortedByDescending { it.createdAt }
    }

    private fun file(item: BackupInfo): File {
        require(item.name.endsWith(".db") && File(item.name).name == item.name)
        val file = File(directory, item.name)
        check(file.isFile && file.length() == item.bytes && file.lastModified() == item.createdAt) {
            "备份已变化，请刷新列表"
        }
        return file
    }

    suspend fun create() = onDisk {
        val file = File(directory, "backup_${System.currentTimeMillis()}.db")
        DatabaseBackup.export(db, file)
        file.name
    }

    suspend fun restore(item: BackupInfo) = onDisk {
        val source = file(item)
        val safety = File(directory, "before_restore_${System.currentTimeMillis()}.db")
        DatabaseBackup.export(db, safety)
        DatabaseBackup.restore(db, source)
        safety.name
    }

    suspend fun delete(item: BackupInfo) = onDisk {
        check(SQLiteDatabase.deleteDatabase(file(item))) { "备份删除失败" }
    }

    suspend fun repair(item: BackupInfo) = onDisk {
        val original = file(item)
        val copy = File.createTempFile("repair-", ".tmp", directory)
        try {
            original.inputStream().use { input ->
                copy.outputStream().use { out ->
                    input.copyTo(out)
                    out.fd.sync()
                }
            }
            SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY).use {
                it.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                    check(cursor.moveToFirst() && cursor.getString(0) == "ok") { "副本损坏，已保留原件" }
                }
            }
            Os.rename(copy.absolutePath, file(item).absolutePath)
        } finally {
            SQLiteDatabase.deleteDatabase(copy)
        }
    }
}
