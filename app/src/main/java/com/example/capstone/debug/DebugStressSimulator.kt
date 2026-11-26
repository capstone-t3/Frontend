package com.example.capstone.debug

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
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.RecordingRed

/**
 * ⚠️ 디버그 빌드 전용 테스트 도구.
 * 손목 기기·분석 서버 없이 "스트레스 감지 → 04~09" 흐름을 눌러 보기 위해
 * 서버에 감지 이벤트를 직접 만든다 (POST /sessions/{sessionId}/events).
 * BuildConfig.DEBUG 일 때만 화면에 나온다.
 */
@Composable
fun DebugStressPanel(
    onSendNotification: () -> Unit,
    onOpenDirectly: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, RecordingRed, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("[디버그] 서버에 감지 이벤트 만들기", style = AppType.captionMedium.copy(color = RecordingRed))
        SecondaryButton(text = "이벤트 만들고 알림 보내기", onClick = onSendNotification)
        SecondaryButton(text = "이벤트 만들고 04 화면 바로 열기", onClick = onOpenDirectly)
    }
}

/** [디버그] 기기에 저장된 진행 상태를 지우고 A1 회원가입부터 다시 보기 */
@Composable
fun DebugResetPanel(onReset: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, RecordingRed, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("[디버그] 처음 시작 흐름 다시 보기", style = AppType.captionMedium.copy(color = RecordingRed))
        SecondaryButton(text = "처음부터 다시 시작", onClick = onReset)
        Text("회원가입·워치 연결·프로필·동의 상태를 기기에서 지워요. 서버 기록은 남아 있어요.", style = AppType.caption)
    }
}
