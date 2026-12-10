package com.example.capstone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import com.example.capstone.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.BorderGray
import com.example.capstone.ui.theme.Ink
import com.example.capstone.ui.theme.SurfaceWhite
import com.example.capstone.ui.theme.TextSecondary
import com.example.capstone.ui.theme.AppBackground
import com.example.capstone.ui.theme.Accent
import com.example.capstone.ui.theme.TabActiveText
import com.example.capstone.ui.theme.TabInactiveIcon

@Composable
fun AppDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(BorderGray)
    )
}

/** 상단 헤더: 왼쪽 뒤로가기(선택) · 가운데 제목 · 오른쪽 설정(선택) */
@Composable
fun AppHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(40.dp), contentAlignment = Alignment.CenterStart) {
                if (onBack != null) {
                    Text(
                        text = "‹",
                        style = AppType.body.copy(fontSize = 28.sp),
                        modifier = Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = "뒤로 가기",
                            onClick = onBack,
                        ),
                    )
                }
            }
            Text(
                text = title,
                style = AppType.headerTitle,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.width(40.dp), contentAlignment = Alignment.CenterEnd) {
                if (onSettings != null) {
                    Text(
                        text = "⚙",
                        style = AppType.description,
                        modifier = Modifier.clickable(
                            role = Role.Button,
                            onClickLabel = "설정",
                            onClick = onSettings,
                        ),
                    )
                }
            }
        }
        AppDivider()
    }
}

/**
 * 공통 화면 틀: 헤더 + 스크롤되는 본문 + 하단 고정 영역(버튼/탭바).
 * Figma의 Body(좌우 20, 상하 16 패딩)와 Spacer → 하단 버튼 구조를 그대로 옮긴 것.
 */
@Composable
fun ScreenLayout(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    contentSpacing: Dp = 14.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    bottomButtons: (@Composable ColumnScope.() -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        header()
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
        if (bottomButtons != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = bottomButtons,
            )
        }
        bottomBar?.invoke()
    }
}

enum class MainTab(val label: String, @DrawableRes val iconRes: Int) {
    HOME("홈", R.drawable.ic_tab_home),
    RECORDS("기록", R.drawable.ic_tab_records),
    SETTINGS("설정", R.drawable.ic_tab_settings),
}

@Composable
fun BottomTabBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    Column {
        AppDivider()
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .background(SurfaceWhite)
        ) {
            MainTab.entries.forEach { tab ->
                val isSelected = tab == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable(role = Role.Tab) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        painter = painterResource(tab.iconRes),
                        contentDescription = null, // 아래 라벨이 읽힘
                        tint = if (isSelected) Accent else TabInactiveIcon,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = tab.label,
                        style = AppType.caption.copy(
                            color = if (isSelected) TabActiveText else TextSecondary,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        ),
                    )
                }
            }
        }
    }
}
