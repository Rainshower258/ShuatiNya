package com.example.english.ai.source

/**
 * 逐页判定文本层质量。宁可标 partial/unreadable 交人工核对，也不把图注当整页正文。
 */
object PdfPageClassifier {
    const val MIN_MEANINGFUL_CHARS = 12
    const val MIN_IMAGE_PAGE_CHARS = 30
    const val GARBLED_THRESHOLD = 0.2

    data class Classification(val quality: String, val issues: List<String>)

    fun classify(rawText: String, hasImages: Boolean): Classification {
        val text = rawText.trim()
        if (text.isEmpty()) {
            return if (hasImages) {
                Classification(
                    SourceQuality.UNREADABLE,
                    listOf("扫描或图片页：未检测到可提取文本（第 X 页需人工核对或改用截图 OCR）")
                )
            } else {
                Classification(SourceQuality.UNREADABLE, listOf("空白页：没有可提取文本"))
            }
        }
        if (TextQuality.garbledRatio(text) > GARBLED_THRESHOLD) {
            return Classification(
                SourceQuality.UNREADABLE,
                listOf("文本乱码比例过高（${"%.0f".format(TextQuality.garbledRatio(text) * 100)}%），无法可靠识别")
            )
        }
        if (hasImages) {
            return if (text.length < MIN_IMAGE_PAGE_CHARS) {
                Classification(
                    SourceQuality.UNREADABLE,
                    listOf("含图片且文本过短，疑似扫描页或仅图注，未将图注当作整页正文")
                )
            } else {
                Classification(SourceQuality.PARTIAL, listOf("图文混排页：图片内文字可能未纳入，请核对"))
            }
        }
        if (text.length < MIN_MEANINGFUL_CHARS) {
            return Classification(SourceQuality.PARTIAL, listOf("文本过短，请确认是否为完整正文"))
        }
        return Classification(SourceQuality.CLEAN, emptyList())
    }
}

object TextQuality {
    /** 乱码比例：替换符、控制符、私有区字符占比。 */
    fun garbledRatio(text: String): Double {
        val chars = text.filter { !it.isWhitespace() }
        if (chars.isEmpty()) return 0.0
        val bad = chars.count { it == '\uFFFD' || it.isISOControl() || it in '\uE000'..'\uF8FF' }
        return bad.toDouble() / chars.length
    }

    fun isEmptyOrGarbled(text: String, threshold: Double = PdfPageClassifier.GARBLED_THRESHOLD): Boolean =
        text.isBlank() || garbledRatio(text) > threshold
}
