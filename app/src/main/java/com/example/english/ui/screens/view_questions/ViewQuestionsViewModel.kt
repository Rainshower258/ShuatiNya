package com.example.english.ui.screens.view_questions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.english.data.model.Question
import com.example.english.data.repository.DeckRepository
import com.example.english.data.repository.QuestionRepository
import com.example.english.ui.viewmodel.LibraryViewModel

class ViewQuestionsViewModel(
    questionRepository: QuestionRepository,
    deckRepository: DeckRepository
) : LibraryViewModel<Question>(
    decks = deckRepository,
    observe = questionRepository::getQuestionsByDeckId,
    key = Question::id,
    matches = { row, query -> row.questionText.contains(query, true) },
    save = questionRepository::updateQuestion,
    delete = questionRepository::deleteQuestions
)

class ViewQuestionsViewModelFactory(
    private val questionRepository: QuestionRepository,
    private val deckRepository: DeckRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ViewQuestionsViewModel::class.java)) {
            return ViewQuestionsViewModel(questionRepository, deckRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

