package com.example.capstone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.ChildProfile
import com.example.capstone.model.RecordItem
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.BottomTabBar
import com.example.capstone.ui.components.EmptyMessage
import com.example.capstone.ui.components.MainTab
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.RecordRow
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.SurfaceMuted

/** 02. 홈 */
@Composable
fun HomeScreen(
    profile: ChildProfile?,
    isObserving: Boolean,
    recentRecords: List<RecordItem>,
    onStartSession: () -> Unit,
    onOpenSession: () -> Unit,
    onRecordClick: (RecordItem) -> Unit,
    onSettingsClick: () -> Unit,
    onTabSelect: (MainTab) -> Unit,
) {
    ScreenLayout(
        header = { AppHeader(title = "홈", onSettings = onSettingsClick) },
        contentSpacing = 16.dp,
        bottomBar = { BottomTabBar(selected = MainTab.HOME, onSelect = onTabSelect) },
    ) {
        ChildCard(
            profile = profile,
            isObserving = isObserving,
            onStartSession = onStartSession,
            onOpenSession = onOpenSession,
        )

        Text("최근 기록", style = AppType.sectionTitle)
        if (recentRecords.isEmpty()) {
            EmptyMessage("아직 기록이 없어요.")
        } else {
            recentRecords.forEach { record ->
                RecordRow(record = record, onClick = { onRecordClick(record) })
            }
        }
    }
}

@Composable
private fun ChildCard(
    profile: ChildProfile?,
    isObserving: Boolean,
    onStartSession: () -> Unit,
    onOpenSession: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceMuted)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (profile != null) {
            val ageText = if (profile.age.isNotBlank()) " (만 ${profile.age}세)" else ""
            Text(profile.name + ageText, style = AppType.title)
        }
        Text(
            text = if (isObserving) "관찰 중이에요" else "관찰 중이 아니에요",
            style = AppType.description,
        )
        if (isObserving) {
            PrimaryButton(text = "관찰 화면 보기", onClick = onOpenSession)
        } else {
            PrimaryButton(text = "관찰 세션 시작", onClick = onStartSession)
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun HomeScreenPreview() {
    CapstoneTheme {
        HomeScreen(
            profile = null,
            isObserving = false,
            recentRecords = emptyList(),
            onStartSession = {},
            onOpenSession = {},
            onRecordClick = {},
            onSettingsClick = {},
            onTabSelect = {},
        )
    }
}
