package com.example.capstone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.ConsentCheckRow
import com.example.capstone.ui.components.NumberedStep
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AlertBg
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme

/** A4. 첫 사용 안내 · 동의 (동의 문구는 예시 — 법적 검토 필요) */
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
        header = { AppHeader(title = "첫 사용 안내", onBack = onBack) },
        contentSpacing = 12.dp,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        bottomButtons = {
            PrimaryButton(text = "동의하고 15분 측정 시작", enabled = allAgreed, onClick = onAgreeAndStart)
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(AlertBg)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("처음 한 번, 15분이 필요해요", style = AppType.title.copy(fontSize = 16.sp))
            Text(
                "아이가 편안한 상태에서 워치를 15분 이상 착용해 주세요. 이 시간으로 아이의 평소 상태를 파악해요. " +
                    "이 과정이 끝나야 관찰 세션을 시작할 수 있어요.",
                style = AppType.description.copy(color = AppType.body.color),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberedStep(1, "아이가 편안할 때 워치를 착용해요")
            NumberedStep(2, "시작 후 최소 15분 이상 착용해요")
            NumberedStep(3, "종료하면 녹음과 스트레스 감지가 함께 끝나요")
        }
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
