package com.example.capstone.debug

import android.util.Log
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.capstone.data.remote.AiClient
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.RecordingRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "AiClient"

/**
 * ⚠️ 디버그 빌드 전용. AI 서버(ai_service) 연결 확인.
 * Logcat 에서 태그 "AiClient" 로 필터해서 결과 확인.
 */
@Composable
fun DebugAiPanel() {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf("(아직 호출 안 함) 서버: ${AiClient.BASE_URL}") }

    fun call(label: String, block: () -> JSONObject) {
        result = "$label 호출 중…"
        scope.launch {
            result = withContext(Dispatchers.IO) {
                try {
                    val r = block()
                    Log.d(TAG, "$label 성공: $r")
                    "$label 성공: $r"
                } catch (e: Exception) {
                    Log.e(TAG, "$label 실패", e)
                    "$label 실패: ${e.javaClass.simpleName} ${e.message}"
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, RecordingRed, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("[디버그] AI 서버 연결 확인", style = AppType.captionMedium.copy(color = RecordingRed))
        SecondaryButton(text = "GET /health", onClick = { call("/health") { AiClient.health() } })
        SecondaryButton(
            text = "POST /classify (golden S11, 기대 확률 0.05)",
            onClick = { call("/classify") { AiClient.classify(goldenS11Window(), goldenS11Baseline()) } },
        )
        Text("— /predict (child_id = $DEBUG_CHILD) —", style = AppType.captionMedium)
        SecondaryButton(
            text = "평소 윈도우 → normal 기대",
            onClick = { call("/predict 평소") { AiClient.predict(DEBUG_CHILD, calmWindow()) } },
        )
        SecondaryButton(
            text = "운동 윈도우 → exercise 기대",
            onClick = { call("/predict 운동") { AiClient.predict(DEBUG_CHILD, exerciseWindow()) } },
        )
        SecondaryButton(
            text = "스트레스 의심 윈도우 → classified 기대",
            onClick = { call("/predict 스트레스") { AiClient.predict(DEBUG_CHILD, stressWindow()) } },
        )
        SecondaryButton(
            text = "아이 상태 조회",
            onClick = { call("/children 조회") { AiClient.childInfo(DEBUG_CHILD) } },
        )
        SecondaryButton(
            text = "아이 상태 초기화",
            onClick = { call("/children 삭제") { AiClient.resetChild(DEBUG_CHILD) } },
        )
        Text(result, style = AppType.captionMedium)
    }
}

private const val DEBUG_CHILD = "debug_child"

// ai_service/tests/test_client.py 의 가상 윈도우와 같은 값 (연결 확인용, 모델 성능과 무관)
private fun acc10s(mean: Double, std: Double, max: Double) = JSONArray().apply {
    repeat(6) { put(JSONObject().put("acc_mean", mean).put("acc_std", std).put("acc_max", max)) }
}

private fun baseWindow() = JSONObject()
    .put("acc_mean", 63.4).put("acc_std", 1.0).put("acc_max", 75.0)
    .put("eda_mean", 1.0).put("eda_std", 0.03).put("eda_slope", 0.0)
    .put("hr_mean", 80.0).put("hr_std", 8.0)
    .put("bvp_hr", 80.0).put("bvp_pass_70_min10", true)
    .put("acc_10s_windows", acc10s(63.5, 0.5, 66.0))

private fun calmWindow() = baseWindow()

private fun exerciseWindow() = baseWindow()
    .put("acc_mean", 70.0).put("acc_std", 25.0).put("acc_max", 250.0)
    .put("acc_10s_windows", acc10s(70.0, 25.0, 250.0))

private fun stressWindow() = baseWindow()
    .put("eda_mean", 12.0).put("eda_std", 0.8)
    .put("acc_std", 0.3).put("acc_max", 66.0)

// ai_service/tests/golden.json 첫 번째 케이스 (S11) — expected prob_stress 0.05, alert false
private fun goldenS11Window() = JSONObject()
    .put("acc_mean", 62.70764595102192)
    .put("acc_std", 1.2645378396676796)
    .put("acc_max", 88.73556220591607)
    .put("eda_mean", 2.5606265208333334)
    .put("eda_std", 0.0636587446019756)
    .put("eda_slope", -0.000885534526207)
    .put("hr_mean", 75.51793153550176)
    .put("hr_std", 11.242809131586736)

private fun goldenS11Baseline() = JSONObject()
    .put("eda_mean", 3.122728846710526)
    .put("eda_std", 0.07107340136651563)
    .put("eda_slope", -0.0005126239273387954)
