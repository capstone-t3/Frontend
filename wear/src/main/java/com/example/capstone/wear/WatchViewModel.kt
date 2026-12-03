package com.example.capstone.wear

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.capstone.wear.link.WatchSessionState
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.random.Random

/**
 * 워치 화면 단계.
 * 흐름: W1 처음 시작 → W2 연결 코드 → (보호자가 A3 입력 + 01 저장) → W3 승인
 *      → 대기 → (보호자 A4 동의) → W4 15분 측정 → 대기 → (보호자가 03 세션 시작) → W5 관찰 중
 */
enum class WatchStage { START, CODE, APPROVAL, READY, BASELINE, OBSERVING }

/**
 * 워치 상태.
 * 관찰 세션 시작/종료는 폰 앱이 Data Layer 로 보내 준다 ([WatchSessionState]).
 * TODO: 서버 연동. 코드 발급·승인 요청·측정 시작은 아직 서버에서 받을 수 없어서
 *  [onApprovalRequested], [onBaselineStarted] 를 서버 폴링(또는 Data Layer 메시지)에서 호출하도록 연결해야 한다.
 */
class WatchViewModel(application: Application) : AndroidViewModel(application) {
    var stage by mutableStateOf(WatchStage.START)
        private set

    /** W2: 6자리 연결 코드 */
    var pairingCode by mutableStateOf("")
        private set
    var codeRemainingSeconds by mutableLongStateOf(0L)
        private set

    /** W3: "○○ 보호자의 아동 프로필에 연결할까요?" */
    var guardianName by mutableStateOf("")
        private set

    /** W4 / W5 시작 시각 (epoch ms) */
    var baselineStartedAt by mutableLongStateOf(0L)
        private set
    var sessionStartedAt by mutableLongStateOf(0L)
        private set

    /** W5: 워치 마이크로 녹음 중인지 / 워치 앱이 꺼져 있어서 녹음을 못 켰는지 */
    var isRecording by mutableStateOf(false)
        private set
    var needsAppOpen by mutableStateOf(false)
        private set
    /** W5: 생체신호 전송 진행 (데모: WESAD 재생). 보내는 중이 아니면 null */
    var sensor by mutableStateOf<WatchSessionState.Sensor?>(null)
        private set

    private var codeTimer: Job? = null

    init {
        skipPairingIfPhoneConnected()

        // 폰 앱의 관찰 세션 시작/종료 (Data Layer → WatchMessageService → WatchRecordingService)
        viewModelScope.launch {
            WatchSessionState.session.collect { session ->
                when {
                    session != null -> onSessionStarted(session.startedAtMs)
                    stage == WatchStage.OBSERVING -> onSessionEnded()
                }
            }
        }
        viewModelScope.launch { WatchSessionState.recording.collect { isRecording = it } }
        viewModelScope.launch { WatchSessionState.needsAppOpen.collect { needsAppOpen = it } }
        viewModelScope.launch { WatchSessionState.sensor.collect { sensor = it } }
    }

    /**
     * 워치가 이미 폰과 기기 페어링(Wear OS)으로 연결돼 있으면 코드 페어링(W1~W3)은 건너뛰고 대기 화면으로.
     * TODO: 서버 연동 후에는 서버에 등록된 기기인지로 판단
     */
    private fun skipPairingIfPhoneConnected() {
        viewModelScope.launch {
            val nodes = runCatching {
                Wearable.getNodeClient(getApplication<Application>()).connectedNodes.await()
            }.getOrElse { Log.w(TAG, "연결된 폰 조회 실패", it); return@launch }
            Log.i(TAG, "연결된 기기: ${nodes.map { it.displayName }}")
            if (nodes.isNotEmpty() && stage in setOf(WatchStage.START, WatchStage.CODE)) {
                codeTimer?.cancel()
                pairingCode = ""
                stage = WatchStage.READY
            }
        }
    }

    // ── W1 → W2 ──
    fun startPairing() {
        // TODO: 서버에서 코드 발급 받기
        pairingCode = Random.nextInt(0, 1_000_000).toString().padStart(6, '0')
        stage = WatchStage.CODE
        codeTimer?.cancel()
        codeTimer = viewModelScope.launch {
            codeRemainingSeconds = CODE_VALID_SECONDS
            while (isActive && codeRemainingSeconds > 0) {
                delay(1000)
                codeRemainingSeconds--
            }
            // 시간이 지나면 코드 폐기 → 처음부터
            if (stage == WatchStage.CODE) cancelPairing()
        }
    }

    fun cancelPairing() {
        codeTimer?.cancel()
        pairingCode = ""
        stage = WatchStage.START
    }

    // ── W2 → W3 : 보호자가 코드 입력 후 아이 프로필(01)을 저장하면 ──
    fun onApprovalRequested(guardianName: String) {
        codeTimer?.cancel()
        this.guardianName = guardianName
        stage = WatchStage.APPROVAL
    }

    fun approve() {
        // TODO: 서버에 승인 전송 → 기기 인증정보 발급 받아 저장
        pairingCode = ""
        stage = WatchStage.READY
    }

    fun reject() {
        // TODO: 서버에 거절 전송
        cancelPairing()
    }

    // ── W4 : 보호자가 A4 에서 동의하면 ──
    fun onBaselineStarted(startedAt: Long = System.currentTimeMillis()) {
        baselineStartedAt = startedAt
        stage = WatchStage.BASELINE
    }

    fun onBaselineFinished() {
        if (stage == WatchStage.BASELINE) stage = WatchStage.READY
    }

    // ── W5 : 보호자가 관찰 세션을 시작/종료하면 ──
    fun onSessionStarted(startedAt: Long = System.currentTimeMillis()) {
        sessionStartedAt = startedAt
        stage = WatchStage.OBSERVING
    }

    fun onSessionEnded() {
        stage = WatchStage.READY
    }

    /** [디버그] 서버 연동 전에 화면 흐름을 확인하기 위해 다음 단계로 넘김 */
    fun debugAdvance() {
        when (stage) {
            WatchStage.START -> startPairing()
            WatchStage.CODE -> onApprovalRequested("하늘 엄마")
            WatchStage.APPROVAL -> approve()
            WatchStage.READY -> onBaselineStarted()
            WatchStage.BASELINE -> onSessionStarted()
            WatchStage.OBSERVING -> cancelPairing() // 한 바퀴 돌면 W1 처음 시작으로
        }
    }

    companion object {
        private const val TAG = "WatchViewModel"
        const val CODE_VALID_SECONDS = 5 * 60L
        const val BASELINE_REQUIRED_SECONDS = 15 * 60L
    }
}
