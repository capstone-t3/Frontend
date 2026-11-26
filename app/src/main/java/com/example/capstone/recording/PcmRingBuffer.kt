package com.example.capstone.recording

import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 최근 녹음(16bit PCM mono)만 보관하는 고정 크기 버퍼.
 * 마지막으로 쓴 시각을 기준으로 "샘플 위치 ↔ 실제 시각"을 계산한다.
 */
class PcmRingBuffer(private val capacity: Int, private val sampleRate: Int = ObservationRecordingService.SAMPLE_RATE) {
    private val data = ShortArray(capacity)
    private var totalWritten = 0L
    private var lastWriteMs = 0L

    class Clip(val samples: ShortArray, val startMs: Long, val endMs: Long)

    @Synchronized
    fun write(src: ShortArray, count: Int, nowMs: Long) {
        for (i in 0 until count) {
            data[((totalWritten + i) % capacity).toInt()] = src[i]
        }
        totalWritten += count
        lastWriteMs = nowMs
    }

    /** [fromMs, toMs] 구간 중 아직 버퍼에 남아 있는 부분을 잘라 준다 */
    @Synchronized
    fun slice(fromMs: Long, toMs: Long): Clip? {
        if (totalWritten == 0L) return null
        val oldest = maxOf(0L, totalWritten - capacity)
        fun indexAt(ms: Long) = totalWritten - (lastWriteMs - ms) * sampleRate / 1000
        val from = indexAt(fromMs).coerceIn(oldest, totalWritten)
        val to = indexAt(toMs).coerceIn(from, totalWritten)
        val n = (to - from).toInt()
        val out = ShortArray(n) { data[((from + it) % capacity).toInt()] }
        fun msAt(index: Long) = lastWriteMs - (totalWritten - index) * 1000 / sampleRate
        return Clip(out, msAt(from), msAt(to))
    }
}

object WavWriter {
    fun write(file: File, samples: ShortArray, sampleRate: Int) {
        val dataBytes = samples.size * 2
        DataOutputStream(FileOutputStream(file).buffered()).use { out ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(36 + dataBytes); put("WAVE".toByteArray())
                put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1) // PCM, mono
                putInt(sampleRate); putInt(sampleRate * 2); putShort(2); putShort(16)
                put("data".toByteArray()); putInt(dataBytes)
            }
            out.write(header.array())
            val body = ByteBuffer.allocate(dataBytes).order(ByteOrder.LITTLE_ENDIAN)
            body.asShortBuffer().put(samples)
            out.write(body.array())
        }
    }
}
