package com.example.english

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.english.ai.LocalJobs
import com.example.english.data.database.AppDatabase
import com.example.english.data.database.entity.DeckEntity
import com.example.english.data.repository.CandidateWriter
import com.example.english.data.repository.ConfirmedCandidate
import com.example.english.ui.screens.import_questions.AiCandidate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

/** Live USB model, separate from deterministic fixtures. No user deck or draft is touched. */
class LabAiTest {
    @Test fun localModel() = runBlocking<Unit> {
        val app = ApplicationProvider.getApplicationContext<EnglishApp>()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val jobs = mutableListOf<String>()
        try {
            val id = db.deckDao().insertDeck(DeckEntity(name = "隔离联调", deckType = "QUESTION"))
            val writer = CandidateWriter(db)
            val cases = listOf(
                "extract" to "题型：单选\n题目：一个字节通常包含多少位？\n选项A：四位\n选项B：八位\n选项C：十六位\n选项D：三十二位\n正确答案：B",
                "generate" to "栈遵循后进先出原则，插入和删除都在栈顶进行。队列遵循先进先出原则，在队尾插入，在队头删除。"
            )
            for ((mode, text) in cases) {
                val jobId = LocalJobs.create(app, text, mode, 1, -1L, null)
                jobs += jobId
                val result = withTimeout(150000) {
                    var job = LocalJobs.read(app, jobId)
                    while (job.optString("state") !in listOf("completed", "failed")) {
                        delay(250)
                        job = LocalJobs.read(app, jobId)
                    }
                    assertEquals(job.optString("message"), "completed", job.optString("state"))
                    job.getJSONObject("result").getJSONObject("bank").getJSONArray("questions")
                }
                assertEquals(1, result.length())
                val c = requireNotNull(AiCandidate.restore(result.getJSONObject(0)))
                assertNull(c.problem())
                assertTrue(c.json.getBoolean("source_verified"))
                assertTrue(text.contains(c.json.getString("quote")))
                if (mode == "extract") {
                    assertEquals("一个字节通常包含多少位？", c.stem)
                    assertEquals(listOf("四位","八位","十六位","三十二位"), c.options.map { it.text })
                    assertEquals("B", c.answerText())
                }
                val before = db.questionDao().getQuestionCountByDeckId(id)
                val item = ConfirmedCandidate(c.payload, false)
                assertEquals(1, writer.insert(id, listOf(item)))
                val rows = db.questionDao().getQuestionsByDeckId(id).first()
                assertEquals(before + 1, rows.size)
                assertEquals(c.stem, rows.single { it.externalId == c.id }.questionText)
                assertEquals(0, writer.insert(id, listOf(item)))
            }
        } finally {
            db.close()
            jobs.forEach { LocalJobs.remove(app, it) }
        }
    }
}
