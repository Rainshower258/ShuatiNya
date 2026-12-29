package com.example.english.ai

import android.content.Context

/** Local lab only. adb reverse maps this exact port to the loopback model server. */
class ApiSettings(@Suppress("UNUSED_PARAMETER") context: Context) {
    val baseUrl = "http://127.0.0.1:18126/v1/"
    val model = "qwen-local"
}
