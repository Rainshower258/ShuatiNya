package com.example.english.data.parser

import com.example.english.data.model.Question
import com.example.english.data.model.QuestionType

/**
 * 题目解析器
 * 支持解析包含以下格式的文本（不含解析字段）
 */
class QuestionParser {

    companion object {
        // 支持的格式提示信息
        val SUPPORTED_FORMATS = """
支持的题目导入格式：

【标记格式】每个题目必须用 <Q> 和 </Q> 包裹：

1. 单选题格式：
<Q>
题型：单选
题目：What is the capital of France?
选项A：London
选项B：Paris
选项C：Berlin
选项D：Madrid
正确答案：B
</Q>

2. 多选题格式：
<Q>
题型：多选
题目：Which of the following are programming languages?
选项A：Python
选项B：HTML
选项C：Java
选项D：CSS
正确答案：AC
</Q>

3. 判断题格式：
<Q>
题型：判断
题目：The Earth is flat.
正确答案：false
</Q>

【注意事项】
- <Q> 和 </Q> 必须独占一行
- 题型必须是：单选、多选、判断
- 单选和多选题必须提供选项A和B，选项C和D可选
- 判断题的答案为：true/false 或 正确/错误
- 多选题的正确答案用字母连写，如：AC、ABD
- 支持中文内容，自动处理UTF-8编码
        """.trimIndent()

        /**
         * 获取AI Prompt（用于复制）
         */
        fun getAIPrompt(): String {
            return """
请生成题目并按照以下格式输出，每个题目必须用 <Q> 和 </Q> 标记包裹。

【单选题格式】
<Q>
题型：单选
题目：[题目内容]
选项A：[选项内容]
选项B：[选项内容]
选项C：[选项内容]
选项D：[选项内容]
正确答案：[A/B/C/D]
</Q>

【多选题格式】
<Q>
题型：多选
题目：[题目内容]
选项A：[选项内容]
选项B：[选项内容]
选项C：[选项内容]
选项D：[选项内容]
正确答案：[如AC、BD等]
</Q>

【判断题格式】
<Q>
题型：判断
题目：[题目内容]
正确答案：[true/false]
</Q>

注意：
1. <Q>和</Q>必须独占一行
2. 字段间不要有空行
3. 题型必须是：单选、多选、判断
4. 多选题答案用字母连写（如AC）
5. 判断题答案用true或false
            """.trimIndent()
        }
    }

    data class ParseResult(val questions: List<Question>, val errors: List<String>)

    fun parseText(text: String, deckId: Long): List<Question> = parseDetailed(text, deckId).questions

    fun parseDetailed(text: String, deckId: Long): ParseResult {
        val questions = mutableListOf<Question>()
        val errors = mutableListOf<String>()
        val matches = "<Q>(.*?)</Q>".toRegex(RegexOption.DOT_MATCHES_ALL).findAll(text).toList()
        if (matches.isEmpty()) errors.add("没有找到完整的<Q>题目块")
        if ("<Q>".toRegex().findAll(text).count() != matches.size || "</Q>".toRegex().findAll(text).count() != matches.size)
            errors.add("存在未闭合或多余的题目标记")
        for ((index, match) in matches.withIndex()) {
            try {
                val fields = linkedMapOf<String,String>()
                var active: String? = null
                for (line in match.groupValues[1].trim().lines()) {
                    val field = "^(题型|题目|选项[A-Z]|正确答案|解析)[:：](.*)$".toRegex().matchEntire(line.trim())
                    if (field != null) {
                        active = field.groupValues[1]
                        require(!fields.containsKey(active)) { "重复字段：$active" }
                        fields[active] = field.groupValues[2].trim()
                    } else if (active != null) fields[active] = fields[active] + "\n" + line
                }
                val kind = when (fields["题型"]) {
                    "单选", "single" -> QuestionType.SINGLE_CHOICE
                    "多选", "multiple" -> QuestionType.MULTIPLE_CHOICE
                    "判断", "truefalse", "true/false" -> QuestionType.TRUE_FALSE
                    else -> error("未知题型")
                }
                val stem = fields["题目"]?.trim().orEmpty()
                require(stem.isNotBlank()) { "题干缺失" }
                val rawAnswer = fields["正确答案"]?.trim().orEmpty()
                require(rawAnswer.isNotBlank()) { "答案缺失" }
                require(fields.keys.none { it.startsWith("选项") && it !in listOf("选项A","选项B","选项C","选项D") }) { "不支持四个以上选项" }
                val question = Question(
                    deckId = deckId, questionType = kind, questionText = stem,
                    optionA = fields["选项A"], optionB = fields["选项B"],
                    optionC = fields["选项C"], optionD = fields["选项D"],
                    correctAnswer = rawAnswer, explanation = fields["解析"].orEmpty()
                )
                questions.add(QuestionRules.normalize(question))
            } catch(e: IllegalArgumentException) { errors.add("第${index+1}题：${e.message}")
            } catch(e: IllegalStateException) { errors.add("第${index+1}题：${e.message}") }
        }
        return ParseResult(questions, errors)
    }
}
