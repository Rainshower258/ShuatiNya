package com.example.english.data.parser

import com.example.english.data.model.Question
import com.example.english.data.model.QuestionType

/** Shared by import, editor, candidate review and grading of legacy answers. */
object QuestionRules {
    fun canonicalAnswer(type: QuestionType, raw: String): String {
        val value = raw.trim()
        require(value.isNotEmpty()) { "答案缺失" }
        if (type == QuestionType.TRUE_FALSE) {
            return when (value.lowercase()) {
                "正确", "true", "对", "√" -> "true"
                "错误", "false", "错", "×" -> "false"
                else -> error("判断题答案无效")
            }
        }
        val ids = value.uppercase().filterNot { it.isWhitespace() || it in ",，、" }
        require(ids.isNotEmpty() && ids.all { it in 'A'..'D' }) { "答案只能使用 A 至 D" }
        require(ids.toSet().size == ids.length) { "答案重复" }
        require(if (type == QuestionType.SINGLE_CHOICE) ids.length == 1 else ids.length >= 2) { "答案数量不符合题型" }
        return ids.toList().sorted().joinToString("")
    }

    fun normalize(q: Question): Question {
        val stem = q.questionText.trim()
        require(stem.isNotBlank()) { "题干缺失" }
        val answer = canonicalAnswer(q.questionType, q.correctAnswer)
        val options = listOf(q.optionA, q.optionB, q.optionC, q.optionD).map { it?.trim()?.ifEmpty { null } }
        val present = options.filterNotNull()
        if (q.questionType == QuestionType.TRUE_FALSE) {
            require(present.isEmpty()) { "判断题不应有选项" }
        } else {
            require(present.size >= 2 && options.take(present.size).none { it == null }) { "请从 A 起连续填写至少两个选项" }
            require(present.distinct().size == present.size) { "选项不能重复" }
            require(answer.all { options[it - 'A'] != null }) { "答案与选项不对应" }
        }
        return q.copy(questionText = stem, correctAnswer = answer, optionA = options[0],
            optionB = options[1], optionC = options[2], optionD = options[3])
    }
}
