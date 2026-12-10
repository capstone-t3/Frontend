package com.example.capstone.wear.sensor

import android.content.Context
import android.util.Log
import com.example.capstone.wear.BuildConfig
import com.example.capstone.wear.link.WatchProtocol
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/**
 * 생체신호 1초 배치를 서버(POST /api/v1/sensor-batches)로, 60초 윈도우 요약을 폰(04 그래프)으로 보낸다.
 * 실제 센서([GalaxySensorStreamer])와 디버그 재생([WatchSensorReplay])이 같이 쓴다.
 *
 * 서버 형식 (Empatica E4 / WESAD 손목과 같은 샘플 수·단위):
 *   bvp 64개(64Hz), acc 32개(32Hz, {x,y,z}, 1/64 g), eda 4개(4Hz, μS), durationMs 1000
 * 서버 워커는 sequence 가 1씩, startOffsetMs 가 1000ms씩 이어지는 배치 60개를 한 윈도우로 모아 AI 로 판정하고,
 * 중간에 빠지면 그 윈도우를 버리고 다음 배치부터 새로 모은다.
 */
internal object SensorBatchSender {
    private const val TAG = "WatchSensor"
    private val ENDPOINT = "${BuildConfig.API_BASE_URL}api/v1/sensor-batches"

    /** 서버 워커가 모으는 윈도우 길이 (배치 수) */
    const val WINDOW_BATCHES = 60
    const val BATCH_MS = 1000L

    /** 60초 윈도우 요약 (서버와 같은 특징: acc 는 크기(norm)의 평균·표준편차). hrMean 은 측정 품질이 낮으면 null */
    class WindowSummary(val hrMean: Double?, val edaMean: Double, val accMean: Double, val accStd: Double)

    fun batchBody(
        subjectId: String,
        streamId: String,
        observationSessionId: Long,
        sequence: Int,
        startOffsetMs: Long,
        bvp: JSONArray,
        acc: JSONArray,
        eda: JSONArray,
    ): JSONObject = JSONObject()
        .put("subjectId", subjectId)
        .put("sessionId", streamId)
        .put("observationSessionId", observationSessionId)
        .put("sequence", sequence)
        .put("startOffsetMs", startOffsetMs)
        .put("durationMs", BATCH_MS)
        .put("sentAt", Instant.now().toString())
        .put("bvp", bvp)
        .put("acc", acc)
        .put("eda", eda)

    /** @return HTTP 상태 코드, 연결 실패면 -1 */
    fun post(body: JSONObject): Int {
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

    /** 이번 60초 생체신호 요약을 폰으로 (실패해도 전송은 계속) */
    suspend fun sendWindowToPhone(context: Context, phoneNodeId: String, sessionId: Long, index: Int, w: WindowSummary) {
        if (phoneNodeId.isBlank()) return
        val json = JSONObject()
            .put("sessionId", sessionId)
            .put("index", index)
            .put("hrMean", w.hrMean ?: JSONObject.NULL)
            .put("edaMean", w.edaMean)
            .put("accMean", w.accMean)
            .put("accStd", w.accStd)
        runCatching {
            Wearable.getMessageClient(context)
                .sendMessage(phoneNodeId, WatchProtocol.SENSOR_WINDOW, json.toString().toByteArray(Charsets.UTF_8))
                .await()
        }.onFailure { Log.w(TAG, "윈도우 ${index + 1} 요약 폰 전송 실패: ${it.message}") }
    }
}
