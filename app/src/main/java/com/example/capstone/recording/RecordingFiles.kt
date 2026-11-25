package com.example.capstone.recording

import android.content.Context
import java.io.File

/**
 * 감지 직전 녹음(m4a) 보관소. 업로드한 뒤에도 폰에 남겨 두고, 06/07 화면에서 하이라이트 구간을 재생할 때 쓴다.
 * (서버에 녹음 파일을 내려받는 API 가 없어서 폰에 있는 파일로 재생)
 * 파일은 녹음 클립 시작부터 담겨 있다 → 서버 시간(세션 기준 ms) - clipStartOffsetMs = 파일 안 위치.
 */
object RecordingFiles {
    /** 녹음을 보관하는 기간. 지나면 [prune] 에서 지움 */
    private const val KEEP_DAYS = 7L

    fun dir(context: Context): File = File(context.filesDir, "recordings").apply { mkdirs() }

    /** 폰 마이크로 녹음한 파일 */
    fun phoneFile(context: Context, eventId: Long) = File(dir(context), "event_$eventId.m4a")

    /** 워치에서 받은 파일 */
    fun watchFile(context: Context, eventId: Long) = File(dir(context), "watch_event_$eventId.m4a")

    /** 이 이벤트의 녹음 파일 (없으면 null) */
    fun find(context: Context, eventId: Long): File? =
        listOf(phoneFile(context, eventId), watchFile(context, eventId))
            .firstOrNull { it.isFile && it.length() > 0 }

    /** 오래된 녹음 삭제 */
    fun prune(context: Context) {
        val cutoff = System.currentTimeMillis() - KEEP_DAYS * 24 * 60 * 60 * 1000
        dir(context).listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
    }
}
