package com.example.capstone.debug

/**
 * 테스트용: 감지 직전 녹음을 워치 대신 폰 마이크로 한다 (워치 에뮬레이터가 소리를 못 받을 때 상황 요약 테스트용).
 * 생체신호·감지는 그대로 워치가 하고, 녹음만 폰의 [com.example.capstone.recording.ObservationRecordingService] 가 해서 올린다.
 * 에뮬레이터면 Extended controls > Microphone > "Virtual microphone uses host audio input" 을 켜야 소리가 들어온다.
 * 실제 시연 전에는 false 로.
 */
object PhoneMicTest {
    const val ENABLED = false
}
