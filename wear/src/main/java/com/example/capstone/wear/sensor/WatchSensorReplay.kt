package com.example.capstone.wear.sensor

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.capstone.wear.BuildConfig
import com.example.capstone.wear.link.WatchSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.util.UUID

/**
 * 데모용 생체신호 재생: 워치가 실제 센서 대신 WESAD 손목 원시 신호(assets/[ASSET_FILE])를
 * 실제 기기처럼 1초마다 서버 POST /api/v1/sensor-batches 로 보낸다.
 *
 * 그 뒤는 실제 서비스와 같은 경로:
 *   서버 Redis 워커가 60초(배치 60개)씩 모아 AI 모델(/predict)로 판정
 *   → 운영 기준(관찰 3분 이후, 60초 윈도우 2개 연속 각각 0.8 이상)을 넘으면 사건 + 녹음 확보 요청 생성
 *   → 폰 앱이 녹음 확보 요청을 받아 워치에 녹음을 요청 → 보호자 알림(04).
 * 앱이 감지 이벤트를 직접 만들지 않는다.
 *
 * 데이터는 tools/export_wesad_replay.py 로 생성. 기본은 S7 평상시 3분 → 스트레스 3분이라
 * 관찰 시작 약 5분 뒤 서버에서 사건이 생긴다.
 * 실제 워치 센서(Health Services)를 붙이면 이 클래스 대신 측정값을 같은 형식으로 보내면 된다.
 */
object WatchSensorReplay {
    /** 관찰 세션 동안 자동으로 재생할지 */
    const val ENABLED = true
    const val ASSET_FILE = "wesad_demo.json"
    /** 서버 워커가 모으는 윈도우 길이 (배치 수) */
    const val WINDOW_BATCHES = 60

    private const val TAG = "WatchSensor"
    private const val BATCH_MS = 1000L
    /** 실제 시각보다 이만큼 늦어지면(기기 일시정지·네트워크 지연) 지금 시각에 다시 맞춘다 */
    private const val MAX_LAG_MS = 2000L
    private val ENDPOINT = "${BuildConfig.API_BASE_URL}api/v1/sensor-batches"

    /** 1초 배치 하나. 서버 요청 형식에 맞춰 미리 JSON 으로 만들어 둔다 */
    private class Batch(val bvp: JSONArray, val acc: JSONArray, val eda: JSONArray)

    private class Dataset(val subjectId: String, val batches: List<Batch>)

    private fun load(context: Context): Dataset {
        val root = JSONObject(context.assets.open(ASSET_FILE).bufferedReader(Charsets.UTF_8).use { it.readText() })
        require(root.optInt("schemaVersion") == 1) { "지원하지 않는 schemaVersion" }
        val arr = root.getJSONArray("batches")
        val batches = (0 until arr.length()).map { i ->
            val b = arr.getJSONObject(i)
            val bvp = b.getJSONArray("bvp")
            val eda = b.getJSONArray("eda")
            val rawAcc = b.getJSONArray("acc")
            require(bvp.length() == 64 && eda.length() == 4 && rawAcc.length() == 32) {
                "배치 $i 샘플 수가 1초 분량(bvp 64, acc 32, eda 4)이 아니에요"
            }
            val acc = JSONArray()
            for (k in 0 until rawAcc.length()) {
                val xyz = rawAcc.getJSONArray(k)
                acc.put(JSONObject().put("x", xyz.getDouble(0)).put("y", xyz.getDouble(1)).put("z", xyz.getDouble(2)))
            }
            Batch(bvp, acc, eda)
        }
        require(batches.isNotEmpty()) { "배치가 없어요" }
        return Dataset(root.optString("subjectId", "S?"), batches)
    }

    /**
     * 끝까지 재생한다. 관찰이 끝나면(코루틴 취소) 바로 멈춘다.
     * 실패한 배치는 다시 보내지 않는다(서버 접수 여부를 모르는 배치를 중복 전송하지 않음).
     * 빠진 배치가 있으면 서버 워커는 그 윈도우를 버리고 다음 연속 구간부터 다시 모은다.
     *
     * 신호 시각(startOffsetMs)은 실제 경과 시간과 같아야 한다. 서버는 감지 시각 = 세션 시작 + 윈도우 끝으로 계산하고,
     * 워치는 그 시각 직전 녹음을 잘라 보낸다. 재생이 밀려서 신호 시각이 실제보다 뒤처지면
     * 감지 시각이 과거로 찍혀 녹음 버퍼에 없는 구간을 요청하게 되므로, 밀리면 지금 시각으로 다시 맞춘다
     * (오프셋이 건너뛰므로 서버 워커는 그 지점부터 윈도우를 새로 모은다).
     *
     * @param sessionStartedAtMs 폰이 알려 준 서버 관찰 세션 시작 시각. startOffsetMs 를 세션 기준으로 맞춤
     */
    suspend fun run(context: Context, observationSessionId: Long, sessionStartedAtMs: Long) {
        val data = withContext(Dispatchers.IO) { load(context) }
        val streamId = "watch-wesad-${UUID.randomUUID()}"
        val total = data.batches.size
        // 기준점: anchorIndex 번째 배치의 오프셋이 anchorOffsetMs, 그 배치를 보낼 시각이 anchorRealtime + 1초
        var anchorIndex = 0
        var anchorOffsetMs = (System.currentTimeMillis() - sessionStartedAtMs).coerceAtLeast(0)
        var anchorRealtime = SystemClock.elapsedRealtime()
        var accepted = 0
        Log.i(TAG, "재생 시작: 세션 $observationSessionId, 스트림 $streamId, ${data.subjectId} ${total}초, 첫 오프셋 ${anchorOffsetMs}ms, $ENDPOINT")
        WatchSessionState.setSensor(WatchSessionState.Sensor(0, 0, total))

        try {
            data.batches.forEachIndexed { i, b ->
                // 실제 기기처럼 1초 분량이 다 지난 뒤에 보냄
                val wait = anchorRealtime + (i - anchorIndex + 1) * BATCH_MS - SystemClock.elapsedRealtime()
                if (wait > 0) delay(wait)
                var offsetMs = anchorOffsetMs + (i - anchorIndex) * BATCH_MS
                // 벽시계 기준으로 밀렸는지 확인 (기기가 잠들면 elapsedRealtime 도 멈출 수 있음)
                val nowOffsetMs = System.currentTimeMillis() - sessionStartedAtMs
                val lagMs = nowOffsetMs - (offsetMs + BATCH_MS)
                if (lagMs > MAX_LAG_MS) {
                    Log.w(TAG, "seq $i: 실제 시각보다 ${lagMs}ms 늦음 → 지금 시각으로 다시 맞춤 (서버 윈도우 새로 시작)")
                    anchorIndex = i
                    anchorOffsetMs = (nowOffsetMs - BATCH_MS).coerceAtLeast(0)
                    anchorRealtime = SystemClock.elapsedRealtime() - BATCH_MS
                    offsetMs = anchorOffsetMs
                }
                val body = JSONObject()
                    .put("subjectId", data.subjectId)
                    .put("sessionId", streamId)
                    .put("observationSessionId", observationSessionId)
                    .put("sequence", i)
                    .put("startOffsetMs", offsetMs)
                    .put("durationMs", BATCH_MS)
                    .put("sentAt", Instant.now().toString())
                    .put("bvp", b.bvp)
                    .put("acc", b.acc)
                    .put("eda", b.eda)
                val code = withContext(Dispatchers.IO) { post(body) }
                when {
                    code == 202 -> accepted++
                    code in 400..499 -> {
                        // 세션이 끝났거나 요청 형식이 틀림 → 계속 보내도 소용없음
                        Log.w(TAG, "seq $i 거절 HTTP $code → 재생 중지")
                        return
                    }
                    else -> Log.w(TAG, "seq $i 전송 실패 ($code)")
                }
                WatchSessionState.setSensor(WatchSessionState.Sensor(i + 1, accepted, total))
                if ((i + 1) % WINDOW_BATCHES == 0) {
                    Log.i(TAG, "윈도우 ${(i + 1) / WINDOW_BATCHES} 전송 완료 → 서버 AI 판정. 접수 $accepted/${i + 1}")
                }
            }
            Log.i(TAG, "재생 끝: 접수 $accepted/$total")
        } finally {
            WatchSessionState.setSensor(null)
        }
    }

    /** @return HTTP 상태 코드, 연결 실패면 -1 */
    private fun post(body: JSONObject): Int {
        val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 3000
            readTimeout = 3000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        return try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code != 202) {
                val err = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
                Log.w(TAG, "HTTP $code: ${err?.take(300)}")
            } else {
                conn.inputStream.close()
            }
            code
        } catch (e: Exception) {
            Log.w(TAG, "연결 실패: ${e.message}")
            -1
        } finally {
            conn.disconnect()
        }
    }
}
