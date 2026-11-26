package com.example.capstone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.CodeInput
import com.example.capstone.ui.components.NumberedStep
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.SurfaceMuted

private const val CODE_LENGTH = 6

/** A3. 워치 연결 (페어링): 워치(W2)에 뜬 6자리 코드를 입력 */
@Composable
fun WatchPairingScreen(
    onSubmitCode: (String) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    var code by rememberSaveable { mutableStateOf("") }

    ScreenLayout(
        header = { AppHeader(title = "워치 연결", onBack = onBack) },
        contentSpacing = 16.dp,
        bottomButtons = {
            PrimaryButton(
                text = "다음 · 아이 프로필 등록",
                enabled = code.length == CODE_LENGTH,
                onClick = { onSubmitCode(code) },
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceMuted)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("워치에서 시작해 주세요", style = AppType.sectionTitle)
            NumberedStep(1, "워치에서 ‘기기 연결 시작’을 눌러요")
            NumberedStep(2, "워치에 나온 6자리 코드를 아래에 입력해요")
        }
        Text("인증 코드", style = AppType.label)
        CodeInput(code = code, onCodeChange = { code = it }, length = CODE_LENGTH)
        Text(
            "코드는 몇 분 안에 사라져요. 시간이 지나면 워치에서 다시 시작해 주세요.",
            style = AppType.caption,
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun WatchPairingScreenPreview() {
    CapstoneTheme { WatchPairingScreen(onSubmitCode = {}, onBack = {}) }
}
