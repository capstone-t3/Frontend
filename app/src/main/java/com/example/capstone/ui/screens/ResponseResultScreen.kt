package com.example.capstone.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.CandidateRating
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.CandidateRatingCard
import com.example.capstone.ui.components.InfoCard
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme

/** 09. 대응 결과 입력: 07 후보별 "도움됐어요/도움 안됐어요" + 음성 기록 */
@Composable
fun ResponseResultScreen(
    transcript: String,
    onTranscriptChange: (String) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    /** 07 에서 보여 준 후보들. 서버 후보 ID 가 있는 것만 평가 카드로 표시 */
    candidates: List<ActionCandidate> = emptyList(),
    /** 서버 후보 ID → 보호자 평가 */
    ratings: Map<Long, CandidateRating> = emptyMap(),
    onRate: ((ActionCandidate, CandidateRating) -> Unit)? = null,
) {
    ScreenLayout(
        header = { AppHeader(title = "대응 결과", onBack = onBack) },
        bottomButtons = {
            PrimaryButton(text = "기록 저장", enabled = transcript.isNotBlank(), onClick = onSave)
        },
    ) {
        val ratable = candidates.filter { it.serverId != null }
        if (onRate != null && ratable.isNotEmpty()) {
            Text("해 본 방법이 도움됐나요?", style = AppType.question)
            Text("해 본 방법만 골라 주세요. 다시 누르면 바뀌어요.", style = AppType.description)
            ratable.forEach { c ->
                CandidateRatingCard(
                    candidate = c,
                    rating = ratings[c.serverId],
                    onRate = { rating -> onRate(c, rating) },
                )
            }
        }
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
            onSave = {},
            onBack = {},
        )
    }
}
