package com.example.capstone.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// 폰 앱과 같은 따뜻한 노랑/크림 테마 (ui/theme/Color.kt 토큰과 같은 값)
val WatchBg = Color(0xFFFFF0BF)        // 폰 SurfaceMuted (노란 카드 배경)
val WatchText = Color(0xFF3D3222)      // 폰 Ink
val WatchTextMuted = Color(0xFF7D6B3E) // 폰 TextSecondary
val WatchTrack = Color(0xFFEBD48A)
val WatchFill = Color(0xFFFFC83D)      // 폰 Primary: Button/fill 배경, 진행 막대
val WatchInk = Color(0xFF3D3222)
val WatchRecording = Color(0xFFD94040)

/** 와이어프레임의 원형 화면 지름 */
private const val DESIGN_DIAMETER = 360f

fun watchStyle(
    size: TextUnit,
    weight: FontWeight = FontWeight.Normal,
    color: Color = WatchText,
) = TextStyle(
    fontSize = size,
    fontWeight = weight,
    color = color,
    lineHeight = 1.4.em,
    textAlign = TextAlign.Center,
)

/**
 * 원형 워치 화면 틀. 와이어프레임은 지름 360 기준이라
 * 실제 워치 크기(약 192~240dp)에 맞춰 전체를 같은 비율로 줄여서 그린다.
 */
@Composable
fun WatchScreen(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val config = LocalConfiguration.current
    val screenDp = minOf(config.screenWidthDp, config.screenHeightDp).toFloat()
    val base = LocalDensity.current
    val scaled = Density(density = base.density * screenDp / DESIGN_DIAMETER, fontScale = base.fontScale)

    CompositionLocalProvider(LocalDensity provides scaled) {
        Column(
            modifier
                .fillMaxSize()
                .background(WatchBg)
                .padding(horizontal = 48.dp, vertical = 44.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
fun WatchText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    BasicText(text, style = style, modifier = modifier.fillMaxWidth())
}

private val PillShape = RoundedCornerShape(23.dp)

/** Button/fill: 크림 배경, 높이 46 */
@Composable
fun WatchFillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(PillShape)
            .background(WatchFill)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = watchStyle(15.sp, FontWeight.Bold, WatchInk))
    }
}

/** Button/line: 흰 테두리, 높이 46 */
@Composable
fun WatchLineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(PillShape)
            .border(1.5.dp, WatchText, PillShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = watchStyle(15.sp, FontWeight.Bold))
    }
}

/** Track/Bar: 진행 막대 (높이 8) */
@Composable
fun WatchProgress(progress: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(shape)
            .background(WatchTrack)
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(8.dp)
                .clip(shape)
                .background(WatchFill)
        )
    }
}

fun formatMinSec(totalSeconds: Long): String =
    "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)

fun formatHourMinSec(totalSeconds: Long): String =
    "%02d:%02d:%02d".format(totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60)
