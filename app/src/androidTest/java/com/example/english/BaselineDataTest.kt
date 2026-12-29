package com.example.english

import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.Room
import android.content.Context
import com.example.english.data.database.AppDatabase
import com.example.english.data.database.DatabaseBackup
import com.example.english.data.repository.QuestionRepository
import com.example.english.data.service.QuestionPracticeService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class BaselineDataTest {
    private fun fixture(): AppDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "fixture-${UUID.randomUUID()}.db")
        InstrumentationRegistry.getInstrumentation().context.assets.open("legacy-v6.db").use { input -> file.outputStream().use { input.copyTo(it) } }
        return Room.databaseBuilder(context, AppDatabase::class.java, "test-${UUID.randomUUID()}.db")
            .createFromFile(file).addMigrations(AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_9).build()
    }
    @Test fun legacyImportPracticeAndReview() = runBlocking {
        val db = fixture()
        try {
            assertEquals(4, db.questionDao().getQuestionById(1)!!.correctCount)
            val result = QuestionRepository(db.questionDao()).importQuestionsFromText("""
                <Q>
                题型：多选
                题目：选择线性结构
                选项A：栈
                选项B：队列
                选项C：树
                正确答案：AB
                </Q>
                <Q>
                题型：判断
                题目：队列先进先出
                正确答案：true
                </Q>
            """.trimIndent(), 1)
            assertEquals(2, result.successCount)
            val service = QuestionPracticeService(db)
            val states = service.startPracticeSession(1, 3).getOrThrow()
            assertEquals(3, states.size)
            for (state in states) assertTrue(service.submitAnswer(state.question.id, state.question.correctAnswer))
            service.completePracticeSession()
            assertFalse(service.isPracticeSessionActive.value)
            assertEquals(5, db.questionDao().getQuestionById(1)!!.correctCount)
            assertTrue(db.questionDao().getQuestionsForReview(System.currentTimeMillis()).isEmpty())
            assertEquals(3, db.attemptDao().countAll())
        } finally { db.close() }
    }
    @Test fun walSnapshotRestoreAndRejectedCorruption() = runBlocking {
        val db = fixture()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val snapshot = File(context.cacheDir, "snapshot-${UUID.randomUUID()}.db")
        try {
            val original = db.questionDao().getQuestionById(1)!!
            db.questionDao().updateQuestion(original.copy(correctCount = 17))
            DatabaseBackup.export(db, snapshot)
            db.questionDao().updateQuestion(original.copy(correctCount = 88))
            DatabaseBackup.restore(db, snapshot)
            assertEquals(17, db.questionDao().getQuestionById(1)!!.correctCount)
            assertEquals("基线题库", db.deckDao().getDeckById(1)!!.name)
            for (table in listOf("words", "study_sessions", "settings")) {
                db.openHelper.writableDatabase.query("SELECT count(*) FROM $table").use { c -> assertTrue(c.moveToFirst());assertEquals(1,c.getInt(0)) }
            }
            val bad = File(context.cacheDir, "bad-${UUID.randomUUID()}.db").apply { writeText("not a database") }
            try { DatabaseBackup.restore(db, bad); fail("corrupt backup accepted") } catch (_: android.database.sqlite.SQLiteException) { }
            assertEquals(17, db.questionDao().getQuestionById(1)!!.correctCount)
        } finally { db.close(); snapshot.delete() }
    }
}
