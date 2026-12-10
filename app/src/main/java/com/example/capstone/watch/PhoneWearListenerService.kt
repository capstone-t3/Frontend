package com.example.capstone.watch

import com.google.android.gms.wearable.MessageEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import android.content.Context
import android.util.Log
import com.example.capstone.data.remote.ApiClient
import com.example.capstone.data.remote.IncidentRecordingRequest
import com.example.capstone.recording.RecordingFiles
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.time.Instant

/**
 * 워치가 보낸 감지 직전 녹음(m4a)을 받아 POST /events/{eventId}/audio/recordings 로 올린다.
 * 워치가 60초마다 보내는 생체신호 요약도 받는다 (04 그래프).
 * 앱이 꺼져 있어도 시스템이 이 서비스를 깨워 준다 (AndroidManifest 의 CHANNEL_EVENT / MESSAGE_RECEIVED).
 */
class PhoneWearListenerService : WearableListenerService() {
    override fun onChannelOpened(channel: ChannelClient.Channel) {
        val info = WatchProtocol.parseAudioPath(channel.path) ?: return
        WatchAudioUploader.receive(applicationContext, channel, info)
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WatchProtocol.SENSOR_WINDOW) return
        val window = WatchProtocol.parseSensorWindow(event.data) ?: return
        Log.i("WatchSensor", "세션 ${window.sessionId} 윈도우 ${window.index + 1}: HR ${window.hrMean} EDA ${window.edaMean} 움직임 ${window.accStd}")
        WatchSensorWindows.emit(window)
    }
}

/** 워치에서 받은 60초 생체신호 요약 → 화면(AppViewModel)이 모아서 04 그래프로 */
object WatchSensorWindows {
    private val _flow = MutableSharedFlow<WatchProtocol.SensorWindow>(extraBufferCapacity = 32)
    val flow: SharedFlow<WatchProtocol.SensorWindow> = _flow.asSharedFlow()

    fun emit(window: WatchProtocol.SensorWindow) {
        _flow.tryEmit(window)
    }
}

object WatchAudioUploader {
    private const val TAG = "WatchAudio"
    private const val UPLOAD_RETRIES = 3

    // 서비스가 콜백 뒤에 바로 내려가도 업로드는 끝까지 하도록 프로세스 단위 scope 사용
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun receive(context: Context, channel: ChannelClient.Channel, info: WatchProtocol.AudioClipInfo) = scope.launch {
        val client = Wearable.getChannelClient(context)
        // 업로드 뒤에도 남겨 둠 → 06/07 화면에서 하이라이트 구간 재생 (RecordingFiles.prune 이 오래된 것 정리)
        val file = RecordingFiles.watchFile(context, info.eventId)
        try {
            client.getInputStream(channel).await().use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            Log.i(TAG, "event ${info.eventId}: 워치 녹음 수신 ${file.length() / 1024}KB")
        } catch (e: Exception) {
            Log.e(TAG, "event ${info.eventId}: 워치 녹음 수신 실패", e)
            file.delete()
            return@launch
        } finally {
            runCatching { client.close(channel).await() }
        }
        // 워치에서 녹음 확보 확인 → 서버 녹음 확보 요청에 ACK (업로드와 별개)
        if (file.length() > 0) CaptureDispatcher.onWatchAudio(info)
        if (!upload(file, info)) file.delete() // 서버에 없는 녹음은 하이라이트도 없으니 지움
    }

    /** 업로드 성공이면 true */
    private suspend fun upload(file: File, info: WatchProtocol.AudioClipInfo): Boolean {
        if (file.length() == 0L) {
            Log.w(TAG, "event ${info.eventId}: 빈 녹음이라 올리지 않음")
            return false
        }
        val metadata = IncidentRecordingRequest(
            sessionId = info.sessionId,
            recordingStartedAt = Instant.ofEpochMilli(info.startMs).toString(),
            recordingEndedAt = Instant.ofEpochMilli(info.endMs).toString(),
        )
        repeat(UPLOAD_RETRIES) { attempt ->
            try {
                val part = MultipartBody.Part.createFormData(
                    "file",
                    file.name,
                    file.asRequestBody("audio/mp4".toMediaType()),
                )
                ApiClient.api.uploadIncidentRecording(info.eventId, part, ApiClient.jsonPart(metadata))
                Log.i(TAG, "event ${info.eventId}: 워치 녹음 업로드 완료")
                return true
            } catch (e: Exception) {
                Log.w(TAG, "event ${info.eventId}: 업로드 실패 (${attempt + 1}/$UPLOAD_RETRIES)", e)
                delay(3_000L * (attempt + 1))
            }
        }
        return false
    }
}
