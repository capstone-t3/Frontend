package com.example.capstone.wear.link

/**
 * 폰 ↔ 워치 Wearable Data Layer 경로.
 * app 모듈의 com.example.capstone.watch.WatchProtocol 과 값이 똑같아야 한다.
 */
object WatchProtocol {
    /** data: "sessionId,sessionStartedAtMs" */
    const val SESSION_START = "/session/start"
    /** data: 없음 */
    const val SESSION_END = "/session/end"
    /** data: "eventId,detectedAtMs" */
    const val SESSION_CAPTURE = "/session/capture"
    /** 워치 → 폰 채널 경로: /audio/{eventId}/{sessionId}/{recordingStartMs}/{recordingEndMs} */
    const val AUDIO_PREFIX = "/audio"

    fun audioPath(eventId: Long, sessionId: Long, startMs: Long, endMs: Long) =
        "$AUDIO_PREFIX/$eventId/$sessionId/$startMs/$endMs"

    /** "1,2" → (1, 2) */
    fun parsePair(data: ByteArray): Pair<Long, Long>? {
        val parts = String(data).split(',')
        if (parts.size != 2) return null
        val a = parts[0].trim().toLongOrNull() ?: return null
        val b = parts[1].trim().toLongOrNull() ?: return null
        return a to b
    }
}
