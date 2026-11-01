package com.example.capstone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.SessionStatus
import com.example.capstone.model.StatusValue
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.PositiveText
import com.example.capstone.ui.theme.RecordingRed
import com.example.capstone.ui.theme.SurfaceMuted
import com.example.capstone.ui.theme.TextSecondary

/** 03. 관찰 세션 (녹음 중) */
@Composable
fun ObservationSessionScreen(
    elapsedSeconds: Long,
    status: SessionStatus,
    onBack: () -> Unit,
    onEndSession: () -> Unit,
    /** 디버그 빌드에서만 넣는 테스트 패널 자리 */
    debugContent: (@Composable () -> Unit)? = null,
) {
    ScreenLayout(
        header = { AppHeader(title = "관찰 중", onBack = onBack) },
        horizontalAlignment = Alignment.CenterHorizontally,
        bottomButtons = { SecondaryButton(text = "관찰 종료", onClick = onEndSession) },
    ) {
        Box(
            Modifier
                .size(120.dp)
                .background(SurfaceMuted, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .background(RecordingRed, CircleShape)
            )
        }
        Text("녹음 중", style = AppType.title, textAlign = TextAlign.Center)
        Text(formatElapsed(elapsedSeconds), style = AppType.timer, textAlign = TextAlign.Center)

        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceMuted)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusRow("손목 기기", status.wristDevice)
            StatusRow("음성 녹음", status.voiceRecording)
            StatusRow("신호 분석", status.signalAnalysis)
        }

        Text(
            "평소와 다른 변화가 이어지면 알려드려요.",
            style = AppType.description,
            textAlign = TextAlign.Center,
        )
        debugContent?.invoke()
    }
}

@Composable
private fun StatusRow(label: String, value: StatusValue) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = AppType.bodySecondary)
        Text(
            value.label,
            style = AppType.bodyMedium.copy(color = if (value.isActive) PositiveText else TextSecondary),
        )
    }
}

private fun formatElapsed(totalSeconds: Long): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return "%02d:%02d:%02d".format(h, m, s)
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ObservationSessionScreenPreview() {
    CapstoneTheme {
        ObservationSessionScreen(
            elapsedSeconds = 0,
            status = SessionStatus(),
            onBack = {},
            onEndSession = {},
        )
    }
}
