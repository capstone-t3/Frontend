package com.example.capstone.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/*
 * 서버(Swagger: http://15.164.149.159:8080/swagger-ui/index.html) 요청/응답 DTO.
 * 날짜(date-time)는 ISO-8601 문자열 그대로 받고, 화면에 넣을 때 변환한다.
 * 응답 필드는 서버가 빠뜨려도 깨지지 않도록 모두 nullable/기본값.
 */

// ───────── 아이 프로필 ─────────

@Serializable
data class SupportMethodDto(
    val method: String,
    val applicableSituation: String? = null,
    val expertRecommended: Boolean? = null,
)

@Serializable
data class AvoidMethodDto(
    val method: String,
    val reason: String? = null,
)

/** POST /children, PATCH /children/{childId} 공용 (communicationMethods 는 1개 이상 필수) */
@Serializable
data class ChildRequest(
    val nickname: String,
    val age: Int? = null,
    val discomfortSignals: List<String> = emptyList(),
    val communicationMethods: List<String>,
    val speechLevel: String? = null,
    val activities: List<String> = emptyList(),
    val stimuli: List<String> = emptyList(),
    val supportMethods: List<SupportMethodDto> = emptyList(),
    val avoidMethods: List<AvoidMethodDto> = emptyList(),
    /** 행동 유형 (복수 선택). ATTENTION / TASK_AVOIDANCE / SENSORY_SEEKING / ACCESS_TO_ITEM_OR_ACTIVITY */
    val behaviorTypes: List<String> = emptyList(),
)

@Serializable
data class ChildCreateResponse(
    val id: Long,
    val nickname: String? = null,
    val age: Int? = null,
    val discomfortSignals: List<String> = emptyList(),
)

@Serializable
data class ChildProfileResponse(
    val id: Long,
    val nickname: String? = null,
    val age: Int? = null,
    val communicationMethods: List<String> = emptyList(),
    val speechLevel: String? = null,
    val activities: List<String> = emptyList(),
    val stimuli: List<String> = emptyList(),
    val supportMethods: List<SupportMethodDto> = emptyList(),
    val avoidMethods: List<AvoidMethodDto> = emptyList(),
    val discomfortSignals: List<String> = emptyList(),
    val behaviorTypes: List<String> = emptyList(),
)

// ───────── 관찰 세션 ─────────

/** OBSERVING / COMPLETED / CANCELLED */
@Serializable
data class SessionResponse(
    val sessionId: Long,
    val childId: Long? = null,
    val startedAt: String? = null,
    val endedAt: String? = null,
    val status: String? = null,
)

@Serializable
data class SessionStatusResponse(
    val sessionId: Long,
    val childId: Long? = null,
    val startedAt: String? = null,
    val endedAt: String? = null,
    val status: String? = null,
    val signalReception: SignalReceptionResponse? = null,
    val analysis: AnalysisStatusResponse? = null,
)

/** status: UNKNOWN / RECEIVING / STALE */
@Serializable
data class SignalReceptionResponse(
    val status: String? = null,
    val lastReceivedAt: String? = null,
    val sourceSessionId: String? = null,
    val subjectId: String? = null,
    val timeoutSeconds: Long? = null,
)

@Serializable
data class AnalysisStatusResponse(
    val status: String? = null,
    val lastActualResultAt: String? = null,
    val lastDummyResult: DummyResultResponse? = null,
)

@Serializable
data class DummyResultResponse(
    val resultId: String? = null,
    val receivedAt: String? = null,
    val state: String? = null,
    val isDummy: Boolean? = null,
)

// ───────── 감지 이벤트 ─────────

@Serializable
data class EventCreateRequest(val detectedAt: String)

/** 서버가 감지 결과를 받으면 만드는 "감지 직전 녹음 확보" 요청 */
@Serializable
data class CaptureRequestResponse(
    val requestId: Long,
    val resultId: String? = null,
    val sessionId: Long,
    val eventId: Long,
    val detectedAt: String? = null,
    /** MODEL / SIMULATION */
    val origin: String? = null,
    val modelName: String? = null,
    /** PENDING / CAPTURED / CAPTURED_PARTIAL / FAILED */
    val captureStatus: String? = null,
    val failureCode: String? = null,
)

/** status: CAPTURED / CAPTURED_PARTIAL / FAILED (FAILED 면 failureCode 필수) */
@Serializable
data class CaptureAck(val status: String, val failureCode: String? = null)

/**
 * status: DETECTED, ANALYZING, AWAITING_CONFIRMATION, CONTEXT_CONFIRMED,
 *         GENERATING_GUIDANCE, GUIDANCE_READY, GUIDANCE_WITHHELD, CLOSED
 * outcome: EFFECTIVE, INEFFECTIVE, UNKNOWN, FALSE_ALARM
 */
@Serializable
data class EventListResponse(
    val eventId: Long,
    val detectedAt: String? = null,
    val status: String? = null,
    val summary: String? = null,
    val outcome: String? = null,
)

@Serializable
data class EventDetailResponse(
    val eventId: Long,
    val sessionId: Long? = null,
    val childId: Long? = null,
    val detectedAt: String? = null,
    val status: String? = null,
    val summary: String? = null,
    val actualResponse: String? = null,
    val outcome: String? = null,
    val guardianContext: String? = null,
    /** DISTRESS_CONFIRMED / FALSE_ALARM / UNCERTAIN */
    val initialConfirmation: String? = null,
    val initiallyConfirmedAt: String? = null,
    val incidentAudio: AiRecordResponse? = null,
    val situation: AiRecordResponse? = null,
    val aiProcessing: AiRecordResponse? = null,
    val guidance: GuidanceResponse? = null,
)

/**
 * status: WAITING_CONFIRMATION / QUEUED / SKIPPED / PROCESSING / COMPLETED / FAILED
 * confirmation: PENDING / MATCHED / NOT_MATCHED
 */
@Serializable
data class AiRecordResponse(
    val id: Long? = null,
    val inputKind: String? = null,
    val status: String? = null,
    val stage: String? = null,
    val failureCode: String? = null,
    val clipStartOffsetMs: Long? = null,
    val sourceText: String? = null,
    val transcript: String? = null,
    val transcription: JsonElement? = null,
    val title: String? = null,
    val detail: String? = null,
    val aiResult: JsonElement? = null,
    /** 보호자용 상황 정리 {title, observed(핵심 내용), uncertainty(아직 모르는 점), confirmationQuestion(확인 질문)} */
    val guardianSummary: JsonElement? = null,
    /** 다시 들어볼 녹음 구간 {status, highlight:{startOffsetMs, endOffsetMs, reasons[]}} (세션 기준 ms) */
    val audioHighlight: JsonElement? = null,
    val insufficientInformation: Boolean? = null,
    val insufficiencyReason: String? = null,
    val confirmation: String? = null,
    val confirmedAt: String? = null,
    val current: Boolean? = null,
    val environmentalAudio: JsonElement? = null,
    val situationInput: JsonElement? = null,
    val recordingStartedAt: String? = null,
    val recordingEndedAt: String? = null,
    val uploadedAt: String? = null,
    val processingStartedAt: String? = null,
    val declaredWindowComplete: Boolean? = null,
)

/** DISTRESS_CONFIRMED / FALSE_ALARM / UNCERTAIN */
@Serializable
data class EventConfirmationRequest(val confirmation: String)

@Serializable
data class SituationConfirmationRequest(val situationId: Long, val matches: Boolean)

@Serializable
data class EventContextUpdateRequest(val guardianContext: String)

/** POST /events/{eventId}/audio/recordings 의 metadata 파트 */
@Serializable
data class IncidentRecordingRequest(
    val sessionId: Long,
    val recordingStartedAt: String,
    val recordingEndedAt: String,
)

// ───────── 대응 가이드 ─────────

/** status: PENDING / READY / WITHHELD */
@Serializable
data class GuidanceResponse(
    val eventId: Long? = null,
    val status: String? = null,
    val candidates: List<CandidateResponse> = emptyList(),
    val withheldReason: String? = null,
    val summary: String? = null,
    /** 보호자에게 더 물어볼 질문 */
    val questions: List<String> = emptyList(),
    val generatedAt: String? = null,
    /** 맞춤 후보가 없어도(PENDING·WITHHELD) 보호자에게 바로 보여줄 기본 대응 */
    val basicSupport: BasicSupportResponse? = null,
)

@Serializable
data class BasicSupportResponse(
    val title: String? = null,
    val actions: List<String> = emptyList(),
    val confirmationQuestion: String? = null,
)

/** GET /events/{eventId}/guidance/generation. status: PROCESSING / COMPLETED / FAILED */
@Serializable
data class GenerationResponse(
    val id: Long? = null,
    val status: String? = null,
    val failureCode: String? = null,
    val createdAt: String? = null,
    val completedAt: String? = null,
)

@Serializable
data class CandidateResponse(
    val id: Long? = null,
    val title: String? = null,
    val description: String? = null,
    val sources: List<SourceResponse> = emptyList(),
    /** 적용 조건 */
    val applicableWhen: String? = null,
    /** 있으면 영상 버튼 표시 (label 을 버튼에, url 은 유튜브) */
    val videoLink: VideoLinkResponse? = null,
)

@Serializable
data class VideoLinkResponse(
    val label: String? = null,
    val url: String? = null,
)

/** PUT /events/{eventId}/guidance/candidates/{candidateId}/rating. outcome: HELPED / DID_NOT_HELP */
@Serializable
data class CandidateRatingRequest(val outcome: String)

@Serializable
data class SourceResponse(
    val title: String? = null,
    val url: String? = null,
    val section: String? = null,
    val sourceType: String? = null,
    val referenceId: String? = null,
    val quote: String? = null,
    val pdfPages: JsonElement? = null,
    val translationStatus: String? = null,
)

// ───────── 대응 결과(피드백) ─────────

@Serializable
data class FeedbackTextRequest(val text: String)

/** inputType: TEXT / AUDIO */
@Serializable
data class FeedbackResponse(
    val feedbackId: Long? = null,
    val eventId: Long? = null,
    val inputType: String? = null,
    val transcript: String? = null,
    val actualResponse: String? = null,
    val outcome: String? = null,
    val responseEvidence: String? = null,
    val outcomeEvidence: String? = null,
    val createdAt: String? = null,
)
