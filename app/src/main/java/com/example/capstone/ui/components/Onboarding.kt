package com.example.capstone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capstone.model.StatusValue
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.BorderGray
import com.example.capstone.ui.theme.Ink
import com.example.capstone.ui.theme.PositiveText
import com.example.capstone.ui.theme.SurfaceMuted
import com.example.capstone.ui.theme.SurfaceWhite
import com.example.capstone.ui.theme.TextDisabled
import com.example.capstone.ui.theme.TextSecondary

/** Step: 검정 원 번호(22) + 설명 */
@Composable
fun NumberedStep(number: Int, text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(22.dp)
                .background(Ink, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                number.toString(),
                style = AppType.caption.copy(color = SurfaceWhite, fontWeight = FontWeight.Bold),
            )
        }
        Text(text, style = AppType.body, modifier = Modifier.weight(1f))
    }
}

/** Check: 체크박스(22) + 제목/(필수) 표시/설명 */
@Composable
fun ConsentCheckRow(
    title: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    required: Boolean = false,
    description: String? = null,
) {
    val boxShape = RoundedCornerShape(5.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(boxShape)
                .background(if (checked) Ink else SurfaceWhite)
                .border(1.dp, if (checked) Ink else BorderGray, boxShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text("✓", style = AppType.body.copy(color = SurfaceWhite, fontWeight = FontWeight.Bold))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (required) {
                    Text(
                        "(필수)",
                        style = AppType.label.copy(color = PositiveText, fontWeight = FontWeight.Bold),
                    )
                }
                Text(title, style = AppType.bodyMedium)
            }
            if (description != null) Text(description, style = AppType.caption)
        }
    }
}

/** CodeRow: 숫자 칸(48×56) 여러 개로 보이는 코드 입력 */
@Composable
fun CodeInput(
    code: String,
    onCodeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    length: Int = 6,
) {
    BasicTextField(
        value = code,
        onValueChange = { input -> onCodeChange(input.filter(Char::isDigit).take(length)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
        decorationBox = {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                repeat(length) { i ->
                    val shape = RoundedCornerShape(8.dp)
                    val isCurrent = i == code.length
                    Box(
                        Modifier
                            .width(48.dp)
                            .height(56.dp)
                            .border(1.dp, if (isCurrent) Ink else BorderGray, shape),
                        contentAlignment = Alignment.Center,
                    ) {
                        code.getOrNull(i)?.let {
                            Text(it.toString(), style = AppType.title.copy(fontSize = 22.sp))
                        }
                    }
                }
            }
        },
    )
}

/** 상태 행: 왼쪽 라벨(회색) · 오른쪽 값(활성=초록) */
@Composable
fun StatusRow(label: String, value: StatusValue) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = AppType.bodySecondary)
        Text(
            value.label,
            style = AppType.bodyMedium.copy(color = if (value.isActive) PositiveText else TextSecondary),
        )
    }
}

/** Track/Bar: 진행 막대 */
@Composable
fun ProgressTrack(progress: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(shape)
            .background(SurfaceMuted)
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(10.dp)
                .clip(shape)
                .background(Ink)
        )
    }
}

/** Button/disabled: 회색 배경 + 회색 글자 (누를 수 없음) */
@Composable
fun DisabledButton(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceMuted),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = AppType.button.copy(color = TextDisabled))
    }
}
