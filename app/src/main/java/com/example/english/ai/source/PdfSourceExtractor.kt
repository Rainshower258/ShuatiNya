package com.example.english.ai.source

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * 本地文本型 PDF 逐页提取：
 * - SAF 选文件，流式限长复制到私有临时文件（真实字节数 > 10,000,000 直接拒收）
 * - 显式选 1–20 个物理页，越界/重复/超页明确报错，绝不静默跳页
 * - 逐页区分密码、限制复制、损坏、空白、扫描、图文混合、乱码
 * - 未加密但缺字形映射/仅页眉页脚/扫描页：用系统 PdfRenderer 渲染后跑捆绑版离线 OCR，
 *   产出 partial 块供人工核对，绝不把整页正文丢成几字页脚
 * 密码、限制复制、损坏文件仍严格拒收；任何异常/超限都不会发起模型请求。
 */
class PdfSourceExtractor(private val context: Context) {

    private companion object {
        const val OCR_FALLBACK_MAX_CHARS = 80
        const val OCR_RENDER_MAX_WIDTH = 1600
        const val OCR_RENDER_MAX_HEIGHT = 2200
        const val OCR_RENDER_MAX_SCALE = 3f
        const val BLANK_DARK_RATIO = 0.001
        const val PDF_OCR_ISSUE = "PDF 缺字形映射或为扫描页，已用离线 OCR 提取，请核对后确认使用"
    }

    suspend fun extract(uri: Uri, pageSpec: String, sourceId: String): SourcePreflightResult =
        withContext(Dispatchers.IO) {
            val temp = File(context.cacheDir, "pdf-src-${UUID.randomUUID()}.pdf")
            try {
                val copiedBytes = copyToTemp(uri, temp) ?: return@withContext SourcePreflightResult.reject(
                    "无法读取所选 PDF，请重新选择文件"
                )
                val sha = sha256(temp)
                val document = try {
                    PDDocument.load(temp)
                } catch (e: InvalidPasswordException) {
                    return@withContext SourcePreflightResult.reject(
                        "PDF 需要密码才能打开，无法本地提取文本；请先解除密码后再导入"
                    )
                } catch (e: Exception) {
                    return@withContext SourcePreflightResult.reject("PDF 已损坏或无法解析，请更换文件")
                }
                var fallback: PageOcrFallback? = null
                try {
                    val permissionProblem = permissionProblem(document)
                    if (permissionProblem != null) {
                        return@withContext SourcePreflightResult.reject(permissionProblem)
                    }
                    val totalPages = document.numberOfPages
                    val selection = PageSelection.parse(pageSpec, totalPages)
                    if (selection.error != null) {
                        // 带上总页数，界面可据此调整选页，但绝不发起模型请求。
                        val empty = SourceDocumentManifest(
                            sourceId = sourceId,
                            inputType = SourceInputType.PDF,
                            sha256 = sha,
                            totalPages = totalPages,
                            selectedPages = emptyList(),
                            imageOrder = emptyList(),
                            blocks = emptyList(),
                            pageIssues = emptyList(),
                            rejectedReason = selection.error
                        )
                        return@withContext SourcePreflightResult(false, empty, selection.error)
                    }

                    val pageFallback: () -> PageOcrFallback? = {
                        if (fallback == null) {
                            fallback = runCatching { PageOcrFallback(temp) }.getOrNull()
                        }
                        fallback
                    }

                    val blocks = mutableListOf<SourceBlock>()
                    val pageIssues = mutableListOf<SourcePageIssue>()
                    for (pageNumber in selection.pages) {
                        val block = extractPage(document, pageNumber, sourceId, pageFallback)
                        blocks.add(block)
                        if (block.quality != SourceQuality.CLEAN) {
                            pageIssues.add(
                                SourcePageIssue(pageNumber, block.quality, block.issues)
                            )
                        }
                    }
                    val manifest = SourceDocumentManifest(
                        sourceId = sourceId,
                        inputType = SourceInputType.PDF,
                        sha256 = sha,
                        totalPages = totalPages,
                        selectedPages = selection.pages,
                        imageOrder = emptyList(),
                        blocks = blocks,
                        pageIssues = pageIssues
                    )
                    val problem = SourceTextBuilder.validationProblem(manifest)
                    if (problem != null) {
                        SourcePreflightResult(false, manifest.copy(rejectedReason = problem), problem)
                    } else {
                        SourcePreflightResult.accept(manifest)
                    }
                } finally {
                    runCatching { fallback?.close() }
                    runCatching { document.close() }
                }
            } catch (e: SourceLimitExceeded) {
                SourcePreflightResult.reject(
                    "PDF 超过 ${SourceLimits.MAX_PDF_BYTES / SourceLimits.BYTES_PER_MB} MB（十进制），请先拆分后再导入"
                )
            } finally {
                temp.delete()
            }
        }

    private fun copyToTemp(uri: Uri, temp: File): Long? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { source ->
            temp.outputStream().use { output ->
                SourceByteGuard.copyLimited(source, output, SourceLimits.MAX_PDF_BYTES)
            }
        }
    }

    private fun permissionProblem(document: PDDocument): String? {
        if (!document.isEncrypted) return null
        val permission = document.currentAccessPermission
            ?: return "PDF 已加密且未获得内容访问权限，无法提取文本"
        if (!permission.canExtractContent()) {
            return "PDF 已加密且限制文本复制，无法提取文本；请先解除限制后再导入"
        }
        return null
    }

    private fun extractPage(
        document: PDDocument,
        pageNumber: Int,
        sourceId: String,
        fallbackProvider: () -> PageOcrFallback?
    ): SourceBlock {
        val blockId = "p$pageNumber"
        val page = try {
            document.getPage(pageNumber - 1)
        } catch (e: Exception) {
            return SourceBlock(
                blockId, sourceId, pageNumber, "",
                SourceQuality.UNREADABLE, listOf("该页无法读取：${e.message ?: "未知错误"}")
            )
        }
        val text = try {
            PDFTextStripper().apply {
                startPage = pageNumber
                endPage = pageNumber
                sortByPosition = true
            }.getText(document).trim()
        } catch (e: Exception) {
            ""
        }
        val hasImages = pageHasImages(page)
        val garbled = text.isNotEmpty() &&
            TextQuality.garbledRatio(text) > PdfPageClassifier.GARBLED_THRESHOLD
        val needsFallback = text.isEmpty() || garbled || (hasImages && text.length < OCR_FALLBACK_MAX_CHARS)
        if (!needsFallback) {
            return classificationBlock(blockId, sourceId, pageNumber, text, hasImages)
        }

        val rendered = runCatching { fallbackProvider()?.analyze(pageNumber) }.getOrNull()
            ?: return classificationBlock(blockId, sourceId, pageNumber, text, hasImages)

        if (rendered.blank) {
            return SourceBlock(
                blockId, sourceId, pageNumber, "",
                SourceQuality.UNREADABLE,
                listOf(
                    if (hasImages) "扫描或图片页：未检测到可提取文本，请改用截图 OCR 或人工录入"
                    else "空白页：没有可提取文本"
                )
            )
        }
        val ocrText = rendered.text
        val ocrUsable = ocrText.length >= OcrQuality.MIN_CHARS && rendered.lineCount > 0 &&
            TextQuality.garbledRatio(ocrText) <= PdfPageClassifier.GARBLED_THRESHOLD
        if (ocrUsable && (text.isEmpty() || garbled || ocrText.length >= text.length)) {
            val assessment = OcrQuality.assess(
                ocrText, rendered.lineCount, confidence = rendered.confidence
            )
            val issues = (listOf(PDF_OCR_ISSUE) + assessment.issues).distinct()
            return SourceBlock(
                blockId, sourceId, pageNumber, ocrText, SourceQuality.PARTIAL, issues
            )
        }
        if (text.isNotEmpty() && !garbled) {
            // 有可读文本层（如短页/图文混排）但 OCR 未识别出更多正文时保留原分类。
            return classificationBlock(blockId, sourceId, pageNumber, text, hasImages)
        }
        return SourceBlock(
            blockId, sourceId, pageNumber, "",
            SourceQuality.UNREADABLE,
            listOf(
                if (hasImages) "扫描或图片页：未检测到可提取文本，请改用截图 OCR 或人工录入"
                else "PDF 缺少字形映射且离线 OCR 未识别到正文，请核对原页或改用截图/人工录入"
            )
        )
    }

    private fun classificationBlock(
        blockId: String,
        sourceId: String,
        pageNumber: Int,
        text: String,
        hasImages: Boolean
    ): SourceBlock {
        val classification = PdfPageClassifier.classify(text, hasImages)
        return SourceBlock(
            blockId = blockId,
            sourceId = sourceId,
            page = pageNumber,
            text = text,
            quality = classification.quality,
            issues = classification.issues
        )
    }

    private fun pageHasImages(page: PDPage): Boolean {
        val resources = runCatching { page.resources }.getOrNull() ?: return false
        return runCatching {
            resources.xObjectNames.any { name -> resources.getXObject(name) is PDImageXObject }
        }.getOrDefault(true)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private data class RenderedPage(
        val blank: Boolean,
        val text: String,
        val lineCount: Int,
        val confidence: OcrConfidence
    )

    /** PdfRenderer 渲染 + 离线 OCR 兜底。只在需要时创建，用完立即回收位图与渲染器。 */
    private class PageOcrFallback(pdfFile: File) : AutoCloseable {
        private val descriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        private val renderer = PdfRenderer(descriptor)
        private val ocr = OfflineOcrRunner()

        fun analyze(pageNumber: Int): RenderedPage? {
            val bitmap = render(pageNumber - 1) ?: return null
            try {
                if (isVisuallyBlank(bitmap)) {
                    return RenderedPage(true, "", 0, OcrConfidence(null, 0.0))
                }
                val outcome = ocr.readForReview(bitmap)
                return RenderedPage(
                    blank = false,
                    text = outcome.text,
                    lineCount = outcome.lineCount,
                    confidence = outcome.confidence
                )
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

        private fun render(index: Int): Bitmap? {
            val page = runCatching { renderer.openPage(index) }.getOrNull() ?: return null
            try {
                val scale = minOf(
                    OCR_RENDER_MAX_WIDTH.toFloat() / page.width,
                    OCR_RENDER_MAX_HEIGHT.toFloat() / page.height,
                    OCR_RENDER_MAX_SCALE
                ).coerceAtLeast(0.5f)
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                return try {
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                } catch (e: Exception) {
                    bitmap.recycle()
                    null
                }
            } finally {
                runCatching { page.close() }
            }
        }

        private fun isVisuallyBlank(bitmap: Bitmap): Boolean {
            val stepX = maxOf(1, bitmap.width / 64)
            val stepY = maxOf(1, bitmap.height / 96)
            var dark = 0
            var sampled = 0
            var y = 0
            while (y < bitmap.height) {
                var x = 0
                while (x < bitmap.width) {
                    val color = bitmap.getPixel(x, y)
                    val luminance =
                        0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
                    if (luminance < 235) dark++
                    sampled++
                    x += stepX
                }
                y += stepY
            }
            return sampled == 0 || dark.toDouble() / sampled < BLANK_DARK_RATIO
        }

        override fun close() {
            ocr.close()
            runCatching { renderer.close() }
            runCatching { descriptor.close() }
        }
    }
}
