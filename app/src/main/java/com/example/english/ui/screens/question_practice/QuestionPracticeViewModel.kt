package com.example.english.ui.screens.question_practice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.english.data.model.QuestionStudyState
import com.example.english.data.service.QuestionPracticeService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class QuestionPracticeViewModel(
    private val practiceService: QuestionPracticeService
) : ViewModel() {

    private val _questions = MutableStateFlow<List<QuestionStudyState>>(emptyList())
    val questions: StateFlow<List<QuestionStudyState>> = _questions.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving = _saving.asStateFlow()
    private val _error = MutableStateFlow("")
    val error = _error.asStateFlow()
    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isCompleted = MutableStateFlow(false)
    val isCompleted: StateFlow<Boolean> = _isCompleted.asStateFlow()

    fun startPractice(deckId: Long, plannedCount: Int, mistakesOnly: Boolean = false, importedIds: List<Long>? = null) {
        if (_questions.value.isNotEmpty()) return
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val result = practiceService.startPracticeSession(deckId, plannedCount, mistakesOnly, importedIds)
                result.onFailure { _error.value = it.message ?: "无法加载题库，请返回重试" }.onSuccess { states ->
                    _questions.value = states
                    _currentIndex.value = 0
                    _isCompleted.value = false
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun submitAnswer(questionId: Long, answer: String) {
        val current = _questions.value.getOrNull(_currentIndex.value) ?: return
        if (_saving.value || current.isCompleted || current.question.id != questionId) return
        _saving.value = true
        _error.value = ""
        viewModelScope.launch {
            try {
                practiceService.submitAnswer(questionId, answer)
                _questions.value = practiceService.currentQuestions.value
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _error.value = "保存失败，请重新提交"
            } finally {
                _saving.value = false
            }
        }
    }

    fun moveToNext() {
        if (_saving.value || _questions.value.getOrNull(_currentIndex.value)?.isCompleted != true) return
        val nextIndex = _currentIndex.value + 1
        if (nextIndex < _questions.value.size) {
            _currentIndex.value = nextIndex
            practiceService.moveToNextQuestion()
        } else {
            _isCompleted.value = true
            practiceService.completePracticeSession()
        }
    }

    fun moveToPrevious() {
        val prevIndex = _currentIndex.value - 1
        if (prevIndex >= 0) {
            _currentIndex.value = prevIndex
            practiceService.moveToPreviousQuestion()
        }
    }
}

class QuestionPracticeViewModelFactory(
    private val practiceService: QuestionPracticeService
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(QuestionPracticeViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return QuestionPracticeViewModel(practiceService) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

