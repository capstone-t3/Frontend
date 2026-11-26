package com.example.capstone.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.capstone.ui.components.AppTextField
import com.example.capstone.ui.components.SpeakButton
import com.example.capstone.ui.theme.AppType

/**
 * 06·09 화면에서 같이 쓰는 음성 입력 영역:
 * 말하기 버튼 + 안내 문구 + "입력된 내용"(STT 결과, 직접 수정 가능)
 * 말한 내용은 기존 입력 뒤에 이어 붙는다.
 */
@Composable
internal fun VoiceInputSection(
    transcript: String,
    onTranscriptChange: (String) -> Unit,
    transcriptHeight: Dp,
) {
    val stt = rememberSpeechToText(transcript, onTranscriptChange)

    SpeakButton(isListening = stt.isListening, onClick = stt::toggle)
    Text(
        if (stt.isListening) "듣고 있어요. 말이 끝나면 자동으로 멈춰요."
        else "버튼을 누르고 말하면 글로 바뀌어요. 고칠 수 있어요.",
        style = AppType.caption,
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("입력된 내용", style = AppType.label)
        AppTextField(
            value = transcript,
            onValueChange = onTranscriptChange,
            placeholder = "말씀하신 내용이 여기에 표시돼요.",
            height = transcriptHeight,
            singleLine = false,
        )
    }
}

internal class SpeechToTextState(
    private val context: Context,
    private val currentText: () -> String,
    private val onText: (String) -> Unit,
) {
    var isListening by mutableStateOf(false)
        private set
    internal var requestPermission: () -> Unit = {}

    private var recognizer: SpeechRecognizer? = null
    /** 말하기 시작할 때의 입력 내용. 인식 결과를 이 뒤에 붙인다 */
    private var base = ""

    fun toggle() = if (isListening) stop() else start()

    fun start() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermission()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            toast("이 기기에서는 음성 인식을 사용할 수 없어요.")
            return
        }
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        base = currentText().trimEnd()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        isListening = true
        r.startListening(intent)
    }

    fun stop() {
        recognizer?.stopListening() // 지금까지 말한 내용은 onResults 로 들어옴
        isListening = false
    }

    fun release() {
        recognizer?.destroy()
        recognizer = null
        isListening = false
    }

    private fun applyText(spoken: String?) {
        val text = spoken?.trim().orEmpty()
        if (text.isEmpty()) return
        onText(if (base.isEmpty()) text else "$base $text")
    }

    private fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    private val listener = object : RecognitionListener {
        override fun onPartialResults(partialResults: Bundle?) {
            applyText(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
        }

        override fun onResults(results: Bundle?) {
            applyText(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
            isListening = false
        }

        override fun onError(error: Int) {
            isListening = false
            when (error) {
                // 직접 멈췄을 때 등
                SpeechRecognizer.ERROR_CLIENT -> Unit
                // 아무 말도 안 했거나 못 알아들음
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    toast("말소리를 알아듣지 못했어요. 다시 눌러서 또박또박 말해 주세요.")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    toast("음성 인식에 네트워크 연결이 필요해요.")
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> toast("마이크 권한을 허용해 주세요.")
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> toast("잠시 후 다시 눌러 주세요.")
                else -> toast("음성 인식에 실패했어요. ($error)")
            }
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}

@Composable
internal fun rememberSpeechToText(
    text: String,
    onTextChange: (String) -> Unit,
): SpeechToTextState {
    val context = LocalContext.current
    val latestText by rememberUpdatedState(text)
    val latestOnChange by rememberUpdatedState(onTextChange)
    val state = remember { SpeechToTextState(context, { latestText }, { latestOnChange(it) }) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) state.start()
        else Toast.makeText(context, "음성으로 입력하려면 마이크 권한이 필요해요.", Toast.LENGTH_SHORT).show()
    }
    state.requestPermission = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }

    // 화면을 나가면 인식 중지
    DisposableEffect(state) { onDispose { state.release() } }
    return state
}
