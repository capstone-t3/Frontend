package com.example.capstone.watch

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 폰 → 워치 명령 전송 (MessageClient).
 * 보낸 순서대로 전달되도록 큐 하나로 차례대로 보낸다 (예: 감지 녹음 요청 → 세션 종료).
 * 페어링된 워치가 없으면 보내지 않고 onResult(0) 을 부른다.
 */
object WatchLink {
    private const val TAG = "WatchLink"

    private class Outgoing(val context: Context, val path: String, val data: String, val onResult: (Int) -> Unit)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Outgoing>(Channel.UNLIMITED).also { q ->
        scope.launch { for (msg in q) deliver(msg) }
    }

    /** 관찰 세션 시작 → 워치 녹음 시작. 같은 세션으로 여러 번 보내도 워치는 한 번만 시작한다 */
    fun startSession(context: Context, sessionId: Long, sessionStartedAtMs: Long, onResult: (Int) -> Unit = {}) =
        enqueue(context, WatchProtocol.SESSION_START, "$sessionId,$sessionStartedAtMs", onResult)

    /** 감지 이벤트 → 워치가 감지 직전 녹음을 잘라 폰으로 보냄 ([PhoneWearListenerService] 가 받아 업로드) */
    fun capture(context: Context, eventId: Long, detectedAtMs: Long, onResult: (Int) -> Unit = {}) =
        enqueue(context, WatchProtocol.SESSION_CAPTURE, "$eventId,$detectedAtMs", onResult)

    /** 관찰 세션 종료 → 워치 녹음 종료 */
    fun endSession(context: Context) = enqueue(context, WatchProtocol.SESSION_END, "")

    private fun enqueue(context: Context, path: String, data: String, onResult: (Int) -> Unit = {}) {
        queue.trySend(Outgoing(context.applicationContext, path, data, onResult))
    }

    private suspend fun deliver(msg: Outgoing) {
        val sent = try {
            val nodes = Wearable.getNodeClient(msg.context).connectedNodes.await()
            val client = Wearable.getMessageClient(msg.context)
            nodes.count { node ->
                runCatching { client.sendMessage(node.id, msg.path, msg.data.toByteArray()).await() }
                    .onFailure { Log.w(TAG, "${msg.path} → ${node.displayName} 실패", it) }
                    .isSuccess
            }
        } catch (e: Exception) {
            // Wear OS 앱/Play 서비스가 없는 폰 등
            Log.w(TAG, "${msg.path} 전송 실패", e)
            0
        }
        Log.i(TAG, "${msg.path} (${msg.data}) → 워치 ${sent}대")
        withContext(Dispatchers.Main) { msg.onResult(sent) }
    }
}
