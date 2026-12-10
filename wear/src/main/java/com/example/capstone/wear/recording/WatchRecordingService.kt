package com.example.capstone.wear.recording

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
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.capstone.wear.MainActivity
import com.example.capstone.wear.link.WatchProtocol
import com.example.capstone.wear.link.WatchSessionState
import com.example.capstone.wear.sensor.GalaxySensorStreamer
import com.example.capstone.wear.sensor.WatchSensorReplay
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File

/**
 * 관찰 세션 동안 워치 마이크로 계속 녹음한다 (최근 [BUFFER_SECONDS]초만 메모리에 보관).
 * 폰이 감지 이벤트를 알려 주면 감지 직전 최대 [PRE_MS](5분)을 m4a(AAC) 로 잘라
 * 폰으로 보내고(ChannelClient, [WatchProtocol.AUDIO_PREFIX]) 녹음을 끝낸다. 서버 업로드는 폰이 한다.
 *
 * 마이크 포그라운드 서비스는 워치 앱이 화면에 떠 있을 때만 시작할 수 있다.
 * 백그라운드라서 실패하면 "워치 앱을 열어 주세요" 알림을 띄우고, 앱을 열면 [resumeIfPending] 으로 다시 시작한다.
 */
class WatchRecordingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ring: PcmRingBuffer? = null
    private var audioRecord: AudioRecord? = null
    private val pendingCaptures = mutableMapOf<Long, Job>()
    /** 관찰 중 생체신호 전송 (갤럭시 워치 실제 센서, 디버그 옵션: WESAD 재생) */
    private var sensorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                if (!goForeground()) return START_NOT_STICKY
                if (audioRecord == null) startRecording()
                startSensor()
            }
            ACTION_CAPTURE -> {
                val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1)
                val detectedAt = intent.getLongExtra(EXTRA_DETECTED_AT, System.currentTimeMillis())
                val session = WatchSessionState.Session(
                    sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1),
                    startedAtMs = intent.getLongExtra(EXTRA_SESSION_STARTED_AT, 0),
                    phoneNodeId = intent.getStringExtra(EXTRA_PHONE_NODE_ID).orEmpty(),
                )
                if (eventId > 0 && audioRecord != null) scheduleCapture(eventId, detectedAt, session)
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
            Log.w(TAG, "마이크 권한 없음")
            markNeedsAppOpen(this)
            stopSelf()
            return false
        }
        ensureChannel(this)
        return try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildRecordingNotification(),
                foregroundTypes(),
            )
            instanceRunning = true
            WatchSessionState.setNeedsAppOpen(false)
            cancelOpenAppNotification(this)
            true
        } catch (e: Exception) {
            // 앱이 백그라운드일 때는 마이크 포그라운드 서비스를 시작할 수 없음
            Log.w(TAG, "startForeground 실패 (워치 앱이 화면에 없음)", e)
            markNeedsAppOpen(this)
            stopSelf()
            false
        }
    }

    /** 마이크 + (신체 센서 권한이 있으면) 건강 센서. 권한 없이 HEALTH 를 넣으면 startForeground 가 실패한다 */
    private fun foregroundTypes(): Int {
        var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (Build.VERSION.SDK_INT >= 34 && !WatchSensorReplay.ENABLED && GalaxySensorStreamer.hasPermissions(this)) {
            types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
        }
        return types
    }

    @SuppressLint("MissingPermission") // goForeground() 에서 확인함
    private fun startRecording() {
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            CHANNEL,
            ENCODING,
            maxOf(minBuf, SAMPLE_RATE / 2 * 2), // 최소 0.5초
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord 초기화 실패")
            record.release()
            return
        }
        val buffer = PcmRingBuffer(SAMPLE_RATE * BUFFER_SECONDS)
        ring = buffer
        audioRecord = record
        record.startRecording()
        WatchSessionState.setRecording(true)
        Log.i(TAG, "녹음 시작 (session=${WatchSessionState.session.value?.sessionId})")

        // [디버그·에뮬레이터] DemoAudio.USE_TEST_AUDIO 면 PC 마이크 대신 테스트 대화 음성을 넣음
        // m4a 디코딩은 에뮬레이터에서 10초 넘게 걸려서 메인 스레드를 막지 않게 따로 읽고, 준비되면 그때부터 덮어쓴다
        demo.set(null)
        if (DemoAudio.enabled) scope.launch { demo.set(DemoAudio.load(this@WatchRecordingService, SAMPLE_RATE)) }
        val sessionStartedAt = WatchSessionState.session.value?.startedAtMs ?: System.currentTimeMillis()

        scope.launch {
            val chunk = ShortArray(SAMPLE_RATE / 10) // 100ms
            // 에뮬레이터 마이크는 실제 시간보다 몇 배 빨리 샘플을 줄 수 있음 (측정: 약 3.6배).
            // 그러면 버퍼의 "샘플 위치 ↔ 시각" 계산이 어긋나 감지 직전 구간이 엉뚱하게 잘린다.
            // → 테스트 음성 모드(에뮬레이터)에서는 읽은 샘플 수만큼 실제 시간이 지나도록 맞추고, 테스트 음성도 샘플 수 기준으로 넣는다.
            val pace = DemoAudio.isEmulatorDebug
            val recordStartWall = System.currentTimeMillis()
            var samplesRead = 0L
            var peakLogAt = 0L
            var windowPeak = 0
            while (isActive && audioRecord === record) {
                val n = record.read(chunk, 0, chunk.size)
                if (n > 0 && pace) {
                    val chunkStart = recordStartWall - sessionStartedAt + samplesRead * 1000 / SAMPLE_RATE
                    demo.get()?.let { DemoAudio.overlay(chunk, n, it, chunkStart, SAMPLE_RATE) }
                    // [에뮬레이터] 마이크 소리가 들어오는지 5초마다 로그: 그 5초 동안 가장 큰 소리 (peak 0 = 완전 무음)
                    for (i in 0 until n) windowPeak = maxOf(windowPeak, kotlin.math.abs(chunk[i].toInt()))
                    if (samplesRead >= peakLogAt) {
                        peakLogAt = samplesRead + SAMPLE_RATE * 5L
                        Log.i(TAG, "마이크 확인 ${chunkStart / 1000}초 peak=$windowPeak")
                        windowPeak = 0
                    }
                    samplesRead += n
                    val target = recordStartWall + samplesRead * 1000 / SAMPLE_RATE
                    val ahead = target - System.currentTimeMillis()
                    if (ahead > 0) delay(ahead)
                    buffer.write(chunk, n, maxOf(target, System.currentTimeMillis()))
                } else if (n > 0) buffer.write(chunk, n, System.currentTimeMillis())
                else if (n < 0) {
                    Log.e(TAG, "AudioRecord.read 오류 $n")
                    delay(100)
                }
            }
        }
    }

    // ───────── 생체신호 → 서버 ─────────

    /** 같은 세션이면 한 번만 시작. 감지되거나 관찰이 끝나면 [stopRecording] 에서 같이 멈춘다 */
    private fun startSensor() {
        if (sensorJob?.isActive == true) return
        val session = WatchSessionState.session.value ?: return
        sensorJob = scope.launch {
            try {
                if (WatchSensorReplay.ENABLED) {
                    // [디버그 옵션] 에뮬레이터 시연: WESAD 기록 재생
                    WatchSensorReplay.run(this@WatchRecordingService, session.sessionId, session.startedAtMs, session.phoneNodeId)
                } else {
                    GalaxySensorStreamer.run(this@WatchRecordingService, session.sessionId, session.startedAtMs, session.phoneNodeId)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "생체신호 전송 실패", e)
            }
        }
    }

    /** [에뮬레이터 데모] 테스트 대화 음성 (16kHz mono). 감지 후 전송에도 쓰므로 녹음이 끝나도 남겨 둔다 */
    private val demo = java.util.concurrent.atomic.AtomicReference<ShortArray?>(null)

    private fun stopRecording() {
        sensorJob?.cancel()
        sensorJob = null
        val record = audioRecord ?: return
        audioRecord = null
        runCatching { record.stop() }
        record.release()
        WatchSessionState.setRecording(false)
        Log.i(TAG, "녹음 종료")
    }

    // ───────── 감지 직전 녹음 → 폰 ─────────

    private fun scheduleCapture(eventId: Long, detectedAt: Long, session: WatchSessionState.Session) = synchronized(pendingCaptures) {
        if (pendingCaptures.containsKey(eventId)) return
        pendingCaptures[eventId] = scope.launch {
            val waitUntil = detectedAt + POST_MS
            while (isActive && audioRecord != null && System.currentTimeMillis() < waitUntil) delay(500)
            // 스트레스 알림이 가면 녹음 종료 (메모리의 녹음은 남아 있어서 아래에서 잘라 보냄)
            stopRecording()
            // 녹음 구간은 [세션 시작, 감지 시각] 안이어야 서버가 받음 (기기·서버 시계 차이 여유)
            val from = maxOf(detectedAt - PRE_MS, session.startedAtMs + CLOCK_MARGIN_MS)
            sendClip(eventId, session, from, waitUntil)
            val done = synchronized(pendingCaptures) {
                pendingCaptures.remove(eventId)
                pendingCaptures.isEmpty()
            }
            if (audioRecord == null && done) stopSelf()
        }
    }

    private suspend fun sendClip(eventId: Long, session: WatchSessionState.Session, fromMs: Long, toMs: Long) {
        val dir = File(filesDir, "recordings").apply { mkdirs() }
        val file = File(dir, "event_$eventId.m4a")
        // [에뮬레이터 데모] 대화가 녹음 구간 안에 다 들어 있으면, 앞뒤 무음까지 담은 긴 녹음 대신
        // 대화가 나온 시간만큼 테스트 음성 파일을 그대로 보낸다.
        // (긴 무음이 붙으면 음성 인식이 앞부분 "화나 화나…"를 자주 엉뚱한 말로 바꿔 상황 요약이 시계 얘기만 나왔다)
        val demoSamples = demo.get()
        if (DemoAudio.enabled && demoSamples != null) {
            val demoStart = session.startedAtMs + DemoAudio.START_MS
            val demoEnd = demoStart + demoSamples.size * 1000L / SAMPLE_RATE
            if (demoStart >= fromMs && demoEnd <= toMs && DemoAudio.copyAssetTo(this, file)) {
                Log.i(TAG, "event $eventId: 데모 음성 파일 그대로 전송 (${(demoEnd - demoStart) / 1000}초)")
                sendFile(eventId, session, file, demoStart, demoEnd)
                return
            }
        }
        val clip = ring?.slice(fromMs, toMs)
        if (clip == null || clip.samples.isEmpty()) {
            Log.w(TAG, "event $eventId: 녹음된 구간이 없어요")
            return
        }
        try {
            AacWriter.write(file, clip.samples, SAMPLE_RATE)
            Log.i(TAG, "event $eventId: ${clip.samples.size / SAMPLE_RATE}초 → m4a ${file.length() / 1024}KB")
        } catch (e: Exception) {
            Log.e(TAG, "event $eventId: 인코딩 실패", e)
            file.delete()
            return
        }
        sendFile(eventId, session, file, clip.startMs, clip.endMs)
    }

    private suspend fun sendFile(eventId: Long, session: WatchSessionState.Session, file: File, startMs: Long, endMs: Long) {
        val client = Wearable.getChannelClient(this)
        val path = WatchProtocol.audioPath(eventId, session.sessionId, startMs, endMs)
        try {
            repeat(SEND_RETRIES) { attempt ->
                try {
                    val channel = client.openChannel(session.phoneNodeId, path).await()
                    // 출력 스트림을 닫으면 폰이 끝까지 읽고 채널을 닫는다
                    client.getOutputStream(channel).await().use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                    Log.i(TAG, "event $eventId: 폰으로 녹음 전송 완료")
                    return
                } catch (e: Exception) {
                    Log.w(TAG, "event $eventId: 폰 전송 실패 (${attempt + 1}/$SEND_RETRIES)", e)
                    delay(3_000L * (attempt + 1))
                }
            }
        } finally {
            file.delete()
        }
    }

    private fun stopAll() {
        stopRecording() // 기다리던 전송은 지금까지 녹음된 만큼 바로 보냄
        if (synchronized(pendingCaptures) { pendingCaptures.isEmpty() }) stopSelf()
    }

    private fun buildRecordingNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.presence_audio_online)
            .setContentTitle("관찰 중")
            .setContentText("주변 소리를 녹음하고 있어요")
            .setOngoing(true)
            .setContentIntent(openAppIntent(this))
            .build()

    companion object {
        private const val TAG = "WatchRecorder"
        private const val CHANNEL_ID = "observation_recording"
        private const val NOTIFICATION_ID = 3001
        private const val OPEN_APP_NOTIFICATION_ID = 3002

        private const val ACTION_START = "com.example.capstone.wear.recording.START"
        private const val ACTION_STOP = "com.example.capstone.wear.recording.STOP"
        private const val ACTION_CAPTURE = "com.example.capstone.wear.recording.CAPTURE"
        private const val EXTRA_EVENT_ID = "event_id"
        private const val EXTRA_DETECTED_AT = "detected_at"
        private const val EXTRA_SESSION_ID = "session_id"
        private const val EXTRA_SESSION_STARTED_AT = "session_started_at"
        private const val EXTRA_PHONE_NODE_ID = "phone_node_id"

        const val SAMPLE_RATE = 16_000
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /** 감지 전 / 후로 보낼 길이 (백엔드 기준: 감지 전 최대 5분). 폰 앱과 같은 값 */
        const val PRE_MS = 5 * 60_000L
        const val POST_MS = 0L
        /** 메모리에 보관하는 최근 녹음 길이 (16kHz mono 16bit → 330초 ≈ 10.6MB) */
        private const val BUFFER_SECONDS = 330
        private const val SEND_RETRIES = 3
        private const val CLOCK_MARGIN_MS = 1_500L

        @Volatile
        private var instanceRunning = false

        fun hasMicPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        /** 폰에서 세션 시작을 받음. 같은 세션이 이미 녹음 중이면 아무것도 안 함 */
        fun start(context: Context, sessionId: Long, startedAtMs: Long, phoneNodeId: String) {
            val current = WatchSessionState.session.value
            WatchSessionState.setSession(WatchSessionState.Session(sessionId, startedAtMs, phoneNodeId))
            if (current?.sessionId == sessionId && instanceRunning) return
            tryStart(context)
        }

        /** 워치 앱이 화면에 뜰 때 호출: 백그라운드라 녹음을 못 켰던 세션이면 다시 시작 */
        fun resumeIfPending(context: Context) {
            if (WatchSessionState.session.value == null || instanceRunning) return
            if (WatchSessionState.needsAppOpen.value) tryStart(context)
        }

        private fun tryStart(context: Context) {
            val intent = Intent(context, WatchRecordingService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure {
                    Log.w(TAG, "녹음 서비스 시작 실패 (워치 앱이 화면에 없음)", it)
                    markNeedsAppOpen(context)
                }
        }

        fun capture(context: Context, eventId: Long, detectedAtMillis: Long) {
            // 바로 뒤에 오는 세션 종료가 상태를 지워도 되도록 지금 세션 정보를 같이 넘긴다
            val session = WatchSessionState.session.value
            if (!instanceRunning || session == null) {
                Log.w(TAG, "event $eventId: 녹음 중이 아니라 보낼 녹음이 없어요")
                return
            }
            val intent = Intent(context, WatchRecordingService::class.java)
                .setAction(ACTION_CAPTURE)
                .putExtra(EXTRA_EVENT_ID, eventId)
                .putExtra(EXTRA_DETECTED_AT, detectedAtMillis)
                .putExtra(EXTRA_SESSION_ID, session.sessionId)
                .putExtra(EXTRA_SESSION_STARTED_AT, session.startedAtMs)
                .putExtra(EXTRA_PHONE_NODE_ID, session.phoneNodeId)
            runCatching { context.startService(intent) }
                .onFailure { Log.w(TAG, "capture 실패", it) }
        }

        fun stop(context: Context) {
            WatchSessionState.setSession(null)
            WatchSessionState.setNeedsAppOpen(false)
            cancelOpenAppNotification(context)
            if (!instanceRunning) return
            runCatching {
                context.startService(Intent(context, WatchRecordingService::class.java).setAction(ACTION_STOP))
            }
        }

        private fun markNeedsAppOpen(context: Context) {
            WatchSessionState.setNeedsAppOpen(true)
            ensureChannel(context)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.presence_audio_online)
                .setContentTitle("관찰이 시작됐어요")
                .setContentText("눌러서 워치 앱을 열면 녹음을 시작해요")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(openAppIntent(context))
                .build()
            runCatching {
                context.getSystemService(NotificationManager::class.java).notify(OPEN_APP_NOTIFICATION_ID, notification)
            }
        }

        private fun cancelOpenAppNotification(context: Context) {
            context.getSystemService(NotificationManager::class.java).cancel(OPEN_APP_NOTIFICATION_ID)
        }

        private fun ensureChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL_ID, "관찰 중 녹음", NotificationManager.IMPORTANCE_HIGH)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
