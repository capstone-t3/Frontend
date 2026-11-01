package com.example.capstone.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// 디자인은 Noto Sans KR 기준. 안드로이드 기본 한글 폰트(Noto Sans CJK)를 그대로 사용.
private fun style(size: TextUnit, weight: FontWeight, color: androidx.compose.ui.graphics.Color = Ink) =
    TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = size,
        fontWeight = weight,
        lineHeight = 1.4.em,
        color = color,
    )

object AppType {
    val headerTitle = style(17.sp, FontWeight.Bold)
    val question = style(17.sp, FontWeight.Bold)
    val title = style(18.sp, FontWeight.Bold)
    val alertTitle = style(19.sp, FontWeight.Bold)
    val timer = style(30.sp, FontWeight.Bold)
    val sectionTitle = style(15.sp, FontWeight.Bold)

    val button = style(16.sp, FontWeight.Medium)
    val input = style(15.sp, FontWeight.Normal)
    val body = style(14.sp, FontWeight.Normal)
    val bodyMedium = style(14.sp, FontWeight.Medium)
    val bodySecondary = style(14.sp, FontWeight.Normal, TextSecondary)
    val description = style(13.sp, FontWeight.Normal, TextSecondary)
    val label = style(13.sp, FontWeight.Medium, TextSecondary)
    val caption = style(12.sp, FontWeight.Normal, TextSecondary)
    val captionMedium = style(12.sp, FontWeight.Medium, TextSecondary)
}

val Typography = Typography(
    bodyLarge = AppType.input,
    bodyMedium = AppType.body,
)
