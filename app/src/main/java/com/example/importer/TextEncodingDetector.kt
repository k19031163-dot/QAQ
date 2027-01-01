package com.example.importer

import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * TXT 文件编码自动识别：支持 UTF-8 BOM、UTF-16LE/BE BOM、UTF-8、GB18030（兼容 GBK/GB2312）。
 */
object TextEncodingDetector {

    private const val SAMPLE_BYTES = 128 * 1024 // 128KB 采样足以可靠识别编码，且不占用大内存

    data class DetectionResult(
        val charset: Charset,
        val skipBomBytes: Int,
        val displayName: String
    )

    fun detect(file: File): DetectionResult {
        val sample = readSample(file, SAMPLE_BYTES)
        if (sample.isEmpty()) {
            return DetectionResult(Charsets.UTF_8, 0, "UTF-8")
        }

        // 1. 先检查 BOM 头
        if (sample.size >= 3 &&
            sample[0] == 0xEF.toByte() &&
            sample[1] == 0xBB.toByte() &&
            sample[2] == 0xBF.toByte()
        ) {
            return DetectionResult(Charsets.UTF_8, 3, "UTF-8 BOM")
        }
        if (sample.size >= 2 &&
            sample[0] == 0xFF.toByte() &&
            sample[1] == 0xFE.toByte()
        ) {
            return DetectionResult(Charsets.UTF_16LE, 2, "UTF-16LE")
        }
        if (sample.size >= 2 &&
            sample[0] == 0xFE.toByte() &&
            sample[1] == 0xFF.toByte()
        ) {
            return DetectionResult(Charsets.UTF_16BE, 2, "UTF-16BE")
        }

        // 2. 严格尝试 UTF-8 解码（裁掉样本尾部可能被截断的多字节尾巴）
        val safeLen = if (file.length() > sample.size) trimUtf8Tail(sample) else sample.size
        if (isValidUtf8(sample, safeLen)) {
            return DetectionResult(Charsets.UTF_8, 0, "UTF-8")
        }

        // 3. 回退到 GB18030（完整超集兼容 GBK / GB2312）
        val gb18030 = runCatching { Charset.forName("GB18030") }.getOrNull()
        if (gb18030 != null) {
            val gbk = runCatching { Charset.forName("GBK") }.getOrNull()
            // 优先使用 GB18030 解码，界面显示易于识别的名称
            val label = if (gbk != null && isValidCharset(sample, safeLen, gbk)) "GBK" else "GB18030"
            return DetectionResult(gb18030, 0, label)
        }

        return DetectionResult(Charsets.UTF_8, 0, "UTF-8")
    }

    private fun readSample(file: File, maxBytes: Int): ByteArray {
        FileInputStream(file).use { input ->
            val targetSize = minOf(maxBytes.toLong(), file.length()).toInt().coerceAtLeast(0)
            val buffer = ByteArray(targetSize)
            var offset = 0
            while (offset < targetSize) {
                val read = input.read(buffer, offset, targetSize - offset)
                if (read <= 0) break
                offset += read
            }
            return if (offset == buffer.size) buffer else buffer.copyOf(offset)
        }
    }

    /**
     * 若采样截断在 UTF-8 多字节字符中间，回退到最后一个完整字符边界，避免误判为非 UTF-8。
     */
    private fun trimUtf8Tail(bytes: ByteArray): Int {
        var end = bytes.size
        val lookback = minOf(4, end)
        for (k in 1..lookback) {
            val idx = end - k
            val b = bytes[idx].toInt() and 0xFF
            if ((b and 0xC0) != 0x80) {
                val expectedLen = when {
                    b < 0x80 -> 1
                    (b and 0xE0) == 0xC0 -> 2
                    (b and 0xF0) == 0xE0 -> 3
                    (b and 0xF8) == 0xF0 -> 4
                    else -> 1
                }
                if (idx + expectedLen > end) {
                    end = idx
                }
                break
            }
        }
        return end
    }

    private fun isValidUtf8(bytes: ByteArray, length: Int): Boolean {
        return isValidCharset(bytes, length, Charsets.UTF_8)
    }

    private fun isValidCharset(bytes: ByteArray, length: Int, charset: Charset): Boolean {
        return try {
            val decoder = charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes, 0, length))
            true
        } catch (_: Exception) {
            false
        }
    }
}
