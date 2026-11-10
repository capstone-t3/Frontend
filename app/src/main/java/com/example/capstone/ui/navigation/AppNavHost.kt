package com.example.capstone.ui.navigation

import android.widget.Toast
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
import com.example.capstone.debug.DebugBaselineSkipPanel
import com.example.capstone.debug.DebugStressPanel
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.DistressAnswer
import com.example.capstone.model.RecordFilter
import com.example.capstone.ui.AppViewModel
import com.example.capstone.ui.GuidanceState
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.MainTab
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.model.BaselineStatus
import com.example.capstone.ui.screens.AlertConfirmScreen
import com.example.capstone.ui.screens.BASELINE_REQUIRED_SECONDS
import com.example.capstone.ui.screens.BaselineMeasureScreen
import com.example.capstone.ui.screens.FirstUseConsentScreen
import com.example.capstone.ui.screens.LoginScreen
import com.example.capstone.ui.screens.SignUpScreen
import com.example.capstone.ui.screens.WatchPairingScreen
import com.example.capstone.ui.screens.HomeScreen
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
    const val BASELINE = "baseline"          // A5 (워치 W4)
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
     * 처음 시작 흐름: A1 회원가입 → A3 워치 연결 → 01 아이 프로필 → A4 안내·동의 → A5 15분 측정 → 02 홈
     * 지금 상태에서 아직 안 끝난 첫 단계를 돌려준다.
     */
    fun firstRoute(): String = when {
        !vm.isLoggedIn -> Routes.SIGNUP
        !vm.isWatchPaired -> Routes.PAIRING
        !vm.hasChild -> Routes.PROFILE
        !vm.hasConsent || (vm.baselineStartedAt == null && !vm.isBaselineDone) -> Routes.CONSENT
        !vm.isBaselineDone -> Routes.BASELINE
        else -> Routes.HOME
    }

    /** 처음 시작 흐름의 다음 단계로 (뒤로 가기로 이전 단계에 돌아가지 않도록 스택 정리) */
    fun advanceOnboarding() {
        navController.navigate(firstRoute()) {
            popUpTo(navController.graph.id) { inclusive = true }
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
                onAgreeAndStart = { vm.agreeAndStartBaseline(::advanceOnboarding) },
            )
        }

        // A5 — 워치 W4와 같은 시간
        composable(Routes.BASELINE) {
            var elapsed by remember { mutableLongStateOf(0L) }
            val startedAt = vm.baselineStartedAt
            LaunchedEffect(startedAt) {
                while (startedAt != null) {
                    elapsed = ((System.currentTimeMillis() - startedAt) / 1000).coerceAtLeast(0)
                    if (elapsed >= BASELINE_REQUIRED_SECONDS) {
                        vm.completeBaseline()
                        break
                    }
                    delay(1000)
                }
            }
            BaselineMeasureScreen(
                elapsedSeconds = elapsed,
                status = BaselineStatus(), // TODO: 워치에서 연결·착용·신호 품질 받기
                onStartSession = {
                    vm.startSession {
                        navController.navigate(Routes.HOME) {
                            popUpTo(navController.graph.id) { inclusive = true }
                        }
                        navController.navigate(Routes.SESSION)
                    }
                },
                onStopMeasure = {
                    vm.stopBaseline()
                    advanceOnboarding() // → A4 에서 다시 시작
                },
                debugContent = if (BuildConfig.DEBUG) {
                    { DebugBaselineSkipPanel(onSkip = vm::debugSkipBaseline) }
                } else null,
            )
        }

        // 01
        composable(Routes.PROFILE) {
            val isEditing = vm.hasChild
            ProfileSetupScreen(
                initialProfile = vm.profile ?: ChildProfile(),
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
                    // TODO: 손목 기기 연결 · 녹음 시작
                    vm.startSession { navController.navigate(Routes.SESSION) }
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
                    elapsed = ((System.currentTimeMillis() - startedAt) / 1000).coerceAtLeast(0)
                    delay(1000)
                }
            }
            ObservationSessionScreen(
                elapsedSeconds = elapsed,
                status = vm.sessionStatus,
                onBack = { navController.popBackStack() },
                onEndSession = {
                    vm.endSession { navController.popBackStack(Routes.HOME, inclusive = false) }
                },
                debugContent = if (BuildConfig.DEBUG) {
                    {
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
                onNext = { answer ->
                    vm.answerAlert(answer) {
                        when (answer) {
                            DistressAnswer.LOOKS_DISTRESSED -> navController.navigate(Routes.SITUATION)
                            DistressAnswer.NOT_DISTRESSED -> navController.popBackStack()
                        }
                    }
                },
            )
        }

        // 06
        composable(Routes.SITUATION) {
            SituationInputScreen(
                aiSummary = vm.aiSummary,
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
                    onBack = { navController.popBackStack() },
                )
                vm.candidates.isNotEmpty() -> ResponseCandidatesScreen(
                    situationSummary = vm.situationSummary,
                    candidates = vm.candidates,
                    onBack = { navController.popBackStack() },
                    onResponded = { navController.navigate(Routes.RESULT) },
                )
                else -> InsufficientInfoScreen(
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
            )
        }
    }
}

/** 07 대응 후보를 서버에서 만드는 동안 */
@Composable
private fun GuidanceLoadingScreen(onBack: () -> Unit) {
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
    }
}
