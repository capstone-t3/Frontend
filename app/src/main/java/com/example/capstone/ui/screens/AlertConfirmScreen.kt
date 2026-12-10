package com.example.capstone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.DistressAnswer
import com.example.capstone.model.SignalTrend
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.ChipFlow
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.components.SignalTrendCard
import com.example.capstone.ui.theme.AlertBg
import com.example.capstone.ui.theme.AlertBorder
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.BorderGray
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.Ink
import com.example.capstone.ui.theme.SurfaceWhite
import com.example.capstone.ui.theme.Primary

/** 04. 확인 요청 (알림을 누르면 열리는 화면) */
@Composable
fun AlertConfirmScreen(
    alert: DetectionAlert,
    onNext: (DistressAnswer) -> Unit,
    /** 감지 전후 생체신호 변화. 없으면(앱 재시작 등) 그래프를 숨긴다 */
    trend: SignalTrend? = null,
) {
    var answer by remember { mutableStateOf<DistressAnswer?>(null) }

    ScreenLayout(
        header = { AppHeader(title = "확인 요청") },
        bottomButtons = {
            PrimaryButton(
                text = "다음",
                enabled = answer != null,
                onClick = { answer?.let(onNext) },
            )
        },
    ) {
        AlertBanner(alert)

        if (trend != null) SignalTrendCard(trend)

        if (alert.signals.isNotEmpty()) {
            Text("감지된 신호", style = AppType.label)
            ChipFlow(options = alert.signals)
        }

        Text("지금 아이가 힘들어 보이나요?", style = AppType.question)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceOption(
                text = "힘들어 보여요",
                selected = answer == DistressAnswer.LOOKS_DISTRESSED,
                onClick = { answer = DistressAnswer.LOOKS_DISTRESSED },
                modifier = Modifier.weight(1f),
            )
            ChoiceOption(
                text = "힘들어 보이지 않아요",
                selected = answer == DistressAnswer.NOT_DISTRESSED,
                onClick = { answer = DistressAnswer.NOT_DISTRESSED },
                modifier = Modifier.weight(1f),
            )
        }
        Text("\"힘들어 보이지 않아요\"를 선택하면 오알림으로 기록돼요.", style = AppType.caption)
    }
}

@Composable
private fun AlertBanner(alert: DetectionAlert) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AlertBg)
            .border(1.dp, AlertBorder, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("🔔", style = AppType.body.copy(fontSize = 28.sp))
        Text("아이의 신체 변화가 감지되었어요", style = AppType.alertTitle)
        val detail = listOf(alert.time, alert.description).filter { it.isNotBlank() }.joinToString(" · ")
        if (detail.isNotEmpty()) {
            Text(detail, style = AppType.description)
        }
    }
}

@Composable
private fun ChoiceOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    var m = modifier
        .height(56.dp)
        .clip(shape)
    m = if (selected) m.background(Primary) else m.background(SurfaceWhite).border(1.dp, BorderGray, shape)
    Box(
        m.clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = AppType.bodyMedium.copy(color = Ink),
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun AlertConfirmScreenPreview() {
    CapstoneTheme { AlertConfirmScreen(alert = DetectionAlert(), onNext = {}) }
}
