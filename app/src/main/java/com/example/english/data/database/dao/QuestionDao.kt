package com.example.english.data.database.dao

import androidx.room.*
import com.example.english.data.database.entity.QuestionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QuestionDao {
    @Query("SELECT * FROM questions WHERE deck_id = :deckId AND status = 'ready' ORDER BY created_at DESC")
    fun getQuestionsByDeckId(deckId: Long): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE deck_id = :deckId AND status = 'ready' ORDER BY RANDOM() LIMIT :count")
    suspend fun getRandomQuestionsFromDeck(deckId: Long, count: Int): List<QuestionEntity>

    @Query("""SELECT q.* FROM questions q WHERE q.deck_id=:deckId AND q.status='ready'
        AND COALESCE((SELECT a.is_correct FROM question_attempts a
          WHERE a.question_id=q.id AND a.question_revision=q.content_revision
          ORDER BY a.answered_at DESC, a.rowid DESC LIMIT 1),
          CASE WHEN q.wrong_count > q.correct_count THEN 0 ELSE 1 END)=0
        ORDER BY q.last_review_time DESC""")
    fun latestMistakes(deckId: Long): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE deck_id = :deckId AND status = 'ready' AND wrong_count > correct_count ORDER BY wrong_count DESC")
    suspend fun getDifficultQuestionsFromDeck(deckId: Long): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE status = 'ready' AND next_review_time <= :currentTime ORDER BY next_review_time")
    suspend fun getQuestionsForReview(currentTime: Long): List<QuestionEntity>

    @Query("SELECT COUNT(*) FROM questions WHERE deck_id = :deckId AND status = 'ready'")
    suspend fun getQuestionCountByDeckId(deckId: Long): Int

    @Query("SELECT * FROM questions WHERE id = :id")
    suspend fun getQuestionById(id: Long): QuestionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestion(question: QuestionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestions(questions: List<QuestionEntity>): List<Long>

    @Update
    suspend fun updateQuestion(question: QuestionEntity)

    @Query("SELECT question_text FROM questions WHERE deck_id=:deckId AND status='ready' AND question_text IN (:stems)")
    suspend fun existingStems(deckId: Long, stems: List<String>): List<String>

    @Transaction
    suspend fun importUnique(deckId: Long, rows: List<QuestionEntity>): Int {
        require(rows.all { it.deckId == deckId && it.id == 0L })
        val unique = rows.distinctBy { it.questionText }
        val existing = unique.map { it.questionText }.chunked(800)
            .flatMap { existingStems(deckId, it) }.toSet()
        val fresh = unique.filterNot { it.questionText in existing }
        if (fresh.isNotEmpty()) insertQuestions(fresh)
        check(recount(deckId) == 1) { "题库或词库不存在" }
        return fresh.size
    }

    @Transaction
    suspend fun revise(edited: QuestionEntity): Long {
        val current = requireNotNull(getQuestionById(edited.id)) { "题目已删除" }
        require(current.deckId == edited.deckId && current.status == "ready" &&
            current.contentRevision == edited.contentRevision) { "题目已经变更，请刷新后重试" }
        val duplicate = findDuplicateQuestion(edited.deckId, edited.questionText)
        require(duplicate == null || duplicate.id == edited.id) { "已有同名题目" }
        if (current.copy(
                questionType = edited.questionType, questionText = edited.questionText,
                optionA = edited.optionA, optionB = edited.optionB, optionC = edited.optionC,
                optionD = edited.optionD, correctAnswer = edited.correctAnswer
            ) == current) return current.id
        val lineage = current.externalId ?: java.util.UUID.randomUUID().toString()
        updateQuestion(current.copy(externalId = lineage, status = "retired"))
        return insertQuestion(QuestionEntity(
            deckId = edited.deckId, questionType = edited.questionType,
            questionText = edited.questionText, optionA = edited.optionA, optionB = edited.optionB,
            optionC = edited.optionC, optionD = edited.optionD, correctAnswer = edited.correctAnswer,
            externalId = lineage, contentRevision = current.contentRevision + 1, origin = "user_edited"
        ))
    }

    @Query("DELETE FROM question_attempts WHERE question_id IN (:ids)")
    suspend fun deleteAttempts(ids: List<Long>)

    @Query("DELETE FROM questions WHERE id IN (:ids)")
    suspend fun deleteRows(ids: List<Long>): Int

    @Query("SELECT * FROM questions WHERE deck_id=:deck AND id IN (:ids) AND status='ready'")
    suspend fun rowsByIds(deck: Long, ids: List<Long>): List<QuestionEntity>

    @Query("SELECT id FROM questions WHERE deck_id=:deck AND external_id IN (:keys)")
    suspend fun lineageIds(deck: Long, keys: List<String>): List<Long>

    @Query("UPDATE decks SET word_count=(SELECT COUNT(*) FROM questions WHERE deck_id=:deck AND status='ready') WHERE id=:deck")
    suspend fun recount(deck: Long): Int

    @Transaction
    suspend fun deleteSelection(selected: List<QuestionEntity>) {
        val deck = selected.firstOrNull()?.deckId ?: return
        for (chunk in selected.chunked(800)) {
            val ids = chunk.map { it.id }
            val actual = rowsByIds(deck, ids).associateBy { it.id }
            check(chunk.all { actual[it.id] == it }) { "题目已变化，请重新选择" }
            val history = lineageIds(deck, chunk.mapNotNull { it.externalId })
            (ids + history).distinct().chunked(800).forEach { group ->
                deleteAttempts(group)
                check(deleteRows(group) == group.size)
            }
        }
        check(recount(deck) == 1)
    }

    @Query("DELETE FROM questions WHERE deck_id = :deckId")
    suspend fun deleteQuestionsByDeckId(deckId: Long)

    // SRS相关查询
    @Query("SELECT * FROM questions WHERE deck_id = :deckId AND status = 'ready' AND next_review_time > 0 AND next_review_time <= :currentTime")
    suspend fun getQuestionsNeedReview(deckId: Long, currentTime: Long): List<QuestionEntity>

    @Query("SELECT COUNT(*) FROM questions WHERE deck_id = :deckId AND status = 'ready' AND first_learn_date > 0")
    suspend fun getLearnedQuestionCountByDeck(deckId: Long): Int

    @Query("SELECT COUNT(*) FROM questions WHERE deck_id = :deckId AND status = 'ready' AND next_review_time > 0 AND next_review_time <= :currentTime")
    suspend fun getReviewQuestionCountByDeck(deckId: Long, currentTime: Long): Int

    @Query("SELECT COUNT(*) FROM questions WHERE deck_id = :deckId AND status = 'ready' AND review_stage > 5")
    suspend fun getMasteredQuestionCountByDeck(deckId: Long): Int

    @Query("SELECT COUNT(*) FROM questions WHERE deck_id = :deckId AND status = 'ready' AND first_learn_date >= :startTime AND first_learn_date <= :endTime")
    suspend fun getTodayLearnedCountByDeck(deckId: Long, startTime: Long, endTime: Long): Int

    @Query("SELECT COUNT(*) FROM questions WHERE deck_id = :deckId AND status = 'ready' AND last_review_time >= :startTime AND last_review_time <= :endTime")
    suspend fun getTodayReviewedCountByDeck(deckId: Long, startTime: Long, endTime: Long): Int

    @Query("SELECT * FROM questions WHERE status = 'ready' AND first_learn_date > 0 ORDER BY first_learn_date DESC")
    suspend fun getAllLearnedQuestionsOrderByDate(): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE status = 'ready' AND first_learn_date >= :startTime AND first_learn_date <= :endTime")
    suspend fun getQuestionsLearnedOnDate(startTime: Long, endTime: Long): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE status = 'ready' AND first_learn_date > 0")
    suspend fun getAllLearningQuestions(): List<QuestionEntity>

    // 查找重复题目（根据题目文本判断）
    @Query("SELECT * FROM questions WHERE deck_id = :deckId AND status = 'ready' AND question_text = :questionText LIMIT 1")
    suspend fun findDuplicateQuestion(deckId: Long, questionText: String): QuestionEntity?

    @Query("SELECT * FROM questions WHERE deck_id = :deckId AND external_id = :externalId AND content_revision = :revision LIMIT 1")
    suspend fun findGenerated(deckId: Long, externalId: String, revision: Int): QuestionEntity?

    @Query("UPDATE questions SET status = 'retired' WHERE deck_id = :deckId AND external_id = :externalId AND content_revision < :revision")
    suspend fun retirePrevious(deckId: Long, externalId: String, revision: Int)

    @Query("SELECT * FROM questions WHERE deck_id = :deckId AND external_id = :externalId ORDER BY content_revision DESC")
    suspend fun getGeneratedRevisions(deckId: Long, externalId: String): List<QuestionEntity>

    // 搜索题目（根据关键字搜索题目文本）
    @Query("SELECT * FROM questions WHERE deck_id = :deckId AND status = 'ready' AND question_text LIKE '%' || :keyword || '%' ORDER BY created_at DESC")
    suspend fun searchQuestions(deckId: Long, keyword: String): List<QuestionEntity>
}

