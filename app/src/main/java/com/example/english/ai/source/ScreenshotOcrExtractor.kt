package com.example.english.ai.source

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * 捆绑版中文 ML Kit 离线截图 OCR：
 * - 1–5 张，单张 ≤5,000,000 字节，合计 ≤20,000,000 字节（十进制），超 1 字节直接拒收
 * - 逐张读取 EXIF 方向、按最大边长降采样解码、立即回收 Bitmap
 * - 首版不上传原图给模型，只识别为文本块；低清/过短/公式转 partial/unreadable 待人工核对
 */
class ScreenshotOcrExtractor(private val context: Context) {

    private companion object {
        const val MAX_DECODE_SIDE = 2048
    }

    suspend fun extract(uris: List<Uri>, sourceId: String): SourcePreflightResult =
        withContext(Dispatchers.IO) {
            if (SourceLimits.tooManyImages(uris.size)) {
                return@withContext SourcePreflightResult.reject(
                    "截图需为 1–${SourceLimits.MAX_IMAGES} 张，当前选择了 ${uris.size} 张"
                )
            }
            val tempFiles = mutableListOf<File>()
            try {
                var total = 0L
                for ((index, uri) in uris.withIndex()) {
                    val temp = File(context.cacheDir, "shot-src-${UUID.randomUUID()}.img")
                    tempFiles.add(temp)
                    val bytes = copyImage(uri, temp, index + 1) ?: run {
                        temp.delete()
                        return@withContext SourcePreflightResult.reject("第 ${index + 1} 张图片无法读取，请重选")
                    }
                    total += bytes
                    if (SourceLimits.imagesTooLarge(total)) {
                        temp.delete()
                        return@withContext SourcePreflightResult.reject(
                            "截图合计超过 ${SourceLimits.MAX_IMAGES_TOTAL_BYTES / SourceLimits.BYTES_PER_MB} MB（十进制），请减少图片或压缩后重试"
                        )
                    }
                }

                val runner = OfflineOcrRunner()
                val blocks = mutableListOf<SourceBlock>()
                try {
                    tempFiles.forEachIndexed { index, file ->
                        val order = index + 1
                        blocks.add(recognize(file, order, sourceId, runner))
                    }
                } finally {
                    runner.close()
                }

                val manifest = SourceDocumentManifest(
                    sourceId = sourceId,
                    inputType = SourceInputType.SCREENSHOT,
                    sha256 = combinedSha256(tempFiles),
                    totalPages = uris.size,
                    selectedPages = emptyList(),
                    imageOrder = (1..uris.size).toList(),
                    blocks = blocks,
                    pageIssues = blocks.filter { it.quality != SourceQuality.CLEAN }
                        .map { SourcePageIssue(it.page ?: 0, it.quality, it.issues) }
                )
                val problem = SourceTextBuilder.validationProblem(manifest)
                if (problem != null) {
                    SourcePreflightResult(false, manifest.copy(rejectedReason = problem), problem)
                } else {
                    SourcePreflightResult.accept(manifest)
                }
            } catch (e: SourceLimitExceeded) {
                SourcePreflightResult.reject(
                    "单张截图超过 ${SourceLimits.MAX_IMAGE_BYTES / SourceLimits.BYTES_PER_MB} MB（十进制），请压缩后重试"
                )
            } finally {
                tempFiles.forEach { it.delete() }
            }
        }

    private fun copyImage(uri: Uri, temp: File, index: Int): Long? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { source ->
            temp.outputStream().use { output ->
                SourceByteGuard.copyLimited(source, output, SourceLimits.MAX_IMAGE_BYTES)
            }
        }
    }

    private fun recognize(
        file: File,
        order: Int,
        sourceId: String,
        runner: OfflineOcrRunner
    ): SourceBlock {
        val blockId = "img$order"
        val orientation = runCatching {
            ExifInterface(file.path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return SourceBlock(
                blockId, sourceId, order, "", SourceQuality.UNREADABLE,
                listOf("第 ${order} 张图片无法解码，请重选")
            )
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_SIDE)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        var bitmap = BitmapFactory.decodeFile(file.path, options)
            ?: return SourceBlock(
                blockId, sourceId, order, "", SourceQuality.UNREADABLE,
                listOf("第 ${order} 张图片无法解码，请重选")
            )
        try {
            bitmap = applyOrientation(bitmap, orientation)
            val outcome = try {
                runner.readForReview(bitmap)
            } catch (e: Exception) {
                return SourceBlock(
                    blockId, sourceId, order, "", SourceQuality.UNREADABLE,
                    listOf("第 ${order} 张图片识别失败：${e.message ?: "未知错误"}")
                )
            }
            val assessment = OcrQuality.assess(
                outcome.text, outcome.lineCount, confidence = outcome.confidence
            )
            return SourceBlock(
                blockId = blockId,
                sourceId = sourceId,
                page = order,
                text = outcome.text,
                quality = assessment.quality,
                issues = assessment.issues
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun applyOrientation(source: Bitmap, orientation: Int): Bitmap {
        val degrees = ExifRotation.degreesForOrientation(orientation)
        val flip = ExifRotation.flipForOrientation(orientation)
        if (degrees == 0 && !flip) return source
        val matrix = Matrix().apply {
            postRotate(degrees.toFloat())
            if (flip) postScale(-1f, 1f)
        }
        val oriented = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (oriented !== source) source.recycle()
        return oriented
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        while (maxOf(width / sample, height / sample) > maxSide) sample *= 2
        return sample
    }

    private fun combinedSha256(files: List<File>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for (file in files) {
            val buffer = ByteArray(64 * 1024)
            file.inputStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
