package com.example

import com.example.tts.WavPcmConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavPcmConverterTest {

    private fun buildWav(
        sampleRate: Int,
        channels: Int,
        pcmSamples: ShortArray,
        includeJunkChunk: Boolean = false
    ): ByteArray {
        val pcmBytes = ByteArray(pcmSamples.size * 2)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcmSamples)

        val out = ByteArrayOutputStream()
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLE(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun writeShortLE(v: Short) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v).array())

        val junkSize = if (includeJunkChunk) 12 else 0 // 8-byte header + 4-byte payload
        val totalDataLen = 36 + junkSize + pcmBytes.size

        writeAscii("RIFF")
        writeIntLE(totalDataLen)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16) // PCM fmt chunk size
        writeShortLE(1) // PCM format
        writeShortLE(channels.toShort())
        writeIntLE(sampleRate)
        writeIntLE(sampleRate * channels * 2)
        writeShortLE((channels * 2).toShort())
        writeShortLE(16) // bits per sample

        if (includeJunkChunk) {
            writeAscii("JUNK")
            writeIntLE(4)
            writeIntLE(0)
        }

        writeAscii("data")
        writeIntLE(pcmBytes.size)
        out.write(pcmBytes)
        return out.toByteArray()
    }

    @Test
    fun resamples16kMonoWavTo24kMonoPcm() {
        val srcSamples = ShortArray(160) { (it * 100).toShort() }
        val wav = buildWav(sampleRate = 16000, channels = 1, pcmSamples = srcSamples)

        assertTrue(WavPcmConverter.isWavHeader(wav))
        val pcm24k = WavPcmConverter.parseWavToPcm24k(wav)
        // 160 samples @ 16kHz -> 240 samples @ 24kHz -> 480 bytes
        assertEquals(240 * 2, pcm24k.size)
    }

    @Test
    fun downmixes24kStereoWavToMonoPcm() {
        // 4 stereo frames: (L=1000, R=3000) -> mono 2000
        val stereoSamples = shortArrayOf(1000, 3000, -1000, -3000, 4000, 0, 200, 200)
        val wav = buildWav(sampleRate = 24000, channels = 2, pcmSamples = stereoSamples, includeJunkChunk = true)

        val pcm24k = WavPcmConverter.parseWavToPcm24k(wav)
        assertEquals(4 * 2, pcm24k.size)

        val buf = ByteBuffer.wrap(pcm24k).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(2000.toShort(), buf.getShort(0))
        assertEquals((-2000).toShort(), buf.getShort(2))
        assertEquals(2000.toShort(), buf.getShort(4))
        assertEquals(200.toShort(), buf.getShort(6))
    }
}
