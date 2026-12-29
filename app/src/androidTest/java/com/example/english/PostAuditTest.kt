package com.example.english

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.english.ai.TextGenerationWorker
import com.example.english.ai.source.*
import com.example.english.data.database.*
import com.example.english.data.database.dao.WordDao
import com.example.english.data.database.entity.*
import com.example.english.data.parser.CandidateValidation
import com.example.english.data.repository.*
import com.example.english.data.service.*
import com.example.english.service.*
import com.example.english.ui.screens.import_questions.*
import com.example.english.ui.screens.view_questions.ViewQuestionsViewModel
import com.example.english.ui.screens.view_words.ViewWordsViewModel
import com.example.english.ui.screens.review.ReviewPracticeViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID

class PostAuditTest {
    private val app = ApplicationProvider.getApplicationContext<EnglishApp>()
    private val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
    private val words = db.wordDao()
    private val questions = db.questionDao()
    private val decks = db.deckDao()
    private val libraries = DeckRepository(decks, words)
    private suspend fun deck(name: String = "test") = decks.insertDeck(DeckEntity(name = name, deckType = "QUESTION"))
    private fun word(id: Long, term: String, time: Long = 0) =
        WordEntity(0, term, "释义$term", "n.", "", id, firstLearnDate = if (time == 0L) 0 else 1,
            nextReviewTime = time, reviewStage = when (time) { -1L -> 6; 0L -> 0; else -> 1 })
    private fun question(id: Long, stem: String) =
        QuestionEntity(deckId = id, questionType = "TRUE_FALSE", questionText = stem, correctAnswer = "true")
    @After fun close() = db.close()

    @Test fun refreshCannotExpandSelection() = runBlocking<Unit> {
        val id = deck()
        val vm = ViewQuestionsViewModel(QuestionRepository(questions), libraries)
        questions.insertQuestions((1..10).map { question(id, if (it <= 2) "网络$it" else "系统$it") })
        withContext(Dispatchers.Main) { vm.load(id) }
        withTimeout(5000) { vm.uiState.first { it.visible.size == 10 } }
        withContext(Dispatchers.Main) {
            vm.onSearchKeywordChange("网")
            vm.onSearchKeywordChange("系统")
            vm.onSearchKeywordChange("网络")
            vm.selectAll()
            vm.requestDelete()
        }
        val snapshot = vm.uiState.value.pending
        assertEquals(2,snapshot.size)
        val before = snapshot.first()
        questions.revise(before.copy(questionText = "网络题改后").toEntity())
        withTimeout(5000) { vm.uiState.first { s -> s.visible.any { it.questionText == "网络题改后" } } }
        assertTrue(vm.uiState.value.pending.isEmpty())
        withContext(Dispatchers.Main) { vm.confirmDelete(); vm.selectAll() }
        assertEquals(2,vm.uiState.value.selected.size)
        assertTrue(vm.uiState.value.visible.all { it.questionText.startsWith("网络") })
        assertEquals(10, questions.getQuestionCountByDeckId(id))
        withContext(Dispatchers.Main) { vm.requestDelete();vm.confirmDelete() }
        withTimeout(5000) { vm.uiState.first { it.visible.isEmpty() && !it.writing } }
        assertEquals(8,decks.getDeckById(id)!!.wordCount)
        assertTrue(questions.getQuestionsByDeckId(id).first().all { it.questionText.startsWith("系统") })
    }

    @Test fun wordSelectionTracksEditsAndRecounts() = runBlocking<Unit> {
        val id = deck()
        val repo = WordRepository(words)
        val vm = ViewWordsViewModel(repo,libraries)
        words.insertWords(listOf(word(id,"network"),word(id,"system")))
        withContext(Dispatchers.Main) { vm.load(id) }
        withTimeout(5000){vm.uiState.first { it.visible.size == 2 }}
        withContext(Dispatchers.Main) { vm.onSearchKeywordChange("NET");vm.selectAll();vm.requestDelete() }
        val first = vm.uiState.value.pending.single()
        repo.updateWord(first.copy(english = "offline",chinese = "离线"))
        withTimeout(5000){ vm.uiState.first { it.visible.isEmpty() } }
        assertTrue(vm.uiState.value.selected.isEmpty())
        assertTrue(vm.uiState.value.pending.isEmpty())
        withContext(Dispatchers.Main) { vm.onSearchKeywordChange("");vm.selectAll();vm.requestDelete();vm.confirmDelete() }
        withTimeout(5000){vm.uiState.first { it.visible.isEmpty() && !it.writing }}
        assertEquals(0,decks.getDeckById(id)!!.wordCount)
    }

    @Test fun multiPageDeletionRollsBackAllChunks() = runBlocking<Unit> {
        val id=deck()
        val ids=questions.insertQuestions((1..801).map { question(id,"题$it") })
        questions.recount(id)
        val rows=questions.getQuestionsByDeckId(id).first().sortedBy { it.id }
        val changed=rows.last().copy(questionText="稍后修改")
        questions.updateQuestion(changed)
        assertTrue(runCatching { questions.deleteSelection(rows) }.isFailure)
        assertEquals(801,questions.getQuestionCountByDeckId(id))
        assertEquals(801,decks.getDeckById(id)!!.wordCount)
        assertNotNull(questions.getQuestionById(ids.first()))
        questions.deleteSelection(questions.getQuestionsByDeckId(id).first())
        assertEquals(0,decks.getDeckById(id)!!.wordCount)
        val terms=(1..801).map { word(id,"词$it") }
        words.insertWords(terms);words.recount(id)
        val prior=words.getWordsByDeckId(id).first().sortedBy { it.id }
        words.updateWord(prior.last().copy(chinese="修订"))
        assertTrue(runCatching { words.deleteSelection(prior) }.isFailure)
        assertEquals(801,words.getWordCountByDeckId(id))
        assertEquals(801,decks.getDeckById(id)!!.wordCount)
    }

    @Test fun strictStudyPriority() = runBlocking<Unit> {
        val id = deck()
        words.insertWords(listOf(word(id,"mastered",-1),word(id,"new"),word(id,"due",2),
            word(deck("另一库"),"other",1)))
        val s=StudyService(words,db.studySessionDao(),db)
        assertEquals("due",s.startStudySession(id,1).getOrThrow().single().word.english)
        assertEquals(listOf("due","new","mastered"),words.forSession(id,10,3).map{ it.english })
    }

    @Test fun delayedReviewCannotRevealOrSkipLast() = runBlocking<Unit> {
        val id=deck()
        words.insertWords(listOf(word(id,"a",1),word(id,"b",2)))
        val gate=CompletableDeferred<Unit>()
        val reached=CompletableDeferred<Unit>()
        val slow=object : WordDao by words {
            override suspend fun getRandomWordsFromSameDeck(deckId:Long,excludeWordId:Long,count:Int):List<WordEntity> {
                if(words.getWordById(excludeWordId)!!.english=="b") {
                    reached.complete(Unit);gate.await()
                }
                return words.getRandomWordsFromSameDeck(deckId,excludeWordId,count)
            }
        }
        val vm=ReviewPracticeViewModel(slow, db)
        withContext(Dispatchers.Main){vm.startReview(id)}
        val ready=withTimeout(5000){vm.state.first{it.choices.isNotEmpty()}}
        val correct=ready.choices.single{it.isCorrect}
        withContext(Dispatchers.Main){vm.handleChoice(correct);vm.handleChoice(correct)}
        withTimeout(5000){vm.state.first{it.showAnswer}}
        withContext(Dispatchers.Main){vm.moveToNextWord()}
        withTimeout(5000){reached.await()}
        withContext(Dispatchers.Main){vm.moveToNextWord();vm.handleChoice(correct)}
        assertFalse(vm.state.value.finished)
        assertFalse(vm.state.value.showAnswer)
        gate.complete(Unit)
        val last=withTimeout(5000){vm.state.first{!it.busy && it.index==1}}
        assertFalse(last.showAnswer)
        assertFalse(last.finished)
        assertEquals(1,words.getWordById(ready.item!!.word.id)!!.correctCount)
        withContext(Dispatchers.Main){vm.handleChoice(last.choices.single{it.isCorrect})}
        withTimeout(5000){vm.state.first{it.finished}}
    }

    @Test fun failedReviewWriteDoesNotShowSuccess() = runBlocking<Unit> {
        val id=deck()
        words.insertWord(word(id,"due",1))
        val vm=ReviewPracticeViewModel(words,db)
        withContext(Dispatchers.Main){vm.startReview(id)}
        val ready=withTimeout(5000){vm.state.first{it.choices.isNotEmpty()}}
        words.deleteWordsByDeckId(id)
        withContext(Dispatchers.Main){vm.handleChoice(ready.choices.single{it.isCorrect})}
        val failed=withTimeout(5000){vm.state.first{!it.busy && it.error!=null}}
        assertFalse(failed.finished)
        assertFalse(failed.showAnswer)
        assertNull(failed.item!!.isRemembered)
    }

    @Test fun restoreInvalidatesSameIdSession()=runBlocking<Unit>{
        val id=deck()
        val wid=words.insertWord(word(id,"old"))
        val session=StudyService(words,db.studySessionDao(),db)
        session.startStudySession(id,1).getOrThrow()
        val snapshot=File(app.cacheDir,"restore-${UUID.randomUUID()}.db")
        try {
            DatabaseBackup.export(db,snapshot)
            DatabaseBackup.restore(db,snapshot)
            assertTrue(runCatching {session.handleUserChoice(session.getCurrentWordChoices().first())}.isFailure)
            assertEquals(0,words.getWordById(wid)!!.reviewStage)
            assertEquals(0,db.studySessionDao().getCurrentSession()!!.completedCount)
            assertEquals(0,session.state.value.completed)
        } finally { android.database.sqlite.SQLiteDatabase.deleteDatabase(snapshot) }
    }

    @Test fun missingSessionRollsBackWord()=runBlocking<Unit>{
        val id=deck()
        val wid=words.insertWord(word(id,"missing"))
        val sessions=db.studySessionDao()
        val s=StudyService(words,sessions,db)
        s.startStudySession(id,1).getOrThrow()
        sessions.deleteSessionById(sessions.getCurrentSession()!!.id)
        assertTrue(runCatching {s.handleUserChoice(s.getCurrentWordChoices().first())}.isFailure)
        assertEquals(0,words.getWordById(wid)!!.reviewStage)
        assertFalse(s.state.value.current!!.isAnswered)
    }
}
