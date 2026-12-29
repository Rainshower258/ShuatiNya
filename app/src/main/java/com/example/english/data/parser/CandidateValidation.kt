package com.example.english.data.parser

import com.example.english.data.model.Question
import com.example.english.data.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject

/** All entry points keep incomplete drafts editable, but only valid content becomes a Question. */
object CandidateValidation {
    fun toQuestion(q: JSONObject, deckId: Long): Question {
        val manual = q.optBoolean("manual_revision") && !q.optBoolean("source_verified")
        val source = q.optJSONArray(if (manual) "previous_sources" else "sources")?.optJSONObject(0)
        require((manual || q.optBoolean("source_verified")) && source != null &&
            source.optString("quality") == "clean" && source.optString("quote").isNotBlank()) {
            "请对照原件修订，或重新提取原题"
        }
        val type = when (q.optString("type")) {
            "true_false" -> QuestionType.TRUE_FALSE
            "single_choice" -> QuestionType.SINGLE_CHOICE
            "multiple_choice" -> QuestionType.MULTIPLE_CHOICE
            else -> error("不支持的题型")
        }
        val options = q.optJSONArray("options") ?: error("选项缺失")
        val items = (0 until options.length()).associate { i ->
            val option = options.optJSONObject(i) ?: error("选项格式无效")
            val id = option.optString("id")
            require(id in listOf("A", "B", "C", "D")) { "选项编号无效" }
            val text = option.opt("text") as? String
            require(!text.isNullOrBlank()) { "选项 $id 为空" }
            id to text
        }
        require(items.size == options.length()) { "选项编号重复" }
        val answer = when (val raw = q.opt("answer")) {
            is Boolean -> {
                require(type == QuestionType.TRUE_FALSE)
                raw.toString()
            }
            is JSONArray -> {
                require(type != QuestionType.TRUE_FALSE)
                (0 until raw.length()).joinToString("") {
                    val value = raw.opt(it) as? String
                    require(value != null && value in items) { "答案与选项不对应" }
                    value
                }
            }
            else -> error("缺少有效答案，请核对后填写")
        }
        return QuestionRules.normalize(Question(
            deckId = deckId, questionType = type, questionText = q.opt("stem") as? String ?: "",
            correctAnswer = answer, optionA = items["A"], optionB = items["B"],
            optionC = items["C"], optionD = items["D"], explanation = q.optString("explanation"),
            externalId = q.getString("id"), sourceJson = if (manual) "[]" else q.getJSONArray("sources").toString(),
            origin = q.optString("origin", "user_edited")
        ))
    }

    fun problem(q: JSONObject): String? = runCatching { toQuestion(q, 0) }
        .exceptionOrNull()?.let { it.message ?: "题目结构无效" }
}
