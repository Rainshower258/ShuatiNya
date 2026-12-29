package com.example.english.data.service

import com.example.english.data.database.dao.WordDao
import com.example.english.data.database.dao.StudySessionDao
import com.example.english.data.database.entity.StudySessionEntity
import com.example.english.data.database.entity.WordEntity
import com.example.english.data.database.entity.toWord
import com.example.english.data.model.Word
import com.example.english.data.model.ChoiceOption
import com.example.english.data.model.WordStudyState
import androidx.room.withTransaction
import com.example.english.data.database.AppDatabase
import com.example.english.data.model.WordQuestionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 学习阶段枚举
 */
enum class StudyPhase {
    MAIN_STUDY,        // 主要学习阶段
    PHRASE_REVIEW,     // 短语复习阶段
    WRONG_WORD_REVIEW, // 错题复习阶段
    COMPLETED          // 已完成
}

data class StudyRound(
    val words: List<WordStudyState> = emptyList(),
    val index: Int = 0,
    val phase: StudyPhase = StudyPhase.MAIN_STUDY,
    val choices: List<ChoiceOption> = emptyList(),
    val round: Int = 0,
    val firstCorrect: Int = 0,
    val completed: Int = 0,
    val retries: Int = 0,
    val corrected: Int = 0
) {
    val current get() = words.getOrNull(index)
}

/** The screen serializes commands. Only publish a round after choices and writes are complete. */
class StudyService(
    private val wordDao: WordDao,
    private val studySessionDao: StudySessionDao,
    private val db: AppDatabase? = null
) {
    private val epoch = db?.restoreEpoch?.value
    private val training = WordTraining(wordDao)
    private suspend fun persist(block: suspend () -> Unit) {
        if (db == null) block() else db.withTransaction {
            db.checkEpoch(requireNotNull(epoch))
            block()
        }
    }

    private val mutable = MutableStateFlow(StudyRound())
    val state = mutable.asStateFlow()
    private var sessionId: Long? = null
    private val pending = linkedMapOf<Long, WordStudyState>()

    suspend fun startStudySession(deckId: Long, plannedCount: Int): Result<List<WordStudyState>> {
        return try {
            require(plannedCount > 0)
            val words = selectWordsForStudy(deckId, plannedCount).map { WordStudyState(word = it.toWord()) }
            require(words.isNotEmpty()) { "没有可学习的词条" }
            val first = prepare(StudyRound(words))
            persist {
                sessionId = studySessionDao.insertSession(StudySessionEntity(deckId = deckId, plannedCount = words.size))
            }
            pending.clear()
            mutable.value = first
            Result.success(words)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun selectWordsForStudy(deckId: Long, count: Int): List<WordEntity> =
        wordDao.forSession(deckId, System.currentTimeMillis(), count)

    private suspend fun prepare(next: StudyRound): StudyRound {
        val item = next.current ?: return next.copy(choices = emptyList())
        if (item.isAnswered || item.questionType == WordQuestionType.PHRASE_RECOGNITION) {
            return next.copy(choices = emptyList())
        }
        return next.copy(choices = training.choices(item.word))
    }

    suspend fun getCurrentWordChoices() = state.value.choices

    suspend fun handleUserChoice(selectedOption: ChoiceOption): Boolean {
        if (selectedOption !in state.value.choices) return false
        return answer(selectedOption.isCorrect)
    }

    suspend fun handlePhraseAnswer(userKnows: Boolean): Boolean {
        if (state.value.current?.questionType != WordQuestionType.PHRASE_RECOGNITION) return false
        return answer(userKnows)
    }

    private suspend fun answer(correct: Boolean): Boolean {
        val id = sessionId ?: return false
        val old = state.value
        val item = old.current ?: return false
        if (item.isAnswered) return item.isCorrect
        val first = old.phase == StudyPhase.MAIN_STUDY
        val updated = item.copy(isAnswered = true, isCorrect = correct, attemptCount = item.attemptCount + 1)
        val next = old.copy(
            words = old.words.mapIndexed { index, value -> if (index == old.index) updated else value },
            choices = emptyList(),
            completed = old.completed + if (first) 1 else 0,
            firstCorrect = old.firstCorrect + if (first && correct) 1 else 0,
            retries = old.retries + if (first) 0 else 1,
            corrected = old.corrected + if (!first && correct) 1 else 0
        )
        persist {
            training.record(item.word, correct)
            val affected = if (first) studySessionDao.updateSessionProgress(id, next.completed, next.firstCorrect)
                else studySessionDao.recordRetry(id, if (correct) 1 else 0)
            check(affected == 1) { "学习会话已失效" }
        }
        if (!correct) pending[item.word.id] = updated.copy(isAnswered = false, isCorrect = false)
        mutable.value = next
        return correct
    }

    suspend fun moveToNextWord() {
        val old = state.value
        if (old.current?.isAnswered != true) return
        if (old.index < old.words.lastIndex) {
            mutable.value = prepare(old.copy(index = old.index + 1))
            return
        }
        if (pending.isEmpty()) return finishStudySession()
        val phrases = pending.values.filter { it.questionType == WordQuestionType.PHRASE_RECOGNITION }
        val batch = phrases.ifEmpty { pending.values.toList() }
        val phase = if (phrases.isEmpty()) StudyPhase.WRONG_WORD_REVIEW else StudyPhase.PHRASE_REVIEW
        val next = prepare(old.copy(words = batch, index = 0, phase = phase, round = old.round + 1))
        batch.forEach { pending.remove(it.word.id) }
        mutable.value = next
    }

    suspend fun moveToPreviousWord() {
        val old = state.value
        if (old.index > 0) mutable.value = prepare(old.copy(index = old.index - 1))
    }

    suspend fun finishStudySession() {
        val id = sessionId ?: return
        persist { check(studySessionDao.completeSession(id, System.currentTimeMillis()) == 1) { "学习会话已失效" } }
        sessionId = null
        pending.clear()
        mutable.value = state.value.copy(words = emptyList(), index = 0, choices = emptyList(), phase = StudyPhase.COMPLETED)
    }

}
