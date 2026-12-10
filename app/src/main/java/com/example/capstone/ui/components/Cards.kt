package com.example.capstone.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.capstone.model.BasicSupport
import com.example.capstone.model.CandidateRating
import com.example.capstone.ui.theme.Ink
import com.example.capstone.ui.theme.SurfaceMuted
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.capstone.model.ActionCandidate
import com.example.capstone.model.RecordItem
import com.example.capstone.model.TagTone
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.BorderGray
import com.example.capstone.ui.theme.SurfaceWhite
import com.example.capstone.ui.theme.Primary

private val CardShape = RoundedCornerShape(12.dp)

/** RecordRow: 날짜 + 상황 제목 + 결과 태그 */
@Composable
fun RecordRow(
    record: RecordItem,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    var m = modifier
        .fillMaxWidth()
        .clip(CardShape)
        .background(SurfaceWhite)
        .border(1.dp, BorderGray, CardShape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(
        m.padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(record.dateTime, style = AppType.caption)
            Text(record.title, style = AppType.bodyMedium)
        }
        ResultTag(record.result.label, record.result.tone)
    }
}

/** ActionCard: 대응 후보 1개 (제목, 설명, 근거·조건 태그) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActionCard(
    candidate: ActionCandidate,
    modifier: Modifier = Modifier,
    /** 이 후보에 대한 보호자 평가 (없으면 아직 안 누름) */
    rating: CandidateRating? = null,
    /** null 이거나 서버 후보 ID 가 없으면 평가 버튼 숨김 */
    onRate: ((CandidateRating) -> Unit)? = null,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(SurfaceWhite)
            .border(1.dp, BorderGray, CardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(candidate.title, style = AppType.sectionTitle)
        Text(candidate.description, style = AppType.description)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (candidate.evidence.isNotBlank()) {
                ResultTag("근거: ${candidate.evidence}", TagTone.Positive)
            }
            if (candidate.condition.isNotBlank()) {
                ResultTag("조건: ${candidate.condition}", TagTone.Neutral)
            }
        }
        // 영상 버튼: 서버가 videoLink 를 준 후보만 (예: 팽이 돌리기, 티니핑 영상)
        val videoUrl = candidate.videoUrl
        if (videoUrl != null) {
            val uriHandler = LocalUriHandler.current
            val context = LocalContext.current
            PillButton(
                text = "▶ ${candidate.videoLabel ?: "영상 보기"}",
                selected = false,
                modifier = Modifier.padding(top = 4.dp),
                onClick = {
                    runCatching { uriHandler.openUri(videoUrl) }.onFailure {
                        Toast.makeText(context, "영상을 열 수 없어요.", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
        if (onRate != null && candidate.serverId != null) {
            Row(
                Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton(
                    text = "도움됐어요",
                    selected = rating == CandidateRating.HELPED,
                    onClick = { onRate(CandidateRating.HELPED) },
                )
                PillButton(
                    text = "도움 안됐어요",
                    selected = rating == CandidateRating.DID_NOT_HELP,
                    onClick = { onRate(CandidateRating.DID_NOT_HELP) },
                )
            }
        }
    }
}

/** 09 대응 결과: 해 본 후보 1개에 "도움됐어요/도움 안됐어요" 평가 (서버 후보 ID 가 없으면 표시 안 함) */
@Composable
fun CandidateRatingCard(
    candidate: ActionCandidate,
    rating: CandidateRating?,
    onRate: (CandidateRating) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (candidate.serverId == null) return
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(SurfaceWhite)
            .border(1.dp, BorderGray, CardShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(candidate.title, style = AppType.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(
                text = "도움됐어요",
                selected = rating == CandidateRating.HELPED,
                onClick = { onRate(CandidateRating.HELPED) },
            )
            PillButton(
                text = "도움 안됐어요",
                selected = rating == CandidateRating.DID_NOT_HELP,
                onClick = { onRate(CandidateRating.DID_NOT_HELP) },
            )
        }
    }
}

/** 카드 안의 작은 둥근 버튼. selected 면 검정 배경 */
@Composable
private fun PillButton(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (selected) Primary else SurfaceWhite)
            .border(1.dp, if (selected) Primary else BorderGray, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppType.captionMedium.copy(color = Ink))
    }
}

/** 기본 대응 카드: 맞춤 후보가 없거나 만드는 중에도 보호자가 바로 할 수 있는 것 */
@Composable
fun BasicSupportCard(support: BasicSupport, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(SurfaceMuted)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(support.title, style = AppType.sectionTitle)
        support.actions.forEach { Text("· $it", style = AppType.body) }
        support.confirmationQuestion?.let {
            Text("확인해 볼 점", style = AppType.captionMedium, modifier = Modifier.padding(top = 4.dp))
            Text(it, style = AppType.body)
        }
    }
}
