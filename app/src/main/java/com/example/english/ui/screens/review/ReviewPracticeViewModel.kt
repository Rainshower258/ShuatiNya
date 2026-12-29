package com.example.english.ui.screens.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.example.english.data.database.AppDatabase
import com.example.english.data.database.dao.WordDao
import com.example.english.data.database.entity.toWord
import com.example.english.data.model.ChoiceOption
import com.example.english.data.model.ReviewWordState
import com.example.english.data.service.WordTraining
import com.example.english.util.DateTimeHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReviewRound(
    val words: List<ReviewWordState> = emptyList(),
    val index: Int = 0,
    val choices: List<ChoiceOption> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null
) {
    val item get() = words.getOrNull(index)
    val showAnswer get() = !busy && item?.isRemembered != null
    val finished get() = showAnswer && index == words.lastIndex && words.all { it.isRemembered != null }
}

class ReviewPracticeViewModel(
    private val dao: WordDao,
    private val database: AppDatabase? = null
) : ViewModel() {
    private val training = WordTraining(dao)
    private val epoch = database?.restoreEpoch?.value
    private val mutable = MutableStateFlow(ReviewRound())
    val state = mutable.asStateFlow()

    // Every action enters on Main and owns its snapshot through the awaited read/write.
    private fun command(block: suspend (ReviewRound) -> ReviewRound) {
        val old = state.value
        if (old.busy) return
        mutable.value = old.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                mutable.value = block(old).copy(busy = false, error = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.value = old.copy(error = "未能完成操作，请重试或返回重新开始")
            }
        }
    }

    private suspend fun prepare(round: ReviewRound): ReviewRound {
        val item = round.item ?: return round.copy(choices = emptyList())
        val choices = if (item.isRemembered == null) training.choices(item.word) else emptyList()
        return round.copy(choices = choices)
    }

    fun startReview(deckId: Long? = null) {
        if (state.value.words.isNotEmpty()) return
        command {
            val now = DateTimeHelper.getCurrentTimeMillis()
            val rows = if (deckId == null) dao.getWordsNeedReview(now) else dao.getWordsNeedReviewByDeck(deckId, now)
            prepare(ReviewRound(words = rows.map {
                ReviewWordState(
                    word = it.toWord(), reviewStage = it.reviewStage,
                    nextReviewDate = DateTimeHelper.formatDate(it.nextReviewTime),
                    reviewCount = it.correctCount + it.wrongCount
                )
            }))
        }
    }

    fun handleChoice(choice: ChoiceOption) {
        val round = state.value
        val item = round.item ?: return
        if (round.showAnswer || round.choices.none { it === choice }) return
        command {
            if (database == null) training.record(item.word, choice.isCorrect)
            else database.withTransaction {
                database.checkEpoch(requireNotNull(epoch))
                training.record(item.word, choice.isCorrect)
            }
            val updated = item.copy(isRemembered = choice.isCorrect)
            round.copy(words = round.words.mapIndexed { i, w -> if (i == round.index) updated else w },
                choices = emptyList())
        }
    }

    fun moveToNextWord() {
        val old = state.value
        if (old.showAnswer && old.index < old.words.lastIndex) command { prepare(it.copy(index = it.index + 1)) }
    }

    fun moveToPreviousWord() {
        if (state.value.index > 0) command { prepare(it.copy(index = it.index - 1)) }
    }
}

class ReviewPracticeViewModelFactory(private val database: AppDatabase) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(ReviewPracticeViewModel::class.java))
        return ReviewPracticeViewModel(database.wordDao(), database) as T
    }
}
