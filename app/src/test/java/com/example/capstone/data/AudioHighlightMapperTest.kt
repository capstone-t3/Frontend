package com.example.capstone.data

import com.example.capstone.data.remote.AiRecordResponse
import com.example.capstone.data.remote.EventDetailResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioHighlightMapperTest {
    private fun json(s: String): JsonElement = Json.parseToJsonElement(s)

    private fun event(highlight: JsonElement?, clipStart: Long? = 1500) = EventDetailResponse(
        eventId = 1,
        incidentAudio = AiRecordResponse(id = 1, clipStartOffsetMs = clipStart, audioHighlight = highlight),
    )

    @Test fun `세션 기준 시간을 녹음 파일 기준으로 바꾼다`() {
        val h = event(
            json(
                """{"status":"OK","highlight":{"startOffsetMs":31500,"endOffsetMs":39000,
                "reasons":[{"type":"EVIDENCE_SPEECH","label":"상황 근거 발화"},{"type":"SOUND_CANDIDATE","label":"울음소리 후보"}]}}""",
            ),
        ).audioHighlight()!!
        assertEquals(30000L, h.startMs)
        assertEquals(37500L, h.endMs)
        assertEquals(listOf("상황 근거 발화", "울음소리 후보"), h.reasons)
        assertEquals(false, h.isFallback)
    }

    @Test fun `감지 직전 대체 구간`() {
        val h = event(
            json("""{"status":"FALLBACK_BEFORE_DETECTION","highlight":{"startOffsetMs":176460,"endOffsetMs":186460,"reasons":[]}}"""),
        ).audioHighlight()!!
        assertTrue(h.isFallback)
        assertEquals(10000L, h.endMs - h.startMs)
    }

    @Test fun `highlight 객체만 와도 처리`() {
        val h = event(json("""{"startOffsetMs":2000,"endOffsetMs":5000}"""), clipStart = null).audioHighlight()!!
        assertEquals(2000L, h.startMs)
        assertEquals(5000L, h.endMs)
    }

    @Test fun `없거나 잘못된 구간이면 null`() {
        assertNull(event(null).audioHighlight())
        assertNull(event(json("""{"status":"OK","highlight":{"startOffsetMs":5000,"endOffsetMs":5000}}""")).audioHighlight())
        assertNull(event(json("""{"status":"OK"}""")).audioHighlight())
    }
}
