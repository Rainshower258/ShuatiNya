package com.example.english.ai.source

/**
 * 冻结来源选择并生成 fingerprint 片段。选页或图序变化都会改变 sourceSelection，
 * 从而让旧样题确认失效。
 */
object SourceTextBuilder {
    fun selection(manifest: SourceDocumentManifest): String {
        val prefix = when (manifest.inputType) {
            SourceInputType.PDF -> "pdf"
            SourceInputType.SCREENSHOT -> "screenshot"
            else -> "text"
        }
        val pages = when (manifest.inputType) {
            SourceInputType.PDF -> manifest.selectedPages
            SourceInputType.SCREENSHOT -> manifest.imageOrder
            else -> emptyList()
        }
        return listOf(prefix, pages.joinToString(","), manifest.sha256.take(12)).joinToString(":")
    }

    /** 返回拒收原因；null 表示可发送给模型。 */
    fun validationProblem(manifest: SourceDocumentManifest): String? {
        if (manifest.rejectedReason != null) return manifest.rejectedReason
        if (!manifest.hasUsableText()) return "所选来源没有可用文本，请调整选页或重选清晰图片"
        if (manifest.promptText().length > SourceLimits.MAX_TEXT_CHARS) {
            return "提取文本超过 ${SourceLimits.MAX_TEXT_CHARS} 字，请减少选页或拆分任务（不会静默截断）"
        }
        return null
    }
}
