package com.example.capstone.data

import android.content.Context
import androidx.core.content.edit

/** 앱을 다시 켜도 유지해야 하는 서버 ID 들 (아이 ID, 진행 중인 세션 ID) */
class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("capstone", Context.MODE_PRIVATE)

    var childId: Long?
        get() = prefs.getLong(KEY_CHILD_ID, -1).takeIf { it > 0 }
        set(value) = prefs.edit { if (value == null) remove(KEY_CHILD_ID) else putLong(KEY_CHILD_ID, value) }

    var sessionId: Long?
        get() = prefs.getLong(KEY_SESSION_ID, -1).takeIf { it > 0 }
        set(value) = prefs.edit { if (value == null) remove(KEY_SESSION_ID) else putLong(KEY_SESSION_ID, value) }

    var sessionStartedAt: Long?
        get() = prefs.getLong(KEY_SESSION_STARTED_AT, -1).takeIf { it > 0 }
        set(value) = prefs.edit { if (value == null) remove(KEY_SESSION_STARTED_AT) else putLong(KEY_SESSION_STARTED_AT, value) }

    // ── 처음 시작 흐름 (A1~A5) ──
    // TODO: 회원가입/로그인/워치 연결 API가 생기면 토큰·기기 ID 저장으로 바꾸기

    var guardianEmail: String?
        get() = prefs.getString(KEY_GUARDIAN_EMAIL, null)
        set(value) = prefs.edit { if (value == null) remove(KEY_GUARDIAN_EMAIL) else putString(KEY_GUARDIAN_EMAIL, value) }

    var guardianName: String?
        get() = prefs.getString(KEY_GUARDIAN_NAME, null)
        set(value) = prefs.edit { if (value == null) remove(KEY_GUARDIAN_NAME) else putString(KEY_GUARDIAN_NAME, value) }

    var watchPaired: Boolean
        get() = prefs.getBoolean(KEY_WATCH_PAIRED, false)
        set(value) = prefs.edit { putBoolean(KEY_WATCH_PAIRED, value) }

    var consentAgreed: Boolean
        get() = prefs.getBoolean(KEY_CONSENT_AGREED, false)
        set(value) = prefs.edit { putBoolean(KEY_CONSENT_AGREED, value) }

    /** A5 평소 상태 측정을 시작한 시각 (epoch ms) */
    var baselineStartedAt: Long?
        get() = prefs.getLong(KEY_BASELINE_STARTED_AT, -1).takeIf { it > 0 }
        set(value) = prefs.edit { if (value == null) remove(KEY_BASELINE_STARTED_AT) else putLong(KEY_BASELINE_STARTED_AT, value) }

    var baselineDone: Boolean
        get() = prefs.getBoolean(KEY_BASELINE_DONE, false)
        set(value) = prefs.edit { putBoolean(KEY_BASELINE_DONE, value) }

    private companion object {
        const val KEY_GUARDIAN_EMAIL = "guardian_email"
        const val KEY_GUARDIAN_NAME = "guardian_name"
        const val KEY_WATCH_PAIRED = "watch_paired"
        const val KEY_CONSENT_AGREED = "consent_agreed"
        const val KEY_BASELINE_STARTED_AT = "baseline_started_at"
        const val KEY_BASELINE_DONE = "baseline_done"
        const val KEY_CHILD_ID = "child_id"
        const val KEY_SESSION_ID = "session_id"
        const val KEY_SESSION_STARTED_AT = "session_started_at"
    }
}
