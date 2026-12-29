package com.example.english.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.english.ai.source.*
import com.example.english.data.parser.LocalText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID

data class FilePreview(
    val text: String,
    val note: String,
    val manifest: SourceDocumentManifest? = null
)

object SourceFiles {
    suspend fun open(context: Context, kind: String, uris: List<Uri>, pages: String = "",
                     words: Boolean = false, ai: Boolean = false): FilePreview = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        require(uris.isNotEmpty() && uris.all { it.scheme == "content" }) { "请从系统文件选择器选择文件" }
        val id = UUID.randomUUID().toString()
        if (kind == "txt") {
            val uri = uris.single()
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }.orEmpty()
            val bytes = ByteArrayOutputStream()
            requireNotNull(resolver.openInputStream(uri)).use { SourceByteGuard.copyLimited(it,bytes,1_000_000) }
            val raw = bytes.toByteArray().decodeToString(throwOnInvalidSequence=true).removePrefix("\uFEFF")
            require(raw.isNotBlank() && '\u0000' !in raw && raw.length<=100000) { "请使用不超过十万字的 UTF-8 文本" }
            val format = name.substringAfterLast('.', "txt").lowercase()
            require(format=="txt" || words && format in listOf("csv","tsv")) { "不支持此文件类型" }
            val text = when { words -> LocalText.words(raw,format); ai -> raw; else -> LocalText.questions(raw) }
            require(text.isNotBlank()) { "文件中没有数据" }
            return@withContext FilePreview(text, "$name · 请核对文本")
        }
        val read = when (kind) {
            "pdf" -> PdfSourceExtractor(context).extract(uris.single(),pages,id)
            "image" -> ScreenshotOcrExtractor(context).extract(uris,id)
            else -> error("不支持此文件")
        }
        val m = read.manifest
        require(read.accepted && m != null) { read.rejectedReason ?: "没有识别到文字" }
        require(m.blocks.none { it.quality == SourceQuality.UNREADABLE }) { "存在无法读取的页或图片，请拆开后重试" }
        val text = m.promptText()
        val source = if (kind=="pdf") "第 ${m.selectedPages.joinToString()} 页" else "${m.blocks.size} 张截图"
        val note = if (kind=="image" || m.blocks.any{!it.clean}) "含图片识别结果，请对照原件检查数字、选项、错字和答案" else "已读取文字层"
        FilePreview(if (ai) text else LocalText.questions(text), "$source · $note", m)
    }
}
