package com.example.capstone.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.AudioHighlight
import com.example.capstone.ui.components.HighlightPlayerCard
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.InfoCard
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme
import java.io.File

/** 06. 상황 정리 · 음성 입력 */
@Composable
fun SituationInputScreen(
    /** AI가 정리한 상황. 아직 없으면 null → 카드 숨김 */
    aiSummary: String?,
    /** 녹음을 듣고 정리하는 중이면 true → 안내 카드 표시 */
    isSummaryLoading: Boolean = false,
    /** 다시 들어볼 녹음 구간 + 폰에 있는 녹음 파일. 둘 다 있어야 재생 카드 표시 */
    highlight: AudioHighlight? = null,
    highlightFile: File? = null,
    transcript: String,
    onTranscriptChange: (String) -> Unit,
    onShowCandidates: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit,
) {
    ScreenLayout(
        header = { AppHeader(title = "상황 확인", onBack = onBack) },
        bottomButtons = {
            PrimaryButton(text = "대응 후보 보기", onClick = onShowCandidates)
            SecondaryButton(text = "건너뛰기", onClick = onSkip)
        },
    ) {
        if (!aiSummary.isNullOrBlank()) {
            InfoCard(label = "AI가 정리한 상황", body = aiSummary)
        } else if (isSummaryLoading) {
            InfoCard(label = "AI가 정리한 상황", body = "녹음을 듣고 상황을 정리하고 있어요. 1~2분 걸릴 수 있어요.")
        }
        if (highlight != null && highlightFile != null) {
            HighlightPlayerCard(file = highlightFile, highlight = highlight, analyzed = !aiSummary.isNullOrBlank())
        }
        Text("아는 상황을 말로 알려주세요 (선택)", style = AppType.sectionTitle)
        VoiceInputSection(
            transcript = transcript,
            onTranscriptChange = onTranscriptChange,
            transcriptHeight = 96.dp,
        )
        Text("말하기 어렵다면 건너뛰어도 돼요.", style = AppType.description)
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SituationInputScreenPreview() {
    CapstoneTheme {
        SituationInputScreen(
            aiSummary = null,
            transcript = "",
            onTranscriptChange = {},
            onShowCandidates = {},
            onSkip = {},
            onBack = {},
        )
    }
}
