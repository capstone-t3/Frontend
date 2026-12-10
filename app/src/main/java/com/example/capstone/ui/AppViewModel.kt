package com.example.capstone.ui

import com.example.capstone.watch.WatchSensorWindows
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
import com.example.capstone.data.remote.CandidateRatingRequest
import com.example.capstone.data.remote.EventCreateRequest
import com.example.capstone.data.remote.FeedbackTextRequest
import com.example.capstone.data.remote.GuidanceResponse
import com.example.capstone.data.remote.SituationConfirmationRequest
import com.example.capstone.data.audioHighlight
import com.example.capstone.data.remote.EventDetailResponse
import com.example.capstone.data.guardianQuestion
import com.example.capstone.data.situationText
import com.example.capstone.data.toAlert
import com.example.capstone.data.toRecord
import com.example.capstone.data.toRequest
import com.example.capstone.data.toUi
import com.example.capstone.debug.PhoneMicTest
import com.example.capstone.debug.DemoRecording
import com.example.capstone.debug.ReplayPlayer
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.AudioHighlight
import com.example.capstone.model.BasicSupport
import com.example.capstone.model.CandidateRating
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.DistressAnswer
import com.example.capstone.model.RecordItem
import com.example.capstone.model.SessionStatus
import com.example.capstone.model.SignalPoint
import com.example.capstone.model.SignalTrend
import com.example.capstone.notification.StressAlertNotifier
import com.example.capstone.recording.ObservationRecordingService
import com.example.capstone.recording.RecordingFiles
import com.example.capstone.watch.CaptureDispatcher
import com.example.capstone.watch.WatchLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlin.math.sqrt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.time.ZoneId

/** DONE: 후보가 있으면 07, 없으면 08(정보 부족). FAILED: 서버 오류로 못 만듦 → 다시 시도 화면 */
enum class GuidanceState { IDLE, LOADING, DONE, FAILED }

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
    /** 06/07: 다시 들어볼 녹음 구간 + 폰에 남아 있는 녹음 파일. 둘 다 있어야 재생 카드 표시 */
    var audioHighlight by mutableStateOf<AudioHighlight?>(null)
        private set
    var highlightFile by mutableStateOf<File?>(null)
        private set
    /** 마지막으로 받은 녹음 시작 시각(세션 기준 ms). 재계산 응답에 없을 때 대신 씀 */
    private var audioHighlightClipStart: Long? = null
    var candidates by mutableStateOf<List<ActionCandidate>>(emptyList())
        private set
    /** 맞춤 후보가 없거나 만드는 중일 때도 보여줄 기본 대응 (서버 basicSupport) */
    var basicSupport by mutableStateOf<BasicSupport?>(null)
        private set
    /** 서버가 맞춤 후보를 보류한 이유 (WITHHELD). 정보 부족과 구분해서 08 화면에 표시 */
    var withheldReason by mutableStateOf<String?>(null)
        private set
    /** 보류(WITHHELD)·정보 부족일 때 서버가 보호자에게 되묻는 질문. 08 화면에 보여주고, 답하면 후보를 다시 만든다 */
    var guidanceQuestions by mutableStateOf<List<String>>(emptyList())
        private set
    /** 후보별 도움 평가 (서버 후보 ID → 평가) */
    var candidateRatings by mutableStateOf<Map<Long, CandidateRating>>(emptyMap())
        private set
    var guidanceState by mutableStateOf(GuidanceState.IDLE)
        private set
    var resultTranscript by mutableStateOf("")
    private var incidentJob: Job? = null
    /** 가이드 생성을 이미 요청한 이벤트 (다시 요청하면 regenerate) */
    private var guidanceRequestedFor: Long? = null

    init {
        viewModelScope.launch(Dispatchers.IO) { RecordingFiles.prune(app) }
        // 워치가 60초마다 보내는 생체신호 요약 → 감지 시 04 그래프
        viewModelScope.launch {
            WatchSensorWindows.flow.collect { w ->
                if (w.sessionId != sessionId) return@collect
                signalHistory += SignalPoint(w.hrMean, w.edaMean, w.accMean, w.accStd, null, "watch", false)
            }
        }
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
        signalHistory.clear()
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

    /**
     * 알림 직전 [TREND_MINUTES]분 + 알림 시점. 마지막 윈도우를 알림 시점으로 표시한다.
     * 평소 범위: AI 판단이 normal 인 윈도우. 워치 요약처럼 AI 판단이 없으면
     * 감지에 쓰인 마지막 [DETECTION_WINDOWS]개를 뺀 이전 윈도우로 계산 (서버는 연속 2개 윈도우로 감지).
     */
    private fun buildSignalTrend(): SignalTrend {
        val normal = signalHistory.filter { it.status == "normal" }
            .ifEmpty { signalHistory.dropLast(DETECTION_WINDOWS) }
        val points = signalHistory.takeLast(TREND_MINUTES + 1).let { pts ->
            if (pts.isEmpty() || pts.any { it.alert }) pts else pts.dropLast(1) + pts.last().copy(alert = true)
        }
        fun range(values: List<Double>): ClosedFloatingPointRange<Double>? {
            if (values.size < 3) return null
            val mean = values.average()
            val sd = sqrt(values.sumOf { (it - mean) * (it - mean) } / values.size)
            return (mean - sd)..(mean + sd)
        }
        return SignalTrend(
            points = points,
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
        /** 서버 녹음 확보 요청으로 [CaptureDispatcher] 가 이미 워치에 요청함 → 여기선 다시 안 보냄 */
        captureRequested: Boolean = false,
    ) {
        seenEventIds += eventId // 폴링에서 같은 이벤트로 또 알리지 않게
        // 발표 데모: 감지를 3분으로 앞당기려고 워치 재생의 평상시 구간을 1분으로 줄였으므로,
        // 04 그래프는 원래 기록(평상시 3분 → 스트레스 3분, demo_trend.json)으로 그린다
        if (DemoRecording.ENABLED && eventId !in signalTrends) {
            runCatching { withContext(Dispatchers.IO) { ReplayPlayer.demoSignalPoints(getApplication()) } }
                .onFailure { Log.w("Demo", "데모 그래프 로드 실패", it) }
                .getOrNull()?.let { all ->
                    // 원래 흐름(감지 약 5분)에서 감지 시점까지 쌓인 윈도우 수 = 5 (평상시 3 + 스트레스 2)
                    val demo = all.take(DEMO_GRAPH_WINDOWS).let { w ->
                        w.mapIndexed { i, p -> p.copy(alert = i == w.lastIndex) }
                    }
                    signalHistory.clear()
                    signalHistory += demo
                    signalTrends = signalTrends + (eventId to buildSignalTrend())
                }
        }
        // 서버 감지: 워치가 보낸 윈도우 요약으로 04 그래프 (세션이 끝나기 전에 만들어 둠)
        if (eventId !in signalTrends && signalHistory.size >= 2) {
            signalTrends = signalTrends + (eventId to buildSignalTrend())
        }
        if (captureRequested) updateRecordingStopped(true) else captureAudio(eventId, detectedAt)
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
     * 관찰 세션 중이면 워치에 녹음 시작을 보낸다 (녹음은 워치 마이크로 함).
     * 같은 세션으로 여러 번 불러도 워치는 한 번만 시작한다.
     * 스트레스 알림이 가서 녹음이 끝난 세션이면 다시 켜지 않는다.
     */
    fun ensureRecording() {
        val sid = sessionId ?: return
        if (recordingStopped) return
        if (PhoneMicTest.ENABLED) {
            // 테스트: 녹음은 폰 마이크로 (워치에도 세션 시작은 보냄 → 생체신호는 워치가 보냄)
            if (!ObservationRecordingService.hasMicPermission(getApplication())) {
                send("마이크 권한이 없어 폰으로 녹음하지 못해요.")
            } else {
                ObservationRecordingService.start(getApplication(), sid, sessionStartedAt ?: 0L)
            }
        }
        WatchLink.startSession(getApplication(), sid, sessionStartedAt ?: 0L) { sent ->
            if (sent == 0) send("워치가 연결되어 있지 않아 소리를 녹음하지 못해요.")
        }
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
        if (PhoneMicTest.ENABLED) {
            ObservationRecordingService.captureEvent(getApplication(), eventId, millis)
        } else {
            WatchLink.capture(getApplication(), eventId, millis)
        }
        updateRecordingStopped(true)
    }

    private fun clearSessionLocal() {
        if (sessionId != null) WatchLink.endSession(getApplication())
        // 폰 녹음 중이면 끝냄 (기다리던 업로드는 서비스가 끝까지 올림)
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

    /**
     * 세션 상태(손목 기기 신호·분석)·녹음 확보 요청·새 감지 이벤트를 주기적으로 확인.
     * 서버 감지(Redis 워커 → POST /api/v1/stress-detections)는 사건과 녹음 확보 요청을 같이 만든다
     * → 요청은 [CaptureDispatcher] 가 워치 녹음 → ACK 까지 처리. 요청 없이 만들어진 사건(시연·디버그)은 바로 워치에 요청.
     */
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
                    // 녹음 확보 요청 → 워치에 바로 요청 (세션 종료 전에 큐에 들어가야 함)
                    val requests = runCatching { api.getCaptureRequests(sid) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                    requests.forEach { CaptureDispatcher.dispatch(getApplication(), it, sessionStartedAt) }
                    val requestedEventIds = requests.map { it.eventId }.toSet()

                    val newEvents = api.getSessionEvents(sid)
                        .filter { it.eventId !in seenEventIds && it.status in NEW_EVENT_STATUSES }
                    newEvents.forEach { seenEventIds += it.eventId }
                    // 요청은 있는데 사건 목록엔 아직 안 보이는 경우도 알림
                    val requestOnly = requests.firstOrNull { it.eventId !in seenEventIds }
                    // 새 감지 → 녹음 전송·알림·관찰 종료 (이 폴링도 같이 끝남)
                    newEvents.firstOrNull()?.let {
                        handleDetection(
                            it.eventId, it.detectedAt, it.toAlert(),
                            captureRequested = it.eventId in requestedEventIds,
                        )
                        return@launch
                    }
                    requestOnly?.let { req ->
                        val alert = runCatching { api.getEvent(req.eventId).toAlert() }
                            .onFailure { if (it is CancellationException) throw it }
                            .getOrElse { DetectionAlert(eventId = req.eventId) }
                        handleDetection(req.eventId, req.detectedAt, alert, captureRequested = true)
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
        // 워치 윈도우(60초마다 1개)가 아직 부족하면 04 그래프는 기록 데이터(WESAD 평상시 → 스트레스)로 채운다
        if (signalHistory.size < DEBUG_MIN_REAL_WINDOWS) {
            val demo = runCatching {
                withContext(Dispatchers.IO) { ReplayPlayer.demoSignalPoints(getApplication()) }
            }.onFailure { Log.w("Debug", "데모 생체신호 로드 실패", it) }.getOrNull()
            if (demo != null) {
                signalHistory.clear()
                signalHistory += demo
                signalTrends = signalTrends + (event.eventId to buildSignalTrend())
            }
        }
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
            updateHighlight(event)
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
            var pollsAfterSummary = 0
            var situationRequests = 0
            try {
                repeat(SUMMARY_POLL_COUNT) {
                    // 상황 정리가 나온 뒤에도 하이라이트 구간은 조금 늦게 나올 수 있어 잠깐 더 기다림
                    if (aiSummary != null && (audioHighlight != null || pollsAfterSummary++ >= HIGHLIGHT_POLL_COUNT)) {
                        return@launch
                    }
                    delay(POLL_SHORT_MS)
                    var event = runCatching { api.getEvent(eventId) }.getOrNull() ?: return@repeat
                    // 서버는 녹음 처리(음성 인식)가 끝나도 상황 정리를 저절로 만들지 않음 → 06 에서 바로 요청
                    // AI 가 가끔 형식에 안 맞는 결과를 내 실패(AI_INPUT_OR_RESULT_INVALID)하므로 실패하면 한 번 더 요청
                    val situationFailed = event.aiProcessing?.status == "FAILED"
                    if (event.situation == null && event.incidentAudio?.status == "COMPLETED" &&
                        (situationRequests == 0 || (situationFailed && situationRequests < SITUATION_REQUEST_MAX))
                    ) {
                        if (situationFailed) Log.w("Situation", "06 상황 정리 실패(${event.aiProcessing?.failureCode}) → 다시 요청")
                        situationRequests++
                        event = try {
                            api.createAudioSituation(eventId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("Situation", "06 녹음 상황 정리 요청 실패: ${(e as? HttpException)?.code() ?: e.message}")
                            runCatching { api.getEvent(eventId) }.getOrDefault(event)
                        }
                    }
                    aiSummary = event.situationText()
                    updateHighlight(event)
                    val audioPending = event.incidentAudio?.status in AUDIO_PENDING_STATUSES
                    val situationPending = event.situation?.status in SITUATION_PENDING_STATUSES ||
                        event.aiProcessing?.status in SITUATION_PENDING_STATUSES
                    val canRetry = event.aiProcessing?.status == "FAILED" && situationRequests < SITUATION_REQUEST_MAX
                    // 녹음도 없고 정리 중인 것도 없으면 더 기다릴 필요 없음
                    if (aiSummary == null && !audioPending && !situationPending && !canRetry) return@launch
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
        withheldReason = null
        guidanceQuestions = emptyList()
        guidanceState = GuidanceState.LOADING
        incidentJob = viewModelScope.launch {
            try {
                val context = situationTranscript.trim()
                var event = if (includeContext && context.isNotEmpty()) {
                    api.updateContext(eventId, EventContextUpdateRequest(context))
                } else {
                    situationFromRecording(eventId)
                }

                // 보호자 입력으로 상황을 다시 정리 중이면 끝날 때까지 대기
                repeat(SITUATION_POLL_COUNT) {
                    if (event.situation?.status !in SITUATION_PENDING_STATUSES) return@repeat
                    delay(POLL_SHORT_MS)
                    event = api.getEvent(eventId)
                }

                situationSummary = event.situationText() ?: context.ifEmpty { null }
                updateHighlight(event)

                // AI 상황 정리 실패 → 기다리지 않고 바로 안내
                if (event.aiProcessing?.status == "FAILED") {
                    Log.w("Situation", "AI 상황 정리 실패 ${event.aiProcessing?.failureCode}")
                    guidanceState = GuidanceState.FAILED
                    return@launch
                }

                // 정보가 부족하다고 판단됨 → 서버가 확인·가이드 생성을 받지 않음(409) → 08 "정보 더 넣기" 화면
                val situation = event.situation
                if (situation?.insufficientInformation == true) {
                    // 가이드는 안 만들어도 기본 대응은 있으면 보여줌
                    val guidance = runCatching { api.getGuidance(eventId) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrNull()
                    guidance?.basicSupport?.toUi()?.let { basicSupport = it }
                    guidanceQuestions = (guidance?.questions.orEmpty() + listOfNotNull(situation.guardianQuestion()))
                        .filter { it.isNotBlank() }.distinct()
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

                // 가이드 생성 요청 (같은 이벤트에서 정보를 더 넣고 다시 오면 새로 생성).
                // 서버 가이드 생성(RAG·LLM)이 가끔 일시적으로 실패(502)해서 한 번은 자동으로 다시 만든다.
                repeat(GUIDANCE_ATTEMPTS) attempts@{ attempt ->
                    val regenerate = attempt > 0 || guidanceRequestedFor == eventId
                    val requested = try {
                        api.generateGuidance(eventId, regenerate)
                    } catch (e: HttpException) {
                        when {
                            e.code() in 400..499 -> null // 이미 생성 중 등 → 조회로 확인
                            attempt < GUIDANCE_ATTEMPTS - 1 -> {
                                Log.w("Guidance", "가이드 생성 실패 ${e.code()} → 다시 시도")
                                guidanceRequestedFor = eventId
                                return@attempts
                            }
                            else -> throw e
                        }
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
                            if (attempt < GUIDANCE_ATTEMPTS - 1) {
                                Log.w("Guidance", "가이드 생성 실패 ${generation.failureCode} → 다시 시도")
                                return@attempts // 다음 시도로
                            }
                            guidanceState = GuidanceState.FAILED
                            return@launch
                        }
                    }
                    // 기다려도 결과가 없으면 다시 만들지 않고 안내
                    guidanceState = GuidanceState.FAILED
                    return@launch
                }
                guidanceState = GuidanceState.FAILED
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Guidance", "대응 후보 요청 실패", e)
                guidanceState = GuidanceState.FAILED
            }
        }
    }

    /**
     * 건너뛰기(보호자 설명 없음): 녹음 분석(STT·환경음)이 끝나길 기다렸다가 녹음만으로 상황 초안을 요청.
     * 이미 상황 초안이 있거나, 녹음이 없거나, 서버가 이 API 를 아직 모르면(404) 지금 이벤트 그대로 돌려준다.
     */
    private suspend fun situationFromRecording(eventId: Long): EventDetailResponse {
        var event = api.getEvent(eventId)
        repeat(SITUATION_POLL_COUNT) {
            if (event.incidentAudio?.status !in AUDIO_PENDING_STATUSES) return@repeat
            delay(POLL_SHORT_MS)
            event = api.getEvent(eventId)
        }
        val audio = event.incidentAudio
        if (event.situation != null || audio?.status != "COMPLETED") return event
        return try {
            api.createAudioSituation(eventId)
        } catch (e: HttpException) {
            if (e.code() !in 400..499) throw e
            Log.w("Situation", "녹음 상황 초안 요청 거절 ${e.code()}")
            api.getEvent(eventId) // 404: 서버 미배포 / 409: 이미 만드는 중 등
        }
    }

    /** 서버가 하이라이트 구간을 만들었으면 반영 (보호자 입력으로 상황을 다시 정리하면 구간도 바뀔 수 있음) */
    private fun updateHighlight(event: EventDetailResponse) {
        listOfNotNull(event.incidentAudio, event.situation, event.aiProcessing)
            .firstNotNullOfOrNull { it.clipStartOffsetMs }
            ?.let { audioHighlightClipStart = it }
        event.audioHighlight()?.let { audioHighlight = it }
        if (highlightFile == null) highlightFile = RecordingFiles.find(getApplication(), event.eventId)
    }

    /**
     * 가이드가 나오면 서버에 하이라이트를 최신 상황 정리(인용 근거) 기준으로 다시 계산하게 하고 07 에 반영.
     * 재계산이 거절되거나(404 미배포 / 409 녹음 처리 전 등) 실패하면 이벤트를 다시 조회해 저장된 구간을 쓴다.
     */
    private fun refreshHighlight(eventId: Long) {
        if (eventId <= 0) return
        viewModelScope.launch {
            val refreshed = runCatching { api.refreshAudioHighlight(eventId) }
                .onFailure {
                    if (it is CancellationException) throw it
                    Log.w("Highlight", "하이라이트 재계산 실패: ${(it as? HttpException)?.code() ?: it.message}")
                }
                .getOrNull()
            if (eventId != currentAlert.eventId) return@launch
            val highlight = refreshed?.audioHighlight(audioHighlightClipStart)
            if (highlight != null) {
                audioHighlight = highlight
                if (highlightFile == null) highlightFile = RecordingFiles.find(getApplication(), eventId)
                return@launch
            }
            runCatching { api.getEvent(eventId) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
                ?.takeIf { it.eventId == currentAlert.eventId }
                ?.let(::updateHighlight)
        }
    }

    /** FAILED 화면의 "다시 시도": 보호자 입력은 이미 서버에 있으니 다시 보내지 않고 가이드만 새로 만든다 */
    fun retryGuidance() = requestCandidates(includeContext = false)

    /** 가이드가 확정(READY/WITHHELD)됐으면 화면 상태에 반영하고 true */
    private fun applyGuidance(guidance: GuidanceResponse?): Boolean {
        guidance?.basicSupport?.toUi()?.let { basicSupport = it }
        when (guidance?.status) {
            "READY" -> {
                candidates = guidance.candidates.mapIndexed { i, c -> c.toUi(i) }
                guidance.summary?.takeIf { it.isNotBlank() }?.let { situationSummary = it }
                refreshHighlight(guidance.eventId ?: currentAlert.eventId)
            }
            "WITHHELD" -> {
                candidates = emptyList()
                withheldReason = guidance.withheldReason?.takeIf { it.isNotBlank() }
                guidanceQuestions = guidance.questions.filter { it.isNotBlank() }
            }
            else -> return false
        }
        guidanceState = GuidanceState.DONE
        return true
    }

    /** 09 대응 결과 화면에서 07 후보에 "도움됐어요/도움 안됐어요". 다시 누르면 서버의 기존 평가가 바뀐다 */
    fun rateCandidate(candidate: ActionCandidate, rating: CandidateRating) {
        val candidateId = candidate.serverId ?: return
        val eventId = currentAlert.eventId.takeIf { it > 0 } ?: return
        val before = candidateRatings[candidateId]
        candidateRatings = candidateRatings + (candidateId to rating) // 먼저 화면에 반영
        viewModelScope.launch {
            try {
                api.rateCandidate(eventId, candidateId, CandidateRatingRequest(rating.outcome))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Guidance", "후보 평가 실패 (candidate=$candidateId)", e)
                candidateRatings = if (before == null) candidateRatings - candidateId
                else candidateRatings + (candidateId to before)
                send("평가를 저장하지 못했어요. 다시 눌러 주세요.")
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
        audioHighlight = null
        audioHighlightClipStart = null
        highlightFile = null
        candidates = emptyList()
        basicSupport = null
        withheldReason = null
        guidanceQuestions = emptyList()
        candidateRatings = emptyMap()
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
        const val POLL_INTERVAL_MS = 2_000L // 녹음 확보 요청을 빨리 받기 위해 (서버 안내: 2초)
        const val POLL_SHORT_MS = 2_000L
        const val SITUATION_POLL_COUNT = 20 // 약 40초
        const val GUIDANCE_POLL_COUNT = 45 // 약 90초
        const val GUIDANCE_ATTEMPTS = 2 // 처음 + 자동 재시도 1번
        const val PAIRING_CODE_LENGTH = 6
        /** 보호자 확인이 아직 필요한 이벤트 상태 */
        val NEW_EVENT_STATUSES = setOf("DETECTED", "ANALYZING", "AWAITING_CONFIRMATION")
        /** AI 상황 정리가 아직 진행 중인 상태 */
        val SITUATION_PENDING_STATUSES = setOf("QUEUED", "PROCESSING")
        /** 녹음 처리(음성 인식 → 상황 정리)가 아직 안 끝난 상태 */
        val AUDIO_PENDING_STATUSES = setOf("WAITING_CONFIRMATION", "QUEUED", "PROCESSING")
        const val SUMMARY_POLL_COUNT = 90 // 약 3분
        const val HIGHLIGHT_POLL_COUNT = 10 // 상황 정리 뒤 약 20초
    }
}

/** 04 그래프에 보여줄 알림 직전 구간 (분 = 윈도우 수) */
private const val TREND_MINUTES = 15
/** 서버 운영 기준: 연속 윈도우 몇 개로 감지하는지 (평소 범위 계산에서 제외) */
private const val DETECTION_WINDOWS = 2
/** [디버그] 이벤트 바로 만들기: 워치 윈도우가 이보다 적으면 04 그래프를 기록 데이터로 채움 */
private const val DEBUG_MIN_REAL_WINDOWS = 4
/** [발표 데모] 04 그래프에 쓰는 기록 윈도우 수 */
private const val DEMO_GRAPH_WINDOWS = 5

/** 06: 녹음 상황 정리 요청 최대 횟수 (첫 요청 + AI 실패 시 다시 요청) */
private const val SITUATION_REQUEST_MAX = 2
