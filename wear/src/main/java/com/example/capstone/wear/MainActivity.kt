package com.example.capstone.wear

import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.capstone.wear.WatchViewModel.Companion.BASELINE_REQUIRED_SECONDS
import com.example.capstone.wear.ui.ApprovalScreen
import com.example.capstone.wear.ui.BaselineScreen
import com.example.capstone.wear.ui.ObservingScreen
import com.example.capstone.wear.ui.PairingCodeScreen
import com.example.capstone.wear.ui.ReadyScreen
import com.example.capstone.wear.ui.StartScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isDebug = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        setContent { WatchApp(debugLongPress = isDebug) }
    }
}

@Composable
fun WatchApp(vm: WatchViewModel = viewModel(), debugLongPress: Boolean = false) {
    // 디버그 빌드: 화면을 길게 누르면 다음 단계로 (서버 연동 전 흐름 확인용)
    val modifier = if (debugLongPress) {
        Modifier.fillMaxSize().combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
            onLongClick = vm::debugAdvance,
        )
    } else Modifier

    when (vm.stage) {
        WatchStage.START -> StartScreen(onStartPairing = vm::startPairing, modifier = modifier)
        WatchStage.CODE -> PairingCodeScreen(vm.pairingCode, vm.codeRemainingSeconds, modifier)
        WatchStage.APPROVAL -> ApprovalScreen(
            guardianName = vm.guardianName,
            onReject = vm::reject,
            onApprove = vm::approve,
            modifier = modifier,
        )
        WatchStage.READY -> ReadyScreen(modifier)
        WatchStage.BASELINE -> {
            val elapsed = elapsedSince(vm.baselineStartedAt)
            LaunchedEffect(elapsed >= BASELINE_REQUIRED_SECONDS) {
                if (elapsed >= BASELINE_REQUIRED_SECONDS) vm.onBaselineFinished()
            }
            BaselineScreen(elapsed, BASELINE_REQUIRED_SECONDS, modifier)
        }
        WatchStage.OBSERVING -> ObservingScreen(elapsedSince(vm.sessionStartedAt), modifier)
    }
}

/** 시작 시각부터 지난 초 (1초마다 갱신) */
@Composable
private fun elapsedSince(startedAt: Long): Long {
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(startedAt) {
        while (true) {
            elapsed = ((System.currentTimeMillis() - startedAt) / 1000).coerceAtLeast(0)
            delay(1000)
        }
    }
    return elapsed
}
