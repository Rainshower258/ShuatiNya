package com.example.english.ai.source

/**
 * 统一按十进制 MB 计数：1 MB = 1,000,000 字节。
 * 所有上限都按流式读取到的真实字节数判断，不信任 ContentResolver 声明的长度。
 */
object SourceLimits {
    const val BYTES_PER_MB: Long = 1_000_000L

    const val MAX_PDF_BYTES: Long = 10 * BYTES_PER_MB
    const val MAX_PDF_PAGES: Int = 20

    const val MAX_IMAGES: Int = 5
    const val MAX_IMAGE_BYTES: Long = 5 * BYTES_PER_MB
    const val MAX_IMAGES_TOTAL_BYTES: Long = 20 * BYTES_PER_MB

    const val MAX_TEXT_CHARS: Int = 20_000

    fun pdfTooLarge(bytes: Long): Boolean = bytes > MAX_PDF_BYTES

    fun imageTooLarge(bytes: Long): Boolean = bytes > MAX_IMAGE_BYTES

    fun imagesTooLarge(totalBytes: Long): Boolean = totalBytes > MAX_IMAGES_TOTAL_BYTES

    fun tooManyImages(count: Int): Boolean = count !in 1..MAX_IMAGES
}
