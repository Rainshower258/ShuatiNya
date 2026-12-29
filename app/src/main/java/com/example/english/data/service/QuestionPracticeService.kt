package com.example.english.data.service

import com.example.english.data.database.dao.QuestionDao
import com.example.english.data.database.entity.toQuestion
import com.example.english.data.database.entity.AttemptEntity
import com.example.english.data.database.AppDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.UUID
import com.example.english.data.database.entity.QuestionEntity
import com.example.english.data.model.Question
import com.example.english.data.model.QuestionStudyState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 刷题服务
 * 管理题目练习逻辑
 */
class QuestionPracticeService(
    private val database: AppDatabase
) {
    private val epoch = database.restoreEpoch.value
    private val questionDao = database.questionDao()
    private val answerLock = Mutex()
    private var sessionId = UUID.randomUUID().toString()
    private val _currentQuestions = MutableStateFlow<List<QuestionStudyState>>(emptyList())
    val currentQuestions: StateFlow<List<QuestionStudyState>> = _currentQuestions.asStateFlow()

    private val _currentQuestionIndex = MutableStateFlow(0)
    val currentQuestionIndex: StateFlow<Int> = _currentQuestionIndex.asStateFlow()

    private val _isPracticeSessionActive = MutableStateFlow(false)
    val isPracticeSessionActive: StateFlow<Boolean> = _isPracticeSessionActive.asStateFlow()

    /**
     * 开始练习会话
     */
    suspend fun startPracticeSession(deckId: Long, plannedCount: Int, mistakesOnly: Boolean = false, importedIds: List<Long>? = null): Result<List<QuestionStudyState>> {
        return try {
            sessionId = UUID.randomUUID().toString()
            // 获取要练习的题目
            database.checkEpoch(epoch)
            val questions = when {
                importedIds != null -> {
                    require(importedIds.isNotEmpty() && importedIds.size <= 30 && !mistakesOnly)
                    val rows = questionDao.rowsByIds(deckId, importedIds).associateBy { it.id }
                    importedIds.distinct().map { requireNotNull(rows[it]) { "新增题目已变更，请返回题库" } }
                }
                mistakesOnly -> questionDao.latestMistakes(deckId).first().take(plannedCount)
                else -> selectQuestionsForPractice(deckId, plannedCount)
            }
            val studyStates = questions.map { question ->
                QuestionStudyState(question = question.toQuestion())
            }

            _currentQuestions.value = studyStates
            _currentQuestionIndex.value = 0
            _isPracticeSessionActive.value = true

            Result.success(studyStates)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 选择要练习的题目
     */
    private suspend fun selectQuestionsForPractice(deckId: Long, count: Int): List<QuestionEntity> {
        val currentTime = System.currentTimeMillis()

        // 优先获取需要复习的题目
        val reviewQuestions = questionDao.getQuestionsNeedReview(deckId, currentTime)

        return if (reviewQuestions.size >= count) {
            reviewQuestions.take(count)
        } else {
            // 不足则补充随机题目
            val additionalCount = count - reviewQuestions.size
            val reviewQuestionIds = reviewQuestions.map { it.id }.toSet()

            // 获取更多候选题目以确保去重后仍有足够数量
            val allRandomQuestions = questionDao.getRandomQuestionsFromDeck(deckId, count)
            val randomQuestions = allRandomQuestions
                .filter { it.id !in reviewQuestionIds }  // 去重：排除已在复习列表中的题目
                .take(additionalCount)

            (reviewQuestions + randomQuestions).take(count)
        }
    }

    /**
     * 提交答案
     */
    suspend fun submitAnswer(questionId: Long, userAnswer: String): Boolean = answerLock.withLock {
        val states = _currentQuestions.value
        val index = states.indexOfFirst { it.question.id == questionId }
        if (index < 0) return@withLock false
        val state = states[index]
        if (state.isCompleted) return@withLock state.isCorrect == true
        val answer = if (state.question.questionType == com.example.english.data.model.QuestionType.MULTIPLE_CHOICE)
            userAnswer.toSet().sorted().joinToString("") else userAnswer
        val expected = com.example.english.data.parser.QuestionRules.canonicalAnswer(
            state.question.questionType, state.question.correctAnswer
        )
        val correct = expected == answer
        database.withTransaction {
            database.checkEpoch(epoch)
            val entity = questionDao.getQuestionById(questionId) ?: error("题目已删除")
            check(entity.status == "ready" && entity.contentRevision == state.question.contentRevision) { "题目已停用" }
            val review = com.example.english.data.algorithm.SRSAlgorithm().calculateNextReview(
                if(correct) 4 else 1, entity.easeFactor, entity.intervalDays.coerceAtLeast(1), entity.repetition)
            val time = System.currentTimeMillis()
            database.attemptDao().insert(AttemptEntity(
                attemptId = UUID.randomUUID().toString(), questionId = entity.id,
                questionRevision = entity.contentRevision,
                questionSnapshot = JSONObject().put("stem",entity.questionText).put("answer",entity.correctAnswer)
                    .put("options", org.json.JSONArray(listOf(entity.optionA, entity.optionB, entity.optionC, entity.optionD)))
                    .put("explanation",entity.explanation).put("sources",entity.sourceJson).toString(),
                userAnswer = answer, isCorrect = correct, answeredAt = time, sessionId = sessionId,
                isRetry = database.attemptDao().countForQuestion(entity.id) > 0))
            questionDao.updateQuestion(entity.copy(correctCount = entity.correctCount + if(correct) 1 else 0,
                wrongCount = entity.wrongCount + if(correct) 0 else 1, lastReviewTime=time,
                firstLearnDate=entity.firstLearnDate.takeIf { it > 0 } ?: time,
                nextReviewTime=review.nextReviewTime, easeFactor=review.easeFactor,
                intervalDays=review.nextInterval, repetition=review.repetition,
                reviewStage=if(correct) entity.reviewStage+1 else 0))
        }
        _currentQuestions.value = states.mapIndexed { i, old ->
            if(i == index) old.copy(isCorrect=correct, userAnswer=answer, isCompleted=true) else old
        }
        correct
    }

    /**
     * 移动到下一题
     */
    fun moveToNextQuestion() {
        val currentIndex = _currentQuestionIndex.value
        if (currentIndex < _currentQuestions.value.size - 1) {
            _currentQuestionIndex.value = currentIndex + 1
        }
    }

    /**
     * 移动到上一题
     */
    fun moveToPreviousQuestion() {
        val currentIndex = _currentQuestionIndex.value
        if (currentIndex > 0) {
            _currentQuestionIndex.value = currentIndex - 1
        }
    }

    /**
     * 完成练习会话
     */
    fun completePracticeSession() {
        _isPracticeSessionActive.value = false
    }

    /**
     * 重置服务状态
     */
    fun reset() {
        _currentQuestions.value = emptyList()
        _currentQuestionIndex.value = 0
        _isPracticeSessionActive.value = false
    }
}
