package com.example.english.ai.source

/**
 * OCR 行置信度汇总。ML Kit 可能对部分行返回 null，已知行才参与均值；
 * 低置信度行占比按全部非空识别行计算。
 */
data class OcrConfidence(val mean: Double?, val lowLineRatio: Double) {
    val low: Boolean
        get() = (mean != null && mean < MEAN_THRESHOLD) || lowLineRatio > LOW_LINE_RATIO_THRESHOLD

    companion object {
        const val MEAN_THRESHOLD = 0.72
        const val LOW_LINE_CONFIDENCE = 0.60
        const val LOW_LINE_RATIO_THRESHOLD = 0.30

        fun fromLineConfidences(values: List<Float?>): OcrConfidence {
            val known = values.filterNotNull()
            val mean = if (known.isEmpty()) null else known.average()
            val lowRatio = if (values.isEmpty()) 0.0 else
                values.count { it != null && it < LOW_LINE_CONFIDENCE }.toDouble() / values.size
            return OcrConfidence(mean, lowRatio)
        }
    }
}

/**
 * 截图 OCR 后的质量判定。低清、过短、明显公式或图表线索一律转 partial/unreadable，
 * 要求人工对照原图核对或修订后再发布。
 */
object OcrQuality {
    const val MIN_CHARS = 8

    private val formulaHint = Regex(
        "[∫∑√≈≠≤≥∞±×÷<>]|如图所示|如下图|见图\\s*\\d|图\\s*\\d+[-－]\\d+|\\b(?:sin|cos|tan|log|lim)\\b"
    )

    data class Assessment(val quality: String, val issues: List<String>)

    fun assess(
        text: String,
        lineCount: Int,
        lowConfidence: Boolean = false,
        confidence: OcrConfidence? = null
    ): Assessment {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return Assessment(
                SourceQuality.UNREADABLE,
                listOf("未识别到文字：请重选清晰图片、调整拍摄角度，或直接粘贴文本")
            )
        }
        if (TextQuality.garbledRatio(trimmed) > PdfPageClassifier.GARBLED_THRESHOLD) {
            return Assessment(SourceQuality.UNREADABLE, listOf("识别结果乱码比例过高，请重选清晰图片或粘贴文本"))
        }
        val issues = mutableListOf<String>()
        if (trimmed.length < MIN_CHARS || lineCount <= 0) {
            issues.add("识别文本过短，可能漏行，请对照原图补全")
        }
        if (lowConfidence || confidence?.low == true) {
            val mean = confidence?.mean
            issues.add(
                if (mean != null) "识别置信度较低（行均 ${"%.2f".format(mean)}），请对照原图核对"
                else "识别置信度较低，请对照原图核对"
            )
        }
        if (formulaHint.containsMatchIn(trimmed)) {
            issues.add("疑似公式或图表空间关系，OCR 无法保证结构，请对照原图核对")
        }
        return if (issues.isEmpty()) {
            Assessment(SourceQuality.CLEAN, emptyList())
        } else {
            Assessment(SourceQuality.PARTIAL, issues)
        }
    }
}
