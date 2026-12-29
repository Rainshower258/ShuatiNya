package com.example.english.data.service

import com.example.english.data.database.dao.WordDao
import com.example.english.data.database.entity.WordEntity
import com.example.english.data.model.ChoiceOption
import com.example.english.data.model.Word

/** Shared by planned study and the review center. Called inside the session write transaction. */
class WordTraining(private val wordDao: WordDao) {
    suspend fun choices(word: Word): List<ChoiceOption> {
        val choices = mutableListOf(ChoiceOption(word.chinese, word.phonetic, word.partOfSpeech, true))
        val seen = mutableSetOf(word.chinese.trim())
        fun append(rows: List<WordEntity>) {
            for (row in rows) {
                if (choices.size == 4) break
                if (seen.add(row.chinese.trim())) choices.add(ChoiceOption(row.chinese, row.phonetic, row.partOfSpeech, false))
            }
        }
        append(wordDao.getRandomWordsFromSameDeck(word.deckId, word.id, 3))
        // Never borrow distractors from another deck.
        if (choices.size < 4) {
            choices.addAll(DefaultChoicesPool.getRandomDefaults(7, word.chinese)
                .filter { seen.add(it.text.trim()) }.take(4 - choices.size))
        }
        return choices.shuffled()
    }

    suspend fun record(word: Word, isCorrect: Boolean) {
        val wordEntity = requireNotNull(wordDao.getWordById(word.id)) { "词条已移除" }
        check(wordEntity.deckId == word.deckId && wordEntity.createdAt == word.createdAt) { "词条已变化" }
        val currentTime = System.currentTimeMillis()

        // 如果是首次学习（firstLearnDate为0），初始化复习信息
        val affected = if (wordEntity.firstLearnDate == 0L) {
            val (reviewStage, nextReviewTime) = ReviewManager.initializeReview()
            wordDao.updateWordFirstLearn(
                wordId = word.id,
                learnDate = currentTime,
                stage = reviewStage,
                nextReviewTime = nextReviewTime,
                lastReviewTime = currentTime
            )
        } else {
            // 已经学习过，根据本次结果更新复习计划
            val (newStage, newNextReviewTime) = if (isCorrect) {
                ReviewManager.updateReviewRemembered(wordEntity.firstLearnDate, wordEntity.reviewStage)
            } else {
                ReviewManager.updateReviewForgotten(wordEntity.firstLearnDate)
            }

            if (isCorrect) {
                wordDao.updateWordReviewRemembered(
                    wordId = word.id,
                    stage = newStage,
                    nextReviewTime = newNextReviewTime,
                    lastReviewTime = currentTime
                )
            } else {
                wordDao.updateWordReviewForgotten(
                    wordId = word.id,
                    stage = newStage,
                    nextReviewTime = newNextReviewTime,
                    lastReviewTime = currentTime
                )
            }
        }
        check(affected == 1) { "词条已变化，请重新开始" }
    }
}
