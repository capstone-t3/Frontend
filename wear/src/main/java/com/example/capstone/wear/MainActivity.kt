package com.example.capstone.wear

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.capstone.wear.recording.WatchRecordingService
import com.example.capstone.wear.sensor.GalaxySensorStreamer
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
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            WatchRecordingService.resumeIfPending(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isDebug = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        setContent { WatchApp(debugLongPress = isDebug) }
        requestMissingPermissions()
    }

    override fun onResume() {
        super.onResume()
        // 앱이 꺼져 있을 때 세션이 시작돼서 녹음을 못 켰으면 지금(화면에 떠 있을 때) 시작
        WatchRecordingService.resumeIfPending(this)
    }

    /** 관찰 중 녹음(마이크), 생체신호(신체 센서), "앱을 열어 주세요" 알림 권한 */
    private fun requestMissingPermissions() {
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            addAll(GalaxySensorStreamer.requiredPermissions())
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray())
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
        WatchStage.OBSERVING -> ObservingScreen(
            elapsedSeconds = elapsedSince(vm.sessionStartedAt),
            modifier = modifier,
            recording = vm.isRecording,
            needsAppOpen = vm.needsAppOpen,
            sensorSeconds = vm.sensor?.sent,
        )
    }
}

/** 시작 시각부터 지난 초 (1초마다 갱신) */
@Composable
private fun elapsedSince(startedAt: Long): Long {
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(startedAt) {
        while (true) {
            val ms = System.currentTimeMillis() - startedAt
            elapsed = (ms / 1000).coerceAtLeast(0)
            // 초가 바뀌는 순간에 맞춰 갱신 → 같은 시작 시각을 쓰는 폰 화면과 같은 때에 숫자가 바뀐다
            delay(1000 - Math.floorMod(ms, 1000L))
        }
    }
    return elapsed
}
