package com.example.capstone.wear.recording

import android.content.Context
import android.util.Log
import com.example.capstone.wear.BuildConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * [디버그 전용] 에뮬레이터 시연용 테스트 음성.
 * 워치 에뮬레이터가 PC 마이크를 못 쓰는 환경에서도 녹음 → 음성 인식 → 하이라이트 → 상황 요약을 확인할 수 있게,
 * 마이크로 읽은 소리 대신 assets/[ASSET_FILE] (아이·보호자 대화, tools/make_demo_dialogue.ps1 로 생성)을 녹음 버퍼에 넣는다.
 * 관찰 시작 [START_MS] 뒤에 대화(약 44초)가 한 번 나오고, 그 전후는 마이크 소리 그대로다.
 * 빠른 테스트: 관찰 시작 후 50초쯤 지나 디버그 감지 버튼을 누르면 대화 전체가 녹음에 들어간다.
 * 서버 AI 감지(약 5분) 흐름에서도 감지 직전 5분 녹음 안에 대화가 그대로 포함된다.
 *
 * 디버그 빌드 + 에뮬레이터에서만 켜진다. 실물 워치·릴리스 빌드는 항상 실제 마이크.
 */
object DemoAudio {
    private const val TAG = "DemoAudio"
    private const val ASSET_FILE = "demo_dialogue.wav"

    /** 대화가 나오는 시점 (관찰 시작 기준) */
    const val START_MS = 5_000L

    /**
     * 테스트 음성(mp3 대화)을 녹음에 넣을지. false 면 에뮬레이터도 PC 마이크 소리만 녹음한다.
     * PC 마이크를 쓰려면 워치 에뮬레이터를 `emulator -avd <이름> -allow-host-audio` 로 켜야 한다 (없으면 무음).
     */
    const val USE_TEST_AUDIO = false

    /** 디버그 빌드의 에뮬레이터 */
    val isEmulatorDebug: Boolean
        get() = BuildConfig.DEBUG &&
            (android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.FINGERPRINT.contains("generic"))

    /** 디버그 빌드의 에뮬레이터 + [USE_TEST_AUDIO] 일 때만 */
    val enabled: Boolean
        get() = USE_TEST_AUDIO && isEmulatorDebug

    /** 16kHz mono 16bit PCM. 없거나 형식이 다르면 null */
    fun load(context: Context, sampleRate: Int): ShortArray? = runCatching {
        val bytes = context.assets.open(ASSET_FILE).use { it.readBytes() }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WAVE") { "WAV 아님" }
        // 청크를 따라가며 fmt / data 찾기
        var pos = 12
        var rate = 0
        var channels = 0
        var bits = 0
        var data: ShortArray? = null
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val size = buf.getInt(pos + 4)
            val body = pos + 8
            when (id) {
                "fmt " -> {
                    channels = buf.getShort(body + 2).toInt()
                    rate = buf.getInt(body + 4)
                    bits = buf.getShort(body + 14).toInt()
                }
                "data" -> {
                    val n = minOf(size, bytes.size - body) / 2
                    data = ShortArray(n) { buf.getShort(body + it * 2) }
                }
            }
            pos = body + size + (size and 1)
        }
        require(rate == sampleRate && channels == 1 && bits == 16) { "형식 다름: ${rate}Hz ${channels}ch ${bits}bit" }
        data.also { Log.i(TAG, "테스트 음성 ${it!!.size / sampleRate}초 준비 (관찰 ${START_MS / 1000}초에 재생)") }
    }.onFailure { Log.w(TAG, "테스트 음성 없음: ${it.message}") }.getOrNull()

    /**
     * 녹음 중인 한 덩어리를 테스트 음성으로 덮어쓴다.
     * @param chunkStartMs 이 덩어리의 관찰 기준 시작 시각
     */
    fun overlay(chunk: ShortArray, n: Int, demo: ShortArray, chunkStartMs: Long, sampleRate: Int) {
        val startSample = ((chunkStartMs - START_MS) * sampleRate / 1000).toInt()
        for (i in 0 until n) {
            val idx = startSample + i
            if (idx in demo.indices) chunk[i] = demo[idx]
        }
    }
}
