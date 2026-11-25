package com.example.capstone.watch

import com.example.capstone.watch.CaptureDispatcher.CAPTURED
import com.example.capstone.watch.CaptureDispatcher.CAPTURED_PARTIAL
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureCoverageTest {
    private val detectedAt = 10_000_000L
    private fun clip(start: Long, end: Long) = WatchProtocol.AudioClipInfo(eventId = 1, sessionId = 1, startMs = start, endMs = end)

    @Test fun `감지 직전 5분을 다 담으면 CAPTURED`() {
        assertEquals(CAPTURED, CaptureDispatcher.coverage(clip(detectedAt - 300_000, detectedAt), detectedAt, sessionStartedAtMs = 0))
    }

    @Test fun `세션이 5분보다 짧으면 세션 시작부터 담으면 CAPTURED`() {
        val start = detectedAt - 60_000
        assertEquals(CAPTURED, CaptureDispatcher.coverage(clip(start + 1_500, detectedAt - 500), detectedAt, start))
    }

    @Test fun `앞이나 뒤가 비면 CAPTURED_PARTIAL`() {
        assertEquals(CAPTURED_PARTIAL, CaptureDispatcher.coverage(clip(detectedAt - 120_000, detectedAt), detectedAt, 0))
        assertEquals(CAPTURED_PARTIAL, CaptureDispatcher.coverage(clip(detectedAt - 300_000, detectedAt - 30_000), detectedAt, 0))
    }
}
