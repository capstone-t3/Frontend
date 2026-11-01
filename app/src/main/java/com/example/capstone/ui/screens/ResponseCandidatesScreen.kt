package com.example.capstone.ui.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.ActionCandidate
import com.example.capstone.ui.components.ActionCard
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.InfoCard
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme

/** 07. 대응 후보 (근거가 충분할 때) */
@Composable
fun ResponseCandidatesScreen(
    situationSummary: String?,
    candidates: List<ActionCandidate>,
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
        Text("해볼 수 있는 방법", style = AppType.sectionTitle)
        candidates.forEach { ActionCard(it) }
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
