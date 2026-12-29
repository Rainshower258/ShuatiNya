package com.example.english

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.english.ai.LocalJobs
import com.example.english.ai.TextGenerationWorker
import com.example.english.ai.source.*
import com.example.english.data.database.*
import com.example.english.data.database.entity.*
import com.example.english.data.local.entity.SettingsEntity
import com.example.english.data.model.QuestionType
import com.example.english.data.parser.*
import com.example.english.data.repository.*
import com.example.english.data.service.*
import com.example.english.ui.screens.import_questions.AiCandidate
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.*
import org.junit.*
import org.junit.Assert.*

class AuditRegressionTest {
    private val app = ApplicationProvider.getApplicationContext<EnglishApp>()
    private val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
    private val dao = db.questionDao()
    private val words = db.wordDao()

    @After fun close() = db.close()

    private suspend fun sampleDeck(name: String = "审计") = db.deckDao()
        .insertDeck(DeckEntity(name = name, deckType = "QUESTION"))

    @Test fun editWordLeavesIntervalsIntact() = runBlocking<Unit> {
        val deck = sampleDeck()
        val original = WordEntity(0,"stack","栈","n.","",deck, firstLearnDate=100, nextReviewTime=200,
            lastReviewTime=110, intervalDays=3, easeFactor=2.2f, repetition=2, reviewStage=2)
        val id = words.insertWord(original)
        val repo = WordRepository(words)
        repo.updateWord(repo.getWordById(id)!!.copy(chinese="堆栈"))
        assertEquals(original.copy(id=id,chinese="堆栈"), words.getWordById(id))
        assertEquals(id, words.getWordsNeedReviewByDeck(deck, 201).single().id)
    }

    @Test fun oneWordTwoMissesThenCorrect() = runBlocking<Unit> {
        val deck = sampleDeck()
        words.insertWord(WordEntity(0,"stack","栈","n.","",deck))
        val s = StudyService(words, db.studySessionDao(), db)
        s.startStudySession(deck, 1).getOrThrow()
        for (i in 0..2) {
            assertEquals(i, s.state.value.round)
            assertEquals(4, s.state.value.choices.size)
            s.handleUserChoice(s.state.value.choices.first { it.isCorrect == (i==2) })
            s.moveToNextWord()
        }
        val stats = db.studySessionDao().getCompletedSessionsByDeck(deck).single()
        assertEquals(1, stats.completedCount)
        assertEquals(0, stats.correctCount)
        assertEquals(2, stats.retryCount)
        assertEquals(1, stats.retryCorrect)
        assertEquals(StudyPhase.COMPLETED, s.state.value.phase)
    }

    @Test fun tenFirstAttemptsAndOneRetry() = runBlocking<Unit> {
        val deck = sampleDeck()
        repeat(10) { words.insertWord(WordEntity(0,"word$it","词$it","n.","",deck)) }
        val s = StudyService(words, db.studySessionDao(), db)
        s.startStudySession(deck, 10).getOrThrow()
        repeat(11) { n ->
            s.handleUserChoice(s.state.value.choices.first { it.isCorrect == (n != 9) })
            s.moveToNextWord()
        }
        with(db.studySessionDao().getCompletedSessionsByDeck(deck).single()) {
            assertEquals(10, completedCount)
            assertEquals(9, correctCount)
            assertEquals(1, retryCorrect)
        }
    }

    @Test fun revisedAnswerHasNewIdentityAndNoOldMistake() = runBlocking<Unit> {
        val deck = sampleDeck()
        val id = dao.insertQuestion(QuestionEntity(deckId=deck,questionType="MULTIPLE_CHOICE",questionText="原题",
            optionA="1",optionB="2",optionC="3",correctAnswer="AB",auditJson="{\"old\":true}"))
        val practice = QuestionPracticeService(db)
        val old = practice.startPracticeSession(deck,1).getOrThrow().single().question
        assertFalse(practice.submitAnswer(id, "AC"))
        val repo = QuestionRepository(dao)
        assertTrue(runCatching { repo.updateQuestion(old.copy(optionB=null)) }.isFailure)
        repo.updateQuestion(old.copy(correctAnswer="c，a"))
        val edited = dao.getQuestionsByDeckId(deck).first().single()
        assertNotEquals(edited.id, id)
        assertEquals("AC", edited.correctAnswer)
        assertEquals(2, edited.contentRevision)
        assertEquals("{}", edited.auditJson)
        assertEquals(1, db.attemptDao().countForQuestion(id))
        assertEquals("retired", dao.getQuestionById(id)!!.status)
        assertTrue(dao.latestMistakes(deck).first().isEmpty())
        practice.startPracticeSession(deck,1).getOrThrow()
        assertTrue(practice.submitAnswer(edited.id, "CA"))
        assertEquals(2,db.attemptDao().countAll())
        db.deckDao().purge(db.deckDao().getDeckById(deck)!!)
        assertEquals(0,db.attemptDao().countAll())
    }

    private fun candidate(text: String, doc: SourceDocumentManifest? = null, malformed: Boolean = false): JSONObject {
        val job = JSONObject().put("text", text).put("count",1).put("mode","extract")
        if (doc != null) job.put("manifest", SourceManifestJson.toJson(doc))
        val raw = JSONObject("""{"questions":[{"type":"single_choice","stem":"何物会飞？","options":[{"id":"A","text":"鱼"},{"id":"B","text":"鹰"}],"answer":["B"],"answer_quote":"正确答案：B","quote":"何物会飞？"}]}""")
        if(malformed) raw.getJSONArray("questions").getJSONObject(0).getJSONArray("options").getJSONObject(0).remove("text")
        return TextGenerationWorker.normalize("job",job,raw,JSONObject()).getJSONObject(0)
    }

    @Test fun missingOptionAndCrossQuestionAreBlocked() {
        val text = "何物会飞？ A 鱼 B 鹰 正确答案：B"
        val broken = candidate(text, malformed = true)
        assertEquals("",broken.getJSONArray("options").getJSONObject(0).getString("text"))
        val draft = AiCandidate.restore(JSONObject(broken.toString()))!!
        assertNotNull(draft.problem())
        assertNull(draft.edit("option:0", "鱼").problem())
        assertNotNull(draft.edit("option:0","鱼").edit("answer","ABX").problem())
        val crossed = candidate("何物会飞？ A 鱼 B 鹰 正确答案：A\n别的题 正确答案：B")
        assertTrue(crossed.isNull("answer"))
        assertNotNull(CandidateValidation.problem(crossed))
    }

    @Test fun pageQualityAndRevisionSurviveRoundTrip() {
        val b = SourceBlock("p3","scan",3,"何物会飞？ A 鱼 B 鹰 正确答案：B",SourceQuality.PARTIAL)
        val doc = SourceDocumentManifest("scan","pdf","sha",5,listOf(3),emptyList(),listOf(b))
        assertFalse(candidate(b.text,doc).getBoolean("source_verified"))
        val checked = doc.revise("p3",b.text)
        val json = SourceManifestJson.toJson(checked)
        assertEquals(b.text,SourceManifestJson.fromJson(json).blocks.single().originalText)
        val q = candidate(b.text,checked)
        val src=q.getJSONArray("sources").getJSONObject(0)
        assertEquals(3,src.getInt("page"))
        assertEquals("p3",src.getString("revised_from"))
        assertNull(CandidateValidation.problem(q))
        val repeated=checked.copy(blocks=checked.blocks+checked.blocks.single().copy(blockId="p4",page=4))
        assertFalse(candidate(repeated.promptText(),repeated).getBoolean("source_verified"))
    }

    @Test fun concurrentImportDeduplicatesOnlyWithinDeck() = runBlocking<Unit> {
        val a = sampleDeck()
        val b = sampleDeck("乙")
        val input = "<Q>\n题型：判断\n题目：原题\n正确答案：正确\n</Q>"
        val repo = QuestionRepository(dao)
        val results = List(3) { async(Dispatchers.IO) { repo.importQuestionsFromText(input,a) } }.awaitAll()
        assertEquals(1,results.sumOf { it.successCount })
        assertEquals(2,results.sumOf { it.duplicateCount })
        assertEquals(1,repo.importQuestionsFromText(input,b).successCount)
    }

    @Test fun purgeJobDraftAndAttemptsOnlyForOwnDeck() = checkPurge(false)
    @Test fun resumePurgeAfterDatabaseWasCommitted() = checkPurge(true)

    private fun checkPurge(interrupted: Boolean) = runBlocking<Unit> {
        val run = UUID.randomUUID().toString()
        val prefs = app.getSharedPreferences("draft-$run",0)
        val pending = app.getSharedPreferences("pending-$run",0)
        val base = -System.nanoTime()
        val records = listOf(base,base-1).map { DeckEntity(id=it,name="fixture-$it",deckType="QUESTION") }
        val jobs = records.associate { it.id to UUID.randomUUID().toString() }
        val ids = mutableMapOf<Long,List<Long>>()
        fun cleanup() = DeckCleanup(app,db.deckDao(),pending,prefs)
        try {
            for (deck in records) {
                val key = jobs.getValue(deck.id)
                db.deckDao().insertDeck(deck)
                LocalJobs.save(app,key,JSONObject().put("deck_id",deck.id).put("id",key),create=true)
                prefs.edit().putString("draft_${deck.id}",JSONObject().put("job_id",key).toString()).commit()
                db.studySessionDao().insertSession(StudySessionEntity(deckId=deck.id,plannedCount=2))
                words.insertWord(WordEntity(0,"word","词","n.","",deck.id))
                val first=dao.insertQuestion(QuestionEntity(deckId=deck.id,externalId="$key-q1",
                    questionType="TRUE_FALSE",questionText="原题",correctAnswer="true"))
                val service=QuestionPracticeService(db)
                service.startPracticeSession(deck.id,1).getOrThrow()
                service.submitAnswer(first,"false")
                val second=dao.revise(dao.getQuestionById(first)!!.copy(questionText="修订题"))
                service.startPracticeSession(deck.id,1).getOrThrow()
                service.submitAnswer(second,"true")
                ids[deck.id]=listOf(first,second)
            }
            assertEquals(4,db.attemptDao().countAll())
            val deleted=records.first()
            val other=records.last()
            val key=jobs.getValue(deleted.id)
            val kept=jobs.getValue(other.id)
            if (interrupted) {
                // Crash after SQL commit and before the filesystem phase. A stale reference is injected too.
                pending.edit().putStringSet(deleted.id.toString(),setOf(key,kept)).commit()
                db.deckDao().purge(deleted)
                assertTrue(prefs.contains("draft_${deleted.id}"))
                cleanup().resume()
            } else cleanup().delete(deleted)
            cleanup().resume()
            assertTrue(pending.all.isEmpty())
            assertTrue(runCatching { LocalJobs.read(app,key) }.isFailure)
            assertTrue(runCatching { LocalJobs.save(app,key,JSONObject()) }.isFailure)
            assertEquals(other.id,LocalJobs.read(app,kept).getLong("deck_id"))
            for (record in records) {
                val keep=record==other
                assertEquals(keep,db.deckDao().getDeckById(record.id)!=null)
                assertEquals(keep,prefs.contains("draft_${record.id}"))
                assertEquals(keep,db.studySessionDao().getSessionsByDeckId(record.id).first().size==1)
                assertEquals(if(keep) 1 else 0, words.getWordCountByDeckId(record.id))
                for (id in ids.getValue(record.id)) {
                    assertEquals(keep,dao.getQuestionById(id)!=null)
                    assertEquals(if(keep) 1 else 0, db.attemptDao().countForQuestion(id))
                }
            }
            assertEquals(2,db.attemptDao().countAll())
        } finally {
            app.deleteSharedPreferences("draft-$run")
            app.deleteSharedPreferences("pending-$run")
            jobs.values.forEach { LocalJobs.remove(app,it) }
        }
    }
}
