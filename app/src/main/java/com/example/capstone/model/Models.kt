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
    /** 행동 유형 (복수 선택, 예: "관심 필요형") */
    val behaviorTypes: Set<String> = emptySet(),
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
    val communicationMethods = listOf("말", "그림 카드", "제스처", "기기·앱")
    val discomfortStimuli = listOf("큰 소리", "낯선 장소", "환경 변화", "촉감", "밝은 빛", "사람 많음")
    const val CUSTOM_SIGNAL = "직접 입력"
    val discomfortSignals = listOf("울음", "소리 지름", "귀를 막음", "몸을 흔듦", "자리를 벗어남", CUSTOM_SIGNAL)
    /** 행동 유형: 화면 표시 이름 → 서버 코드 */
    val behaviorTypeCodes = linkedMapOf(
        "관심 필요형" to "ATTENTION",
        "과제 회피형" to "TASK_AVOIDANCE",
        "감각 자극 추구형" to "SENSORY_SEEKING",
        "물건·활동 얻기" to "ACCESS_TO_ITEM_OR_ACTIVITY",
    )
    val behaviorTypes = behaviorTypeCodes.keys.toList()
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
}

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
    /** 서버 후보 ID (도움 평가용). 없으면 평가 버튼 숨김 */
    val serverId: Long? = null,
    /** 영상 버튼 (둘 다 있을 때만 표시) */
    val videoLabel: String? = null,
    val videoUrl: String? = null,
)

/** 후보 도움 평가 (서버 outcome 값) */
enum class CandidateRating(val outcome: String) { HELPED("HELPED"), DID_NOT_HELP("DID_NOT_HELP") }

/** 맞춤 후보가 없거나 만드는 중일 때도 보여주는 기본 대응 */
data class BasicSupport(
    val title: String,
    val actions: List<String>,
    val confirmationQuestion: String?,
)

/** 1분 윈도우 하나의 생체신호 요약 + AI 판단 (04 그래프용). 값이 없으면(측정 품질 미달 등) null */
data class SignalPoint(
    val hrMean: Double?,
    val edaMean: Double?,
    val accMean: Double?,
    /** 가속도 표준편차 = 흔들림 정도. acc_mean 은 거의 중력이라 움직임을 잘 안 보여 줌 */
    val accStd: Double?,
    /** classified 일 때만 값이 있음 (normal·exercise 는 분류를 건너뜀) */
    val probStress: Double?,
    val status: String,
    val alert: Boolean,
)

/**
 * 감지 전후 생체신호 변화 (04 확인 요청 화면 그래프).
 * points 는 1분 간격, 마지막 alert=true 지점이 알림 시점.
 * *Normal 은 평소(normal) 윈도우의 평균 ± 표준편차 범위 — 평소 값이 충분히 없으면 null.
 * 앱 메모리에만 있고 서버에 저장하지 않는다 (앱을 다시 켜면 사라짐 → 그래프 숨김).
 */
data class SignalTrend(
    val points: List<SignalPoint>,
    val hrNormal: ClosedFloatingPointRange<Double>? = null,
    val edaNormal: ClosedFloatingPointRange<Double>? = null,
    val accStdNormal: ClosedFloatingPointRange<Double>? = null,
)

/**
 * 06/07 화면에서 다시 들어볼 녹음 구간. 시간은 녹음 파일 시작 기준 ms.
 * @param reasons 이 구간을 고른 이유 (예: "상황 근거 발화", "울음소리 후보")
 * @param isFallback 근거를 못 찾아 "감지 직전" 구간을 대신 고른 경우
 */
data class AudioHighlight(
    val startMs: Long,
    val endMs: Long,
    val reasons: List<String> = emptyList(),
    val isFallback: Boolean = false,
)
