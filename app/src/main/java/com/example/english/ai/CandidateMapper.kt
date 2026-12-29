package com.example.english.ai

import com.example.english.ai.source.SourceEvidence
import com.example.english.data.model.QuestionType
import com.example.english.data.parser.QuestionRules
import org.json.JSONArray
import org.json.JSONObject

internal object CandidateMapper {
    fun normalize(id: String, job: JSONObject, raw: JSONObject, plan: JSONObject): JSONArray {
        val input = raw.optJSONArray("questions") ?: error("模型未返回题目列表")
        require(input.length() in 1..job.getInt("count")) { "没有可处理题目或题数超出范围，请调整资料" }
        val source = SourceEvidence.manifest(job)
        val extract = job.getString("mode") == "extract"
        val goals = plan.optJSONArray("goals") ?: JSONArray()
        val result = JSONArray()
        for (i in 0 until input.length()) {
            val rawQuestion = input.optJSONObject(i) ?: continue
            // Model JSON cannot provide editor-only flags, approval state, IDs or provenance.
            val q = JSONObject()
            for (key in listOf("stem","type","options","answer","explanation","option_explanations",
                "concept_id","objective","quote","block_id","answer_quote")) {
                if (rawQuestion.has(key)) q.put(key, rawQuestion.opt(key))
            }
            q.put("binding_version", 2)
            val type = when (q.optString("type")) {
                "single_choice" -> QuestionType.SINGLE_CHOICE
                "multiple_choice" -> QuestionType.MULTIPLE_CHOICE
                "true_false" -> QuestionType.TRUE_FALSE
                else -> continue
            }
            val options = q.optJSONArray("options") ?: JSONArray()
            if (options.length() > 4 || (0 until options.length()).any { n ->
                options.optJSONObject(n)?.optString("id") !in listOf("A", "B", "C", "D")
            }) continue
            for (n in 0 until options.length()) {
                val item = options.getJSONObject(n)
                options.put(n, JSONObject().put("id",item.getString("id"))
                    .put("text",item.opt("text") as? String ?: ""))
            }
            q.put("stem", q.opt("stem") as? String ?: "")
                .put("explanation", q.opt("explanation") as? String ?: "")
                .put("options", options).put("id", "$id-q${i+1}").put("revision", 1)
                .put("origin", if (extract) "extracted" else "generated")
                .put("status", "needs_review")
            if (q.optJSONObject("option_explanations") == null) q.put("option_explanations", JSONObject())
            val issues = JSONArray()
            fun issue(code: String, reason: String) {
                issues.put(JSONObject().put("code",code).put("severity","blocker").put("reason",reason))
            }
            val answer = when (val value = q.opt("answer")) {
                is JSONArray -> (0 until value.length()).map { value.optString(it) }
                    .takeIf { ids -> ids.all { it in listOf("A","B","C","D") } }?.sorted()?.joinToString("")
                is Boolean -> value.toString()
                else -> null
            }
            var quote = (q.opt("quote") as? String).orEmpty().trim()
            if (!extract && quote.isEmpty() && type == QuestionType.SINGLE_CHOICE) {
                val option = (0 until options.length()).map { options.getJSONObject(it) }
                    .singleOrNull { it.optString("id") == answer }?.optString("text").orEmpty()
                val text = source.promptText()
                if (option.length >= 8 && text.contains(option) && text.indexOf(option) == text.lastIndexOf(option)) {
                    quote = option
                    q.put("quote_method", "unique_verbatim_option")
                }
            }
            q.put("quote",quote)
            val block = SourceEvidence.bind(q, source, quote, extract)
            if (block == null) issue("source_unmatched","出处不唯一、识别未核对或原文无法定位")
            val label = (q.opt("answer_quote") as? String).orEmpty()
            val marked = runCatching {
                QuestionRules.canonicalAnswer(type,label.substringAfterLast('：').substringAfterLast(':').trimEnd('.', '。'))
            }.getOrNull()
            val unit = if (extract && block != null) SourceEvidence.unit(block.text, q.getString("stem")) else null
            val matched = !extract || (unit != null && SourceEvidence.matchesOptions(unit, options))
            val exactAnswer = !extract || (unit?.markedAnswer != null && unit.markedAnswer == label.trim() && marked == answer)
            if (!matched) {
                q.put("source_verified", false)
                issue("option_mismatch", "选项与原文不符，请对照原题修订")
            }
            if (answer == null || !exactAnswer) {
                q.put("answer", JSONObject.NULL).put("answer_origin", "missing")
                if (extract) q.put("source_verified", false)
                issue("answer_missing", "未定位到本题答案，请人工核对")
            } else {
                if (type != QuestionType.TRUE_FALSE) q.put("answer", JSONArray(answer.map { it.toString() }))
                q.put("answer_origin", if (!matched) "unconfirmed" else if (extract) "source" else "generated")
                if (extract && matched) q.getJSONArray("sources").getJSONObject(0).put("answer_quote", label)
            }
            val goal = (0 until goals.length()).mapNotNull { goals.optJSONObject(it) }
                .firstOrNull { it.optString("concept_id") == q.optString("concept_id") }
            q.put("cognitive_level", goal?.optString("cognitive_level") ?: JSONObject.NULL)
            result.put(q.put("issues", issues))
        }
        require(result.length() > 0) { "没有结构可用的题目，请调整资料后重试" }
        return result
    }
}
