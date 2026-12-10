package com.example.capstone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capstone.model.TagTone
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.BorderGray
import com.example.capstone.ui.theme.Ink
import com.example.capstone.ui.theme.PositiveBg
import com.example.capstone.ui.theme.PositiveText
import com.example.capstone.ui.theme.SurfaceMuted
import com.example.capstone.ui.theme.SurfaceWhite
import com.example.capstone.ui.theme.TextPlaceholder
import com.example.capstone.ui.theme.TextSecondary
import com.example.capstone.ui.theme.Primary
import com.example.capstone.ui.theme.OnPrimary
import com.example.capstone.ui.theme.BorderStrong
import com.example.capstone.ui.theme.AppBackground

private val ButtonShape = RoundedCornerShape(12.dp)

/** Button/primary: 노란 배경 + 갈색 글자, 높이 52 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .clip(ButtonShape)
            .background(Primary)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppType.button.copy(color = OnPrimary))
    }
}

/** Button/secondary: 배경 없음 + 진한 갈색 테두리, 높이 52 */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .alpha(if (enabled) 1f else 0.3f)
            .clip(ButtonShape)
            .border(1.dp, BorderStrong, ButtonShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppType.button)
    }
}

/** Button/말하기: 둥근 테두리 버튼, 높이 56 */
@Composable
fun SpeakButton(
    isListening: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(if (isListening) Primary else AppBackground)
            .border(1.dp, BorderStrong, shape)
            .clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = Ink
        Text("🎤", style = AppType.body.copy(fontSize = 20.sp, color = color))
        Text(if (isListening) "말하기 멈추기" else "말하기", style = AppType.button.copy(color = color))
    }
}

/** Chip: 선택 시 노란 배경, 미선택 시 흰 배경/연노랑 테두리 */
@Composable
fun AppChip(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(20.dp)
    var m = modifier.clip(shape)
    m = if (selected) m.background(Primary) else m.background(SurfaceWhite).border(1.dp, BorderGray, shape)
    if (onClick != null) m = m.clickable(role = Role.Checkbox, onClick = onClick)
    Box(m.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text(label, style = AppType.body.copy(color = Ink))
    }
}

/** 칩 여러 개를 줄바꿈해서 배치 (gap 8) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(
    options: List<String>,
    modifier: Modifier = Modifier,
    selected: Set<String> = emptySet(),
    onToggle: ((String) -> Unit)? = null,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            AppChip(
                label = option,
                selected = option in selected,
                onClick = onToggle?.let { { it(option) } },
            )
        }
    }
}

/** ResultTag: 작은 둥근 태그 (긍정=초록, 중립=연노랑) */
@Composable
fun ResultTag(text: String, tone: TagTone, modifier: Modifier = Modifier) {
    val (bg, fg) = when (tone) {
        TagTone.Positive -> PositiveBg to PositiveText
        TagTone.Neutral -> SurfaceMuted to TextSecondary
    }
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, style = AppType.captionMedium.copy(color = fg))
    }
}

/** 라벨 + 입력창. Figma의 Field/Input 컴포넌트 */
@Composable
fun LabeledTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = AppType.label)
        AppTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            height = height,
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
        )
    }
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        textStyle = AppType.input,
        cursorBrush = SolidColor(Ink),
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .border(1.dp, BorderGray, shape),
        decorationBox = { inner ->
            Box(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)) {
                if (value.isEmpty()) {
                    Text(placeholder, style = AppType.input.copy(color = TextPlaceholder))
                }
                inner()
            }
        },
    )
}

/** 연노랑 배경 정보 카드 (AI 요약, 상황 요약, 말하기 예시 등) */
@Composable
fun InfoCard(
    label: String,
    body: String,
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceMuted)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, style = AppType.captionMedium)
        Text(body, style = AppType.body)
    }
}

/** 빈 목록일 때 보여주는 안내 문구 */
@Composable
fun EmptyMessage(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = AppType.description.copy(color = TextSecondary),
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
    )
}
