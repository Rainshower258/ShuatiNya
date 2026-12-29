package com.example.english.ui.screens.view_words

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.english.data.model.Word
import com.example.english.data.repository.DeckRepository
import com.example.english.data.repository.WordRepository
import com.example.english.ui.viewmodel.LibraryViewModel

class ViewWordsViewModel(
    wordRepository: WordRepository,
    deckRepository: DeckRepository
) : LibraryViewModel<Word>(
    decks = deckRepository,
    observe = wordRepository::getWordsByDeckId,
    key = Word::id,
    matches = { row, query -> row.english.contains(query, true) || row.chinese.contains(query, true) },
    save = wordRepository::updateWord,
    delete = wordRepository::deleteWords
)

class ViewWordsViewModelFactory(
    private val wordRepository: WordRepository,
    private val deckRepository: DeckRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ViewWordsViewModel::class.java)) {
            return ViewWordsViewModel(wordRepository, deckRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

