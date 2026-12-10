package com.example.capstone.wear.sensor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.capstone.wear.link.WatchSessionState
import com.example.capstone.wear.sensor.SensorBatchSender.BATCH_MS
import com.example.capstone.wear.sensor.SensorBatchSender.WINDOW_BATCHES
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.PpgType
import com.samsung.android.service.health.tracking.data.ValueKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.sqrt

/**
 * 갤럭시 워치 실제 센서 → 서버 스트레스 탐지.
 *
 * 관찰 세션 동안 손목 신호를 모아 1초마다 서버(POST /api/v1/sensor-batches)로 보낸다. 서버 워커가 60초씩 모아
 * AI 모델로 판정하고, 운영 기준을 넘으면 사건 + 녹음 확보 요청을 만든다 (그 뒤는 [WatchSensorReplay] 설명과 같음).
 *
 * AI 모델은 WESAD(Empatica E4 손목) 신호로 학습돼서 같은 샘플 수·단위로 맞춰 보낸다.
 *   - BVP 64Hz  ← Samsung Health Sensor SDK `PPG_CONTINUOUS`(초록 LED, 25Hz)를 선형 보간.
 *                 원시 ADC 값은 혈류가 많을수록 작아져서 부호를 뒤집는다(흡광도 방향, E4 BVP 와 같은 방향).
 *                 서버는 0.5~8Hz 대역 필터 뒤 피크로 심박을 구하므로 크기(스케일)는 상관없다.
 *   - ACC 32Hz  ← 안드로이드 기본 가속도 센서(중력 포함, m/s²)를 32Hz 로 받아 E4 단위(1/64 g)로 바꾼다.
 *                 (SDK `ACCELEROMETER_CONTINUOUS` 는 중력이 빠진 값이라 E4 와 맞지 않는다)
 *   - EDA 4Hz   ← SDK `EDA_CONTINUOUS`(피부전도 μS, 1Hz)를 보간. 갤럭시 워치8 시리즈 이상에서만 지원.
 *   - 심박수     ← SDK `HEART_RATE_CONTINUOUS`. 서버로는 안 보내고 폰 04 그래프용 60초 요약(hrMean)에만 쓴다.
 *
 * 화면이 꺼지면 SDK 가 데이터를 모아서 늦게 주므로 매초 flush() 로 받아 오고,
 * 각 1초 구간은 끝나고 [EMIT_DELAY_MS] 뒤에 샘플 시각 기준으로 만든다. 샘플이 모자란 구간은 보내지 않는다
 * (서버 워커는 빠진 구간이 있으면 그 윈도우를 버리고 다음 연속 구간부터 다시 모은다).
 *
 * 필요: libs/samsung-health-sensor-api.aar, 워치의 Health Sensor Service, 신체 센서 권한.
 * 배포 전에는 삼성 파트너 승인이 필요하고, 개발 중에는 워치의 Health Sensor Service 개발자 모드를 켜야 데이터가 나온다.
 */
object GalaxySensorStreamer {
    private const val TAG = "WatchSensor"
    private const val SUBJECT_ID = "galaxy-watch"

    private const val BVP_HZ = 64
    private const val ACC_HZ = 32
    private const val EDA_HZ = 4
    /** 1초 구간이 끝나고 이만큼 기다린 뒤 만든다 (SDK 배치 전달 지연) */
    private const val EMIT_DELAY_MS = 4_000L
    /** 이보다 오래 밀리면(기기 일시정지 등) 지금 시각으로 건너뛴다 */
    private const val MAX_BEHIND_MS = 30_000L
    /** 1초 구간 안에 있어야 하는 최소 샘플 수 (PPG 25Hz, 가속도 32Hz 의 약 60%) */
    private const val MIN_PPG_SAMPLES = 15
    private const val MIN_ACC_SAMPLES = 19
    /** EDA(1Hz)는 구간 앞뒤로 이 범위 안에 샘플이 있으면 보간한다 */
    private const val EDA_TOLERANCE_MS = 1_500L
    private const val ACC_PERIOD_US = 1_000_000 / ACC_HZ
    private const val STANDARD_GRAVITY = 9.80665
    /** 삼성 SDK 의 추가 건강 데이터 권한 (PPG·EDA, Android 16 이상) */
    const val PERMISSION_ADDITIONAL_HEALTH_DATA =
        "com.samsung.android.hardware.sensormanager.permission.READ_ADDITIONAL_HEALTH_DATA"
    private const val PERMISSION_READ_HEART_RATE = "android.permission.health.READ_HEART_RATE"

    private class Sample(val t: Long, val v: Double)
    private class AccSample(val t: Long, val x: Double, val y: Double, val z: Double)

    /** 시각(epoch ms) 순으로 쌓는 버퍼. SDK·센서 콜백 스레드와 전송 코루틴이 같이 쓴다 */
    private class Buffer<T>(private val time: (T) -> Long) {
        private val items = ArrayList<T>()
        @Synchronized fun add(item: T) {
            // 대부분 순서대로 오지만, 배치 전달 경계에서 뒤섞여도 정렬을 유지
            var i = items.size
            while (i > 0 && time(items[i - 1]) > time(item)) i--
            items.add(i, item)
        }
        @Synchronized fun between(from: Long, to: Long): List<T> = items.filter { time(it) in from until to }
        @Synchronized fun dropBefore(t: Long) { items.removeAll { time(it) < t } }
    }

    /** 관찰 세션 동안 필요한 신체 센서 권한이 있는지 (Android 16 부터 권한이 세분화됨) */
    fun hasPermissions(context: Context): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    fun requiredPermissions(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= 36) {
            add(PERMISSION_ADDITIONAL_HEALTH_DATA)
            add(PERMISSION_READ_HEART_RATE)
        } else {
            add(Manifest.permission.BODY_SENSORS)
        }
    }

    /**
     * 관찰이 끝날 때(코루틴 취소)까지 보낸다.
     * @param sessionStartedAtMs 폰이 알려 준 서버 관찰 세션 시작 시각. startOffsetMs 를 세션 기준으로 맞춤
     * @param phoneNodeId 60초마다 생체신호 요약을 보낼 폰 (04 그래프)
     */
    suspend fun run(context: Context, observationSessionId: Long, sessionStartedAtMs: Long, phoneNodeId: String) {
        if (!hasPermissions(context)) {
            Log.e(TAG, "신체 센서 권한이 없어 생체신호를 보낼 수 없어요: ${requiredPermissions()}")
            return
        }
        val service = connect(context.applicationContext) ?: return
        val ppg = Buffer<Sample> { it.t }
        val eda = Buffer<Sample> { it.t }
        val hr = Buffer<Sample> { it.t }
        val acc = Buffer<AccSample> { it.t }
        val trackers = mutableListOf<HealthTracker>()
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val accThread = HandlerThread("acc").apply { start() }
        val accListener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val t = System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - event.timestamp) / 1_000_000
                acc.add(AccSample(t, event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble()))
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        try {
            val types = service.trackingCapability.supportHealthTrackerTypes
            Log.i(TAG, "지원 센서: $types")
            if (HealthTrackerType.PPG_CONTINUOUS !in types) {
                Log.e(TAG, "이 워치는 PPG 연속 측정을 지원하지 않아요 → 스트레스 탐지 불가")
                return
            }
            if (HealthTrackerType.EDA_CONTINUOUS !in types) {
                Log.e(TAG, "이 워치는 피부전도(EDA) 측정을 지원하지 않아요 (갤럭시 워치8 이상 필요) → 스트레스 탐지 불가")
                return
            }
            val accSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (accSensor == null) {
                Log.e(TAG, "가속도 센서가 없어요 → 스트레스 탐지 불가")
                return
            }

            trackers += service.getHealthTracker(HealthTrackerType.PPG_CONTINUOUS, setOf(PpgType.GREEN)).also {
                it.setEventListener(listener("PPG") { p ->
                    if (p.getValue(ValueKey.PpgSet.GREEN_STATUS) == 0) {
                        val green = p.getValue(ValueKey.PpgSet.PPG_GREEN) ?: return@listener
                        ppg.add(Sample(epochMs(p.timestamp), -green.toDouble()))
                    }
                })
            }
            trackers += service.getHealthTracker(HealthTrackerType.EDA_CONTINUOUS).also {
                it.setEventListener(listener("EDA") { p ->
                    if (p.getValue(ValueKey.EdaSet.STATUS) == 0) {
                        val us = p.getValue(ValueKey.EdaSet.SKIN_CONDUCTANCE) ?: return@listener
                        eda.add(Sample(epochMs(p.timestamp), us.toDouble()))
                    }
                })
            }
            if (HealthTrackerType.HEART_RATE_CONTINUOUS in types) {
                trackers += service.getHealthTracker(HealthTrackerType.HEART_RATE_CONTINUOUS).also {
                    it.setEventListener(listener("HR") { p ->
                        if (p.getValue(ValueKey.HeartRateSet.HEART_RATE_STATUS) == 1) {
                            val bpm = p.getValue(ValueKey.HeartRateSet.HEART_RATE) ?: return@listener
                            if (bpm > 0) hr.add(Sample(epochMs(p.timestamp), bpm.toDouble()))
                        }
                    })
                }
            }
            sensorManager.registerListener(accListener, accSensor, ACC_PERIOD_US, Handler(accThread.looper))

            stream(context, observationSessionId, sessionStartedAtMs, phoneNodeId, trackers, ppg, eda, hr, acc)
        } finally {
            runCatching { sensorManager?.unregisterListener(accListener) }
            accThread.quitSafely()
            trackers.forEach { runCatching { it.unsetEventListener() } }
            runCatching { service.disconnectService() }
            WatchSessionState.setSensor(null)
            Log.i(TAG, "실제 센서 전송 종료")
        }
    }

    private suspend fun stream(
        context: Context,
        observationSessionId: Long,
        sessionStartedAtMs: Long,
        phoneNodeId: String,
        trackers: List<HealthTracker>,
        ppg: Buffer<Sample>,
        eda: Buffer<Sample>,
        hr: Buffer<Sample>,
        acc: Buffer<AccSample>,
    ) {
        val streamId = "watch-live-${UUID.randomUUID()}"
        // 다음 정각 초부터 1초 구간(slot)으로 나눈다. sequence = slot 번호라 빠진 구간이 있으면 서버가 알 수 있다
        val baseOffsetMs = ((System.currentTimeMillis() - sessionStartedAtMs).coerceAtLeast(0) / BATCH_MS + 1) * BATCH_MS
        var slot = 0
        var sent = 0
        var accepted = 0
        var consecutive = 0
        var windowIndex = 0
        val windowEda = ArrayList<Double>()
        val windowAccNorm = ArrayList<Double>()
        Log.i(TAG, "실제 센서 전송 시작: 세션 $observationSessionId, 스트림 $streamId, 첫 오프셋 ${baseOffsetMs}ms")
        WatchSessionState.setSensor(WatchSessionState.Sensor(0, 0, 0))

        while (coroutineContext.isActive) {
            val slotStart = sessionStartedAtMs + baseOffsetMs + slot * BATCH_MS
            val slotEnd = slotStart + BATCH_MS
            val now = System.currentTimeMillis()
            if (now < slotEnd + EMIT_DELAY_MS) {
                // 화면이 꺼져 모아 둔 샘플을 받아 온다
                trackers.forEach { runCatching { it.flush() } }
                delay(minOf(BATCH_MS, slotEnd + EMIT_DELAY_MS - now))
                continue
            }
            if (now - slotEnd > MAX_BEHIND_MS) {
                val skipTo = ((now - EMIT_DELAY_MS - sessionStartedAtMs - baseOffsetMs) / BATCH_MS).toInt()
                Log.w(TAG, "slot $slot: ${now - slotEnd}ms 밀림 → slot $skipTo 로 건너뜀 (서버 윈도우 새로 시작)")
                slot = skipTo
                consecutive = 0
                continue
            }

            val batch = buildBatch(slotStart, slotEnd, ppg, eda, acc)
            if (batch == null) {
                if (consecutive > 0) Log.w(TAG, "slot $slot: 샘플 부족 → 이 구간은 건너뜀 (서버 윈도우 새로 시작)")
                consecutive = 0
            } else {
                if (consecutive == 0) {
                    windowEda.clear()
                    windowAccNorm.clear()
                }
                consecutive++
                windowEda += batch.eda
                windowAccNorm += batch.accNorm
                val body = SensorBatchSender.batchBody(
                    SUBJECT_ID, streamId, observationSessionId, slot, slotStart - sessionStartedAtMs,
                    batch.bvpJson, batch.accJson, batch.edaJson,
                )
                // 윈도우의 마지막 배치를 보내면 서버가 바로 감지할 수 있으므로 04 그래프용 요약을 먼저 폰에 보낸다
                if (consecutive % WINDOW_BATCHES == 0) {
                    val windowStart = slotEnd - WINDOW_BATCHES * BATCH_MS
                    val summary = summarize(hr.between(windowStart, slotEnd), windowEda, windowAccNorm)
                    withContext(NonCancellable) {
                        SensorBatchSender.sendWindowToPhone(context, phoneNodeId, observationSessionId, windowIndex, summary)
                    }
                    windowIndex++
                    windowEda.clear()
                    windowAccNorm.clear()
                }
                val code = withContext(Dispatchers.IO) { SensorBatchSender.post(body) }
                sent++
                when {
                    code == 202 -> accepted++
                    code in 400..499 -> {
                        Log.w(TAG, "slot $slot 거절 HTTP $code → 전송 중지 (세션 종료 또는 형식 오류)")
                        return
                    }
                    else -> Log.w(TAG, "slot $slot 전송 실패 ($code)")
                }
                WatchSessionState.setSensor(WatchSessionState.Sensor(sent, accepted, 0))
                if (consecutive % WINDOW_BATCHES == 0) {
                    Log.i(TAG, "윈도우 $windowIndex 전송 완료 → 서버 AI 판정. 접수 $accepted/$sent")
                }
            }
            slot++
            val keepFrom = slotStart - 5_000
            ppg.dropBefore(keepFrom)
            eda.dropBefore(keepFrom)
            acc.dropBefore(keepFrom)
            hr.dropBefore(slotEnd - (WINDOW_BATCHES + 10) * BATCH_MS)
        }
    }

    private class Batch(
        val bvpJson: JSONArray,
        val accJson: JSONArray,
        val edaJson: JSONArray,
        val eda: List<Double>,
        val accNorm: List<Double>,
    )

    /** 1초 구간을 서버 형식으로. 샘플이 모자라면 null */
    private fun buildBatch(start: Long, end: Long, ppg: Buffer<Sample>, eda: Buffer<Sample>, acc: Buffer<AccSample>): Batch? {
        if (ppg.between(start, end).size < MIN_PPG_SAMPLES) return null
        val accIn = acc.between(start, end)
        if (accIn.size < MIN_ACC_SAMPLES) return null
        val edaNear = eda.between(start - EDA_TOLERANCE_MS, end + EDA_TOLERANCE_MS)
        if (edaNear.isEmpty()) return null

        val margin = 200L
        val bvp = resample(ppg.between(start - margin, end + margin), start, BVP_HZ, { it.t }) { it.v }
        val accNear = acc.between(start - margin, end + margin)
        val ax = resample(accNear, start, ACC_HZ, { it.t }) { it.x }
        val ay = resample(accNear, start, ACC_HZ, { it.t }) { it.y }
        val az = resample(accNear, start, ACC_HZ, { it.t }) { it.z }
        val edaValues = resample(edaNear, start, EDA_HZ, { it.t }) { it.v }

        val toE4 = 64.0 / STANDARD_GRAVITY // m/s² → 1/64 g
        val accJson = JSONArray()
        val accNorm = ArrayList<Double>(ACC_HZ)
        for (i in 0 until ACC_HZ) {
            val x = ax[i] * toE4
            val y = ay[i] * toE4
            val z = az[i] * toE4
            accJson.put(JSONObject().put("x", x).put("y", y).put("z", z))
            accNorm += sqrt(x * x + y * y + z * z)
        }
        return Batch(
            bvpJson = JSONArray().also { a -> bvp.forEach { a.put(it) } },
            accJson = accJson,
            edaJson = JSONArray().also { a -> edaValues.forEach { a.put(it) } },
            eda = edaValues.toList(),
            accNorm = accNorm,
        )
    }

    /** [start] 부터 [hz] 간격의 1초 분량으로 선형 보간. 샘플 범위 밖은 가장 가까운 값을 쓴다 (samples 는 시각순, 1개 이상) */
    private fun <T> resample(samples: List<T>, start: Long, hz: Int, time: (T) -> Long, value: (T) -> Double): DoubleArray {
        val times = LongArray(samples.size) { time(samples[it]) }
        var j = 0
        return DoubleArray(hz) { i ->
            val t = start + i * BATCH_MS / hz
            while (j < samples.size - 1 && times[j + 1] <= t) j++
            when {
                t <= times[0] -> value(samples[0])
                j >= samples.size - 1 -> value(samples.last())
                else -> {
                    val t0 = times[j]
                    val t1 = times[j + 1]
                    val v0 = value(samples[j])
                    val v1 = value(samples[j + 1])
                    if (t1 == t0) v0 else v0 + (v1 - v0) * (t - t0) / (t1 - t0)
                }
            }
        }
    }

    /** 서버와 같은 기준의 60초 요약 (acc 는 크기의 평균·표준편차(ddof=1), 심박은 SDK 측정값 평균) */
    private fun summarize(hr: List<Sample>, eda: List<Double>, accNorm: List<Double>): SensorBatchSender.WindowSummary {
        val accMean = accNorm.average()
        val accStd = if (accNorm.size > 1) {
            sqrt(accNorm.sumOf { (it - accMean) * (it - accMean) } / (accNorm.size - 1))
        } else 0.0
        return SensorBatchSender.WindowSummary(
            hrMean = hr.takeIf { it.isNotEmpty() }?.map { it.v }?.average(),
            edaMean = eda.average(),
            accMean = accMean,
            accStd = accStd,
        )
    }

    /**
     * SDK 타임스탬프는 epoch ms. 혹시 기기 부팅 기준 값이면(현재와 하루 넘게 차이) 지금 시각 기준으로 바꾼다.
     */
    private fun epochMs(timestamp: Long): Long {
        val now = System.currentTimeMillis()
        if (kotlin.math.abs(now - timestamp) < 24 * 3600_000L) return timestamp
        return now - (SystemClock.elapsedRealtime() - timestamp)
    }

    private fun listener(name: String, onPoint: (DataPoint) -> Unit) = object : HealthTracker.TrackerEventListener {
        override fun onDataReceived(list: List<DataPoint>) {
            list.forEach { runCatching { onPoint(it) }.onFailure { e -> Log.w(TAG, "$name 데이터 처리 실패: ${e.message}") } }
        }
        override fun onFlushCompleted() = Unit
        override fun onError(error: HealthTracker.TrackerError) {
            // PERMISSION_ERROR: 권한 없음 / SDK_POLICY_ERROR: 앱 미등록(개발 중이면 워치의 Health Sensor Service 개발자 모드를 켜야 함)
            Log.e(TAG, "$name 센서 오류: $error")
        }
    }

    /** Health Sensor Service 연결. 실패하면 null (서비스 미설치·구버전 등) */
    private suspend fun connect(context: Context): HealthTrackingService? = suspendCancellableCoroutine { cont ->
        var service: HealthTrackingService? = null
        val listener = object : ConnectionListener {
            override fun onConnectionSuccess() {
                if (cont.isActive) cont.resume(service)
            }
            override fun onConnectionEnded() {
                Log.w(TAG, "Health Sensor Service 연결 끊김")
            }
            override fun onConnectionFailed(e: HealthTrackerException) {
                Log.e(TAG, "Health Sensor Service 연결 실패 (code ${e.errorCode}). 워치에 Health Sensor Service 설치·업데이트가 필요할 수 있어요")
                if (cont.isActive) cont.resume(null)
            }
        }
        service = HealthTrackingService(listener, context).also { it.connectService() }
        cont.invokeOnCancellation { runCatching { service?.disconnectService() } }
    }
}
