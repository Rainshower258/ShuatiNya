package com.example.english.ai.source

import java.io.InputStream
import java.io.OutputStream

class SourceLimitExceeded(message: String) : Exception(message)

/**
 * 流式限长复制：逐块计数真实字节，超过上限立刻抛错，绝不静默截断。
 * 调用方必须在异常后删除临时文件，不得继续解析或请求模型。
 */
object SourceByteGuard {
    private const val BUFFER_SIZE = 64 * 1024

    fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
        var total = 0L
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            val next = total + read
            if (next > limit) {
                throw SourceLimitExceeded("文件超过上限 ${limit} 字节（1 MB = 1,000,000 字节）")
            }
            output.write(buffer, 0, read)
            total = next
        }
        return total
    }
}
