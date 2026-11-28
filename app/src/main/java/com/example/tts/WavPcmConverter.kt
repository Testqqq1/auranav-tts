package com.example.tts

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Pure-Kotlin WAV/PCM16 converter for normalizing audio buffers to 24kHz 16-bit mono PCM.
 */
object WavPcmConverter {

    const val TARGET_SAMPLE_RATE = 24000

    fun isWavHeader(bytes: ByteArray): Boolean {
        return bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
    }

    fun parseWavToPcm24k(bytes: ByteArray, targetSampleRate: Int = TARGET_SAMPLE_RATE): ByteArray {
        if (!isWavHeader(bytes) || bytes.size <= 44) return bytes
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val channels = buf.getShort(22).toInt().coerceAtLeast(1)
        val sampleRate = buf.getInt(24).coerceAtLeast(8000)

        // Locate "data" chunk robustly (WAV headers can contain LIST/JUNK chunks before data)
        var offset = 12
        var dataStart = 44
        var dataSize = bytes.size - 44
        while (offset + 8 <= bytes.size) {
            val chunkId = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkLen = ByteBuffer.wrap(bytes, offset + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (chunkId == "data") {
                dataStart = offset + 8
                dataSize = chunkLen.coerceAtMost(bytes.size - dataStart).coerceAtLeast(0)
                break
            }
            if (chunkLen < 0) break
            offset += 8 + chunkLen + (chunkLen and 1)
        }

        val pcmRaw = bytes.copyOfRange(dataStart, (dataStart + dataSize).coerceAtMost(bytes.size))
        val monoPcm = if (channels == 2) stereoToMonoPcm16(pcmRaw) else pcmRaw
        return resampleMonoPcm16(monoPcm, sampleRate, targetSampleRate)
    }

    fun stereoToMonoPcm16(stereo: ByteArray): ByteArray {
        val frames = stereo.size / 4
        val out = ByteArray(frames * 2)
        val inBuf = ByteBuffer.wrap(stereo).order(ByteOrder.LITTLE_ENDIAN)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            val l = inBuf.short.toInt()
            val r = inBuf.short.toInt()
            outBuf.putShort(((l + r) / 2).toShort())
        }
        return out
    }

    fun resampleMonoPcm16(input: ByteArray, srcRate: Int, dstRate: Int): ByteArray {
        if (srcRate == dstRate || input.size < 4) return input
        val srcSamples = input.size / 2
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val dstSamples = (srcSamples / ratio).toInt().coerceAtLeast(1)
        val inBuf = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN)
        val out = ByteArray(dstSamples * 2)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until dstSamples) {
            val pos = i * ratio
            val idx0 = pos.toInt().coerceIn(0, srcSamples - 1)
            val idx1 = (idx0 + 1).coerceIn(0, srcSamples - 1)
            val frac = pos - idx0
            val s0 = inBuf.getShort(idx0 * 2).toInt()
            val s1 = inBuf.getShort(idx1 * 2).toInt()
            val interpolated = (s0 + (s1 - s0) * frac)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            outBuf.putShort(interpolated.toShort())
        }
        return out
    }
}
