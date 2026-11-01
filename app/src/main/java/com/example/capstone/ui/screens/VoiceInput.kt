package com.example.capstone.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.capstone.ui.components.AppTextField
import com.example.capstone.ui.components.SpeakButton
import com.example.capstone.ui.theme.AppType

/**
 * 06·09 화면에서 같이 쓰는 음성 입력 영역:
 * 말하기 버튼 + 안내 문구 + "입력된 내용"(STT 결과, 직접 수정 가능)
 */
@Composable
internal fun VoiceInputSection(
    transcript: String,
    onTranscriptChange: (String) -> Unit,
    isListening: Boolean,
    onSpeakClick: () -> Unit,
    transcriptHeight: Dp,
) {
    SpeakButton(isListening = isListening, onClick = onSpeakClick)
    Text("버튼을 누르고 말하면 글로 바뀌어요. 고칠 수 있어요.", style = AppType.caption)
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
