package com.example.capstonenotificationtest

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.capstonenotificationtest.ui.theme.CapstoneNotificationTestTheme
import com.google.firebase.messaging.FirebaseMessaging

class MainActivity : ComponentActivity() {

    private var fcmToken by mutableStateOf("")
    private var tokenStatus by mutableStateOf("아직 토큰을 조회하지 않았습니다.")
    private var permissionStatus by mutableStateOf("알림 권한 확인 전")
    private var isLoading by mutableStateOf(false)

    // 사용자가 알림 권한을 허용했는지 결과를 받음
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        permissionStatus = if (isGranted) {
            "알림 권한이 허용되었습니다."
        } else {
            "알림 권한이 허용되지 않았습니다. 휴대폰 설정에서 변경할 수 있습니다."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            CapstoneNotificationTestTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "보호자 알림 테스트",
                            style = MaterialTheme.typography.headlineSmall
                        )

                        Text("테스트 알림을 받으려면 알림 권한을 허용해 주세요.")

                        Button(
                            onClick = { askNotificationPermission() }
                        ) {
                            Text("1. 알림 권한 요청")
                        }

                        Text(permissionStatus)

                        Button(
                            onClick = { fetchFcmToken() },
                            enabled = !isLoading
                        ) {
                            Text("2. FCM 토큰 조회")
                        }

                        Text(tokenStatus)

                        if (fcmToken.isNotEmpty()) {
                            Text(text = fcmToken)

                            Button(
                                onClick = { copyFcmToken() }
                            ) {
                                Text("3. 토큰 복사")
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()

        permissionStatus =
            if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                "앱 알림이 켜져 있습니다."
            } else {
                "앱 알림이 꺼져 있습니다."
            }
    }

    private fun askNotificationPermission() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            permissionStatus =
                if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                    "앱 알림이 켜져 있습니다."
                } else {
                    "휴대폰 설정에서 이 앱의 알림을 켜 주세요."
                }
        }
    }

    private fun fetchFcmToken() {
        isLoading = true
        fcmToken = ""
        tokenStatus = "토큰을 가져오는 중입니다..."

        FirebaseMessaging.getInstance().token
            .addOnCompleteListener(this) { task ->
                isLoading = false

                if (task.isSuccessful) {
                    fcmToken = task.result.orEmpty()
                    tokenStatus = if (fcmToken.isNotEmpty()) {
                        "토큰 조회 성공! 복사 버튼을 눌러 주세요."
                    } else {
                        "토큰이 비어 있습니다. 다시 조회해 주세요."
                    }
                } else {
                    tokenStatus =
                        "토큰 조회 실패: ${task.exception?.message}"
                }
            }
    }

    private fun copyFcmToken() {
        val clipboard =
            getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        clipboard.setPrimaryClip(
            ClipData.newPlainText("FCM token", fcmToken)
        )

        Toast.makeText(
            this,
            "FCM 토큰을 복사했습니다.",
            Toast.LENGTH_SHORT
        ).show()
    }
}