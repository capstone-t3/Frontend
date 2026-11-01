package com.example.capstone.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import com.example.capstone.BuildConfig
import com.example.capstone.debug.DebugScenario
import com.example.capstone.debug.DebugStressPanel
import com.example.capstone.debug.DebugStressSimulator
import com.example.capstone.notification.StressAlertNotifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.DetectionAlert
import com.example.capstone.model.DistressAnswer
import com.example.capstone.model.RecordFilter
import com.example.capstone.model.RecordItem
import com.example.capstone.model.SessionStatus
import com.example.capstone.ui.components.MainTab
import com.example.capstone.ui.screens.AlertConfirmScreen
import com.example.capstone.ui.screens.HomeScreen
import com.example.capstone.ui.screens.InsufficientInfoScreen
import com.example.capstone.ui.screens.ObservationSessionScreen
import com.example.capstone.ui.screens.ProfileSetupScreen
import com.example.capstone.ui.screens.RecordsScreen
import com.example.capstone.ui.screens.ResponseCandidatesScreen
import com.example.capstone.ui.screens.ResponseResultScreen
import com.example.capstone.ui.screens.SettingsScreen
import com.example.capstone.ui.screens.SituationInputScreen
import kotlinx.coroutines.delay

object Routes {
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

/**
 * 화면 간에 공유하는 임시 상태.
 * 백엔드 연결 전이라 메모리에만 들고 있음 → 이후 ViewModel/Repository로 교체.
 * 기본값은 모두 비어 있음 (목업 데이터 없음).
 */
@Stable
class AppState {
    var profile by mutableStateOf<ChildProfile?>(null)
    var records by mutableStateOf<List<RecordItem>>(emptyList())

    // 관찰 세션
    var sessionStartedAt by mutableStateOf<Long?>(null)
    var sessionStatus by mutableStateOf(SessionStatus())

    // 감지 → 대응 흐름
    var currentAlert by mutableStateOf(DetectionAlert())
    var aiSummary by mutableStateOf<String?>(null)
    var situationTranscript by mutableStateOf("")
    var situationSummary by mutableStateOf<String?>(null)
    var candidates by mutableStateOf<List<ActionCandidate>>(emptyList())
    var resultTranscript by mutableStateOf("")
    var isListening by mutableStateOf(false)

    fun resetIncidentFlow() {
        currentAlert = DetectionAlert()
        aiSummary = null
        situationTranscript = ""
        situationSummary = null
        candidates = emptyList()
        resultTranscript = ""
        isListening = false
    }
}

@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    appState: AppState = remember { AppState() },
    /** 알림을 눌러 앱이 열렸을 때 전달되는 감지 정보 (MainActivity 에서 넘겨줌) */
    pendingAlert: DetectionAlert? = null,
    onPendingAlertConsumed: () -> Unit = {},
) {
    val context = LocalContext.current

    // 알림 탭 → 04 확인 요청 화면
    LaunchedEffect(pendingAlert) {
        val alert = pendingAlert ?: return@LaunchedEffect
        appState.currentAlert = alert
        navController.navigate(Routes.ALERT) { launchSingleTop = true }
        onPendingAlertConsumed()
    }

    // [디버그 전용] 서버가 해 줄 일(감지 정보·AI 요약·대응 후보 채우기)을 가짜 데이터로 대신함
    fun loadDebugIncident(scenario: DebugScenario): DetectionAlert {
        val incident = DebugStressSimulator.incident(scenario)
        appState.resetIncidentFlow()
        appState.aiSummary = incident.aiSummary
        appState.situationSummary = incident.situationSummary
        appState.candidates = incident.candidates
        return incident.alert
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

    fun finishIncidentToHome() {
        appState.resetIncidentFlow()
        navController.navigate(Routes.HOME) {
            popUpTo(Routes.HOME) { inclusive = false }
            launchSingleTop = true
        }
    }

    // 시작 화면은 처음 한 번만 결정 (재구성 때 그래프가 바뀌지 않도록)
    // TODO: 저장된 프로필이 있으면 HOME에서 시작하도록 백엔드/로컬 저장소와 연결
    val startDestination = remember { if (appState.profile == null) Routes.PROFILE else Routes.HOME }

    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
    ) {
        // 01
        composable(Routes.PROFILE) {
            val isEditing = appState.profile != null
            ProfileSetupScreen(
                initialProfile = appState.profile ?: ChildProfile(),
                onBack = if (isEditing) ({ navController.popBackStack() }) else null,
                onSave = { saved ->
                    // TODO: 백엔드에 프로필 저장
                    appState.profile = saved
                    if (isEditing) {
                        navController.popBackStack()
                    } else {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.PROFILE) { inclusive = true }
                        }
                    }
                },
            )
        }

        // 02
        composable(Routes.HOME) {
            HomeScreen(
                profile = appState.profile,
                isObserving = appState.sessionStartedAt != null,
                recentRecords = appState.records.take(3),
                onStartSession = {
                    // TODO: 손목 기기 연결 · 녹음 시작 요청
                    appState.sessionStartedAt = System.currentTimeMillis()
                    navController.navigate(Routes.SESSION)
                },
                onOpenSession = { navController.navigate(Routes.SESSION) },
                onRecordClick = { /* TODO: 기록 상세 화면 */ },
                onSettingsClick = { selectTab(MainTab.SETTINGS) },
                onTabSelect = ::selectTab,
            )
        }

        // 03
        composable(Routes.SESSION) {
            var elapsed by remember { mutableLongStateOf(0L) }
            val startedAt = appState.sessionStartedAt
            LaunchedEffect(startedAt) {
                while (startedAt != null) {
                    elapsed = (System.currentTimeMillis() - startedAt) / 1000
                    delay(1000)
                }
            }
            ObservationSessionScreen(
                elapsedSeconds = elapsed,
                status = appState.sessionStatus,
                onBack = { navController.popBackStack() },
                onEndSession = {
                    // TODO: 녹음/분석 종료 요청
                    appState.sessionStartedAt = null
                    appState.sessionStatus = SessionStatus()
                    navController.popBackStack(Routes.HOME, inclusive = false)
                },
                debugContent = if (BuildConfig.DEBUG) {
                    {
                        DebugStressPanel(
                            onSendNotification = { scenario ->
                                val alert = loadDebugIncident(scenario)
                                if (!StressAlertNotifier.show(context, alert)) {
                                    Toast.makeText(context, "알림 권한이 없어요. 설정에서 허용해 주세요.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onOpenDirectly = { scenario ->
                                appState.currentAlert = loadDebugIncident(scenario)
                                navController.navigate(Routes.ALERT) { launchSingleTop = true }
                            },
                        )
                    }
                } else null,
            )
        }

        // 04 — 푸시 알림을 누르면 이 route로 이동 (navController.navigate(Routes.ALERT))
        composable(Routes.ALERT) {
            AlertConfirmScreen(
                alert = appState.currentAlert,
                onNext = { answer ->
                    when (answer) {
                        DistressAnswer.LOOKS_DISTRESSED -> navController.navigate(Routes.SITUATION)
                        DistressAnswer.NOT_DISTRESSED -> {
                            // TODO: 오알림으로 기록
                            appState.resetIncidentFlow()
                            navController.popBackStack()
                        }
                    }
                },
            )
        }

        // 06
        composable(Routes.SITUATION) {
            SituationInputScreen(
                aiSummary = appState.aiSummary,
                transcript = appState.situationTranscript,
                onTranscriptChange = { appState.situationTranscript = it },
                isListening = appState.isListening,
                onSpeakClick = {
                    // TODO: 음성 인식(STT) 시작/중지 → 결과를 situationTranscript에 반영
                    appState.isListening = !appState.isListening
                },
                onShowCandidates = {
                    appState.isListening = false
                    // TODO: 상황 + 보충 입력을 보내 대응 후보 요청 → candidates / situationSummary 채우기
                    navController.navigate(Routes.CANDIDATES)
                },
                onSkip = {
                    appState.isListening = false
                    navController.navigate(Routes.CANDIDATES)
                },
                onBack = { navController.popBackStack() },
            )
        }

        // 07 / 08
        composable(Routes.CANDIDATES) {
            if (appState.candidates.isNotEmpty()) {
                ResponseCandidatesScreen(
                    situationSummary = appState.situationSummary,
                    candidates = appState.candidates,
                    onBack = { navController.popBackStack() },
                    onResponded = { navController.navigate(Routes.RESULT) },
                )
            } else {
                InsufficientInfoScreen(
                    onBack = { navController.popBackStack() },
                    onAddMoreInfo = { navController.popBackStack(Routes.SITUATION, inclusive = false) },
                    onSaveAndClose = {
                        // TODO: "정보 부족"으로 기록 저장
                        finishIncidentToHome()
                    },
                )
            }
        }

        // 09
        composable(Routes.RESULT) {
            ResponseResultScreen(
                transcript = appState.resultTranscript,
                onTranscriptChange = { appState.resultTranscript = it },
                isListening = appState.isListening,
                onSpeakClick = {
                    // TODO: 음성 인식(STT) 시작/중지 → 결과를 resultTranscript에 반영
                    appState.isListening = !appState.isListening
                },
                onSave = {
                    // TODO: 대응 결과 저장 → 서버 응답으로 records 갱신
                    finishIncidentToHome()
                },
                onBack = { navController.popBackStack() },
            )
        }

        // 10
        composable(Routes.RECORDS) {
            var filter by remember { mutableStateOf(RecordFilter.ALL) }
            RecordsScreen(
                records = appState.records,
                selectedFilter = filter,
                onFilterChange = { filter = it },
                onRecordClick = { /* TODO: 기록 상세 화면 */ },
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
