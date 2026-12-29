package com.example.english.ui.screens.import_questions

import com.example.english.data.parser.CandidateValidation
import org.json.JSONArray
import org.json.JSONObject

data class EditableOption(val id: String, val text: String)

/** Only immutable values leave the JSON boundary. In particular, re-opening a
 * malformed draft must never attempt a required JSON read from Compose. */
data class AiCandidate(
    val payload: String,
    val approved: Boolean = false,
    val changed: Boolean = false
) {
    val json get() = JSONObject(payload)
    val id: String
    val stem: String
    val explanation: String
    val typeLabel: String
    val options: List<EditableOption>
    val references: List<String>
    val review: String
    private val answer: String
    private val error: String?

    init {
        val q = json
        id = q.optString("id")
        stem = q.opt("stem") as? String ?: ""
        explanation = q.opt("explanation") as? String ?: ""
        typeLabel = when (q.optString("type")) {
            "true_false" -> "判断"
            "multiple_choice" -> "多选"
            "single_choice" -> "单选"
            else -> "未知题型"
        }
        val items = q.optJSONArray("options") ?: JSONArray()
        options = (0 until items.length()).map { i ->
            val option = items.optJSONObject(i)
            EditableOption(option?.optString("id").orEmpty(), option?.opt("text") as? String ?: "")
        }
        val sources = q.optJSONArray(if (changed) "previous_sources" else "sources") ?: JSONArray()
        references = buildList {
            val reasons = q.optJSONObject("option_explanations")
            if (!changed) options.forEach { option ->
                val reason = reasons?.opt(option.id) as? String
                if (!reason.isNullOrBlank()) add("${option.id} · $reason")
            }
            for (i in 0 until sources.length()) {
                val source = sources.optJSONObject(i) ?: continue
                val page = if (source.isNull("page")) "" else "第 ${source.optInt("page")} 页 / 图 · "
                add(page + (if (changed) "修改前的引用，供对照：" else "原文依据：") + source.optString("quote"))
                if (!changed && source.has("answer_quote")) add(source.optString("answer_quote"))
            }
        }
        answer = when (val a = q.opt("answer")) {
            is JSONArray -> (0 until a.length()).joinToString("") { a.optString(it) }
            is Boolean -> a.toString()
            else -> if (changed) q.optString("invalid_input") else ""
        }
        error = CandidateValidation.problem(q)
        review = when {
            changed -> "人工修订，原验证已失效。请逐项核对后再勾选。"
            error != null -> "候选题待修订"
            q.optString("status") == "ready" -> "模型已复核，请对照原文确认"
            else -> "模型未通过全部检查，请逐项核对"
        }
    }

    fun answerText() = answer
    fun problem() = error

    fun edit(field: String, value: String): AiCandidate {
        val q = json
        when {
            field.startsWith("option:") ->
                q.optJSONArray("options")?.optJSONObject(field.substringAfter(":").toInt())?.put("text", value)
            field == "answer" -> {
                q.remove("invalid_input")
                if (q.optString("type") == "true_false") {
                    q.put("answer", when (value.trim().lowercase()) {
                        "true", "正确", "对", "√" -> true
                        "false", "错误", "错", "×" -> false
                        else -> JSONObject.NULL
                    })
                    if (q.isNull("answer")) q.put("invalid_input", value)
                } else {
                    val ids = value.uppercase().filterNot { it.isWhitespace() || it in ",，、" }
                    q.put("answer", JSONArray(ids.map { it.toString() }))
                }
            }
            else -> q.put(field, value)
        }
        invalidate(q)
        return AiCandidate(q.toString(), changed = true)
    }

    companion object {
        private fun invalidate(q: JSONObject) {
            if (q.has("sources")) q.put("previous_sources", q.remove("sources"))
            q.put("manual_revision", true).put("origin", "user_edited")
                .put("answer_origin", "user").put("source_verified", false)
                .put("status", "needs_review")
            for (key in listOf("audit","answer_quote","answer_input","quote","quote_method","option_explanations")) q.remove(key)
        }

        fun restore(value: JSONObject?, changed: Boolean = false): AiCandidate? {
            if (value == null || (value.opt("id") as? String).isNullOrBlank()) return null
            val manual = changed || value.optInt("binding_version") < 2
            return runCatching {
                val copy = JSONObject(value.toString())
                if (manual) invalidate(copy)
                AiCandidate(copy.toString(), changed = manual)
            }.getOrNull()
        }
    }
}
