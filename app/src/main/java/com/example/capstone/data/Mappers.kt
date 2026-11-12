package com.example.capstone.data

import com.example.capstone.data.remote.AvoidMethodDto
import com.example.capstone.data.remote.CandidateResponse
import com.example.capstone.data.remote.ChildProfileResponse
import com.example.capstone.data.remote.ChildRequest
import com.example.capstone.data.remote.EventDetailResponse
import com.example.capstone.data.remote.EventListResponse
import com.example.capstone.data.remote.SessionStatusResponse
import com.example.capstone.data.remote.SupportMethodDto
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.AvoidMethod
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.SupportMethod
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.ProfileOptions
import com.example.capstone.model.RecordItem
import com.example.capstone.model.RecordResult
import com.example.capstone.model.SessionStatus
import com.example.capstone.model.StatusValue
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ───────── 날짜 ─────────

/** 서버 date-time 문자열(오프셋 있음/없음 모두) → 기기 시간대 LocalDateTime */
internal fun parseServerTime(value: String?): LocalDateTime? {
    if (value.isNullOrBlank()) return null
    return runCatching {
        OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
    }.recoverCatching {
        LocalDateTime.parse(value) // 오프셋이 없으면 서버 시간이 기기 시간대와 같다고 가정
    }.getOrNull()
}

internal fun nowForServer(): String = Instant.now().toString()

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
private val RECORD_FORMAT = DateTimeFormatter.ofPattern("MM/dd HH:mm")

// ───────── 프로필 ─────────

private fun splitList(text: String): List<String> =
    text.split(',', '，', '\n').map { it.trim() }.filter { it.isNotEmpty() }

fun ChildProfile.toRequest(): ChildRequest {
    val signals = discomfortSignals.filter { it != ProfileOptions.CUSTOM_SIGNAL } +
        listOfNotNull(customSignal.trim().takeIf { ProfileOptions.CUSTOM_SIGNAL in discomfortSignals && it.isNotEmpty() })
    return ChildRequest(
        nickname = name.trim(),
        age = age.toIntOrNull(),
        discomfortSignals = signals,
        communicationMethods = communicationMethods.toList(),
        activities = splitList(preferredActivities),
        stimuli = discomfortStimuli.toList(),
        speechLevel = speechLevel.trim().ifEmpty { null },
        // 빈 항목은 보내지 않음 (method 는 서버 필수값)
        supportMethods = supportMethods
            .filter { it.method.isNotBlank() }
            .map {
                SupportMethodDto(
                    method = it.method.trim(),
                    applicableSituation = it.applicableSituation.trim().ifEmpty { null },
                    expertRecommended = it.expertRecommended,
                )
            },
        avoidMethods = avoidMethods
            .filter { it.method.isNotBlank() }
            .map { AvoidMethodDto(method = it.method.trim(), reason = it.reason.trim().ifEmpty { null }) },
    )
}

fun ChildProfileResponse.toUi(): ChildProfile {
    // 선택지에 없는 불편 신호는 "직접 입력"으로 되돌린다
    val known = discomfortSignals.filter { it in ProfileOptions.discomfortSignals }
    val custom = discomfortSignals.filterNot { it in ProfileOptions.discomfortSignals }
    return ChildProfile(
        name = nickname.orEmpty(),
        age = age?.toString().orEmpty(),
        communicationMethods = communicationMethods.toSet(),
        preferredActivities = activities.joinToString(", "),
        discomfortStimuli = stimuli.toSet(),
        discomfortSignals = known.toSet() + if (custom.isNotEmpty()) setOf(ProfileOptions.CUSTOM_SIGNAL) else emptySet(),
        customSignal = custom.joinToString(", "),
        speechLevel = speechLevel.orEmpty(),
        supportMethods = supportMethods.map {
            SupportMethod(it.method, it.applicableSituation.orEmpty(), it.expertRecommended == true)
        },
        avoidMethods = avoidMethods.map { AvoidMethod(it.method, it.reason.orEmpty()) },
    )
}

// ───────── 세션 상태 ─────────

fun SessionStatusResponse.toUi(): SessionStatus = SessionStatus(
    wristDevice = when (signalReception?.status) {
        "RECEIVING" -> StatusValue.CONNECTED
        "STALE" -> StatusValue.DISCONNECTED
        else -> StatusValue.CHECKING
    },
    // 녹음은 아직 앱에서 하지 않으므로 세션이 진행 중인지만 표시
    voiceRecording = if (status == "OBSERVING") StatusValue.IN_PROGRESS else StatusValue.STOPPED,
    signalAnalysis = when {
        status != "OBSERVING" -> StatusValue.STOPPED
        analysis?.lastActualResultAt != null -> StatusValue.IN_PROGRESS
        else -> StatusValue.CHECKING
    },
)

// ───────── 감지 이벤트 ─────────

private const val DEFAULT_ALERT_DESCRIPTION = "평소와 다른 변화가 감지되었어요"

fun EventListResponse.toAlert(): DetectionAlert = DetectionAlert(
    eventId = eventId,
    time = parseServerTime(detectedAt)?.format(TIME_FORMAT).orEmpty(),
    description = summary?.takeIf { it.isNotBlank() } ?: DEFAULT_ALERT_DESCRIPTION,
)

fun EventDetailResponse.toAlert(): DetectionAlert = DetectionAlert(
    eventId = eventId,
    time = parseServerTime(detectedAt)?.format(TIME_FORMAT).orEmpty(),
    description = summary?.takeIf { it.isNotBlank() } ?: DEFAULT_ALERT_DESCRIPTION,
)

/** 06 화면의 "AI가 정리한 상황" 문구. 아직 없으면 null */
fun EventDetailResponse.situationText(): String? {
    val s = situation ?: return null
    if (s.status != "COMPLETED") return null
    val text = listOfNotNull(s.title, s.detail).filter { it.isNotBlank() }.joinToString("\n")
    return text.ifBlank { null }
}

fun EventListResponse.toRecord(): RecordItem = RecordItem(
    id = eventId.toString(),
    dateTime = parseServerTime(detectedAt)?.format(RECORD_FORMAT).orEmpty(),
    title = summary?.takeIf { it.isNotBlank() } ?: "감지 기록",
    result = when (outcome) {
        "EFFECTIVE" -> RecordResult.EFFECTIVE
        "INEFFECTIVE" -> RecordResult.NOT_EFFECTIVE
        "FALSE_ALARM" -> RecordResult.FALSE_ALARM
        else -> RecordResult.RECORD_ONLY
    },
)

// ───────── 대응 후보 ─────────

fun CandidateResponse.toUi(index: Int): ActionCandidate = ActionCandidate(
    id = id?.toString() ?: "c$index",
    title = title.orEmpty(),
    description = description.orEmpty(),
    evidence = sources.mapNotNull { it.title?.takeIf(String::isNotBlank) }.distinct().joinToString(", "),
    condition = applicableWhen?.takeIf { it.isNotBlank() }
        ?: sources.mapNotNull { it.section?.takeIf(String::isNotBlank) }.distinct().joinToString(", "),
)
