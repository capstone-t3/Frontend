package com.example.capstone.debug

/**
 * 발표 데모 영상 촬영용: true 면 디버그 빌드에서도 화면의 디버그·테스트 패널을 숨긴다.
 * (관찰 화면의 "감지 이벤트 만들기", 설정 화면의 "AI 서버 연결 확인"·"처음부터 다시 시작")
 * 감지는 워치가 보내는 WESAD 기록(S7) → 서버 AI 판정으로만 일어난다.
 * 개발·테스트할 때는 false 로.
 */
object DemoRecording {
    const val ENABLED = false
}
