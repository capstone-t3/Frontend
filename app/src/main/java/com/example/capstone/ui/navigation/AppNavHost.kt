package com.example.capstone.ui.navigation

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.capstone.BuildConfig
import com.example.capstone.debug.DebugAiPanel
import com.example.capstone.debug.DebugResetPanel
import com.example.capstone.debug.DebugStressPanel
import com.example.capstone.debug.PhoneMicTest
import com.example.capstone.debug.DemoRecording
import com.example.capstone.debug.ReplayPlayer
import com.example.capstone.recording.ObservationRecordingService
import com.example.capstone.debug.ReplayStatusPanel
import com.example.capstone.model.BasicSupport
import com.example.capstone.model.ChildProfile
import com.example.capstone.ui.components.BasicSupportCard
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.DistressAnswer
import com.example.capstone.model.RecordFilter
import com.example.capstone.ui.AppViewModel
import com.example.capstone.ui.GuidanceState
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.MainTab
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.screens.AlertConfirmScreen
import com.example.capstone.ui.screens.FirstUseConsentScreen
import com.example.capstone.ui.screens.LoginScreen
import com.example.capstone.ui.screens.SignUpScreen
import com.example.capstone.ui.screens.WatchPairingScreen
import com.example.capstone.ui.screens.HomeScreen
import com.example.capstone.ui.screens.GuidanceFailedScreen
import com.example.capstone.ui.screens.InsufficientInfoScreen
import com.example.capstone.ui.screens.ObservationSessionScreen
import com.example.capstone.ui.screens.ProfileSetupScreen
import com.example.capstone.ui.screens.RecordsScreen
import com.example.capstone.ui.screens.ResponseCandidatesScreen
import com.example.capstone.ui.screens.ResponseResultScreen
import com.example.capstone.ui.screens.SettingsScreen
import com.example.capstone.ui.screens.SituationInputScreen
import com.example.capstone.ui.theme.AppType
import kotlinx.coroutines.delay

object Routes {
    const val SIGNUP = "signup"              // A1
    const val LOGIN = "login"                // A2
    const val PAIRING = "pairing"            // A3 (워치 W1·W2)
    const val CONSENT = "consent"            // A4
    const val PROFILE = "profile"            // 01
    const val HOME = "home"                  // 02
    const val SESSION = "session"            // 03
    const val ALERT = "alert"                // 04
    const val SITUATION = "situation"        // 06
    const val CANDIDATES = "candidates"      // 07 / 08 (후보가 없으면 08 표시)
    const val RESULT = "result"              // 09
    const val RECORDS = "records"            // 10
    const val SETTINGS = "settings"
}

@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    vm: AppViewModel = viewModel(),
    /** 알림을 눌러 앱이 열렸을 때 전달되는 감지 정보 (MainActivity 에서 넘겨줌) */
    pendingAlert: DetectionAlert? = null,
    onPendingAlertConsumed: () -> Unit = {},
) {
    val context = LocalContext.current

    // 서버 오류 등 안내 메시지
    LaunchedEffect(Unit) {
        vm.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    // 녹음은 워치 마이크로 한다 (세션 시작 시 AppViewModel 이 워치에 알림). 폰 마이크 권한은 필요 없음
    fun startSessionWithRecording(onStarted: () -> Unit) = vm.startSession(onStarted)

    fun openAlert(alert: DetectionAlert) {
        vm.openAlert(alert)
        navController.navigate(Routes.ALERT) { launchSingleTop = true }
    }

    // 알림 탭 → 04 확인 요청 화면
    LaunchedEffect(pendingAlert) {
        val alert = pendingAlert ?: return@LaunchedEffect
        openAlert(alert)
        onPendingAlertConsumed()
    }
    // 알림 권한이 없어서 알림 대신 바로 들어온 감지
    LaunchedEffect(vm.incomingAlert) {
        val alert = vm.incomingAlert ?: return@LaunchedEffect
        openAlert(alert)
        vm.onIncomingAlertHandled()
    }
    // 서버에 아이 정보가 없음 → 프로필 등록부터
    LaunchedEffect(vm.needsProfileSetup) {
        if (!vm.needsProfileSetup) return@LaunchedEffect
        navController.navigate(Routes.PROFILE) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
        vm.onProfileSetupHandled()
    }

    fun selectTab(tab: MainTab) {
        val route = when (tab) {
            MainTab.HOME -> Routes.HOME
            MainTab.RECORDS -> Routes.RECORDS
            MainTab.SETTINGS -> Routes.SETTINGS
        }
        navController.navigate(route) {
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun goHome() {
        navController.navigate(Routes.HOME) {
            popUpTo(Routes.HOME) { inclusive = false }
            launchSingleTop = true
        }
    }

    fun finishIncidentToHome() {
        vm.resetIncidentFlow()
        goHome()
    }

    /**
     * 처음 시작 흐름: A1 회원가입 → A3 워치 연결 → 01 아이 프로필 → A4 이용 동의 → 02 홈
     * 지금 상태에서 아직 안 끝난 첫 단계를 돌려준다.
     */
    fun firstRoute(): String = when {
        !vm.isLoggedIn -> Routes.SIGNUP
        !vm.isWatchPaired -> Routes.PAIRING
        !vm.hasChild -> Routes.PROFILE
        !vm.hasConsent -> Routes.CONSENT
        else -> Routes.HOME
    }

    /** 처음 시작 흐름의 다음 단계로 (뒤로 가기로 이전 단계에 돌아가지 않도록 스택 정리) */
    fun advanceOnboarding() {
        val target = firstRoute()
        // 버튼 연타 등으로 두 번 불려도 같은 화면으로 또 이동하지 않게 (전환 중 스택이 비어 흰 화면이 됨)
        if (navController.currentDestination?.route == target) return
        navController.navigate(target) {
            popUpTo(navController.graph.id) { inclusive = true }
            launchSingleTop = true
        }
    }

    // 시작 화면은 처음 한 번만 결정
    val startDestination = remember { firstRoute() }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
    ) {
        // A1
        composable(Routes.SIGNUP) {
            SignUpScreen(
                onSignUp = { email, password, name -> vm.signUp(email, password, name, ::advanceOnboarding) },
                onGoLogin = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(Routes.SIGNUP) { inclusive = true }
                    }
                },
            )
        }

        // A2
        composable(Routes.LOGIN) {
            LoginScreen(
                onLogin = { email, password -> vm.login(email, password, ::advanceOnboarding) },
                onGoSignUp = {
                    navController.navigate(Routes.SIGNUP) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                },
                onForgotPassword = {
                    // TODO: 비밀번호 재설정 화면 (와이어프레임 없음)
                    Toast.makeText(context, "준비 중인 기능이에요.", Toast.LENGTH_SHORT).show()
                },
            )
        }

        // A3 — 워치 W2에 뜬 코드 입력. 이후 01 저장 시 워치에 W3 승인 화면이 뜬다.
        composable(Routes.PAIRING) {
            WatchPairingScreen(
                onSubmitCode = { code -> vm.pairWatch(code, ::advanceOnboarding) },
            )
        }

        // A4
        composable(Routes.CONSENT) {
            FirstUseConsentScreen(
                initiallyAgreed = vm.hasConsent,
                onAgreeAndStart = { vm.agreeConsent(::advanceOnboarding) },
            )
        }

        // 01
        composable(Routes.PROFILE) {
            val isEditing = vm.hasChild
            ProfileSetupScreen(
                initialProfile = vm.profile ?: ChildProfile(),
                isSaving = vm.isBusy,
                onBack = if (isEditing) ({ navController.popBackStack() }) else null,
                onSave = { saved ->
                    vm.saveProfile(saved) {
                        if (isEditing) {
                            navController.popBackStack()
                        } else {
                            // 처음 등록 → A4 (워치에는 W3 승인 화면이 뜸. TODO: 서버 연동)
                            advanceOnboarding()
                        }
                    }
                },
            )
        }

        // 02
        composable(Routes.HOME) {
            HomeScreen(
                profile = vm.profile,
                isObserving = vm.sessionId != null,
                onStartSession = {
                    // TODO: 손목 기기 연결
                    startSessionWithRecording { navController.navigate(Routes.SESSION) }
                },
                onOpenSession = { navController.navigate(Routes.SESSION) },
                onSettingsClick = { selectTab(MainTab.SETTINGS) },
                onTabSelect = ::selectTab,
            )
        }

        // 03
        composable(Routes.SESSION) {
            var elapsed by remember { mutableLongStateOf(0L) }
            val startedAt = vm.sessionStartedAt
            LaunchedEffect(startedAt) {
                while (startedAt != null) {
                    val ms = System.currentTimeMillis() - startedAt
                    elapsed = (ms / 1000).coerceAtLeast(0)
                    // 초가 바뀌는 순간에 맞춰 갱신 → 같은 시작 시각을 쓰는 워치 화면과 같은 때에 숫자가 바뀐다
                    delay(1000 - Math.floorMod(ms, 1000L))
                }
            }
            // 이미 진행 중인 세션이면 워치에 녹음 시작을 다시 알림 (워치가 재시작됐을 때 대비)
            // 테스트(폰 마이크 녹음): 권한이 없으면 먼저 받고 녹음 시작
            val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                if (vm.sessionId != null) vm.ensureRecording()
            }
            val context = LocalContext.current
            LaunchedEffect(vm.sessionId) {
                if (vm.sessionId == null) return@LaunchedEffect
                if (PhoneMicTest.ENABLED && !ObservationRecordingService.hasMicPermission(context)) {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    vm.ensureRecording()
                }
            }
            ObservationSessionScreen(
                elapsedSeconds = elapsed,
                status = vm.sessionStatus,
                // 감지로 관찰이 끝났으면(세션 없음) 녹음도 끝난 것으로 표시
                recording = vm.sessionId != null && !vm.recordingStopped,
                onBack = { navController.popBackStack() },
                onEndSession = {
                    vm.endSession { navController.popBackStack(Routes.HOME, inclusive = false) }
                },
                debugContent = if (BuildConfig.DEBUG && !DemoRecording.ENABLED) {
                    {
                        if (ReplayPlayer.ENABLED) ReplayStatusPanel(vm.replayProgress)
                        DebugStressPanel(
                            onSendNotification = { vm.debugCreateEvent(openDirectly = false) {} },
                            onOpenDirectly = { vm.debugCreateEvent(openDirectly = true, onOpen = ::openAlert) },
                        )
                    }
                } else null,
            )
        }

        // 04 — 푸시 알림을 누르면 이 route로 이동
        composable(Routes.ALERT) {
            AlertConfirmScreen(
                alert = vm.currentAlert,
                trend = vm.signalTrends[vm.currentAlert.eventId],
                onNext = { answer ->
                    vm.answerAlert(answer) {
                        when (answer) {
                            DistressAnswer.LOOKS_DISTRESSED -> navController.navigate(Routes.SITUATION)
                            // 감지되면 관찰이 끝나므로, 관찰 화면이 아니라 홈으로
                            DistressAnswer.NOT_DISTRESSED ->
                                if (vm.sessionId == null) goHome() else navController.popBackStack()
                        }
                    }
                },
            )
        }

        // 06
        composable(Routes.SITUATION) {
            SituationInputScreen(
                aiSummary = vm.aiSummary,
                isSummaryLoading = vm.isSummaryLoading,
                highlight = vm.audioHighlight,
                highlightFile = vm.highlightFile,
                transcript = vm.situationTranscript,
                onTranscriptChange = { vm.situationTranscript = it },
                onShowCandidates = {
                    vm.requestCandidates(includeContext = true)
                    navController.navigate(Routes.CANDIDATES)
                },
                onSkip = {
                    vm.requestCandidates(includeContext = false)
                    navController.navigate(Routes.CANDIDATES)
                },
                onBack = { navController.popBackStack() },
            )
        }

        // 07 / 08
        composable(Routes.CANDIDATES) {
            when {
                vm.guidanceState == GuidanceState.LOADING -> GuidanceLoadingScreen(
                    basicSupport = vm.basicSupport,
                    onBack = { navController.popBackStack() },
                )
                vm.guidanceState == GuidanceState.FAILED -> GuidanceFailedScreen(
                    onBack = { navController.popBackStack() },
                    onRetry = vm::retryGuidance,
                    onSaveAndClose = ::finishIncidentToHome,
                )
                vm.candidates.isNotEmpty() -> ResponseCandidatesScreen(
                    situationSummary = vm.situationSummary,
                    highlight = vm.audioHighlight,
                    highlightFile = vm.highlightFile,
                    candidates = vm.candidates,
                    // 평가(도움됐어요)는 대응한 뒤 09 에서 받는다
                    onBack = { navController.popBackStack() },
                    onResponded = { navController.navigate(Routes.RESULT) },
                )
                else -> InsufficientInfoScreen(
                    withheldReason = vm.withheldReason,
                    basicSupport = vm.basicSupport,
                    questions = vm.guidanceQuestions,
                    onBack = { navController.popBackStack() },
                    onAddMoreInfo = { navController.popBackStack(Routes.SITUATION, inclusive = false) },
                    // 서버에는 이미 "가이드 보류(GUIDANCE_WITHHELD)"로 남아 있음
                    onSaveAndClose = ::finishIncidentToHome,
                )
            }
        }

        // 09
        composable(Routes.RESULT) {
            ResponseResultScreen(
                transcript = vm.resultTranscript,
                onTranscriptChange = { vm.resultTranscript = it },
                onSave = { vm.submitResult(onSaved = ::goHome) },
                onBack = { navController.popBackStack() },
                candidates = vm.candidates,
                ratings = vm.candidateRatings,
                onRate = vm::rateCandidate,
            )
        }

        // 10
        composable(Routes.RECORDS) {
            LaunchedEffect(Unit) { vm.loadRecords() }
            var filter by remember { mutableStateOf(RecordFilter.ALL) }
            RecordsScreen(
                records = vm.records,
                selectedFilter = filter,
                onFilterChange = { filter = it },
                onRecordClick = { /* TODO: 기록 상세 화면 (GET /events/{eventId}) */ },
                onTabSelect = ::selectTab,
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onEditProfile = { navController.navigate(Routes.PROFILE) },
                onTabSelect = ::selectTab,
                debugContent = if (BuildConfig.DEBUG && !DemoRecording.ENABLED) {
                    {
                        DebugAiPanel()
                        DebugResetPanel(onReset = {
                            vm.debugResetAll()
                            advanceOnboarding() // → A1 회원가입
                        })
                    }
                } else null,
            )
        }
    }
}

/** 07 대응 후보를 서버에서 만드는 동안 */
@Composable
private fun GuidanceLoadingScreen(basicSupport: BasicSupport?, onBack: () -> Unit) {
    ScreenLayout(
        header = { AppHeader(title = "대응 후보", onBack = onBack) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(
            "상황에 맞는 방법을 찾고 있어요.\n잠시만 기다려 주세요.",
            style = AppType.description,
            textAlign = TextAlign.Center,
        )
        // 맞춤 후보를 만드는 동안에도 바로 할 수 있는 기본 대응
        if (basicSupport != null) BasicSupportCard(basicSupport)
    }
}
