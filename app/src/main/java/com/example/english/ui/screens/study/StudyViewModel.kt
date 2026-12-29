package com.example.english.ui.screens.study

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.english.data.model.ChoiceOption
import com.example.english.data.repository.DeckRepository
import com.example.english.data.repository.WordRepository
import com.example.english.data.service.StudyService
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class StudyViewModel(
    private val studyService: StudyService,
    private val deckRepository: DeckRepository,
    private val wordRepository: WordRepository
) : ViewModel() {

    val state = studyService.state
    private val loading = MutableStateFlow(true)
    val isLoading = loading.asStateFlow()
    private val error = MutableStateFlow<String?>(null)
    val errorMessage = error.asStateFlow()
    private var started = false
    private var busy = false

    // Read-only projections for clients that use the original ViewModel API.
    val choices = state.map { it.choices }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val studyWords = state.map { it.words }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val currentWordIndex = state.map { it.index }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val currentPhase = state.map { it.phase }.stateIn(viewModelScope, SharingStarted.Eagerly, state.value.phase)

    // All screen commands enter on Main. No second command can cross a pending DAO call.
    private fun runCommand(block: suspend StudyService.() -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                error.value = null
                studyService.block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = e.message ?: "学习操作失败，请返回重试"
            } finally {
                loading.value = false
                busy = false
            }
        }
    }

    fun startStudySession(deckId: Long, plannedCount: Int) {
        if (started) return
        started = true
        runCommand { studyService.startStudySession(deckId, plannedCount).getOrThrow() }
    }

    fun handleChoice(choice: ChoiceOption) = runCommand { handleUserChoice(choice) }
    fun handlePhraseAnswer(userKnows: Boolean) = runCommand { studyService.handlePhraseAnswer(userKnows) }
    fun moveToNextWord() = runCommand { studyService.moveToNextWord() }
    fun moveToPreviousWord() = runCommand { studyService.moveToPreviousWord() }
    fun finishStudy() = runCommand { finishStudySession() }
}

// ViewModelFactory for StudyViewModel
class StudyViewModelFactory(
    private val studyService: StudyService,
    private val deckRepository: DeckRepository,
    private val wordRepository: WordRepository
) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(StudyViewModel::class.java)) {
            return StudyViewModel(studyService, deckRepository, wordRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
