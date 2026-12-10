package com.example.capstone.wear.recording

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import com.example.capstone.wear.BuildConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * [디버그 전용] 에뮬레이터 시연용 테스트 음성.
 * 워치 에뮬레이터가 PC 마이크를 못 쓰는 환경에서도 녹음 → 음성 인식 → 하이라이트 → 상황 요약을 확인할 수 있게,
 * 마이크로 읽은 소리 대신 assets/[ASSET_FILE] 을 녹음 버퍼에 넣는다.
 *   - geumjjogi.m4a : 실제 녹음한 아이·보호자 대화 (약 95초, 금쪽이.m4a)
 *   - geumjjogi_clear.m4a : 위 파일의 29.5초~ (시장 소음 인트로 제거) + 잡음 제거·음량 평준화 (약 65초).
 *     원본은 음성 인식이 앞부분("할머니 안녕하세요… 화나 화나")을 자주 빠뜨려 발표 데모는 이 파일을 쓴다.
 *   - demo_dialogue.wav : TTS 대화 (약 34초, tools/make_demo_dialogue.ps1 로 생성)
 * wav(16kHz mono 16bit) 는 그대로, m4a/mp3 등은 기기에서 디코딩해 16kHz mono 로 바꿔 쓴다.
 * 관찰 시작 [START_MS] 뒤에 대화가 한 번 나오고, 그 전후는 마이크 소리 그대로다.
 * 대화 앞에 긴 무음이 있으면 음성 인식(whisper)이 앞부분("화나 화나…")을 엉뚱한 말로 바꾸므로 시작 5초에 바로 넣는다 (감지 약 3분 → 녹음 0:00~3:00 안에 0:05~1:40).
 * 서버 AI 감지(약 5분) 흐름에서도 감지 직전 5분 녹음 안에 대화가 그대로 포함된다.
 *
 * 디버그 빌드 + 에뮬레이터에서만 켜진다. 실물 워치·릴리스 빌드는 항상 실제 마이크.
 */
object DemoAudio {
    private const val TAG = "DemoAudio"
    private const val ASSET_FILE = "geumjjogi_clear.m4a"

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

    /** [sampleRate] mono 16bit PCM. 파일이 없거나 읽지 못하면 null */
    fun load(context: Context, sampleRate: Int): ShortArray? = runCatching {
        val data = if (ASSET_FILE.endsWith(".wav", ignoreCase = true)) loadWav(context, sampleRate) else decode(context, sampleRate)
        Log.i(TAG, "테스트 음성 $ASSET_FILE ${data.size / sampleRate}초 준비 (관찰 ${START_MS / 1000}초에 재생)")
        data
    }.onFailure { Log.w(TAG, "테스트 음성 없음: ${it.message}") }.getOrNull()

    /** 테스트 음성 파일(m4a)을 그대로 [dest] 에 복사. wav 는 업로드 형식(m4a)이 아니라 false */
    fun copyAssetTo(context: Context, dest: java.io.File): Boolean = runCatching {
        if (ASSET_FILE.endsWith(".wav", ignoreCase = true)) return false
        context.assets.open(ASSET_FILE).use { input -> dest.outputStream().use { input.copyTo(it) } }
        true
    }.onFailure { Log.w(TAG, "테스트 음성 복사 실패: ${it.message}") }.getOrDefault(false)

    /** 16kHz mono 16bit wav */
    private fun loadWav(context: Context, sampleRate: Int): ShortArray {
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
        return requireNotNull(data) { "data 청크 없음" }
    }

    /** m4a(AAC)·mp3 등 → MediaCodec 으로 디코딩 → 채널 평균(mono) → [sampleRate] 로 선형 리샘플 */
    private fun decode(context: Context, sampleRate: Int): ShortArray {
        val extractor = MediaExtractor()
        val codec: MediaCodec
        try {
            context.assets.openFd(ASSET_FILE).use { extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val track = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(format, null, null, 0)
        } catch (e: Exception) {
            extractor.release()
            throw e
        }
        var srcRate = 0
        var channels = 1
        val mono = java.io.ByteArrayOutputStream() // 원래 샘플레이트의 mono 16bit
        try {
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            while (true) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val n = extractor.readSampleData(codec.getInputBuffer(inIdx)!!, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    srcRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (outIdx >= 0) {
                    if (srcRate == 0) {
                        srcRate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    val out = codec.getOutputBuffer(outIdx)!!.order(ByteOrder.LITTLE_ENDIAN)
                    out.position(info.offset)
                    val frames = info.size / 2 / channels
                    val tmp = ByteArray(frames * 2)
                    for (f in 0 until frames) {
                        var sum = 0
                        for (c in 0 until channels) sum += out.short.toInt()
                        val v = sum / channels
                        tmp[f * 2] = v.toByte()
                        tmp[f * 2 + 1] = (v shr 8).toByte()
                    }
                    mono.write(tmp)
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            extractor.release()
        }
        val srcBuf = ByteBuffer.wrap(mono.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val src = ShortArray(srcBuf.remaining()).also { srcBuf.get(it) }
        if (srcRate == sampleRate || src.isEmpty()) return src
        val outLen = (src.size.toLong() * sampleRate / srcRate).toInt()
        return ShortArray(outLen) { i ->
            val pos = i.toDouble() * srcRate / sampleRate
            val i0 = pos.toInt().coerceAtMost(src.size - 1)
            val i1 = (i0 + 1).coerceAtMost(src.size - 1)
            val t = pos - i0
            (src[i0] * (1 - t) + src[i1] * t).toInt().toShort()
        }
    }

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
