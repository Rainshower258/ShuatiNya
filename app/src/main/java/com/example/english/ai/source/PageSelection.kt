package com.example.english.ai.source

/**
 * 解析 1 基物理页选择，例如 `1-10,12`。
 * 任何越界、重复、格式错误都返回明确错误，绝不静默跳页。
 */
object PageSelection {
    private val partRegex = Regex("^(\\d+)(?:-(\\d+))?$")

    data class Result(val pages: List<Int>, val error: String? = null)

    fun parse(spec: String, totalPages: Int, maxPages: Int = SourceLimits.MAX_PDF_PAGES): Result {
        if (totalPages <= 0) return Result(emptyList(), "PDF 没有可用页面")
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) {
            return if (totalPages <= maxPages) {
                Result((1..totalPages).toList())
            } else {
                Result(
                    emptyList(),
                    "共 $totalPages 页，超过单任务 $maxPages 页上限，请显式选择 1-$maxPages 页（如 1-10,12）"
                )
            }
        }
        val pages = mutableListOf<Int>()
        val seen = mutableSetOf<Int>()
        for (rawPart in trimmed.split(',')) {
            val part = rawPart.trim()
            if (part.isEmpty()) return Result(emptyList(), "选页格式错误：出现空片段，请用逗号分隔，如 1-10,12")
            val match = partRegex.matchEntire(part)
                ?: return Result(emptyList(), "选页格式错误：$part，仅支持 3 或 1-10 这样的写法")
            val start = match.groupValues[1].toIntOrNull()
                ?: return Result(emptyList(), "页码超出范围：$part")
            val end = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: start
            if (start < 1 || end < 1) return Result(emptyList(), "页码从 1 开始：$part")
            if (end < start) return Result(emptyList(), "页码范围颠倒：$part")
            if (start > totalPages || end > totalPages) {
                return Result(emptyList(), "页码越界：$part，该 PDF 共 $totalPages 页")
            }
            for (page in start..end) {
                if (!seen.add(page)) return Result(emptyList(), "选页重复：第 $page 页被重复选择")
                pages.add(page)
            }
        }
        if (pages.isEmpty()) return Result(emptyList(), "请至少选择 1 页")
        if (pages.size > maxPages) {
            return Result(
                emptyList(),
                "共 $totalPages 页，单任务最多 $maxPages 页，当前选择了 ${pages.size} 页，请缩减选页范围"
            )
        }
        return Result(pages.sorted())
    }
}
