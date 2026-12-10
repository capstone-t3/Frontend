package com.example.capstone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capstone.model.BasicSupport
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.BasicSupportCard
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.SurfaceMuted
import com.example.capstone.ui.theme.TextSecondary

/** 08. 정보 부족 안내 (근거가 부족하면 대응 후보를 보여주지 않음) */
@Composable
fun InsufficientInfoScreen(
    /** 서버가 맞춤 후보를 보류한 이유. 있으면 "정보 부족" 대신 이 이유를 보여줌 */
    withheldReason: String? = null,
    /** 맞춤 후보가 없어도 바로 할 수 있는 기본 대응 */
    basicSupport: BasicSupport? = null,
    /** 서버가 보호자에게 되묻는 질문. "정보 더 입력하기"에서 이 질문에 답하면 후보를 다시 만든다 */
    questions: List<String> = emptyList(),
    onBack: () -> Unit,
    onAddMoreInfo: () -> Unit,
    onSaveAndClose: () -> Unit,
) {
    ScreenLayout(
        header = { AppHeader(title = "대응 후보", onBack = onBack) },
        horizontalAlignment = Alignment.CenterHorizontally,
        bottomButtons = {
            PrimaryButton(text = "정보 더 입력하기", onClick = onAddMoreInfo)
            SecondaryButton(text = "기록만 저장하고 닫기", onClick = onSaveAndClose)
        },
    ) {
        // 기본 대응이 있으면 위쪽 여백을 줄여 카드가 한 화면에 보이게
        Spacer(Modifier.height(if (basicSupport != null) 16.dp else 60.dp))
        Box(
            Modifier
                .size(if (basicSupport != null) 72.dp else 100.dp)
                .background(SurfaceMuted, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("?", style = AppType.title.copy(fontSize = 44.sp, color = TextSecondary))
        }
        Text(
            if (withheldReason != null) "맞춤 대응 후보를\n아직 드리기 어려워요"
            else "상황 정보가 부족해서\n대응 후보를 드리기 어려워요",
            style = AppType.title,
            textAlign = TextAlign.Center,
        )
        Text(
            withheldReason ?: "잘못된 안내를 드리지 않기 위해 근거가 충분할 때만 안내해요.",
            style = AppType.bodySecondary,
            textAlign = TextAlign.Center,
        )
        if (questions.isNotEmpty()) QuestionCard(questions)
        if (basicSupport != null) BasicSupportCard(basicSupport)
    }
}

/** 보호자가 "정보 더 입력하기"에서 답하면 되는 질문 */
@Composable
private fun QuestionCard(questions: List<String>) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceMuted)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("이 질문에 답해 주시면 다시 찾아볼게요", style = AppType.captionMedium)
        questions.forEach { Text(it, style = AppType.sectionTitle) }
    }
}

/** 08-1. 대응 후보 생성 실패 (서버 오류). 정보 부족과 구분해서 다시 시도할 수 있게 한다 */
@Composable
fun GuidanceFailedScreen(
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSaveAndClose: () -> Unit,
) {
    ScreenLayout(
        header = { AppHeader(title = "대응 후보", onBack = onBack) },
        horizontalAlignment = Alignment.CenterHorizontally,
        bottomButtons = {
            PrimaryButton(text = "다시 시도", onClick = onRetry)
            SecondaryButton(text = "기록만 저장하고 닫기", onClick = onSaveAndClose)
        },
    ) {
        Spacer(Modifier.height(60.dp))
        Box(
            Modifier
                .size(100.dp)
                .background(SurfaceMuted, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("!", style = AppType.title.copy(fontSize = 44.sp, color = TextSecondary))
        }
        Text(
            "대응 후보를 만들지 못했어요",
            style = AppType.title,
            textAlign = TextAlign.Center,
        )
        Text(
            "잠시 서버가 응답하지 않았어요. 입력하신 내용은 저장되어 있으니 다시 시도해 주세요.",
            style = AppType.bodySecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun InsufficientInfoScreenPreview() {
    CapstoneTheme {
        InsufficientInfoScreen(
            withheldReason = "첫 대응을 고르는 데 필요한 상황을 확인해 주세요.",
            questions = listOf("성우가 무엇을 원해서 화가 났나요?"),
            onBack = {}, onAddMoreInfo = {}, onSaveAndClose = {},
        )
    }
}
