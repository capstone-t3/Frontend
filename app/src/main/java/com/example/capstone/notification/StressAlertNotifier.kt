package com.example.capstone.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.capstone.MainActivity
import com.example.capstone.R
import com.example.capstone.model.DetectionAlert

/**
 * "평소와 다른 변화" 알림을 띄우고, 알림을 누르면 04 확인 요청 화면을 연다.
 * 나중에 FCM 등으로 서버 알림을 받으면 onMessageReceived 에서 [show] 를 호출하면 된다.
 */
object StressAlertNotifier {
    private const val CHANNEL_ID = "stress_alert"
    private const val NOTIFICATION_ID = 1001

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** @return 알림을 띄웠으면 true, 권한이 없으면 false */
    fun show(context: Context, alert: DetectionAlert): Boolean {
        if (!hasPermission(context)) return false
        ensureChannel(context)

        val pendingIntent = PendingIntent.getActivity(
            context,
            alert.eventId.toInt(),
            AlertIntent.create(context, alert),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = listOf(alert.time, alert.description).filter { it.isNotBlank() }.joinToString(" · ")
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_alert)
            .setContentTitle("아이의 신체 변화가 감지되었어요")
            .setContentText(text.ifEmpty { "지금 아이 상태를 확인해 주세요." })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        return true
    }

    private fun ensureChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "아이 상태 변화 알림",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = "관찰 중 평소와 다른 변화가 이어질 때 알려드려요." }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}

/** 알림 → MainActivity 로 감지 정보를 넘기는 Intent 규약 */
object AlertIntent {
    private const val ACTION_OPEN_ALERT = "com.example.capstone.action.OPEN_ALERT"
    private const val EXTRA_EVENT_ID = "alert_event_id"
    private const val EXTRA_TIME = "alert_time"
    private const val EXTRA_DESCRIPTION = "alert_description"
    private const val EXTRA_SIGNALS = "alert_signals"

    fun create(context: Context, alert: DetectionAlert): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_ALERT)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_EVENT_ID, alert.eventId)
            .putExtra(EXTRA_TIME, alert.time)
            .putExtra(EXTRA_DESCRIPTION, alert.description)
            .putStringArrayListExtra(EXTRA_SIGNALS, ArrayList(alert.signals))

    /** 알림에서 열린 Intent 면 감지 정보를, 아니면 null 을 돌려준다 */
    fun parse(intent: Intent?): DetectionAlert? {
        if (intent?.action != ACTION_OPEN_ALERT) return null
        return DetectionAlert(
            eventId = intent.getLongExtra(EXTRA_EVENT_ID, 0),
            time = intent.getStringExtra(EXTRA_TIME).orEmpty(),
            description = intent.getStringExtra(EXTRA_DESCRIPTION).orEmpty(),
            signals = intent.getStringArrayListExtra(EXTRA_SIGNALS).orEmpty(),
        )
    }
}
