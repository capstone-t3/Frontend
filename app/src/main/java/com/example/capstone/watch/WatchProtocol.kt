package com.example.capstone.watch

/**
 * 폰 ↔ 워치 Wearable Data Layer 경로.
 * wear 모듈의 com.example.capstone.wear.link.WatchProtocol 과 값이 똑같아야 한다.
 *
 * 흐름: 폰 세션 시작 → [SESSION_START] → 워치 녹음 시작
 *      감지 이벤트 → [SESSION_CAPTURE] → 워치가 감지 직전 녹음을 잘라 [AUDIO_PREFIX] 채널로 폰에 보냄 → 폰이 서버 업로드
 *      세션 종료 → [SESSION_END] → 워치 녹음 종료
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

    data class AudioClipInfo(val eventId: Long, val sessionId: Long, val startMs: Long, val endMs: Long)

    fun parseAudioPath(path: String): AudioClipInfo? {
        val parts = path.removePrefix("$AUDIO_PREFIX/").split('/')
        if (!path.startsWith("$AUDIO_PREFIX/") || parts.size != 4) return null
        val n = parts.map { it.toLongOrNull() ?: return null }
        return AudioClipInfo(n[0], n[1], n[2], n[3])
    }
}
