package com.example.capstone.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.InfoCard
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme

/** 09. 대응 결과 입력 (음성) */
@Composable
fun ResponseResultScreen(
    transcript: String,
    onTranscriptChange: (String) -> Unit,
    isListening: Boolean,
    onSpeakClick: () -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    ScreenLayout(
        header = { AppHeader(title = "대응 결과", onBack = onBack) },
        bottomButtons = {
            PrimaryButton(text = "기록 저장", enabled = transcript.isNotBlank(), onClick = onSave)
        },
    ) {
        Text("어떻게 대응하셨나요?", style = AppType.question)
        Text("해 본 방법과, 효과가 있었던 것·없었던 것을 함께 말해 주세요.", style = AppType.description)
        InfoCard(
            label = "말하기 예시",
            body = "\"조용한 곳으로 옮겼더니 진정됐고, 좋아하는 물건을 줘 봤는데 효과가 없었어요.\"",
            padding = 14.dp,
        )
        VoiceInputSection(
            transcript = transcript,
            onTranscriptChange = onTranscriptChange,
            isListening = isListening,
            onSpeakClick = onSpeakClick,
            transcriptHeight = 150.dp,
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ResponseResultScreenPreview() {
    CapstoneTheme {
        ResponseResultScreen(
            transcript = "",
            onTranscriptChange = {},
            isListening = false,
            onSpeakClick = {},
            onSave = {},
            onBack = {},
        )
    }
}
