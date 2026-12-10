package com.example.capstone.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.AvoidMethod
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.ProfileOptions
import com.example.capstone.model.SupportMethod
import com.example.capstone.ui.components.AppChip
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.AppTextField
import com.example.capstone.ui.components.ChipFlow
import com.example.capstone.ui.components.LabeledTextField
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.BorderGray
import com.example.capstone.ui.theme.CapstoneTheme

/** 01. 아이 프로필 등록 */
@Composable
fun ProfileSetupScreen(
    initialProfile: ChildProfile,
    onSave: (ChildProfile) -> Unit,
    onBack: (() -> Unit)? = null,
    /** 서버에 저장하는 중이면 버튼을 막아 두 번 저장되지 않게 */
    isSaving: Boolean = false,
) {
    var profile by remember { mutableStateOf(initialProfile) }

    ScreenLayout(
        header = { AppHeader(title = "아이 프로필 등록", onBack = onBack) },
        contentSpacing = 10.dp,
        bottomButtons = {
            PrimaryButton(
                text = if (isSaving) "저장 중…" else "저장하고 시작하기",
                // 서버 필수값: 이름, 의사소통 방식 1개 이상
                enabled = !isSaving && profile.name.isNotBlank() && profile.communicationMethods.isNotEmpty(),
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
            label = "말하기 수준 (선택)",
            value = profile.speechLevel,
            onValueChange = { profile = profile.copy(speechLevel = it) },
            placeholder = "예: 짧은 단어로 말해요",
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

        ChipGroup(
            label = "행동 유형 (복수 선택)",
            options = ProfileOptions.behaviorTypes,
            selected = profile.behaviorTypes,
            onToggle = { profile = profile.copy(behaviorTypes = profile.behaviorTypes.toggle(it)) },
        )

        // ── 도움이 되는 대응 방법 ──
        Text("도움이 되는 대응 방법 (선택)", style = AppType.label)
        profile.supportMethods.forEachIndexed { index, item ->
            ItemCard(onRemove = { profile = profile.copy(supportMethods = profile.supportMethods.withoutAt(index)) }) {
                fun update(new: SupportMethod) {
                    profile = profile.copy(supportMethods = profile.supportMethods.replaceAt(index, new))
                }
                AppTextField(
                    value = item.method,
                    onValueChange = { update(item.copy(method = it)) },
                    placeholder = "방법 (예: 조용한 곳으로 이동하기)",
                )
                AppTextField(
                    value = item.applicableSituation,
                    onValueChange = { update(item.copy(applicableSituation = it)) },
                    placeholder = "언제 쓰면 좋은지 (예: 큰 소리에 놀랐을 때)",
                )
                AppChip(
                    label = "전문가에게 안내받은 방법",
                    selected = item.expertRecommended,
                    onClick = { update(item.copy(expertRecommended = !item.expertRecommended)) },
                )
            }
        }
        SecondaryButton(
            text = "+ 대응 방법 추가",
            onClick = { profile = profile.copy(supportMethods = profile.supportMethods + SupportMethod()) },
        )

        // ── 피해야 하는 행동 ──
        Text("피해야 하는 행동 (선택)", style = AppType.label)
        profile.avoidMethods.forEachIndexed { index, item ->
            ItemCard(onRemove = { profile = profile.copy(avoidMethods = profile.avoidMethods.withoutAt(index)) }) {
                fun update(new: AvoidMethod) {
                    profile = profile.copy(avoidMethods = profile.avoidMethods.replaceAt(index, new))
                }
                AppTextField(
                    value = item.method,
                    onValueChange = { update(item.copy(method = it)) },
                    placeholder = "행동 (예: 갑자기 몸을 붙잡기)",
                )
                AppTextField(
                    value = item.reason,
                    onValueChange = { update(item.copy(reason = it)) },
                    placeholder = "이유 (선택, 예: 더 크게 놀라요)",
                )
            }
        }
        SecondaryButton(
            text = "+ 피해야 할 행동 추가",
            onClick = { profile = profile.copy(avoidMethods = profile.avoidMethods + AvoidMethod()) },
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

/** 여러 개 입력하는 항목 1개 (오른쪽 위 "삭제") */
@Composable
private fun ItemCard(onRemove: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .border(1.dp, BorderGray, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            Text(
                "삭제",
                style = AppType.captionMedium,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onRemove)
                    .padding(4.dp),
            )
        }
        content()
    }
}

private fun Set<String>.toggle(item: String): Set<String> = if (item in this) this - item else this + item

private fun <T> List<T>.replaceAt(index: Int, item: T): List<T> = toMutableList().also { it[index] = item }

private fun <T> List<T>.withoutAt(index: Int): List<T> = toMutableList().also { it.removeAt(index) }

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ProfileSetupScreenPreview() {
    CapstoneTheme { ProfileSetupScreen(initialProfile = ChildProfile(), onSave = {}) }
}
