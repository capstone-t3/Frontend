package com.example.capstone

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.capstone.model.DetectionAlert
import com.example.capstone.notification.AlertIntent
import com.example.capstone.notification.StressAlertNotifier
import com.example.capstone.ui.navigation.AppNavHost
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.AppBackground

class MainActivity : ComponentActivity() {

    /** 알림을 눌러서 들어온 감지 정보. AppNavHost 가 04 화면으로 이동한 뒤 비운다. */
    private var pendingAlert by mutableStateOf<DetectionAlert?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 화면 회전 등으로 재생성될 때는 같은 알림을 다시 처리하지 않음
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            CapstoneTheme {
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { /* 거절해도 앱은 동작. 알림만 안 뜸 */ }
                LaunchedEffect(Unit) {
                    if (!StressAlertNotifier.hasPermission(this@MainActivity)) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                AppNavHost(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AppBackground)
                        .safeDrawingPadding(),
                    pendingAlert = pendingAlert,
                    onPendingAlertConsumed = { pendingAlert = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        AlertIntent.parse(intent)?.let { pendingAlert = it }
    }
}
