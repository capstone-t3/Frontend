package com.example.capstone.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** W1. 처음 시작 */
@Composable
fun StartScreen(onStartPairing: () -> Unit, modifier: Modifier = Modifier) {
    WatchScreen(modifier) {
        WatchText("앱 이름", watchStyle(13.sp, FontWeight.Medium, WatchTextMuted))
        WatchText("보호자 앱과 연결해요", watchStyle(20.sp, FontWeight.Bold))
        WatchFillButton("기기 연결 시작", onClick = onStartPairing)
    }
}

/** W2. 연결 코드 표시 — 보호자 앱 A3 에서 입력 */
@Composable
fun PairingCodeScreen(code: String, remainingSeconds: Long, modifier: Modifier = Modifier) {
    WatchScreen(modifier) {
        WatchText("연결 코드", watchStyle(14.sp, FontWeight.Medium, WatchTextMuted))
        // "482917" → "482 917"
        WatchText(code.chunked(3).joinToString(" "), watchStyle(42.sp, FontWeight.Bold))
        WatchText("보호자 앱에 입력해 주세요", watchStyle(13.sp, color = WatchTextMuted))
        WatchText("남은 시간 ${formatMinSec(remainingSeconds)}", watchStyle(12.sp, color = WatchTextMuted))
    }
}

/** W3. 승인 */
@Composable
fun ApprovalScreen(
    guardianName: String,
    onReject: () -> Unit,
    onApprove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WatchScreen(modifier) {
        WatchText("$guardianName 보호자의 아동 프로필에 연결할까요?", watchStyle(18.sp, FontWeight.Bold))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WatchLineButton("거절", onClick = onReject, modifier = Modifier.weight(1f))
            WatchFillButton("승인", onClick = onApprove, modifier = Modifier.weight(1f))
        }
    }
}

/** 연결은 끝났고 보호자 앱의 다음 단계를 기다리는 중 (와이어프레임에 없는 화면 — 임시) */
@Composable
fun ReadyScreen(modifier: Modifier = Modifier) {
    WatchScreen(modifier) {
        WatchText("연결됨", watchStyle(18.sp, FontWeight.Bold))
        WatchText("보호자 앱에서 시작해 주세요", watchStyle(13.sp, color = WatchTextMuted))
    }
}

/** W4. 평소 상태 측정 (15분) — 보호자 앱 A5 와 같은 시간 */
@Composable
fun BaselineScreen(elapsedSeconds: Long, requiredSeconds: Long, modifier: Modifier = Modifier) {
    WatchScreen(modifier) {
        WatchText("평소 상태 측정", watchStyle(16.sp, FontWeight.Bold))
        WatchText(formatMinSec(elapsedSeconds.coerceAtMost(requiredSeconds)), watchStyle(40.sp, FontWeight.Bold))
        WatchText("최소 ${formatMinSec(requiredSeconds)} 착용", watchStyle(12.sp, color = WatchTextMuted))
        WatchProgress(elapsedSeconds.toFloat() / requiredSeconds)
        WatchText("편안하게 착용해 주세요", watchStyle(13.sp, color = WatchTextMuted))
    }
}

/** W5. 관찰 중 (수집 표시) */
@Composable
fun ObservingScreen(
    elapsedSeconds: Long,
    modifier: Modifier = Modifier,
    recording: Boolean = true,
    needsAppOpen: Boolean = false,
    /** 서버로 보낸 생체신호 초 (보내는 중이 아니면 null) */
    sensorSeconds: Int? = null,
) {
    WatchScreen(modifier) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("●", style = watchStyle(16.sp, FontWeight.Bold, WatchRecording))
            BasicText("관찰 중", style = watchStyle(18.sp, FontWeight.Bold))
        }
        WatchText(formatHourMinSec(elapsedSeconds), watchStyle(36.sp, FontWeight.Bold))
        val recordingText = when {
            recording -> "녹음 중 · 신호 수집 중"
            needsAppOpen -> "녹음 준비 중 · 앱을 열어 두세요"
            else -> "녹음 꺼짐 · 신호 수집 중"
        }
        WatchText(recordingText, watchStyle(13.sp, FontWeight.Medium, WatchTextMuted))
        if (sensorSeconds != null) {
            WatchText("생체신호 전송 ${formatMinSec(sensorSeconds.toLong())}", watchStyle(12.sp, color = WatchTextMuted))
        }
        WatchText("종료는 보호자 앱에서", watchStyle(12.sp, color = WatchTextMuted))
    }
}

// ── 미리보기 ──

@Preview(device = Devices.WEAR_OS_LARGE_ROUND, showSystemUi = true)
@Composable
private fun StartPreview() = StartScreen(onStartPairing = {})

@Preview(device = Devices.WEAR_OS_LARGE_ROUND, showSystemUi = true)
@Composable
private fun CodePreview() = PairingCodeScreen(code = "482917", remainingSeconds = 272)

@Preview(device = Devices.WEAR_OS_LARGE_ROUND, showSystemUi = true)
@Composable
private fun ApprovalPreview() = ApprovalScreen(guardianName = "○○", onReject = {}, onApprove = {})

@Preview(device = Devices.WEAR_OS_LARGE_ROUND, showSystemUi = true)
@Composable
private fun BaselinePreview() = BaselineScreen(elapsedSeconds = 522, requiredSeconds = 900)

@Preview(device = Devices.WEAR_OS_LARGE_ROUND, showSystemUi = true)
@Composable
private fun ObservingPreview() = ObservingScreen(elapsedSeconds = 754)
