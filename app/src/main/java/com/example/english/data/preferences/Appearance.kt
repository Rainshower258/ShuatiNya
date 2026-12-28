package com.example.english.data.preferences

object Appearance {
    const val DEFAULT_MODE = "DARK"
    const val NIGHT = 0xFF151A25L
    const val DAY = 0xFFD4DAE3L

    fun background(mode: String, saved: Long?, legacy: Long?): Long {
        if (saved != null) return saved
        // The first version used one shared color. Keep a custom tone on the
        // matching side only, so a mode change cannot put pale text on white.
        if (legacy != null && legacy.toInt() != -1) {
            val rgb = legacy.toInt()
            val luma = (rgb shr 16 and 255) * 299 + (rgb shr 8 and 255) * 587 + (rgb and 255) * 114
            if (mode == "LIGHT" && luma >= 160000 || mode == "DARK" && luma <= 90000) return legacy
        }
        return if (mode == "LIGHT") DAY else NIGHT
    }
}
