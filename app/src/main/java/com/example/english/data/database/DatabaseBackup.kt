package com.example.english.data.database

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Logical snapshots include committed WAL rows. All work stays on IO; Room owns the transaction. */
object DatabaseBackup {
    private val baseTables = setOf("decks", "words", "questions", "study_sessions", "settings")
    private val attemptTables = setOf("question_attempts")
    private val baseColumns = mapOf(
        "decks" to setOf("id", "name", "deck_type"),
        "words" to setOf("id", "english", "chinese", "deck_id"),
        "questions" to setOf("id", "deck_id", "question_type", "question_text", "correct_answer"),
        "study_sessions" to setOf("id", "deck_id", "planned_count"),
        "settings" to setOf("id")
    )
    private val attemptColumns = mapOf(
        "question_attempts" to setOf(
            "attempt_id", "question_id", "question_revision", "question_snapshot", "user_answer",
            "is_correct", "answered_at", "session_id", "is_retry", "answer_revealed", "hint_used"
        )
    )
    private fun requiredTables(version: Int) =
        if (version >= 7) baseTables + attemptTables else baseTables

    private fun requiredColumns(version: Int) = when (version) {
        9 -> baseColumns + attemptColumns + ("study_sessions" to
            (baseColumns.getValue("study_sessions") + setOf("retry_count", "retry_correct")))
        7 -> baseColumns + attemptColumns
        else -> baseColumns
    }

    private fun quoted(name: String): String {
        require(name.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")))
        return "\"$name\""
    }
    private fun values(cursor: Cursor): ContentValues = ContentValues().apply {
        cursor.columnNames.forEachIndexed { i, name ->
            when (cursor.getType(i)) {
                Cursor.FIELD_TYPE_NULL -> putNull(name)
                Cursor.FIELD_TYPE_INTEGER -> put(name, cursor.getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> put(name, cursor.getDouble(i))
                Cursor.FIELD_TYPE_BLOB -> put(name, cursor.getBlob(i))
                else -> put(name, cursor.getString(i))
            }
        }
    }

    suspend fun export(database: AppDatabase, target: File) = withContext(Dispatchers.IO) {
        require(!target.exists()) { "备份文件已存在" }
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            database.runInTransaction {
                val source = database.openHelper.writableDatabase
                SQLiteDatabase.openOrCreateDatabase(temp, null).use { out ->
                    out.beginTransaction()
                    try {
                        val objects = mutableListOf<Triple<String, String, String>>()
                        source.query("SELECT type,name,sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' AND name!='android_metadata' ORDER BY CASE type WHEN 'table' THEN 0 ELSE 1 END").use { c ->
                            while (c.moveToNext()) objects.add(Triple(c.getString(0), c.getString(1), c.getString(2)))
                        }
                        for ((type, name, sql) in objects) {
                            if (type == "table") {
                                out.execSQL(sql)
                                source.query("SELECT * FROM ${quoted(name)}").use { c ->
                                    while (c.moveToNext()) out.insertOrThrow(name, null, values(c))
                                }
                            }
                        }
                        objects.filter { it.first != "table" }.forEach { out.execSQL(it.third) }
                        out.version = source.version
                        out.setTransactionSuccessful()
                    } finally { out.endTransaction() }
                    out.rawQuery("PRAGMA integrity_check", null).use { check(it.moveToFirst() && it.getString(0) == "ok") }
                    out.rawQuery("PRAGMA foreign_key_check", null).use { check(!it.moveToFirst()) }
                }
            }
            check(temp.renameTo(target)) { "无法保存备份" }
        } finally { SQLiteDatabase.deleteDatabase(temp) }
    }

    suspend fun restore(database: AppDatabase, backup: File) = withContext(Dispatchers.IO) {
        SQLiteDatabase.openDatabase(backup.path, null, SQLiteDatabase.OPEN_READONLY).use { source ->
            source.rawQuery("PRAGMA integrity_check", null).use { check(it.moveToFirst() && it.getString(0) == "ok") { "备份损坏" } }
            val target = database.openHelper.writableDatabase
            require(source.version in setOf(6, 7, 9) && source.version <= target.version) { "仅支持本应用的 v6、v7、v9 备份" }
            val sourceTables = mutableSetOf<String>()
            source.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table','android_metadata')", null).use { c ->
                while (c.moveToNext()) sourceTables.add(c.getString(0))
            }
            // 严格按源备份的 user_version 校验必备表与关键列；任何缺失都在清空目标库之前拒绝。
            val requiredTableSet = requiredTables(source.version)
            val missingTables = requiredTableSet - sourceTables
            require(missingTables.isEmpty()) { "备份缺少必要数据表：${missingTables.sorted().joinToString()}" }
            requiredColumns(source.version).forEach { (table, columns) ->
                val present = source.rawQuery("SELECT * FROM ${quoted(table)} LIMIT 0", null).use { it.columnNames.toSet() }
                val missing = columns - present
                require(missing.isEmpty()) { "备份表 $table 缺少必要字段：${missing.sorted().joinToString()}" }
            }
            val targetTables = mutableSetOf<String>()
            target.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table','android_metadata')").use { c ->
                while (c.moveToNext()) targetTables.add(c.getString(0))
            }
            require(targetTables.containsAll(sourceTables)) { "不兼容的数据表" }
            // Fail before deleting anything if the backup carries unknown columns.
            sourceTables.forEach { table ->
                val columns = mutableSetOf<String>()
                target.query("PRAGMA table_info(${quoted(table)})").use { c -> while(c.moveToNext()) columns.add(c.getString(1)) }
                source.rawQuery("SELECT * FROM ${quoted(table)} LIMIT 0", null).use { c -> require(columns.containsAll(c.columnNames.toList())) }
            }
            database.runInTransaction {
                target.execSQL("PRAGMA defer_foreign_keys=ON")
                targetTables.filter { it != "decks" && it != "settings" }.forEach { target.execSQL("DELETE FROM ${quoted(it)}") }
                target.execSQL("DELETE FROM decks")
                for (table in listOf("decks") + sourceTables.filter { it != "decks" && it != "settings" }.sorted()) {
                    source.rawQuery("SELECT * FROM ${quoted(table)}", null).use { c ->
                        while(c.moveToNext()) target.insert(table, SQLiteDatabase.CONFLICT_ABORT, values(c))
                    }
                }
                target.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) { "备份外键校验失败" } }
                // Publish while owning the transaction, before any queued writer can resume.
                database.invalidateSessions()
            }
        }
    }
}
