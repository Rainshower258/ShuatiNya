package com.example.english.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.english.EnglishApp
import com.example.english.data.repository.BackupInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class BackupAction(val label: String) { RESTORE("恢复"), REPAIR("修复权限"), DELETE("删除") }
data class BackupRequest(val item: BackupInfo, val action: BackupAction)
data class BackupUi(
    val files: List<BackupInfo> = emptyList(),
    val request: BackupRequest? = null,
    val busy: Boolean = false,
    val message: String = ""
)

class BackupViewModel(app: Application) : AndroidViewModel(app) {
    private val store = (app as EnglishApp).services.backups
    private val mutable = MutableStateFlow(BackupUi())
    val state = mutable.asStateFlow()
    val path get() = store.directory.path

    fun select(request: BackupRequest?) {
        if (!mutable.value.busy) mutable.value = mutable.value.copy(request = request)
    }

    fun confirm() {
        val request = mutable.value.request ?: return
        val item = request.item
        execute {
            when (request.action) {
                BackupAction.RESTORE -> "恢复完成，恢复前的数据已另存为 " + store.restore(item)
                BackupAction.REPAIR -> { store.repair(item); "备份已校验并替换" }
                BackupAction.DELETE -> { store.delete(item); "已删除 ${item.name}" }
            }
        }
    }

    fun refresh() = execute { mutable.value.message }
    fun create() = execute { "备份成功 · " + store.create() }

    private fun execute(block: suspend () -> String) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, request = null)
        viewModelScope.launch {
            try {
                val message = block()
                mutable.value = BackupUi(store.list(), message = message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutable.value = mutable.value.copy(busy = false, message = "操作失败 · ${e.message}")
            }
        }
    }
}
