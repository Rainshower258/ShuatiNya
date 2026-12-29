package com.example.english.data.parser

object LocalText {
    // Only normalize field labels. Never infer missing answers or rewrite the question.
    private val typeLabel = Regex("""(?m)^[ \t]*[题題]型\s*[:：]""")
    private val stemLabel = Regex("""(?m)^[ \t]*[题題]目\s*[:：]""")
    private val optionLabel = Regex("""(?m)^[ \t]*[选選][项項顶]{1,2}\s*([A-D])\s*[:：]""")
    fun questions(source: String): String {
        val text = source.removePrefix("\uFEFF").trim()
            .replace(typeLabel, "题型：").replace(stemLabel, "题目：")
            .replace(optionLabel, "选项$1：")
        if ("<Q>" in text || "</Q>" in text || !text.startsWith("题型：")) return text
        return text.split(Regex("(?m)(?=^题型：)")).filter { it.isNotBlank() }
            .joinToString("\n\n") { "<Q>\n${it.trim()}\n</Q>" }
    }

    private fun row(line: String, sep: Char): List<String> {
        val out = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i++]
            when {
                c == '"' && quoted && line.getOrNull(i) == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == sep && !quoted -> { out.add(field.toString().trim()); field.clear() }
                else -> field.append(c)
            }
        }
        require(!quoted) { "引号未闭合，暂不支持跨行单元格" }
        return out + field.toString().trim()
    }

    fun words(raw: String, format: String): String {
        val data = raw.removePrefix("\uFEFF").trimEnd('\n','\r')
        if (format == "txt") return data
        val sep = if (format == "tsv") '\t' else ','
        val rows = data.lines().filter { it.isNotBlank() }.map { row(it, sep) }
        val first = rows.firstOrNull()?.firstOrNull()?.lowercase()
        val header = first in listOf("英文","english","word") &&
            rows[0].getOrNull(1)?.lowercase() in listOf("中文","中文对照","chinese","meaning")
        return rows.mapIndexedNotNull { index, fields ->
            if (index == 0 && header) return@mapIndexedNotNull null
            require(fields.size in 3..4 && fields.take(3).none(String::isBlank) &&
                fields.none { "<W>" in it || "</W>" in it }) { "第 ${index+1} 行需要英文、中文、词性，音标选填" }
            "<W>\n英文：${fields[0]}\n中文对照：${fields[1]}\n词性：${fields[2]}\n音标：${fields.getOrNull(3).orEmpty()}\n</W>"
        }.joinToString("\n\n")
    }
}
