package com.example.capstone.debug

import android.content.Context
import android.util.Log
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.capstone.data.remote.AiClient
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.RecordingRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 데모용 재생기: assets 의 replay_<ID>.json (WESAD 1분 윈도우 목록)을
 * 손목 기기 대신 AI 서버 /predict 로 하나씩 보낸다.
 * PC 의 replay_client.py 와 같은 순서·같은 입력이므로 결과도 같아야 한다.
 * Logcat 태그 "Replay" 로 필터해서 PC 결과표(replay_result_S2.csv)와 비교.
 */
object ReplayPlayer {
    /**
     * 세션 시작 때 앱이 직접 PC 의 로컬 AI 서버(10.0.2.2:8000)로 재생할지.
     * 배포 서버에서는 AI 서버가 EC2 내부 전용이라 연결이 안 되고, 감지는 서버(센서 수신 → Redis 워커 → AI → Spring)가 한다.
     * → 꺼 둠. 로컬 AI 서버로 데모할 때만 true.
     */
    const val ENABLED = false
    const val ASSET_FILE = "replay_S2.json"
    /** 1분 윈도우를 데모에서는 이 간격으로 하나씩 보냄 (발표 때 "1분 = N초로 빨리 재생" 설명) */
    const val DELAY_MS = 3_000L

    private const val TAG = "Replay"

    /** truth(정답)는 화면에 보이지 않고 로그에만 찍는다 */
    class Item(val windowIdx: Int, val truth: String, val window: JSONObject)

    class Data(val subject: String, val items: List<Item>)

    /** /predict 응답 중 화면에 보여줄 것 */
    data class Progress(
        val index: Int,            // 0부터, PC 표의 k
        val total: Int,
        val status: String,        // normal / exercise / classified / ...
        val probStress: Double?,   // classified 일 때만
        val record: Boolean,
        val alert: Boolean,
        val error: String? = null,
        val finished: Boolean = false,
        // 이 윈도우에 보낸 입력값 (04 그래프용). 품질 미달이면 null
        val hrMean: Double? = null,
        val edaMean: Double? = null,
        val accMean: Double? = null,
        val accStd: Double? = null,
    )

    private fun JSONObject.numOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key).takeIf { !it.isNaN() } else null

    fun load(context: Context, fileName: String = ASSET_FILE): Data {
        val text = context.assets.open(fileName).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(text)
        val arr = root.getJSONArray("items")
        val items = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Item(o.optInt("window_idx", i), o.optString("truth"), o.getJSONObject("window"))
        }
        return Data(root.optString("subject", "S2"), items)
    }

    /**
     * 서버 상태를 지우고(DELETE /children/demo_<ID>) 처음부터 끝까지 재생.
     * 취소(세션 종료)되면 delay/withContext 에서 CancellationException 으로 바로 멈춘다.
     * @param onProgress 매 응답마다 (메인 스레드에서) 호출
     * @param onAlert alert=true 가 처음 나왔을 때 한 번만 호출 (보호자 알림 + 녹음 종료)
     */
    suspend fun run(
        context: Context,
        onProgress: (Progress) -> Unit,
        onAlert: suspend (Progress) -> Unit,
    ) {
        val data = withContext(Dispatchers.IO) { load(context) }
        val childId = "demo_${data.subject}"
        val total = data.items.size
        Log.i(TAG, "재생 시작: $childId, 윈도우 ${total}개, 간격 ${DELAY_MS}ms, 서버 ${AiClient.BASE_URL}")
        withContext(Dispatchers.IO) { AiClient.resetChild(childId) }
        Log.i(TAG, String.format("%3s %4s %-10s %-11s %9s %-6s %-5s %s", "k", "win", "정답", "status", "p(stress)", "record", "alert", "기준값"))

        var alerted = false
        data.items.forEachIndexed { k, item ->
            val r = withContext(Dispatchers.IO) { AiClient.predict(childId, item.window) }
            val p = r.numOrNull("prob_stress")
            val progress = Progress(
                index = k,
                total = total,
                status = r.optString("status"),
                probStress = p,
                record = r.optBoolean("record"),
                alert = r.optBoolean("alert"),
                finished = k == total - 1,
                hrMean = item.window.numOrNull("hr_mean"),
                edaMean = item.window.numOrNull("eda_mean"),
                accMean = item.window.numOrNull("acc_mean"),
                accStd = item.window.numOrNull("acc_std"),
            )
            Log.i(
                TAG,
                String.format(
                    "%3d %4d %-10s %-11s %9s %-6s %-5s %s",
                    k, item.windowIdx, item.truth, progress.status,
                    p?.let { String.format("%.3f", it) } ?: "",
                    progress.record, progress.alert,
                    r.optString("baseline_source").takeIf { !r.isNull("baseline_source") }.orEmpty(),
                ),
            )
            onProgress(progress)
            if (progress.alert && !alerted) {
                alerted = true
                Log.w(TAG, "▶ 첫 alert: k=$k (window_idx ${item.windowIdx}) → 보호자 알림 + 녹음 종료")
                onAlert(progress)
            }
            if (k < total - 1) delay(DELAY_MS)
        }
        Log.i(TAG, "재생 끝")
    }
}

/** [디버그] 관찰 화면에 재생 진행 상황 표시 (정답은 표시하지 않음) */
@Composable
fun ReplayStatusPanel(progress: ReplayPlayer.Progress?) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, RecordingRed, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("[데모] 기록 재생 → AI 서버", style = AppType.captionMedium.copy(color = RecordingRed))
        when {
            progress == null -> Text("준비 중…", style = AppType.captionMedium)
            progress.error != null -> Text("오류: ${progress.error}", style = AppType.captionMedium)
            else -> {
                Text("윈도우 ${progress.index + 1} / ${progress.total}" + if (progress.finished) " (끝)" else "", style = AppType.captionMedium)
                Text("status: ${progress.status}", style = AppType.captionMedium)
                Text("prob_stress: ${progress.probStress?.let { String.format("%.3f", it) } ?: "-"}", style = AppType.captionMedium)
                Text("record: ${progress.record}   alert: ${progress.alert}", style = AppType.captionMedium)
            }
        }
    }
}
