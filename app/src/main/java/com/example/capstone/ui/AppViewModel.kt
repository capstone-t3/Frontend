package com.example.capstone.ui

import android.app.Application
import android.util.Log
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
import com.example.capstone.data.remote.GuidanceResponse
import com.example.capstone.data.remote.SituationConfirmationRequest
import com.example.capstone.data.situationText
import com.example.capstone.data.toAlert
import com.example.capstone.data.toRecord
import com.example.capstone.data.toRequest
import com.example.capstone.data.toUi
import com.example.capstone.debug.ReplayPlayer
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.DistressAnswer
import com.example.capstone.model.RecordItem
import com.example.capstone.model.SessionStatus
import com.example.capstone.model.SignalPoint
import com.example.capstone.model.SignalTrend
import com.example.capstone.notification.StressAlertNotifier
import com.example.capstone.recording.ObservationRecordingService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlin.math.sqrt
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
    /** 스트레스 알림이 가서 이번 세션의 녹음이 끝났는지 */
    var recordingStopped by mutableStateOf(store.recordingStopped)
        private set
    var sessionStatus by mutableStateOf(SessionStatus())
        private set
    private var sessionJob: Job? = null
    private val seenEventIds = mutableSetOf<Long>()

    /** [데모] 기록 재생(replay_S2.json → AI 서버 /predict) 진행 상황 */
    var replayProgress by mutableStateOf<ReplayPlayer.Progress?>(null)
        private set
    private var replayJob: Job? = null

    /** 이번 관찰 세션에서 받은 윈도우들 (생체신호 + AI 판단). 알림 때 잘라서 [signalTrends] 로 넘긴다 */
    private val signalHistory = mutableListOf<SignalPoint>()

    /** 감지 이벤트 ID → 감지 전후 생체신호 변화 (04 그래프). 앱 메모리에만 있음 */
    var signalTrends by mutableStateOf<Map<Long, SignalTrend>>(emptyMap())
        private set

    /** 새 감지 → 앱 화면에서 바로 04 로 보내기 위한 값 (알림과 별개) */
    var incomingAlert by mutableStateOf<DetectionAlert?>(null)
        private set

    // ── 감지 → 대응 흐름 ──
    var currentAlert by mutableStateOf(DetectionAlert())
    var aiSummary by mutableStateOf<String?>(null)
        private set
    /** 06: 녹음 음성 인식·상황 정리가 아직 진행 중 */
    var isSummaryLoading by mutableStateOf(false)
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
    /** 가이드 생성을 이미 요청한 이벤트 (다시 요청하면 regenerate) */
    private var guidanceRequestedFor: Long? = null

    init {
        store.childId?.let(::loadProfile)
        if (sessionId != null) {
            startSessionPolling()
            ensureRecording()
        }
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

    // ───────────────────────── 처음 시작 (A1~A4) ─────────────────────────

    val isLoggedIn: Boolean get() = store.guardianEmail != null
    var isWatchPaired by mutableStateOf(store.watchPaired)
        private set
    var hasConsent by mutableStateOf(store.consentAgreed)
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

    /** A4. 이용 동의 → 02 홈. TODO: 동의 내역 서버 저장 */
    fun agreeConsent(onDone: () -> Unit) {
        store.consentAgreed = true
        hasConsent = true
        onDone()
    }

    /**
     * [디버그] 기기에 저장된 진행 상태를 모두 지우고 A1 회원가입부터 다시 시작.
     * 서버 데이터(아이 프로필·기록)는 지우지 않는다.
     */
    fun debugResetAll() {
        resetIncidentFlow()
        clearSessionLocal()
        store.clear()
        profile = null
        records = emptyList()
        incomingAlert = null
        needsProfileSetup = false
        isWatchPaired = false
        hasConsent = false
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
        updateRecordingStopped(false)
        startSessionPolling()
        ensureRecording()
        if (ReplayPlayer.ENABLED) startReplay()
        onStarted()
    }

    /**
     * [데모] 손목 기기 대신 기록된 윈도우를 AI 서버로 재생.
     * alert=true 가 처음 나오면 백엔드에 감지 이벤트를 만들고 → 녹음 끊어 보내고 → 보호자 알림 (04~09 흐름).
     * 세션 종료(clearSessionLocal)에서 취소된다.
     */
    private fun startReplay() {
        replayJob?.cancel()
        replayProgress = null
        signalHistory.clear()
        replayJob = viewModelScope.launch {
            try {
                ReplayPlayer.run(
                    context = getApplication(),
                    onProgress = {
                        replayProgress = it
                        signalHistory += SignalPoint(it.hrMean, it.edaMean, it.accMean, it.accStd, it.probStress, it.status, it.alert)
                    },
                    onAlert = { onAiAlert() },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Replay", "재생 실패", e)
                replayProgress = (replayProgress ?: ReplayPlayer.Progress(0, 0, "", null, false, false))
                    .copy(error = "${e.javaClass.simpleName}: ${e.message}")
                send("AI 서버 재생 실패: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** AI 서버가 alert=true → 백엔드 감지 이벤트 생성 → 감지 처리(녹음 전송·알림·관찰 종료) */
    private suspend fun onAiAlert() {
        val sid = sessionId ?: return
        val event = try {
            api.createEvent(sid, EventCreateRequest(detectedAt = nowForServer()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Replay", "감지 이벤트 생성 실패", e)
            notify(e)
            return
        }
        signalTrends = signalTrends + (event.eventId to buildSignalTrend())
        handleDetection(event.eventId, event.detectedAt, event.toAlert())
    }

    /** 알림 직전 [TREND_MINUTES]분 + 알림 시점. 평소 범위는 이번 세션의 normal 윈도우 전체로 계산 */
    private fun buildSignalTrend(): SignalTrend {
        val normal = signalHistory.filter { it.status == "normal" }
        fun range(values: List<Double>): ClosedFloatingPointRange<Double>? {
            if (values.size < 3) return null
            val mean = values.average()
            val sd = sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
            return (mean - sd)..(mean + sd)
        }
        return SignalTrend(
            points = signalHistory.takeLast(TREND_MINUTES + 1),
            hrNormal = range(normal.mapNotNull { it.hrMean }),
            edaNormal = range(normal.mapNotNull { it.edaMean }),
            accStdNormal = range(normal.mapNotNull { it.accStd }),
        )
    }

    /**
     * 스트레스 감지 시 공통 처리:
     * 감지 직전 녹음을 잘라 서버로 보내고 → 보호자 알림(+04 화면) → 관찰 세션 종료.
     * 녹음 업로드는 서비스가 세션 종료와 관계없이 끝까지 진행한다.
     */
    private suspend fun handleDetection(
        eventId: Long,
        detectedAt: String?,
        alert: DetectionAlert,
        openDirectly: ((DetectionAlert) -> Unit)? = null,
    ) {
        seenEventIds += eventId // 폴링에서 같은 이벤트로 또 알리지 않게
        captureAudio(eventId, detectedAt)
        if (openDirectly != null) openDirectly(alert) else deliverAlert(alert)
        endSessionAfterDetection()
    }

    /** 감지 후 관찰 종료: 서버 세션 종료(실패해도 로컬은 정리) → 타이머·폴링·재생·녹음 정리 */
    private suspend fun endSessionAfterDetection() {
        val sid = sessionId ?: return
        val childId = store.childId
        if (childId != null) {
            try {
                api.endSession(childId, sid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Session", "감지 후 세션 종료 실패 (로컬만 정리)", e)
            }
        }
        // 이 함수를 부른 폴링/재생 코루틴도 여기서 취소된다
        clearSessionLocal()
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

    /**
     * 관찰 세션 중이면 녹음 서비스를 켠다 (마이크 권한이 없으면 아무것도 안 함).
     * 스트레스 알림이 가서 녹음이 끝난 세션이면 다시 켜지 않는다.
     */
    fun ensureRecording() {
        val sid = sessionId ?: return
        if (recordingStopped) return
        ObservationRecordingService.start(getApplication(), sid, sessionStartedAt ?: 0L)
    }

    private fun updateRecordingStopped(value: Boolean) {
        recordingStopped = value
        store.recordingStopped = value
    }

    /**
     * 감지 이벤트 직전 녹음을 서버로 보내고 녹음을 끝낸다 (알림이 가면 녹음 종료).
     * 이미 녹음이 끝난 세션이면 보낼 새 녹음이 없으므로 아무것도 안 함.
     */
    private fun captureAudio(eventId: Long, detectedAt: String?) {
        if (recordingStopped) return
        val millis = parseServerTime(detectedAt)
            ?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
            ?: System.currentTimeMillis()
        ObservationRecordingService.captureEvent(getApplication(), eventId, millis)
        updateRecordingStopped(true)
    }

    private fun clearSessionLocal() {
        ObservationRecordingService.stop(getApplication())
        sessionJob?.cancel()
        sessionJob = null
        replayJob?.cancel()
        replayJob = null
        replayProgress = null
        store.sessionId = null
        store.sessionStartedAt = null
        sessionId = null
        sessionStartedAt = null
        updateRecordingStopped(false)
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
                    val newEvents = api.getSessionEvents(sid)
                        .filter { it.eventId !in seenEventIds && it.status in NEW_EVENT_STATUSES }
                    newEvents.forEach { seenEventIds += it.eventId }
                    // 새 감지 → 녹음 전송·알림·관찰 종료 (이 폴링도 같이 끝남)
                    newEvents.firstOrNull()?.let {
                        handleDetection(it.eventId, it.detectedAt, it.toAlert())
                        return@launch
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

    /**
     * 알림을 띄우고(앱이 백그라운드여도 보이게), 앱 화면으로도 바로 04 확인 요청을 연다.
     * 앱이 백그라운드면 다시 열었을 때 04 로 이동한다.
     */
    private fun deliverAlert(alert: DetectionAlert) {
        StressAlertNotifier.show(getApplication(), alert)
        incomingAlert = alert
    }

    fun onIncomingAlertHandled() {
        incomingAlert = null
    }

    /** [디버그] 서버에 감지 이벤트를 직접 만든다 (손목 기기·분석 서버 없이 흐름 테스트용) */
    fun debugCreateEvent(openDirectly: Boolean, onOpen: (DetectionAlert) -> Unit) = runBusy {
        val sid = sessionId ?: error("관찰 세션이 없어요.")
        val event = api.createEvent(sid, EventCreateRequest(detectedAt = nowForServer()))
        handleDetection(event.eventId, event.detectedAt, event.toAlert(), onOpen.takeIf { openDirectly })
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

    /**
     * 06: AI 상황 정리가 끝날 때까지 이벤트를 다시 조회.
     * 5분 녹음은 음성 인식(STT)만 1분 넘게 걸리므로 최대 [SUMMARY_POLL_COUNT]번(약 3분)까지 기다린다.
     */
    private fun watchSituation(eventId: Long) {
        incidentJob?.cancel()
        incidentJob = viewModelScope.launch {
            isSummaryLoading = aiSummary == null
            try {
                repeat(SUMMARY_POLL_COUNT) {
                    if (aiSummary != null) return@launch
                    delay(POLL_SHORT_MS)
                    val event = runCatching { api.getEvent(eventId) }.getOrNull() ?: return@repeat
                    aiSummary = event.situationText()
                    val audioPending = event.incidentAudio?.status in AUDIO_PENDING_STATUSES
                    val situationPending = event.situation?.status in SITUATION_PENDING_STATUSES
                    // 녹음도 없고 정리 중인 것도 없으면 더 기다릴 필요 없음
                    if (aiSummary == null && !audioPending && !situationPending) return@launch
                }
            } finally {
                isSummaryLoading = false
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
                    if (event.situation?.status !in SITUATION_PENDING_STATUSES) return@repeat
                    delay(POLL_SHORT_MS)
                    event = api.getEvent(eventId)
                }

                situationSummary = event.situationText() ?: context.ifEmpty { null }

                // AI 상황 정리 실패 → 기다리지 않고 바로 안내
                if (event.aiProcessing?.status == "FAILED") {
                    send("AI가 상황을 정리하지 못했어요. (${event.aiProcessing?.failureCode ?: "알 수 없는 오류"})")
                    guidanceState = GuidanceState.DONE
                    return@launch
                }

                // 정보가 부족하다고 판단됨 → 서버가 확인·가이드 생성을 받지 않음(409) → 08 "정보 더 넣기" 화면
                val situation = event.situation
                if (situation?.insufficientInformation == true) {
                    guidanceState = GuidanceState.DONE
                    return@launch
                }

                // 06 화면에서 AI 정리 내용을 보고 다음으로 넘어감 = 상황이 맞다고 확인
                if (situation?.id != null && situation.status == "COMPLETED" && situation.confirmation == "PENDING") {
                    event = try {
                        api.confirmSituation(eventId, SituationConfirmationRequest(situation.id, matches = true))
                    } catch (e: HttpException) {
                        if (e.code() != 409) throw e
                        guidanceState = GuidanceState.DONE // 확인할 수 없는 상태 → 08
                        return@launch
                    }
                }

                // 가이드 생성 요청 (같은 이벤트에서 정보를 더 넣고 다시 오면 새로 생성)
                val regenerate = guidanceRequestedFor == eventId
                val requested = try {
                    api.generateGuidance(eventId, regenerate)
                } catch (e: HttpException) {
                    if (e.code() in 400..499) null else throw e // 이미 생성 중 등 → 조회로 확인
                } catch (e: java.net.SocketTimeoutException) {
                    null // 생성이 60초를 넘겨도 서버는 계속 만들고 있음 → 조회로 확인
                }
                guidanceRequestedFor = eventId
                if (applyGuidance(requested)) return@launch

                // 가이드 생성 대기
                repeat(GUIDANCE_POLL_COUNT) {
                    delay(POLL_SHORT_MS)
                    val guidance = try {
                        api.getGuidance(eventId)
                    } catch (e: HttpException) {
                        if (e.code() == 404) null else throw e
                    }
                    if (applyGuidance(guidance)) return@launch

                    val generation = runCatching { api.getGuidanceGeneration(eventId) }.getOrNull()
                    if (generation?.status == "FAILED") {
                        send("대응 후보를 만들지 못했어요. 다시 시도해 주세요.")
                        guidanceState = GuidanceState.DONE
                        return@launch
                    }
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

    /** 가이드가 확정(READY/WITHHELD)됐으면 화면 상태에 반영하고 true */
    private fun applyGuidance(guidance: GuidanceResponse?): Boolean {
        when (guidance?.status) {
            "READY" -> {
                candidates = guidance.candidates.mapIndexed { i, c -> c.toUi(i) }
                guidance.summary?.takeIf { it.isNotBlank() }?.let { situationSummary = it }
            }
            "WITHHELD" -> candidates = emptyList()
            else -> return false
        }
        guidanceState = GuidanceState.DONE
        return true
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
        guidanceRequestedFor = null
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
        /** 보호자 확인이 아직 필요한 이벤트 상태 */
        val NEW_EVENT_STATUSES = setOf("DETECTED", "ANALYZING", "AWAITING_CONFIRMATION")
        /** AI 상황 정리가 아직 진행 중인 상태 */
        val SITUATION_PENDING_STATUSES = setOf("QUEUED", "PROCESSING")
        /** 녹음 처리(음성 인식 → 상황 정리)가 아직 안 끝난 상태 */
        val AUDIO_PENDING_STATUSES = setOf("WAITING_CONFIRMATION", "QUEUED", "PROCESSING")
        const val SUMMARY_POLL_COUNT = 90 // 약 3분
    }
}

/** 04 그래프에 보여줄 알림 직전 구간 (분 = 윈도우 수) */
private const val TREND_MINUTES = 15
