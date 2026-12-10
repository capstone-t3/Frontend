package com.example.capstone.data

import com.example.capstone.data.remote.AiRecordResponse
import com.example.capstone.data.remote.AvoidMethodDto
import com.example.capstone.data.remote.BasicSupportResponse
import com.example.capstone.data.remote.CandidateResponse
import com.example.capstone.data.remote.ChildProfileResponse
import com.example.capstone.data.remote.ChildRequest
import com.example.capstone.data.remote.EventDetailResponse
import com.example.capstone.data.remote.EventListResponse
import com.example.capstone.data.remote.SessionStatusResponse
import com.example.capstone.data.remote.SupportMethodDto
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.AudioHighlight
import com.example.capstone.model.BasicSupport
import com.example.capstone.model.AvoidMethod
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.SupportMethod
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.ProfileOptions
import com.example.capstone.model.RecordItem
import com.example.capstone.model.RecordResult
import com.example.capstone.model.SessionStatus
import com.example.capstone.model.StatusValue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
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

/** 서버 date-time 문자열 → epoch ms */
internal fun serverTimeMillis(value: String?): Long? =
    parseServerTime(value)?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()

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
        behaviorTypes = behaviorTypes.mapNotNull { ProfileOptions.behaviorTypeCodes[it] },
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
        behaviorTypes = behaviorTypes.mapNotNull { code ->
            ProfileOptions.behaviorTypeCodes.entries.firstOrNull { it.value == code }?.key
        }.toSet(),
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
    // 서버가 보호자용 정리(핵심 내용 · 아직 모르는 점 · 확인 질문)를 주면 그걸 구역별로 보여줌
    (s.guardianSummary as? JsonObject)?.let { g ->
        val observed = g.string("observed") ?: s.detail?.takeIf { it.isNotBlank() }
        val sections = listOfNotNull(
            observed?.let { "■ 핵심 내용\n$it" },
            g.string("uncertainty")?.let { "■ 아직 모르는 점\n$it" },
            g.string("confirmationQuestion")?.let { "■ 확인이 필요한 질문\n$it" },
        )
        if (sections.isNotEmpty()) return sections.joinToString("\n\n")
    }
    val text = listOfNotNull(s.title, s.detail).filter { it.isNotBlank() }.joinToString("\n")
    return text.ifBlank { null }
}

/** 상황 정리가 보호자에게 되묻는 질문 (guardianSummary.confirmationQuestion). 없으면 null */
fun AiRecordResponse.guardianQuestion(): String? =
    (guardianSummary as? JsonObject)?.string("confirmationQuestion")

/**
 * 다시 들어볼 녹음 구간. 서버 시간(세션 기준)을 녹음 파일 기준으로 바꾼다.
 * 서버가 아직 안 만들었거나 형식이 다르면 null.
 */
fun EventDetailResponse.audioHighlight(): AudioHighlight? {
    val records = listOfNotNull(incidentAudio, situation, aiProcessing)
    val record = records.firstOrNull { it.audioHighlight is JsonObject } ?: return null
    return record.audioHighlight(records.firstNotNullOfOrNull { it.clipStartOffsetMs })
}

/**
 * 녹음 레코드 하나의 하이라이트 (POST /events/{id}/audio/highlight/refresh 응답 등).
 * @param fallbackClipStart 이 레코드에 clipStartOffsetMs 가 없을 때 쓸 녹음 시작 시각
 */
fun AiRecordResponse.audioHighlight(fallbackClipStart: Long? = null): AudioHighlight? {
    val root = audioHighlight as? JsonObject ?: return null
    // {status, highlight:{...}} 또는 highlight 객체만 오는 경우 모두 처리
    val hl = root["highlight"] as? JsonObject ?: root
    val start = hl.long("startOffsetMs") ?: return null
    val end = hl.long("endOffsetMs") ?: return null
    val clipStart = clipStartOffsetMs ?: fallbackClipStart ?: 0L
    val from = (start - clipStart).coerceAtLeast(0)
    val to = end - clipStart
    if (to <= from) return null
    val reasons = (hl["reasons"] as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonObject)?.string("label") }
        .distinct()
    return AudioHighlight(
        startMs = from,
        endMs = to,
        reasons = reasons,
        isFallback = root.string("status") == "FALLBACK_BEFORE_DETECTION",
    )
}

private fun JsonObject.long(key: String): Long? = runCatching { this[key]?.jsonPrimitive?.longOrNull }.getOrNull()
private fun JsonObject.string(key: String): String? =
    runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()?.takeIf { it.isNotBlank() }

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
    serverId = id,
    videoLabel = videoLink?.label?.takeIf { it.isNotBlank() },
    videoUrl = videoLink?.url?.takeIf { it.isNotBlank() },
)

/** 제목이나 행동이 없으면 보여줄 게 없으니 null */
fun BasicSupportResponse.toUi(): BasicSupport? {
    val actions = actions.filter { it.isNotBlank() }
    if (title.isNullOrBlank() && actions.isEmpty()) return null
    return BasicSupport(
        title = title?.takeIf { it.isNotBlank() } ?: "지금 할 수 있는 기본 대응",
        actions = actions,
        confirmationQuestion = confirmationQuestion?.takeIf { it.isNotBlank() },
    )
}
