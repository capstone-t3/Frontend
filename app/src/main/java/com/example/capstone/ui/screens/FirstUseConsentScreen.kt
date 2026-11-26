package com.example.capstone.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.ConsentCheckRow
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme

/** A4. 이용 동의 (동의 문구는 예시 — 법적 검토 필요) */
private enum class ConsentItem(val title: String, val description: String) {
    BIOSIGNAL("생체신호 수집·이용", "심박, 피부 전도, 움직임 데이터"),
    VOICE("음성 녹음", "관찰 세션 중에만 녹음해요"),
    GUARDIAN("법정대리인 동의", "아동 정보 처리에 대한 보호자 동의"),
}

@Composable
fun FirstUseConsentScreen(
    onAgreeAndStart: () -> Unit,
    onBack: (() -> Unit)? = null,
    initiallyAgreed: Boolean = false,
) {
    var agreed by rememberSaveable {
        mutableStateOf<List<String>>(if (initiallyAgreed) ConsentItem.entries.map { it.name } else emptyList())
    }
    val allAgreed = agreed.size == ConsentItem.entries.size

    ScreenLayout(
        header = { AppHeader(title = "이용 동의", onBack = onBack) },
        contentSpacing = 12.dp,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        bottomButtons = {
            PrimaryButton(text = "동의하고 시작하기", enabled = allAgreed, onClick = onAgreeAndStart)
        },
    ) {
        Text("서비스 이용을 위해 아래 내용에 동의해 주세요.", style = AppType.bodySecondary)
        Text("ⓘ 스트레스 감지와 녹음은 관찰 세션 중에만 작동해요.", style = AppType.captionMedium)
        Text("수집·이용 동의", style = AppType.bodyMedium.copy(fontWeight = FontWeight.Bold))

        ConsentCheckRow(
            title = "전체 동의",
            checked = allAgreed,
            onToggle = {
                agreed = if (allAgreed) emptyList() else ConsentItem.entries.map { it.name }
            },
        )
        ConsentItem.entries.forEach { item ->
            val checked = item.name in agreed
            ConsentCheckRow(
                title = item.title,
                description = item.description,
                required = true,
                checked = checked,
                onToggle = { agreed = if (checked) agreed - item.name else agreed + item.name },
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun FirstUseConsentScreenPreview() {
    CapstoneTheme { FirstUseConsentScreen(onAgreeAndStart = {}, onBack = {}, initiallyAgreed = true) }
}
