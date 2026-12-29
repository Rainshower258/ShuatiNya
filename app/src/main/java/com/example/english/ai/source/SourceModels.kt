package com.example.english.ai.source

/**
 * Batch 3 统一来源模型。计划、生成、复核、编辑、入库、练习全链路都以 blockId 追踪。
 * 纯 Kotlin，方便 JVM 单测；JSON 转换集中在 SourceManifestJson。
 */
object SourceInputType {
    const val TEXT = "text"
    const val PDF = "pdf"
    const val SCREENSHOT = "screenshot"

    fun valid(value: String): Boolean = value in listOf(TEXT, PDF, SCREENSHOT)
}

object SourceQuality {
    const val CLEAN = "clean"
    const val PARTIAL = "partial"
    const val UNREADABLE = "unreadable"

    /** 只有 clean 块引用的题目才能进入 ready。 */
    fun canPublish(quality: String): Boolean = quality == CLEAN
}

/**
 * @param page  PDF 为 1 基物理页；截图为 1 基冻结图序；纯文本为 null。
 * @param sourceId 一次导入的来源 ID（通常等于生成任务 ID）。
 * @param revisedFrom OCR 人工修订块记录被修订的原块 ID；普通块为 null。
 */
data class SourceBlock(
    val blockId: String,
    val sourceId: String,
    val page: Int?,
    val text: String,
    val quality: String = SourceQuality.CLEAN,
    val issues: List<String> = emptyList(),
    val revisedFrom: String? = null,
    val originalText: String? = null,
    val originalQuality: String? = null
) {
    val clean: Boolean get() = SourceQuality.canPublish(quality)
}

data class SourcePageIssue(
    val page: Int,
    val quality: String,
    val issues: List<String>
)

data class SourceDocumentManifest(
    val sourceId: String,
    val inputType: String,
    val sha256: String,
    val totalPages: Int,
    val selectedPages: List<Int>,
    val imageOrder: List<Int>,
    val blocks: List<SourceBlock>,
    val pageIssues: List<SourcePageIssue> = emptyList(),
    val rejectedReason: String? = null
) {
    /** 可用于发送给模型的块文本：排除不可读块。 */
    fun promptText(): String = blocks
        .filter { it.quality != SourceQuality.UNREADABLE && it.text.isNotBlank() }
        .joinToString("\n\n") { it.text }

    fun revise(blockId: String, edited: String): SourceDocumentManifest {
        require(edited.isNotBlank())
        val updated = blocks.map { block ->
            if (block.blockId != blockId) block
            else block.copy(
                blockId = block.blockId + "-r", text = edited.trim(), quality = SourceQuality.CLEAN,
                revisedFrom = block.blockId, originalText = block.originalText ?: block.text,
                originalQuality = block.originalQuality ?: block.quality
            )
        }
        return copy(blocks = updated)
    }

    fun hasUsableText(): Boolean = blocks.any {
        it.quality != SourceQuality.UNREADABLE && it.text.isNotBlank()
    }
}

data class SourcePreflightResult(
    val accepted: Boolean,
    val manifest: SourceDocumentManifest? = null,
    val rejectedReason: String? = null
) {
    companion object {
        fun reject(reason: String): SourcePreflightResult =
            SourcePreflightResult(accepted = false, rejectedReason = reason)

        fun accept(manifest: SourceDocumentManifest): SourcePreflightResult =
            SourcePreflightResult(accepted = true, manifest = manifest)
    }
}
