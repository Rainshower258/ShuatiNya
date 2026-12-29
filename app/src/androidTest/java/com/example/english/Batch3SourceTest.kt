package com.example.english

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.english.ai.TextGenerationWorker
import com.example.english.ai.source.PdfSourceExtractor
import com.example.english.ai.source.ScreenshotOcrExtractor
import com.example.english.ai.source.SourceBlock
import com.example.english.ai.source.SourceInputType
import com.example.english.ai.source.SourceLimits
import com.example.english.ai.source.SourceQuality
import com.example.english.data.parser.CandidateValidation
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

class Batch3SourceTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val extractor get() = PdfSourceExtractor(context)
    private val ocr get() = ScreenshotOcrExtractor(context)

    @Before
    fun initPdfBox() {
        PDFBoxResourceLoader.init(context)
    }

    private fun cacheFile(prefix: String, suffix: String) =
        File(context.cacheDir, "$prefix-${UUID.randomUUID()}$suffix")

    private fun blankPdf(pages: Int): File {
        val file = cacheFile("blank", ".pdf")
        PDDocument().use { doc ->
            repeat(pages) { doc.addPage(PDPage()) }
            doc.save(file)
        }
        return file
    }

    private fun textPdf(pages: Int, text: String): File {
        val file = cacheFile("text", ".pdf")
        PDDocument().use { doc ->
            repeat(pages) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { stream ->
                    stream.beginText()
                    stream.setFont(PDType1Font.HELVETICA, 12f)
                    stream.newLineAtOffset(40f, 700f)
                    stream.showText(text)
                    stream.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun jpeg(name: String = "img"): File {
        val file = cacheFile(name, ".jpg")
        val bitmap = Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply { drawColor(Color.WHITE) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        return file
    }

    private fun imagePdf(withText: Boolean): File {
        val jpg = jpeg("page")
        val file = cacheFile("image", ".pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val image = PDImageXObject.createFromFile(jpg.path, doc)
            PDPageContentStream(doc, page).use { stream ->
                stream.drawImage(image, 50f, 400f, 200f, 120f)
                if (withText) {
                    stream.beginText()
                    stream.setFont(PDType1Font.HELVETICA, 11f)
                    stream.newLineAtOffset(40f, 360f)
                    stream.showText("This page contains a figure and a long paragraph of body text for reading.")
                    stream.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    /** 扫描页模拟：正文只在图片里，PDFBox 文本层为空，必须走渲染 + 离线 OCR 兜底。 */
    private fun textImagePdf(text: String): File {
        val bitmap = Bitmap.createBitmap(1000, 320, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 96f
            isAntiAlias = true
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(text, 40f, 200f, paint)
        val png = cacheFile("imgtext", ".png")
        png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()

        val file = cacheFile("imgpdf", ".pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            val image = PDImageXObject.createFromFile(png.path, doc)
            PDPageContentStream(doc, page).use { stream ->
                stream.drawImage(image, 40f, 400f, 500f, 160f)
            }
            doc.save(file)
        }
        png.delete()
        return file
    }

    private fun protectedPdf(userPassword: String, allowCopy: Boolean): File {
        val file = cacheFile("locked", ".pdf")
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font.HELVETICA, 12f)
                stream.newLineAtOffset(40f, 700f)
                stream.showText("Encrypted content for extraction checks.")
                stream.endText()
            }
            val permission = AccessPermission().apply { setCanExtractContent(allowCopy) }
            doc.protect(StandardProtectionPolicy("owner-pass", userPassword, permission))
            doc.save(file)
        }
        return file
    }

    @Test
    fun rejectsOverTenMegabytePdfWithoutParsing() = runBlocking<Unit> {
        val oversized = cacheFile("big", ".pdf")
        oversized.outputStream().use { out ->
            val chunk = ByteArray(64 * 1024)
            var written = 0L
            while (written < SourceLimits.MAX_PDF_BYTES + 1) {
                val size = minOf(chunk.size.toLong(), SourceLimits.MAX_PDF_BYTES + 1 - written).toInt()
                out.write(chunk, 0, size)
                written += size
            }
        }
        val result = extractor.extract(Uri.fromFile(oversized), "1", "s-big")
        assertFalse(result.accepted)
        assertTrue(result.rejectedReason!!.contains("10 MB"))
        assertNull(result.manifest)
        oversized.delete()
    }

    @Test
    fun pageSelectionRejectsTwentyOnePagesAndAcceptsTwenty() = runBlocking<Unit> {
        val twentyOne = blankPdf(21)
        val defaultAll = extractor.extract(Uri.fromFile(twentyOne), "", "s-21")
        assertFalse(defaultAll.accepted)
        assertNotNull(defaultAll.manifest)
        assertEquals(21, defaultAll.manifest!!.totalPages)

        val twenty = extractor.extract(Uri.fromFile(twentyOne), "1-20", "s-20")
        assertEquals(20, twenty.manifest?.blocks?.size)
        assertFalse(twenty.accepted)

        val twentyOneExplicit = extractor.extract(Uri.fromFile(twentyOne), "1-21", "s-21b")
        assertFalse(twentyOneExplicit.accepted)
        assertTrue(twentyOneExplicit.rejectedReason!!.contains("共 21 页"))

        val duplicate = extractor.extract(Uri.fromFile(twentyOne), "1,1", "s-dup")
        assertFalse(duplicate.accepted)
        assertTrue(duplicate.rejectedReason!!.contains("重复"))
        twentyOne.delete()
    }

    @Test
    fun passwordProtectedPdfIsRejectedWithExplicitReason() = runBlocking<Unit> {
        val file = protectedPdf("secret", allowCopy = true)
        val result = extractor.extract(Uri.fromFile(file), "1", "s-pwd")
        assertFalse(result.accepted)
        assertTrue(result.rejectedReason!!.contains("密码"))
        file.delete()
    }

    @Test
    fun restrictedCopyPdfIsRejectedWithExplicitReason() = runBlocking<Unit> {
        val file = protectedPdf("", allowCopy = false)
        val result = extractor.extract(Uri.fromFile(file), "1", "s-copy")
        assertFalse(result.accepted)
        assertTrue(result.rejectedReason!!.contains("限制文本复制"))
        file.delete()
    }

    @Test
    fun corruptPdfIsRejected() = runBlocking<Unit> {
        val file = cacheFile("corrupt", ".pdf")
        file.writeText("not a pdf at all")
        val result = extractor.extract(Uri.fromFile(file), "1", "s-corrupt")
        assertFalse(result.accepted)
        assertTrue(result.rejectedReason!!.contains("损坏"))
        file.delete()
    }

    @Test
    fun blankPdfYieldsUnreadableBlocksAndIsRejected() = runBlocking<Unit> {
        val file = blankPdf(2)
        val result = extractor.extract(Uri.fromFile(file), "1-2", "s-blank")
        assertFalse(result.accepted)
        assertTrue(result.manifest!!.blocks.all { it.quality == SourceQuality.UNREADABLE })
        assertEquals(2, result.manifest!!.pageIssues.size)
        assertTrue(result.rejectedReason!!.contains("没有可用文本"))
        file.delete()
    }

    @Test
    fun scannedAndMixedPdfsAreDistinguished() = runBlocking<Unit> {
        val scanned = imagePdf(withText = false)
        val scannedResult = extractor.extract(Uri.fromFile(scanned), "1", "s-scan")
        assertFalse(scannedResult.accepted)
        assertEquals(SourceQuality.UNREADABLE, scannedResult.manifest!!.blocks.single().quality)
        assertTrue(scannedResult.manifest!!.blocks.single().issues.any { it.contains("扫描") })
        scanned.delete()

        val mixed = imagePdf(withText = true)
        val mixedResult = extractor.extract(Uri.fromFile(mixed), "1", "s-mix")
        assertTrue(mixedResult.accepted)
        assertEquals(SourceQuality.PARTIAL, mixedResult.manifest!!.blocks.single().quality)
        assertEquals(SourceInputType.PDF, mixedResult.manifest!!.inputType)
        mixed.delete()
    }

    @Test
    fun screenshotCountAndByteLimitsRejectBeforeOcr() = runBlocking<Unit> {
        val tiny = jpeg("tiny")
        val sixImages = List(6) { Uri.fromFile(tiny) }
        val tooMany = ocr.extract(sixImages, "s-six")
        assertFalse(tooMany.accepted)
        assertTrue(tooMany.rejectedReason!!.contains("1–5"))

        val oversized = cacheFile("shot-big", ".jpg")
        oversized.outputStream().use { it.write(ByteArray((SourceLimits.MAX_IMAGE_BYTES + 1).toInt())) }
        val single = ocr.extract(listOf(Uri.fromFile(oversized)), "s-single")
        assertFalse(single.accepted)
        assertTrue(single.rejectedReason!!.contains("5 MB"))

        val totalLarge = List(5) {
            val f = cacheFile("shot-total", ".jpg")
            f.outputStream().use { it.write(ByteArray(4_000_001)) }
            f
        }
        val total = ocr.extract(totalLarge.map { Uri.fromFile(it) }, "s-total")
        assertFalse(total.accepted)
        assertTrue(total.rejectedReason!!.contains("20 MB"))
        oversized.delete()
        totalLarge.forEach { it.delete() }
        tiny.delete()
    }

    @Test
    fun exifRotatedScreenshotProducesOneOrderedBlock() = runBlocking<Unit> {
        val file = jpeg("rotated")
        android.media.ExifInterface(file.path).apply {
            setAttribute(android.media.ExifInterface.TAG_ORIENTATION, "6")
            saveAttributes()
        }
        val result = ocr.extract(listOf(Uri.fromFile(file)), "s-exif")
        val manifest = result.manifest
        if (manifest != null) {
            assertEquals(1, manifest.blocks.size)
            assertEquals(1, manifest.blocks.single().page)
            assertEquals(listOf(1), manifest.imageOrder)
        }
        file.delete()
    }

    @Test
    fun scannedImageWithRealTextFallsBackToOfflineOcr() = runBlocking<Unit> {
        val file = textImagePdf("CPU SCHEDULING PROCESS")
        val result = extractor.extract(Uri.fromFile(file), "1", "s-imgocr")
        assertTrue(result.accepted)
        val block = result.manifest!!.blocks.single()
        assertEquals(1, block.page)
        assertTrue("OCR 应识别出正文，实际为「${block.text}」", block.text.length >= 8)
        assertEquals(SourceQuality.PARTIAL, block.quality)
        assertTrue(block.issues.any { it.contains("离线 OCR") })
        file.delete()
    }

}
