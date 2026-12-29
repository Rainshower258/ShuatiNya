package com.example.english.ai.source

/**
 * EXIF 方向到旋转角度的纯映射（不依赖 android.media，便于 JVM 测试）。
 * 取值与 android.media.ExifInterface.ORIENTATION_* 一致。
 */
object ExifRotation {
    fun degreesForOrientation(orientation: Int): Int = when (orientation) {
        5, 6 -> 90
        3, 4 -> 180
        7, 8 -> 270
        else -> 0
    }

    fun flipForOrientation(orientation: Int): Boolean = orientation in setOf(2, 4, 5, 7)
}
