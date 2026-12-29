package com.example.english.ui.screens.import_questions

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.english.EnglishApp
import com.example.english.data.repository.ConfirmedCandidate
import com.example.english.ai.source.SourceDocumentManifest
import com.example.english.ai.source.SourceManifestJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import org.json.JSONArray
import com.example.english.ai.LocalJobs

data class AiImportState(
    val text: String = "",
    val mode: String = "extract",
    val count: String = "3",
    val jobId: String = "",
    val candidates: List<AiCandidate> = emptyList(),
    val busy: Boolean = false,
    val message: String = "",
    val insertedIds: List<Long> = emptyList(),
    val document: SourceDocumentManifest? = null,
    val pageEdits: Map<String, String> = emptyMap()
) {
    val unconfirmed get() = pageEdits.isNotEmpty() || document?.blocks?.any { !it.clean } == true
}

class AiImportViewModel(app: Application, private val deckId: Long): AndroidViewModel(app) {
    private val writer = (app as EnglishApp).services.candidates
    private val prefs=app.getSharedPreferences("nya_text_pipeline",0)
    private val key="draft_$deckId"
    private val _state=MutableStateFlow(load())
    val state=_state.asStateFlow()
    private fun load(): AiImportState = try {
        val j=JSONObject(prefs.getString(key,"{}") ?: "{}")
        val list=j.optJSONArray("candidates") ?: JSONArray()
        AiImportState(text=j.optString("text"),mode=j.optString("mode","extract"),count=j.optString("count","3"),
            jobId = j.optString("job_id"),
            document = j.optJSONObject("manifest")?.let(SourceManifestJson::fromJson),
            pageEdits = j.optJSONObject("page_edits")?.let { changes ->
                changes.keys().asSequence().associateWith { changes.getString(it) }
            }.orEmpty(),
            candidates = (0 until list.length()).mapNotNull {
                val saved = list.optJSONObject(it) ?: return@mapNotNull null
                val q = saved.optJSONObject("payload") ?: return@mapNotNull null
                AiCandidate.restore(q, saved.optBoolean("changed"))
            }.distinctBy { it.id })
    } catch (_: Exception) { AiImportState(message="草稿无法读取，可重新提交资料") }
    private fun save() {
        val s=_state.value
        prefs.edit().putString(key,JSONObject().put("text",s.text).put("mode",s.mode).put("count",s.count)
            .put("manifest",s.document?.let(SourceManifestJson::toJson))
            .put("page_edits", JSONObject(s.pageEdits))
            .put("job_id",s.jobId).put("candidates",JSONArray(s.candidates.map {
                JSONObject().put("payload",it.json).put("approved",it.approved).put("changed",it.changed) })).toString()).apply()
    }
    fun setDocument(doc: SourceDocumentManifest) {
        if (state.value.busy) return
        replaceDocument(doc, emptyMap())
    }

    private fun replaceDocument(document: SourceDocumentManifest, edits: Map<String, String>) {
        val old = state.value
        _state.value = AiImportState(
            text = document.promptText(), mode = old.mode, count = old.count,
            document = document, pageEdits = edits
        )
        save()
    }

    fun editPage(id: String, value: String) {
        val old = state.value
        if (old.busy) return
        val doc = old.document ?: return
        val block = doc.blocks.singleOrNull { it.blockId == id } ?: return
        val edits = if (value == block.text) old.pageEdits - id else old.pageEdits + (id to value)
        replaceDocument(doc, edits)
    }

    fun confirmPage(id: String) {
        val old = state.value
        if (old.busy) return
        val doc = old.document ?: return
        val block = doc.blocks.singleOrNull { it.blockId == id } ?: return
        val value = old.pageEdits[id] ?: block.text
        if (value.isNotBlank()) replaceDocument(doc.revise(id, value), old.pageEdits - id)
    }

    fun input(text: String? = null, mode: String? = null, count: String? = null) {
        val old = state.value
        if (old.busy) return
        _state.value = AiImportState(
            text = text ?: old.text, mode = mode ?: old.mode, count = count ?: old.count,
            document = if (text == null) old.document else null,
            pageEdits = if (text == null) old.pageEdits else emptyMap()
        )
        save()
    }

    fun edit(id:String,field:String,value:String) {
        if(_state.value.busy) return
        _state.value=_state.value.copy(candidates=_state.value.candidates.map { if(it.id==id) it.edit(field,value) else it },insertedIds=emptyList())
        save()
    }
    fun approve(id:String,approved:Boolean) {
        _state.value=_state.value.copy(candidates=_state.value.candidates.map { if(it.id==id) it.copy(approved=approved && it.problem()==null) else it })
        save()
    }
    fun remove(id: String) {
        val rest = _state.value.candidates.filterNot { it.id == id }
        _state.value = _state.value.copy(candidates=rest, insertedIds=emptyList(), jobId=if(rest.isEmpty()) "" else _state.value.jobId)
        save()
    }
    fun generate() {
        val initial=_state.value
        if(initial.busy) return
        if (initial.unconfirmed) {
            _state.value = initial.copy(message = "请先逐页核对识别内容")
            return
        }
        val count=initial.count.toIntOrNull()
        if(initial.text.isBlank() || initial.text.length>20000 || count == null || count !in 1..30) {
            _state.value=initial.copy(message="请填写1至20000字资料和1至30道题数");return
        }

        _state.value=initial.copy(busy=true,message="正在保存生成任务…",insertedIds=emptyList())
        viewModelScope.launch {
            try {
                val id=withContext(Dispatchers.IO) { LocalJobs.create(getApplication(),initial.text,initial.mode,count,deckId,initial.document) }
                _state.value=_state.value.copy(jobId=id,candidates=emptyList());save()
                poll()
            } catch(e: CancellationException) { throw e
            } catch(e: Exception) { _state.value=_state.value.copy(message=e.message?:"生成失败")
            } finally { _state.value=_state.value.copy(busy=false);save() }
        }
    }
    fun resume(retry:Boolean=false) {
        if(_state.value.busy || _state.value.unconfirmed || _state.value.jobId.isBlank()) return
        _state.value=_state.value.copy(busy=true,message="正在恢复任务…")
        viewModelScope.launch {
            try {
                if(retry) withContext(Dispatchers.IO) {
                    val job=LocalJobs.read(getApplication(),_state.value.jobId)
                    if(job.getString("state")=="failed") {
                        job.put("state","queued").put("message","等待重试").put("deadline",System.currentTimeMillis()+600000)
                        LocalJobs.save(getApplication(),_state.value.jobId,job)
                        LocalJobs.enqueue(getApplication(),_state.value.jobId)
                    }
                }
                poll()
            } catch(e: CancellationException) { throw e
            } catch(e: Exception) { _state.value=_state.value.copy(message="无法恢复本机任务，请重新生成")
            } finally { _state.value=_state.value.copy(busy=false);save() }
        }
    }
    private suspend fun poll() {
        val id=_state.value.jobId
        repeat(300) {
            val job=withContext(Dispatchers.IO) { LocalJobs.read(getApplication(),id) }
            when(job.getString("state")) {
                "completed" -> {
                    if(_state.value.candidates.isEmpty()) {
                        val questions=job.getJSONObject("result").getJSONObject("bank").getJSONArray("questions")
                        _state.value=_state.value.copy(candidates=(0 until questions.length()).mapNotNull { AiCandidate.restore(questions.optJSONObject(it)) }.distinctBy { it.id })
                    }
                    _state.value=_state.value.copy(message="已生成，请逐题核对后入库。模型复核不等同人工审核。");save();return
                }
                "failed" -> { _state.value=_state.value.copy(message="生成失败：${job.optString("message")}。可重试或调整资料重新生成。");return }
                else -> _state.value=_state.value.copy(message=job.optString("message")+" 任务保存在手机，返回后可恢复查询。")
            }
            delay(2000)
        }
        _state.value=_state.value.copy(message="等待较久，任务仍保存在手机，可稍后恢复查询")
    }
    fun importApproved() {
        val s=_state.value
        val approved=s.candidates.filter { it.approved }
        if(s.busy || s.unconfirmed || approved.isEmpty()) { _state.value=s.copy(message="请先核对并勾选题目");return }
        val error=approved.mapNotNull { it.problem() }.firstOrNull()
        if(error!=null) { _state.value=s.copy(message=error);return }
        _state.value=s.copy(busy=true)
        viewModelScope.launch {
            try {
                val inserted = withContext(Dispatchers.IO) {
                    writer.insertBatch(deckId, approved.map { ConfirmedCandidate(it.payload, it.changed) })
                }
                _state.value=_state.value.copy(insertedIds=inserted,message="入库完成：新增${inserted.size}题，重复题自动跳过")
            } catch(e: CancellationException) { throw e
            } catch(e:Exception) { _state.value=_state.value.copy(message="入库失败：${e.message}")
            } finally { _state.value=_state.value.copy(busy=false);save() }
        }
    }
}

class AiImportFactory(private val app:Application,private val deckId:Long):ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST") override fun <T:ViewModel> create(modelClass:Class<T>):T = AiImportViewModel(app,deckId) as T
}
