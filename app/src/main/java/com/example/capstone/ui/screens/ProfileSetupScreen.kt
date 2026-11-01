package com.example.capstone.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.ProfileOptions
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.AppTextField
import com.example.capstone.ui.components.ChipFlow
import com.example.capstone.ui.components.LabeledTextField
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme

/** 01. 아이 프로필 등록 */
@Composable
fun ProfileSetupScreen(
    initialProfile: ChildProfile,
    onSave: (ChildProfile) -> Unit,
    onBack: (() -> Unit)? = null,
) {
    var profile by remember { mutableStateOf(initialProfile) }

    ScreenLayout(
        header = { AppHeader(title = "아이 프로필 등록", onBack = onBack) },
        contentSpacing = 10.dp,
        bottomButtons = {
            PrimaryButton(
                text = "저장하고 시작하기",
                enabled = profile.name.isNotBlank(),
                onClick = { onSave(profile) },
            )
        },
    ) {
        Text("나중에 수정할 수 있어요.", style = AppType.description)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LabeledTextField(
                label = "아이 이름(별명)",
                value = profile.name,
                onValueChange = { profile = profile.copy(name = it) },
                placeholder = "예: 하늘",
                modifier = Modifier.weight(1f),
            )
            LabeledTextField(
                label = "나이",
                value = profile.age,
                onValueChange = { input -> profile = profile.copy(age = input.filter(Char::isDigit).take(2)) },
                placeholder = "만 6세",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }

        ChipGroup(
            label = "의사소통 방식 (복수 선택)",
            options = ProfileOptions.communicationMethods,
            selected = profile.communicationMethods,
            onToggle = { profile = profile.copy(communicationMethods = profile.communicationMethods.toggle(it)) },
        )

        LabeledTextField(
            label = "선호하는 활동",
            value = profile.preferredActivities,
            onValueChange = { profile = profile.copy(preferredActivities = it) },
            placeholder = "예: 블록 쌓기, 노래 듣기",
        )

        ChipGroup(
            label = "불편해하는 자극 (복수 선택)",
            options = ProfileOptions.discomfortStimuli,
            selected = profile.discomfortStimuli,
            onToggle = { profile = profile.copy(discomfortStimuli = profile.discomfortStimuli.toggle(it)) },
        )

        ChipGroup(
            label = "평소 관찰되는 불편 신호 (복수 선택)",
            options = ProfileOptions.discomfortSignals,
            selected = profile.discomfortSignals,
            onToggle = { profile = profile.copy(discomfortSignals = profile.discomfortSignals.toggle(it)) },
        )
        if (ProfileOptions.CUSTOM_SIGNAL in profile.discomfortSignals) {
            AppTextField(
                value = profile.customSignal,
                onValueChange = { profile = profile.copy(customSignal = it) },
                placeholder = "불편 신호를 직접 적어 주세요",
            )
        }

        LabeledTextField(
            label = "전문가에게 안내받은 대응 방법 (선택)",
            value = profile.expertGuidance,
            onValueChange = { profile = profile.copy(expertGuidance = it) },
            placeholder = "예: 작업치료사가 알려준 방법",
            height = 64.dp,
            singleLine = false,
        )
        Spacer(Modifier.height(3.dp))
    }
}

@Composable
private fun ChipGroup(
    label: String,
    options: List<String>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = AppType.label)
        ChipFlow(options = options, selected = selected, onToggle = onToggle)
    }
}

private fun Set<String>.toggle(item: String): Set<String> = if (item in this) this - item else this + item

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ProfileSetupScreenPreview() {
    CapstoneTheme { ProfileSetupScreen(initialProfile = ChildProfile(), onSave = {}) }
}
