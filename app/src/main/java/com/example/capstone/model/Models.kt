package com.example.capstone.model

/**
 * 화면에서 쓰는 UI 모델. 백엔드 연결 시 API 응답을 이 모델로 변환해서 넘기면 된다.
 */

data class ChildProfile(
    val name: String = "",
    val age: String = "",
    val communicationMethods: Set<String> = emptySet(),
    val preferredActivities: String = "",
    val discomfortStimuli: Set<String> = emptySet(),
    val discomfortSignals: Set<String> = emptySet(),
    /** 불편 신호에서 "직접 입력"을 골랐을 때 입력한 내용 */
    val customSignal: String = "",
    /** 말하기 수준 (예: "짧은 단어로 말해요") */
    val speechLevel: String = "",
    /** 도움이 되는 대응 방법 */
    val supportMethods: List<SupportMethod> = emptyList(),
    /** 피해야 하는 행동 */
    val avoidMethods: List<AvoidMethod> = emptyList(),
)

data class SupportMethod(
    val method: String = "",
    /** 언제 쓰면 좋은지 (예: "큰 소리에 놀랐을 때") */
    val applicableSituation: String = "",
    /** 전문가(치료사 등)에게 안내받은 방법인지 */
    val expertRecommended: Boolean = false,
)

data class AvoidMethod(
    val method: String = "",
    val reason: String = "",
)

/** 01 화면의 선택지. (Figma 기준, 팀 합의/전문가 자문 후 확정 예정) */
object ProfileOptions {
    val communicationMethods = listOf("말", "그림 카드", "제스처", "기기·앱", "기타")
    val discomfortStimuli = listOf("큰 소리", "낯선 장소", "환경 변화", "촉감", "밝은 빛", "사람 많음")
    const val CUSTOM_SIGNAL = "직접 입력"
    val discomfortSignals = listOf("울음", "소리 지름", "귀를 막음", "몸을 흔듦", "자리를 벗어남", CUSTOM_SIGNAL)
}

enum class TagTone { Positive, Neutral }

enum class RecordResult(val label: String, val tone: TagTone) {
    EFFECTIVE("효과 있었음", TagTone.Positive),
    NOT_EFFECTIVE("효과 없었음", TagTone.Neutral),
    RECORD_ONLY("기록만 저장", TagTone.Neutral),
    FALSE_ALARM("오알림", TagTone.Neutral),
}

data class RecordItem(
    val id: String,
    /** 예: "10/28 14:32" */
    val dateTime: String,
    val title: String,
    val result: RecordResult,
)

enum class RecordFilter(val label: String, val result: RecordResult?) {
    ALL("전체", null),
    EFFECTIVE("효과 있었음", RecordResult.EFFECTIVE),
    NOT_EFFECTIVE("효과 없었음", RecordResult.NOT_EFFECTIVE),
    FALSE_ALARM("오알림", RecordResult.FALSE_ALARM),
}

enum class StatusValue(val label: String, val isActive: Boolean) {
    CONNECTED("연결됨", true),
    DISCONNECTED("연결 안 됨", false),
    IN_PROGRESS("진행 중", true),
    STOPPED("중지됨", false),
    CHECKING("확인 중", false),
    WEARING("착용 중", true),
    NOT_WORN("착용 안 됨", false),
    GOOD("좋음", true),
    POOR("나쁨", false),
}

/** A5 평소 상태 측정 중 워치 상태. TODO: 워치/서버에서 실제 값 받기 */
data class BaselineStatus(
    val wristDevice: StatusValue = StatusValue.CHECKING,
    val wearing: StatusValue = StatusValue.CHECKING,
    val signalQuality: StatusValue = StatusValue.CHECKING,
)

data class SessionStatus(
    val wristDevice: StatusValue = StatusValue.CHECKING,
    val voiceRecording: StatusValue = StatusValue.CHECKING,
    val signalAnalysis: StatusValue = StatusValue.CHECKING,
)

/** 04 확인 요청 화면에 들어가는 감지 정보 */
data class DetectionAlert(
    /** 서버 감지 이벤트 ID. 없으면(0) 서버와 연결되지 않은 알림 */
    val eventId: Long = 0,
    /** 예: "14:32" */
    val time: String = "",
    /** 예: "피부 반응과 움직임이 평소와 달라요" */
    val description: String = "",
    val signals: List<String> = emptyList(),
)

enum class DistressAnswer { LOOKS_DISTRESSED, NOT_DISTRESSED }

data class ActionCandidate(
    val id: String,
    val title: String,
    val description: String,
    /** 근거 출처 (예: "WHO CST") */
    val evidence: String,
    /** 적용 조건 (예: "안전한 장소일 때") */
    val condition: String,
)
