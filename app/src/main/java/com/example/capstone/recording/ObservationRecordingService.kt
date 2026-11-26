package com.example.capstone.recording

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.capstone.MainActivity
import com.example.capstone.R
import com.example.capstone.data.remote.ApiClient
import com.example.capstone.data.remote.IncidentRecordingRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import kotlinx.coroutines.CancellationException
import java.time.Instant

/**
 * 관찰 세션 동안 폰 마이크로 계속 녹음한다 (최근 [BUFFER_SECONDS]초만 메모리에 보관).
 * 감지 이벤트가 생기면 감지 직전 최대 [PRE_MS](5분) + 감지 후 [POST_MS] 구간을 m4a(AAC) 로 잘라
 * POST /events/{eventId}/audio/recordings 로 올리고, 녹음을 끝낸다 (알림이 가면 녹음 종료).
 * 그 뒤로는 세션이 끝날 때까지 다시 녹음하지 않는다 (AppViewModel.recordingStopped).
 *
 * 시작/종료: [start] / [stop], 이벤트 녹음 요청: [captureEvent]
 */
class ObservationRecordingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ring: PcmRingBuffer? = null
    private var audioRecord: AudioRecord? = null
    private var sessionId: Long = -1
    /** 서버가 기록한 세션 시작 시각. 녹음 구간이 이보다 앞서면 서버가 400 으로 거절함 */
    private var sessionStartedAtMs: Long = 0
    private val pendingCaptures = mutableMapOf<Long, kotlinx.coroutines.Job>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val sid = intent.getLongExtra(EXTRA_SESSION_ID, -1)
                sessionStartedAtMs = intent.getLongExtra(EXTRA_SESSION_STARTED_AT, 0)
                if (!goForeground()) return START_NOT_STICKY
                if (sid != sessionId || audioRecord == null) {
                    sessionId = sid
                    startRecording()
                }
            }
            ACTION_CAPTURE -> {
                val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1)
                val detectedAt = intent.getLongExtra(EXTRA_DETECTED_AT, System.currentTimeMillis())
                // 녹음이 이미 끝났으면(앞선 알림) 올릴 새 녹음이 없음
                if (eventId > 0 && audioRecord != null) scheduleCapture(eventId, detectedAt)
            }
            ACTION_STOP -> stopAll()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopRecording()
        scope.cancel()
        instanceRunning = false
        super.onDestroy()
    }

    // ───────── 녹음 ─────────

    private fun goForeground(): Boolean {
        if (!hasMicPermission(this)) {
            stopSelf()
            return false
        }
        ensureChannel()
        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
            instanceRunning = true
            true
        } catch (e: Exception) {
            // 앱이 백그라운드일 때는 마이크 포그라운드 서비스를 시작할 수 없음
            Log.w(TAG, "startForeground failed", e)
            stopSelf()
            false
        }
    }

    @SuppressLint("MissingPermission") // goForeground() 에서 확인함
    private fun startRecording() {
        stopRecording()
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            CHANNEL,
            ENCODING,
            maxOf(minBuf, SAMPLE_RATE / 2 * 2), // 최소 0.5초
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord init failed")
            record.release()
            return
        }
        val buffer = PcmRingBuffer(SAMPLE_RATE * BUFFER_SECONDS)
        ring = buffer
        audioRecord = record
        record.startRecording()
        Log.i(TAG, "recording started (session=$sessionId)")

        scope.launch {
            val chunk = ShortArray(SAMPLE_RATE / 10) // 100ms
            while (isActive && audioRecord === record) {
                val n = record.read(chunk, 0, chunk.size)
                if (n > 0) buffer.write(chunk, n, System.currentTimeMillis())
                else if (n < 0) {
                    Log.e(TAG, "AudioRecord.read error $n")
                    delay(100)
                }
            }
        }
    }

    private fun stopRecording() {
        val record = audioRecord ?: return
        audioRecord = null
        runCatching { record.stop() }
        record.release()
        Log.i(TAG, "recording stopped")
    }

    // ───────── 이벤트 구간 업로드 ─────────

    private fun scheduleCapture(eventId: Long, detectedAt: Long) = synchronized(pendingCaptures) {
        if (pendingCaptures.containsKey(eventId)) return
        val sid = sessionId
        pendingCaptures[eventId] = scope.launch {
            // 감지 후 POST_MS 만큼 더 녹음될 때까지 기다림 (세션이 끝나면 그때까지 녹음된 만큼만)
            val waitUntil = detectedAt + POST_MS
            while (isActive && audioRecord != null && System.currentTimeMillis() < waitUntil) delay(500)
            // 스트레스 알림이 가면 녹음 종료 (메모리의 녹음은 남아 있어서 아래에서 잘라 올림)
            stopRecording()
            // 녹음 구간은 [세션 시작, 감지 시각] 안이어야 함 (기기·서버 시계 차이를 감안해 여유를 둠)
            val from = maxOf(detectedAt - PRE_MS, sessionStartedAtMs + CLOCK_MARGIN_MS)
            uploadClip(eventId, sid, from, waitUntil)
            val done = synchronized(pendingCaptures) {
                pendingCaptures.remove(eventId)
                pendingCaptures.isEmpty()
            }
            if (audioRecord == null && done) stopSelf()
        }
    }

    private suspend fun uploadClip(eventId: Long, sid: Long, fromMs: Long, toMs: Long) {
        val clip = ring?.slice(fromMs, toMs)
        if (clip == null || clip.samples.isEmpty()) {
            Log.w(TAG, "event $eventId: 녹음된 구간이 없어요")
            return
        }
        // cacheDir 은 저장 공간이 부족하면 시스템이 언제든 지울 수 있어서(실제로 업로드 직전에 지워짐) filesDir 사용
        // 업로드 뒤에도 남겨 둠 → 06/07 화면에서 하이라이트 구간 재생 (RecordingFiles.prune 이 오래된 것 정리)
        val file = RecordingFiles.phoneFile(this, eventId)
        try {
            val t0 = System.currentTimeMillis()
            AacWriter.write(file, clip.samples, SAMPLE_RATE)
            Log.i(
                TAG,
                "event $eventId: 압축 ${System.currentTimeMillis() - t0}ms " +
                    "(${clip.samples.size / SAMPLE_RATE}초, WAV ${clip.samples.size * 2 / 1024}KB → m4a ${file.length() / 1024}KB)",
            )
        } catch (e: Exception) {
            Log.e(TAG, "event $eventId: 인코딩 실패", e)
            file.delete()
            return
        }
        val metadata = IncidentRecordingRequest(
            sessionId = sid,
            recordingStartedAt = Instant.ofEpochMilli(clip.startMs).toString(),
            recordingEndedAt = Instant.ofEpochMilli(clip.endMs).toString(),
        )
        val part = MultipartBody.Part.createFormData(
            "file",
            file.name,
            file.asRequestBody("audio/mp4".toMediaType()),
        )
        repeat(UPLOAD_RETRIES) { attempt ->
            try {
                ApiClient.api.uploadIncidentRecording(eventId, part, ApiClient.jsonPart(metadata))
                Log.i(TAG, "event $eventId: 녹음 업로드 완료 (${clip.samples.size / SAMPLE_RATE}초, ${file.length() / 1024}KB)")
                return
            } catch (e: CancellationException) {
                file.delete()
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "event $eventId: 업로드 실패 (${attempt + 1}/$UPLOAD_RETRIES)", e)
                delay(3_000L * (attempt + 1))
            }
        }
        file.delete() // 서버에 없는 녹음은 하이라이트도 없으니 지움
    }

    private fun stopAll() {
        stopRecording() // 기다리던 업로드는 지금까지 녹음된 만큼 바로 올림
        if (synchronized(pendingCaptures) { pendingCaptures.isEmpty() }) stopSelf()
    }

    // ───────── 알림 ─────────

    private fun ensureChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "관찰 중 녹음", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "관찰 세션 동안 주변 소리를 녹음하고 있다는 표시예요." }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle("관찰 중이에요")
            .setContentText("변화가 감지되면 그 직전 소리를 보내고 녹음을 마쳐요.")
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val TAG = "ObservationRecorder"
        private const val CHANNEL_ID = "observation_recording"
        private const val NOTIFICATION_ID = 2001

        private const val ACTION_START = "com.example.capstone.recording.START"
        private const val ACTION_STOP = "com.example.capstone.recording.STOP"
        private const val ACTION_CAPTURE = "com.example.capstone.recording.CAPTURE"
        private const val EXTRA_SESSION_ID = "session_id"
        private const val EXTRA_SESSION_STARTED_AT = "session_started_at"
        private const val EXTRA_EVENT_ID = "event_id"
        private const val EXTRA_DETECTED_AT = "detected_at"

        const val SAMPLE_RATE = 16_000
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /**
         * 감지 전 / 후로 보낼 길이 (백엔드 기준: 감지 전 최대 5분).
         * 세션 시작 후 5분이 안 됐을 때 감지되면 세션 시작부터 감지까지 녹음된 만큼만 보낸다 (예: 3분).
         */
        const val PRE_MS = 5 * 60_000L
        const val POST_MS = 0L
        /** 메모리에 보관하는 최근 녹음 길이 (16kHz mono 16bit → 330초 ≈ 10.6MB) */
        private const val BUFFER_SECONDS = 330
        private const val UPLOAD_RETRIES = 3
        /** 기기와 서버 시계 차이 여유 */
        private const val CLOCK_MARGIN_MS = 1_500L

        @Volatile
        private var instanceRunning = false

        fun hasMicPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        /** 세션 녹음 시작. 앱 화면이 떠 있을 때 불러야 한다 (마이크 포그라운드 서비스 제약) */
        fun start(context: Context, sessionId: Long, sessionStartedAtMs: Long) {
            if (!hasMicPermission(context)) return
            val intent = Intent(context, ObservationRecordingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_SESSION_ID, sessionId)
                .putExtra(EXTRA_SESSION_STARTED_AT, sessionStartedAtMs)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { Log.w(TAG, "start failed", it) }
        }

        fun stop(context: Context) {
            if (!instanceRunning) return
            runCatching {
                context.startService(Intent(context, ObservationRecordingService::class.java).setAction(ACTION_STOP))
            }
        }

        /** 감지 이벤트의 전후 구간 녹음을 서버로 보낸다 */
        fun captureEvent(context: Context, eventId: Long, detectedAtMillis: Long) {
            if (!instanceRunning) return
            val intent = Intent(context, ObservationRecordingService::class.java)
                .setAction(ACTION_CAPTURE)
                .putExtra(EXTRA_EVENT_ID, eventId)
                .putExtra(EXTRA_DETECTED_AT, detectedAtMillis)
            runCatching { context.startService(intent) }
                .onFailure { Log.w(TAG, "capture failed", it) }
        }
    }
}
