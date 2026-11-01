package com.example.capstone.debug

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.DetectionAlert
import com.example.capstone.ui.components.AppChip
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.RecordingRed
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * ⚠️ 디버그 빌드 전용 테스트 도구.
 * 백엔드/기기 연결 전에 "스트레스 감지 → 04~09" 흐름을 눌러 보기 위한 가짜 데이터.
 * BuildConfig.DEBUG 일 때만 화면에 나오고, 백엔드 연결 후에는 이 파일을 지우면 된다.
 */
enum class DebugScenario(val label: String) {
    WITH_CANDIDATES("후보 있음 (07)"),
    INSUFFICIENT("정보 부족 (08)"),
}

data class DebugIncident(
    val alert: DetectionAlert,
    val aiSummary: String?,
    val situationSummary: String?,
    val candidates: List<ActionCandidate>,
)

object DebugStressSimulator {
    fun incident(scenario: DebugScenario): DebugIncident {
        val alert = DetectionAlert(
            time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")),
            description = "피부 반응과 움직임이 평소와 달라요",
            signals = listOf("피부 반응 변화", "움직임이 컸음", "심박 변화"),
        )
        return when (scenario) {
            DebugScenario.WITH_CANDIDATES -> DebugIncident(
                alert = alert,
                aiSummary = "감지 약 20분 전부터의 소리와 신호를 정리했어요.\n· 감지 직전에 큰 소리가 들렸어요.\n· 이후 움직임이 커졌어요.",
                situationSummary = "큰 소리 직후 아이가 힘들어 보이는 상황 (보호자 확인 + 녹음 요약)",
                candidates = listOf(
                    ActionCandidate("t1", "자극을 줄일 수 있는 곳으로 이동하기", "조용하고 안전한 곳으로 함께 이동해요.", "WHO CST", "안전한 장소일 때"),
                    ActionCandidate("t2", "짧고 차분한 말로 안내하기", "한 번에 한 가지씩 짧게 말해요.", "WHO CST", "아이가 들을 수 있을 때"),
                    ActionCandidate("t3", "좋아하는 물건 건네기", "평소 진정에 도움이 된 물건을 건네요.", "WHO CST", "등록한 정보 기준"),
                ),
            )
            DebugScenario.INSUFFICIENT -> DebugIncident(
                alert = alert,
                aiSummary = null,
                situationSummary = null,
                candidates = emptyList(),
            )
        }
    }
}

/** 03 관찰 화면 아래에 붙는 테스트 패널 */
@Composable
fun DebugStressPanel(
    onSendNotification: (DebugScenario) -> Unit,
    onOpenDirectly: (DebugScenario) -> Unit,
) {
    var scenario by remember { mutableStateOf(DebugScenario.WITH_CANDIDATES) }
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, RecordingRed, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("[디버그] 스트레스 감지 테스트", style = AppType.captionMedium.copy(color = RecordingRed))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DebugScenario.entries.forEach {
                AppChip(label = it.label, selected = it == scenario, onClick = { scenario = it })
            }
        }
        SecondaryButton(text = "알림 보내기", onClick = { onSendNotification(scenario) })
        SecondaryButton(text = "알림 없이 04 화면 바로 열기", onClick = { onOpenDirectly(scenario) })
    }
}
