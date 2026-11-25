package com.example.capstone.wear.link

import android.util.Log
import com.example.capstone.wear.recording.WatchRecordingService
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService

/**
 * 폰 앱이 보낸 관찰 세션 명령을 받는다. 워치 앱이 꺼져 있어도 시스템이 깨워 준다 (AndroidManifest).
 */
class WatchMessageService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        Log.i(TAG, "받음 ${event.path} (${String(event.data)}) from ${event.sourceNodeId}")
        when (event.path) {
            WatchProtocol.SESSION_START -> {
                val (sessionId, startedAt) = WatchProtocol.parsePair(event.data) ?: return
                WatchRecordingService.start(this, sessionId, startedAt, event.sourceNodeId)
            }
            WatchProtocol.SESSION_CAPTURE -> {
                val (eventId, detectedAt) = WatchProtocol.parsePair(event.data) ?: return
                WatchRecordingService.capture(this, eventId, detectedAt)
            }
            WatchProtocol.SESSION_END -> WatchRecordingService.stop(this)
        }
    }

    private companion object {
        const val TAG = "WatchMessage"
    }
}
