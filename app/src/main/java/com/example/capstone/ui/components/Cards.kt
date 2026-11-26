package com.example.capstone.ui.components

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
fun ActionCard(candidate: ActionCandidate, modifier: Modifier = Modifier) {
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
    }
}
