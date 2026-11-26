package com.example.capstone.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.BottomTabBar
import com.example.capstone.ui.components.MainTab
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.CapstoneTheme

/**
 * 설정 탭. Figma에 아직 화면이 없어서 프로필 수정 진입만 넣어 둔 자리 표시용 화면.
 */
@Composable
fun SettingsScreen(
    onEditProfile: () -> Unit,
    onTabSelect: (MainTab) -> Unit,
    /** 디버그 빌드에서만 넘겨주는 테스트 도구 */
    debugContent: (@Composable () -> Unit)? = null,
) {
    ScreenLayout(
        header = { AppHeader(title = "설정") },
        bottomBar = { BottomTabBar(selected = MainTab.SETTINGS, onSelect = onTabSelect) },
    ) {
        SecondaryButton(text = "아이 프로필 수정", onClick = onEditProfile)
        debugContent?.invoke()
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SettingsScreenPreview() {
    CapstoneTheme { SettingsScreen(onEditProfile = {}, onTabSelect = {}) }
}
