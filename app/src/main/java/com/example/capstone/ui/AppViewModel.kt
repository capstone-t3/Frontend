package com.example.capstone.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.capstone.data.LocalStore
import com.example.capstone.data.nowForServer
import com.example.capstone.data.parseServerTime
import com.example.capstone.data.remote.ApiClient
import com.example.capstone.data.remote.CapstoneApi
import com.example.capstone.data.remote.EventConfirmationRequest
import com.example.capstone.data.remote.EventContextUpdateRequest
import com.example.capstone.data.remote.EventCreateRequest
import com.example.capstone.data.remote.FeedbackTextRequest
import com.example.capstone.data.remote.SituationConfirmationRequest
import com.example.capstone.data.situationText
import com.example.capstone.data.toAlert
import com.example.capstone.data.toRecord
import com.example.capstone.data.toRequest
import com.example.capstone.data.toUi
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.DistressAnswer
import com.example.capstone.model.RecordItem
import com.example.capstone.model.SessionStatus
import com.example.capstone.notification.StressAlertNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.time.ZoneId

enum class GuidanceState { IDLE, LOADING, DONE }

/**
 * 화면 간에 공유하는 상태 + 서버 호출.
 * 서버 흐름: 프로필(POST /children) → 세션 시작 → 감지 이벤트 폴링 → 04 확인 → 06 상황 → 07 가이드 → 09 피드백
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val api: CapstoneApi = ApiClient.api
    private val store = LocalStore(app)

    /** 토스트로 보여줄 메시지 */
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    // ── 프로필 ──
    val hasChild: Boolean get() = store.childId != null
    var profile by mutableStateOf<ChildProfile?>(null)
        private set
    /** 서버에서 아이 정보를 못 찾음(서버 DB 초기화 등) → 프로필 등록부터 다시 */
    var needsProfileSetup by mutableStateOf(false)
        private set
    var isBusy by mutableStateOf(false)
        private set

    // ── 기록 ──
    var records by mutableStateOf<List<RecordItem>>(emptyList())
        private set

    // ── 관찰 세션 ──
    var sessionId by mutableStateOf(store.sessionId)
        private set
    var sessionStartedAt by mutableStateOf(store.sessionStartedAt)
        private set
    var sessionStatus by mutableStateOf(SessionStatus())
        private set
    private var sessionJob: Job? = null
    private val seenEventIds = mutableSetOf<Long>()

    /** 앱이 켜져 있는데 알림 권한이 없을 때, 알림 대신 바로 04 로 보내기 위한 값 */
    var incomingAlert by mutableStateOf<DetectionAlert?>(null)
        private set

    // ── 감지 → 대응 흐름 ──
    var currentAlert by mutableStateOf(DetectionAlert())
    var aiSummary by mutableStateOf<String?>(null)
        private set
    var situationTranscript by mutableStateOf("")
    var situationSummary by mutableStateOf<String?>(null)
        private set
    var candidates by mutableStateOf<List<ActionCandidate>>(emptyList())
        private set
    var guidanceState by mutableStateOf(GuidanceState.IDLE)
        private set
    var resultTranscript by mutableStateOf("")
    private var incidentJob: Job? = null

    init {
        store.childId?.let(::loadProfile)
        if (sessionId != null) startSessionPolling()
    }

    // ───────────────────────── 프로필 ─────────────────────────

    private fun loadProfile(childId: Long) = viewModelScope.launch {
        try {
            profile = api.getChild(childId).toUi()
        } catch (e: HttpException) {
            if (e.code() == 404) {
                store.childId = null
                clearSessionLocal()
                needsProfileSetup = true
            } else {
                notify(e)
            }
        } catch (e: Exception) {
            notify(e)
        }
    }

    fun onProfileSetupHandled() {
        needsProfileSetup = false
    }

    fun saveProfile(edited: ChildProfile, onSaved: () -> Unit) = runBusy {
        val childId = store.childId
        if (childId == null) {
            val created = api.createChild(edited.toRequest())
            store.childId = created.id
        } else {
            api.updateChild(childId, edited.toRequest())
        }
        profile = edited
        onSaved()
    }

    // ───────────────────────── 처음 시작 (A1~A5) ─────────────────────────

    val isLoggedIn: Boolean get() = store.guardianEmail != null
    var isWatchPaired by mutableStateOf(store.watchPaired)
        private set
    var hasConsent by mutableStateOf(store.consentAgreed)
        private set
    var baselineStartedAt by mutableStateOf(store.baselineStartedAt)
        private set
    var isBaselineDone by mutableStateOf(store.baselineDone)
        private set

    /** A1. TODO: 회원가입 API 연동 (현재는 기기에만 저장) */
    fun signUp(email: String, password: String, name: String, onDone: () -> Unit) = runBusy {
        check(password.length >= 8) { "비밀번호는 8자 이상이어야 해요." }
        store.guardianEmail = email.trim()
        store.guardianName = name.trim()
        onDone()
    }

    /** A2. TODO: 로그인 API 연동 (현재는 입력값 확인만) */
    fun login(email: String, password: String, onDone: () -> Unit) = runBusy {
        check(email.isNotBlank() && password.isNotBlank()) { "이메일과 비밀번호를 입력해 주세요." }
        store.guardianEmail = email.trim()
        onDone()
    }

    /** A3. 워치에 표시된 6자리 코드 등록. TODO: 서버에 코드 등록 API 연동 */
    fun pairWatch(code: String, onDone: () -> Unit) = runBusy {
        check(code.length == PAIRING_CODE_LENGTH) { "6자리 코드를 모두 입력해 주세요." }
        store.watchPaired = true
        isWatchPaired = true
        onDone()
    }

    /** A4. 동의 → A5 15분 측정 시작. TODO: 동의 내역 서버 저장, 워치에 측정 시작 알리기 */
    fun agreeAndStartBaseline(onDone: () -> Unit) {
        val now = System.currentTimeMillis()
        store.consentAgreed = true
        store.baselineStartedAt = now
        store.baselineDone = false
        hasConsent = true
        baselineStartedAt = now
        isBaselineDone = false
        onDone()
    }

    /** A5. 측정 중단 → 처음부터 다시 측정 (팀 합의 전 임시 동작) */
    fun stopBaseline() {
        store.baselineStartedAt = null
        baselineStartedAt = null
    }

    /** [디버그] 측정 시작 시각을 15분 전으로 당겨서 바로 끝난 상태로 만든다 */
    fun debugSkipBaseline() {
        val startedAt = System.currentTimeMillis() - BASELINE_SKIP_MS
        store.baselineStartedAt = startedAt
        baselineStartedAt = startedAt
    }

    fun completeBaseline() {
        if (isBaselineDone) return
        store.baselineDone = true
        isBaselineDone = true
    }

    // ───────────────────────── 관찰 세션 ─────────────────────────

    fun startSession(onStarted: () -> Unit) = runBusy {
        val childId = store.childId ?: error("아이 프로필을 먼저 등록해 주세요.")
        val res = api.startSession(childId)
        val startedAt = parseServerTime(res.startedAt)
            ?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
            ?: System.currentTimeMillis()
        store.sessionId = res.sessionId
        store.sessionStartedAt = startedAt
        sessionId = res.sessionId
        sessionStartedAt = startedAt
        startSessionPolling()
        onStarted()
    }

    fun endSession(onEnded: () -> Unit) = runBusy {
        val childId = store.childId
        val sid = sessionId
        if (childId != null && sid != null) {
            try {
                api.endSession(childId, sid)
            } catch (e: HttpException) {
                // 이미 끝났거나 없는 세션(4xx)이면 로컬만 정리
                if (e.code() !in 400..499) throw e
            }
        }
        clearSessionLocal()
        onEnded()
    }

    private fun clearSessionLocal() {
        sessionJob?.cancel()
        sessionJob = null
        store.sessionId = null
        store.sessionStartedAt = null
        sessionId = null
        sessionStartedAt = null
        sessionStatus = SessionStatus()
        seenEventIds.clear()
    }

    /** 세션 상태(손목 기기 신호·분석)와 새 감지 이벤트를 주기적으로 확인 */
    private fun startSessionPolling() {
        sessionJob?.cancel()
        sessionJob = viewModelScope.launch {
            val sid = sessionId ?: return@launch
            // 시작 시점에 이미 있던 이벤트는 알리지 않음
            runCatching { api.getSessionEvents(sid) }.getOrNull()?.forEach { seenEventIds += it.eventId }

            while (isActive) {
                try {
                    val status = api.getSession(sid)
                    sessionStatus = status.toUi()
                    if (status.status != null && status.status != "OBSERVING") {
                        clearSessionLocal() // 서버에서 세션이 끝남
                        return@launch
                    }
                    api.getSessionEvents(sid)
                        .filter { it.eventId !in seenEventIds && it.status in NEW_EVENT_STATUSES }
                        .forEach {
                            seenEventIds += it.eventId
                            deliverAlert(it.toAlert())
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: HttpException) {
                    if (e.code() == 404) {
                        clearSessionLocal()
                        return@launch
                    }
                } catch (_: Exception) {
                    // 네트워크 일시 오류 → 다음 주기에 재시도
                }
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun deliverAlert(alert: DetectionAlert) {
        if (!StressAlertNotifier.show(getApplication(), alert)) {
            incomingAlert = alert
        }
    }

    fun onIncomingAlertHandled() {
        incomingAlert = null
    }

    /** [디버그] 서버에 감지 이벤트를 직접 만든다 (손목 기기·분석 서버 없이 흐름 테스트용) */
    fun debugCreateEvent(openDirectly: Boolean, onOpen: (DetectionAlert) -> Unit) = runBusy {
        val sid = sessionId ?: error("관찰 세션이 없어요.")
        val event = api.createEvent(sid, EventCreateRequest(detectedAt = nowForServer()))
        seenEventIds += event.eventId
        val alert = event.toAlert()
        if (openDirectly) onOpen(alert) else deliverAlert(alert)
    }

    // ───────────────────────── 04 확인 요청 ─────────────────────────

    fun openAlert(alert: DetectionAlert) {
        resetIncidentFlow()
        currentAlert = alert
        if (alert.eventId > 0) seenEventIds += alert.eventId
    }

    fun answerAlert(answer: DistressAnswer, onDone: () -> Unit) = runBusy {
        val eventId = requireEventId()
        val confirmation = when (answer) {
            DistressAnswer.LOOKS_DISTRESSED -> "DISTRESS_CONFIRMED"
            DistressAnswer.NOT_DISTRESSED -> "FALSE_ALARM"
        }
        val event = api.confirmEvent(eventId, EventConfirmationRequest(confirmation))
        if (answer == DistressAnswer.NOT_DISTRESSED) {
            resetIncidentFlow()
        } else {
            aiSummary = event.situationText()
            watchSituation(eventId)
        }
        onDone()
    }

    /** 06: AI 상황 정리가 끝날 때까지 이벤트를 다시 조회 */
    private fun watchSituation(eventId: Long) {
        incidentJob?.cancel()
        incidentJob = viewModelScope.launch {
            repeat(SITUATION_POLL_COUNT) {
                if (aiSummary != null) return@launch
                delay(POLL_SHORT_MS)
                val event = runCatching { api.getEvent(eventId) }.getOrNull() ?: return@repeat
                aiSummary = event.situationText()
                if (event.situation?.status == "FAILED") return@launch
            }
        }
    }

    // ───────────────────────── 06 → 07/08 ─────────────────────────

    /**
     * 보호자 입력(선택)을 보내고, AI 상황 정리를 확인 처리한 뒤 대응 가이드가 나올 때까지 기다린다.
     * @param includeContext false 면 "건너뛰기"
     */
    fun requestCandidates(includeContext: Boolean) {
        val eventId = currentAlert.eventId.takeIf { it > 0 } ?: run {
            send("감지 이벤트 정보가 없어요.")
            return
        }
        incidentJob?.cancel()
        candidates = emptyList()
        guidanceState = GuidanceState.LOADING
        incidentJob = viewModelScope.launch {
            try {
                val context = situationTranscript.trim()
                var event = if (includeContext && context.isNotEmpty()) {
                    api.updateContext(eventId, EventContextUpdateRequest(context))
                } else {
                    api.getEvent(eventId)
                }

                // 보호자 입력으로 상황을 다시 정리 중이면 끝날 때까지 대기
                repeat(SITUATION_POLL_COUNT) {
                    if (event.situation?.status != "PROCESSING") return@repeat
                    delay(POLL_SHORT_MS)
                    event = api.getEvent(eventId)
                }

                // 06 화면에서 AI 정리 내용을 보고 다음으로 넘어감 = 상황이 맞다고 확인
                val situation = event.situation
                if (situation?.id != null && situation.status == "COMPLETED" && situation.confirmation == "PENDING") {
                    event = api.confirmSituation(eventId, SituationConfirmationRequest(situation.id, matches = true))
                }
                situationSummary = event.situationText() ?: context.ifEmpty { null }

                // 가이드 생성 대기
                repeat(GUIDANCE_POLL_COUNT) {
                    val guidance = try {
                        api.getGuidance(eventId)
                    } catch (e: HttpException) {
                        if (e.code() == 404) null else throw e
                    }
                    when (guidance?.status) {
                        "READY" -> {
                            candidates = guidance.candidates.mapIndexed { i, c -> c.toUi(i) }
                            guidanceState = GuidanceState.DONE
                            return@launch
                        }
                        "WITHHELD" -> {
                            candidates = emptyList()
                            guidanceState = GuidanceState.DONE
                            return@launch
                        }
                    }
                    delay(POLL_SHORT_MS)
                }
                send("대응 후보를 받아오지 못했어요. 잠시 후 다시 시도해 주세요.")
                guidanceState = GuidanceState.DONE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(e)
                guidanceState = GuidanceState.DONE
            }
        }
    }

    // ───────────────────────── 09 대응 결과 ─────────────────────────

    fun submitResult(onSaved: () -> Unit) = runBusy {
        val eventId = requireEventId()
        api.submitFeedback(eventId, FeedbackTextRequest(resultTranscript.trim()))
        resetIncidentFlow()
        onSaved()
        loadRecords()
    }

    fun resetIncidentFlow() {
        incidentJob?.cancel()
        incidentJob = null
        currentAlert = DetectionAlert()
        aiSummary = null
        situationTranscript = ""
        situationSummary = null
        candidates = emptyList()
        guidanceState = GuidanceState.IDLE
        resultTranscript = ""
    }

    // ───────────────────────── 10 기록 ─────────────────────────

    fun loadRecords() {
        val childId = store.childId ?: return
        viewModelScope.launch {
            try {
                records = api.getChildEvents(childId)
                    .sortedByDescending { it.detectedAt.orEmpty() }
                    .map { it.toRecord() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(e)
            }
        }
    }

    // ───────────────────────── 공통 ─────────────────────────

    private fun requireEventId(): Long =
        currentAlert.eventId.takeIf { it > 0 } ?: error("감지 이벤트 정보가 없어요.")

    /** 버튼 연타 방지 + 오류 토스트 */
    private fun runBusy(block: suspend () -> Unit) {
        if (isBusy) return
        isBusy = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(e)
            } finally {
                isBusy = false
            }
        }
    }

    private fun notify(e: Throwable) = send(
        when (e) {
            is HttpException -> "서버 오류가 발생했어요. (${e.code()})"
            is IOException -> "서버에 연결할 수 없어요. 네트워크를 확인해 주세요."
            is IllegalStateException -> e.message ?: "문제가 발생했어요."
            else -> "문제가 발생했어요."
        }
    )

    private fun send(message: String) {
        _messages.trySend(message)
    }

    private companion object {
        const val POLL_INTERVAL_MS = 5_000L
        const val POLL_SHORT_MS = 2_000L
        const val SITUATION_POLL_COUNT = 20 // 약 40초
        const val GUIDANCE_POLL_COUNT = 45 // 약 90초
        const val PAIRING_CODE_LENGTH = 6
        const val BASELINE_SKIP_MS = 15 * 60 * 1000L
        /** 보호자 확인이 아직 필요한 이벤트 상태 */
        val NEW_EVENT_STATUSES = setOf("DETECTED", "ANALYZING", "AWAITING_CONFIRMATION")
    }
}
