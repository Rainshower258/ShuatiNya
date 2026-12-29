package com.example.english.ai.source

/**
 * 用 blockId 反查来源与页码，并逐字校验 quote 属于对应块。
 * 解决“同句不同页”归属：模型给出 blockId 时以该块为准，quote 不在块内即判失败；
 * 未给 blockId 时按 quote 反查，多页同时命中视为歧义，不自动通过。
 */
data class SourceRef(
    val blockId: String,
    val sourceId: String,
    val page: Int?,
    val quote: String,
    val quality: String
)

data class SourceResolution(
    val ref: SourceRef?,
    val issue: String? = null,
    val ambiguous: Boolean = false
) {
    val verified: Boolean get() = ref != null && issue == null
}

object SourceIndex {
    fun resolve(blocks: List<SourceBlock>, requestedBlockId: String?, quote: String): SourceResolution {
        val trimmedQuote = quote.trim()
        if (trimmedQuote.isEmpty()) {
            return SourceResolution(null, "原文引用为空")
        }
        val blockId = requestedBlockId?.trim().orEmpty()
        if (blockId.isNotEmpty()) {
            val block = blocks.firstOrNull { it.blockId == blockId }
                ?: return SourceResolution(null, "引用的来源块不存在：$blockId")
            if (!block.text.contains(trimmedQuote)) {
                return SourceResolution(null, "引用不在指定的 $blockId 内（可能归属到其他页），请重新定位")
            }
            if (block.text.indexOf(trimmedQuote) != block.text.lastIndexOf(trimmedQuote))
                return SourceResolution(null, "同一来源块内引文重复", true)
            return SourceResolution(block.toRef(trimmedQuote))
        }
        val matches = blocks.filter { it.text.contains(trimmedQuote) }
        if (matches.isEmpty()) {
            return SourceResolution(null, "原文引用无法在来源块中定位")
        }
        if (matches.size > 1) {
            return SourceResolution(
                matches.first().toRef(trimmedQuote),
                "同一句出现在多个页面，无法确定归属，请在候选里补充 block_id",
                ambiguous = true
            )
        }
        return resolve(blocks, matches.first().blockId, trimmedQuote)
    }

    private fun SourceBlock.toRef(quote: String) = SourceRef(
        blockId = blockId,
        sourceId = sourceId,
        page = page,
        quote = quote,
        quality = quality
    )
}
