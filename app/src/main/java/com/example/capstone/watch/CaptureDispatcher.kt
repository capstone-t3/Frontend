package com.example.capstone.watch

import android.content.Context
import android.util.Log
import com.example.capstone.data.remote.ApiClient
import com.example.capstone.data.remote.CaptureAck
import com.example.capstone.data.remote.CaptureRequestResponse
import com.example.capstone.data.serverTimeMillis
import com.example.capstone.debug.PhoneMicTest
import com.example.capstone.recording.ObservationRecordingService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException
import java.util.concurrent.ConcurrentHashMap

/**
 * 서버의 녹음 확보 요청(GET /sessions/{id}/capture-requests) 처리:
 * 워치에 감지 직전 녹음을 요청 → 워치가 보낸 녹음 파일을 폰이 받으면 → 서버에 ACK.
 *
 * - 워치 응답 = [PhoneWearListenerService] 가 녹음 파일을 받은 것 ([onWatchAudio]).
 *   요청한 구간(감지 직전 최대 5분)을 다 담았으면 CAPTURED, 일부만이면 CAPTURED_PARTIAL.
 * - 워치 응답을 3번 시도해도 못 받으면 FAILED / WATCH_CAPTURE_UNCONFIRMED.
 * - 정한 ACK 는 먼저 기기에 저장하고 보낸다 → 서버 응답이 유실돼도 같은 ACK 만 다시 보냄 (재캡처 안 함).
 * - CAPTURED 는 워치에서 파일을 확보했다는 뜻이고, 서버 업로드는 [WatchAudioUploader] 가 따로 한다.
 */
object CaptureDispatcher {
    private const val TAG = "CaptureDispatcher"
    private const val PREFS = "capture_requests"
    private const val MAX_ATTEMPTS = 3
    /** 워치가 5분 녹음을 AAC 로 압축해 보내는 시간까지 기다림 */
    private const val ATTEMPT_TIMEOUT_MS = 30_000L
    private const val ACK_RETRIES = 3
    /** 워치의 녹음 앞뒤 기준과 같게 (wear WatchRecordingService.PRE_MS / CLOCK_MARGIN_MS) */
    private const val PRE_MS = 5 * 60_000L
    private const val SESSION_START_MARGIN_MS = 1_500L
    /** 이 정도 모자라는 건 다 담은 것으로 봄 (인코딩·버퍼 경계) */
    private const val COVERAGE_TOLERANCE_MS = 2_000L

    const val CAPTURED = "CAPTURED"
    const val CAPTURED_PARTIAL = "CAPTURED_PARTIAL"
    const val FAILED = "FAILED"
    const val WATCH_CAPTURE_UNCONFIRMED = "WATCH_CAPTURE_UNCONFIRMED"

    // 화면·세션이 끝나도 ACK 까지 마치도록 프로세스 단위 scope
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** requestId → 처리 중인 작업 (같은 요청을 폴링마다 또 시작하지 않게) */
    private val running = ConcurrentHashMap<Long, Job>()
    /** eventId → 워치 녹음을 기다리는 중 */
    private val waiters = ConcurrentHashMap<Long, CompletableDeferred<WatchProtocol.AudioClipInfo>>()
    /** 기다리는 쪽이 없을 때 도착한 워치 녹음 (시간 초과 직후 등) → 다음 시도에서 바로 씀 */
    private val received = ConcurrentHashMap<Long, WatchProtocol.AudioClipInfo>()

    /** 워치에 보낸 요청 한 번 (전송 결과 + 녹음 대기) */
    private class WatchAttempt(
        val sent: CompletableDeferred<Int>,
        val audio: CompletableDeferred<WatchProtocol.AudioClipInfo>,
    )

    /**
     * PENDING 요청 하나를 처리. 이미 처리 중이거나 ACK 를 마친 요청이면 무시.
     * 첫 워치 요청은 이 함수 안에서 바로 [WatchLink] 큐에 넣는다 → 뒤이어 보내는 세션 종료보다 먼저 워치에 도착
     * (종료가 먼저 가면 워치가 녹음을 버려서 잘라 보낼 소리가 없음).
     */
    fun dispatch(context: Context, request: CaptureRequestResponse, sessionStartedAtMs: Long?) {
        if (request.captureStatus != null && request.captureStatus != "PENDING") return
        if (running.containsKey(request.requestId)) return
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = key(request)
        if (prefs.getBoolean("$key-reported", false)) return

        if (PhoneMicTest.ENABLED) {
            // 테스트: 워치 대신 폰 마이크 녹음을 잘라 올림 (업로드는 ObservationRecordingService 가 함)
            if (prefs.getString(key, null) == null) {
                val detectedAt = serverTimeMillis(request.detectedAt) ?: System.currentTimeMillis()
                ObservationRecordingService.captureEvent(app, request.eventId, detectedAt)
                prefs.edit().putString(key, "$CAPTURED,").apply()
            }
            running[request.requestId] = scope.launch {
                try {
                    process(app, request, sessionStartedAtMs, null)
                } finally {
                    running.remove(request.requestId)
                }
            }
            return
        }

        val first = if (prefs.getString(key, null) == null && prefs.getInt("$key-attempts", 0) < MAX_ATTEMPTS) {
            prefs.edit().putInt("$key-attempts", prefs.getInt("$key-attempts", 0) + 1).apply()
            sendCapture(app, request)
        } else {
            null
        }
        running[request.requestId] = scope.launch {
            try {
                process(app, request, sessionStartedAtMs, first)
            } finally {
                running.remove(request.requestId)
            }
        }
    }

    private fun key(req: CaptureRequestResponse) = "capture-${req.sessionId}-${req.requestId}"

    /** 워치가 보낸 녹음 파일을 폰이 다 받았을 때 ([WatchAudioUploader]) */
    fun onWatchAudio(info: WatchProtocol.AudioClipInfo) {
        val waiter = waiters[info.eventId]
        if (waiter != null) waiter.complete(info) else received[info.eventId] = info
    }

    private suspend fun process(
        context: Context,
        req: CaptureRequestResponse,
        sessionStartedAtMs: Long?,
        first: WatchAttempt?,
    ) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = key(req)
        val ack = loadAck(prefs.getString(key, null)) ?: run {
            val ack = captureFromWatch(context, req, sessionStartedAtMs, "$key-attempts", first)
            prefs.edit().putString(key, "${ack.status},${ack.failureCode.orEmpty()}").apply()
            ack
        }
        if (report(req, ack)) prefs.edit().putBoolean("$key-reported", true).apply()
    }

    /** 워치에 최대 3번 요청하고 결과로 ACK 를 정한다. 시도 횟수는 앱을 다시 켜도 이어진다 */
    private suspend fun captureFromWatch(
        context: Context,
        req: CaptureRequestResponse,
        sessionStartedAtMs: Long?,
        attemptsKey: String,
        first: WatchAttempt?,
    ): CaptureAck {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val detectedAt = serverTimeMillis(req.detectedAt) ?: System.currentTimeMillis()
        var pending = first // 이미 보낸 첫 요청이 있으면 그 결과부터 기다림
        while (true) {
            // 지난 시도의 시간 초과 뒤에 늦게 도착한 녹음이 있으면 다시 요청하지 않고 그걸 씀
            received.remove(req.eventId)?.takeIf { it.sessionId == req.sessionId }?.let {
                return CaptureAck(coverage(it, detectedAt, sessionStartedAtMs))
            }
            val attempt = pending ?: run {
                val attempts = prefs.getInt(attemptsKey, 0)
                if (attempts >= MAX_ATTEMPTS) return CaptureAck(FAILED, WATCH_CAPTURE_UNCONFIRMED)
                prefs.edit().putInt(attemptsKey, attempts + 1).apply()
                sendCapture(context, req)
            }
            pending = null
            val attempts = prefs.getInt(attemptsKey, 0)

            val info = awaitWatchAudio(req.eventId, attempt)
            if (info != null && info.sessionId == req.sessionId) {
                val status = coverage(info, detectedAt, sessionStartedAtMs)
                Log.i(TAG, "request ${req.requestId} (event ${req.eventId}): 워치 녹음 확인 → $status")
                return CaptureAck(status)
            }
            Log.w(TAG, "request ${req.requestId}: 워치 응답 없음 ($attempts/$MAX_ATTEMPTS)")
            if (attempts < MAX_ATTEMPTS) delay(3_000L * attempts)
        }
    }

    /** 워치에 녹음 확보 요청을 큐에 넣고(바로 반환), 녹음을 받을 준비를 한다 */
    private fun sendCapture(context: Context, req: CaptureRequestResponse): WatchAttempt {
        val detectedAt = serverTimeMillis(req.detectedAt) ?: System.currentTimeMillis()
        val attempt = WatchAttempt(CompletableDeferred(), CompletableDeferred())
        waiters[req.eventId] = attempt.audio
        WatchLink.capture(context, req.eventId, detectedAt) { n -> attempt.sent.complete(n) }
        return attempt
    }

    private suspend fun awaitWatchAudio(eventId: Long, attempt: WatchAttempt): WatchProtocol.AudioClipInfo? {
        try {
            if (attempt.sent.await() == 0) return null // 연결된 워치 없음
            return withTimeoutOrNull(ATTEMPT_TIMEOUT_MS) { attempt.audio.await() }
        } finally {
            waiters.remove(eventId, attempt.audio)
        }
    }

    /** 요청 구간 [max(감지-5분, 세션 시작), 감지] 을 다 담았으면 CAPTURED */
    internal fun coverage(info: WatchProtocol.AudioClipInfo, detectedAt: Long, sessionStartedAtMs: Long?): String {
        val wantFrom = maxOf(detectedAt - PRE_MS, (sessionStartedAtMs ?: 0L) + SESSION_START_MARGIN_MS)
        val full = info.startMs <= wantFrom + COVERAGE_TOLERANCE_MS && info.endMs >= detectedAt - COVERAGE_TOLERANCE_MS
        return if (full) CAPTURED else CAPTURED_PARTIAL
    }

    /** 서버에 ACK. 성공(또는 이미 다른 결과로 처리돼 409)이면 true */
    private suspend fun report(req: CaptureRequestResponse, ack: CaptureAck): Boolean {
        repeat(ACK_RETRIES) { attempt ->
            try {
                ApiClient.api.ackCaptureRequest(req.sessionId, req.requestId, ack)
                Log.i(TAG, "request ${req.requestId}: ACK ${ack.status} ${ack.failureCode.orEmpty()}")
                return true
            } catch (e: HttpException) {
                if (e.code() in 400..499) {
                    // 404(다른 세션)·409(이미 다른 결과) → 다시 보내도 같음
                    Log.w(TAG, "request ${req.requestId}: ACK 거절 ${e.code()}")
                    return e.code() == 409
                }
                Log.w(TAG, "request ${req.requestId}: ACK 실패 (${attempt + 1}/$ACK_RETRIES)", e)
            } catch (e: Exception) {
                Log.w(TAG, "request ${req.requestId}: ACK 실패 (${attempt + 1}/$ACK_RETRIES)", e)
            }
            delay(3_000L * (attempt + 1))
        }
        return false // 다음 폴링에서 저장된 ACK 로 다시 보냄
    }

    private fun loadAck(saved: String?): CaptureAck? {
        if (saved.isNullOrEmpty()) return null
        val (status, code) = saved.split(',', limit = 2).let { it[0] to it.getOrNull(1).orEmpty() }
        return CaptureAck(status, code.ifEmpty { null })
    }
}
