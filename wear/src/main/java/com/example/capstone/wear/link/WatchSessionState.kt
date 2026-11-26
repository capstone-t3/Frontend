package com.example.capstone.wear.link

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 폰에서 받은 관찰 세션 상태. 녹음 서비스가 바꾸고 화면(WatchViewModel)이 본다.
 * 프로세스가 죽으면 사라지지만, 폰 앱이 관찰 화면을 열 때 세션 시작을 다시 보내 준다.
 */
object WatchSessionState {
    data class Session(val sessionId: Long, val startedAtMs: Long, val phoneNodeId: String)

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    /** 지금 마이크로 녹음 중인지 */
    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    /**
     * 워치 앱이 화면에 없어서 녹음을 시작하지 못함 (Android 는 백그라운드에서 마이크 서비스를 못 켠다).
     * 워치 앱을 열면 다시 시도한다.
     */
    private val _needsAppOpen = MutableStateFlow(false)
    val needsAppOpen: StateFlow<Boolean> = _needsAppOpen.asStateFlow()

    /** 생체신호 전송 상태 (데모: WESAD 재생). 보내는 중이 아니면 null */
    data class Sensor(val sent: Int, val accepted: Int, val total: Int)

    private val _sensor = MutableStateFlow<Sensor?>(null)
    val sensor: StateFlow<Sensor?> = _sensor.asStateFlow()

    internal fun setSession(value: Session?) { _session.value = value }
    internal fun setSensor(value: Sensor?) { _sensor.value = value }
    internal fun setRecording(value: Boolean) { _recording.value = value }
    internal fun setNeedsAppOpen(value: Boolean) { _needsAppOpen.value = value }
}
