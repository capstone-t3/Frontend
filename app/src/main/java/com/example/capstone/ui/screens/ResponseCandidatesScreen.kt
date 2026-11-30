package com.example.capstone.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.AudioHighlight
import com.example.capstone.model.CandidateRating
import com.example.capstone.ui.components.ActionCard
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.HighlightPlayerCard
import com.example.capstone.ui.components.InfoCard
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme
import java.io.File

/** 07. 대응 후보 (근거가 충분할 때) */
@Composable
fun ResponseCandidatesScreen(
    situationSummary: String?,
    /** 다시 들어볼 녹음 구간 + 폰에 있는 녹음 파일. 둘 다 있어야 재생 카드 표시 */
    highlight: AudioHighlight? = null,
    highlightFile: File? = null,
    candidates: List<ActionCandidate>,
    /** 서버 후보 ID → 보호자 평가 */
    ratings: Map<Long, CandidateRating> = emptyMap(),
    onRate: ((ActionCandidate, CandidateRating) -> Unit)? = null,
    onBack: () -> Unit,
    onResponded: () -> Unit,
) {
    ScreenLayout(
        header = { AppHeader(title = "대응 후보", onBack = onBack) },
        contentSpacing = 12.dp,
        bottomButtons = { PrimaryButton(text = "대응했어요", onClick = onResponded) },
    ) {
        if (!situationSummary.isNullOrBlank()) {
            InfoCard(label = "상황 요약", body = situationSummary)
        }
        if (highlight != null && highlightFile != null) {
            HighlightPlayerCard(file = highlightFile, highlight = highlight)
        }
        Text("해볼 수 있는 방법", style = AppType.sectionTitle)
        candidates.forEach { c ->
            ActionCard(
                candidate = c,
                rating = c.serverId?.let(ratings::get),
                onRate = onRate?.let { rate -> { rating -> rate(c, rating) } },
            )
        }
        Text(
            "스트레스 여부와 원인을 확정하지 않으며 진단·치료를 대신하지 않아요.",
            style = AppType.caption,
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ResponseCandidatesScreenPreview() {
    CapstoneTheme {
        ResponseCandidatesScreen(
            situationSummary = null,
            candidates = emptyList(),
            onBack = {},
            onResponded = {},
        )
    }
}
