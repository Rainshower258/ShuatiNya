package com.example.english.ai.source

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions

data class OcrOutcome(val text: String, val lineCount: Int, val confidence: OcrConfidence)

/**
 * 捆绑版中文 ML Kit 离线识别入口，截图与 PDF 渲染兜底共用。
 * 行置信度优先取 line.confidence；缺省时用该行元素的平均置信度，均为空则不计入均值。
 */
class OfflineOcrRunner : AutoCloseable {
    private val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

    fun recognize(bitmap: Bitmap): OcrOutcome {
        val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
        val lines = result.textBlocks.flatMap { it.lines }
        val lineValues = lines.map { line ->
            val lineConfidence: Float? = line.confidence
            lineConfidence ?: run {
                val elementValues = line.elements.mapNotNull { element ->
                    val elementConfidence: Float? = element.confidence
                    elementConfidence
                }
                if (elementValues.isEmpty()) null else elementValues.average().toFloat()
            }
        }
        val text = result.text.trim()
        val lineCount = lines.count { it.text.isNotBlank() }
        return OcrOutcome(text, lineCount, OcrConfidence.fromLineConfidences(lineValues))
    }

    override fun close() {
        runCatching { recognizer.close() }
    }
}
