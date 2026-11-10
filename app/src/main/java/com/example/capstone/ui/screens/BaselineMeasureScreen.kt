package com.example.capstone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capstone.model.BaselineStatus
import com.example.capstone.model.StatusValue
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.DisabledButton
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ProgressTrack
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.components.StatusRow
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.SurfaceMuted

/** 평소 상태 측정에 필요한 최소 착용 시간 (초) */
const val BASELINE_REQUIRED_SECONDS = 15 * 60L

/** A5. 평소 상태 측정 중 (15분) */
@Composable
fun BaselineMeasureScreen(
    elapsedSeconds: Long,
    status: BaselineStatus,
    onStartSession: () -> Unit,
    onStopMeasure: () -> Unit,
    debugContent: (@Composable () -> Unit)? = null,
) {
    val isDone = elapsedSeconds >= BASELINE_REQUIRED_SECONDS

    ScreenLayout(
        header = { AppHeader(title = "평소 상태 측정") },
        contentSpacing = 16.dp,
        horizontalAlignment = Alignment.CenterHorizontally,
        bottomButtons = {
            if (isDone) {
                PrimaryButton(text = "관찰 세션 시작", onClick = onStartSession)
            } else {
                DisabledButton(text = "관찰 세션 시작 (15분 후 가능)")
                SecondaryButton(text = "측정 중단", onClick = onStopMeasure)
            }
        },
    ) {
        Text(
            formatMinSec(elapsedSeconds.coerceAtMost(BASELINE_REQUIRED_SECONDS)),
            style = AppType.timer.copy(fontSize = 44.sp),
            textAlign = TextAlign.Center,
        )
        Text(
            if (isDone) "측정이 끝났어요" else "최소 15:00 착용 필요",
            style = AppType.description,
            textAlign = TextAlign.Center,
        )
        ProgressTrack(progress = elapsedSeconds.toFloat() / BASELINE_REQUIRED_SECONDS)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceMuted)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusRow("손목 기기", status.wristDevice)
            StatusRow("착용 상태", status.wearing)
            StatusRow("신호 품질", status.signalQuality)
        }
        Text(
            if (isDone) "이제 관찰 세션을 시작할 수 있어요."
            else "아이가 편안한 상태를 유지해 주세요. 15분이 지나면 관찰 세션을 시작할 수 있어요.",
            style = AppType.description,
            textAlign = TextAlign.Center,
        )
        if (!isDone) debugContent?.invoke()
    }
}

private fun formatMinSec(totalSeconds: Long): String =
    "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun BaselineMeasureScreenPreview() {
    CapstoneTheme {
        BaselineMeasureScreen(
            elapsedSeconds = 8 * 60 + 42,
            status = BaselineStatus(StatusValue.CONNECTED, StatusValue.WEARING, StatusValue.GOOD),
            onStartSession = {},
            onStopMeasure = {},
        )
    }
}
