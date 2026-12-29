package com.example.english.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.english.data.repository.DeckRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class LibraryState<T>(
    val deckName: String = "",
    val searchKeyword: String = "",
    val visible: List<T> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val pending: List<T> = emptyList(),
    val isLoading: Boolean = true,
    val writing: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null
)

/** One Main-owned projection for both libraries. Never use a stale query to decide what to delete. */
abstract class LibraryViewModel<T>(
    private val decks: DeckRepository,
    private val observe: (Long) -> Flow<List<T>>,
    private val key: (T) -> Long,
    private val matches: (T, String) -> Boolean,
    private val save: suspend (T) -> Unit,
    private val delete: suspend (List<T>) -> Unit
) : ViewModel() {
    private val state = MutableStateFlow(LibraryState<T>())
    val uiState = state.asStateFlow()
    private var watch: Job? = null
    private var source: List<T> = emptyList()
    private var activeDeck: Long? = null

    fun load(deckId: Long) {
        if (activeDeck == deckId && watch?.isActive == true) return
        watch?.cancel()
        activeDeck = deckId
        source = emptyList()
        state.value = LibraryState()
        watch = viewModelScope.launch {
            try {
                val name = decks.getDeckById(deckId)?.name.orEmpty()
                state.update { it.copy(deckName = name) }
                observe(deckId).collect { rows ->
                    source = rows.toList()
                    project(state.value.searchKeyword)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.update { it.copy(isLoading = false, errorMessage = e.message ?: "读取失败") }
            }
        }
    }

    private fun project(keyword: String) {
        val previous = state.value
        val term = keyword.trim()
        val rows = if (term.isEmpty()) source else source.filter { matches(it, term) }
        val unchanged = previous.visible.associateBy(key)
        val selected = if (keyword != previous.searchKeyword) emptySet() else rows
            .filter { key(it) in previous.selected && unchanged[key(it)] == it }
            .mapTo(mutableSetOf(), key)
        val cancelled = previous.pending.any { key(it) !in selected }
        state.value = previous.copy(
            isLoading = false, searchKeyword = keyword, visible = rows, selected = selected,
            pending = if (cancelled) emptyList() else previous.pending,
            errorMessage = if (cancelled) "内容已变化，请重新选择" else previous.errorMessage
        )
    }

    fun onSearchKeywordChange(value: String) = project(value)
    fun toggle(id: Long) = state.update { s ->
        if (s.writing || s.visible.none { key(it) == id }) s
        else s.copy(selected = if (id in s.selected) s.selected - id else s.selected + id)
    }
    fun selectAll() = state.update { s -> s.copy(selected = s.visible.mapTo(mutableSetOf(), key)) }
    fun clearSelection() = state.update { it.copy(selected = emptySet(), pending = emptyList()) }
    fun requestDelete() = state.update { s -> s.copy(pending = s.visible.filter { key(it) in s.selected }) }
    fun cancelDelete() = state.update { it.copy(pending = emptyList()) }
    fun confirmDelete() {
        val snapshot = state.value.pending
        if (snapshot.isEmpty()) return
        write("已删除 ${snapshot.size} 项") { delete(snapshot) }
    }

    fun edit(item: T) = write("更新成功") { save(item) }
    private fun write(message: String, action: suspend () -> Unit) {
        if (state.value.writing) return
        state.update { it.copy(writing = true, pending = emptyList()) }
        viewModelScope.launch {
            try {
                action()
                state.update { it.copy(successMessage = message, selected = emptySet()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.update { it.copy(errorMessage = e.message ?: "操作失败") }
            } finally {
                state.update { it.copy(writing = false) }
            }
        }
    }
    fun clearMessage() = state.update { it.copy(errorMessage = null, successMessage = null) }
}
