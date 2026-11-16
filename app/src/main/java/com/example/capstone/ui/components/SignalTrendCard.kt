package com.example.capstone.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.SignalPoint
import com.example.capstone.model.SignalTrend
import com.example.capstone.ui.theme.AlertBorder
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.BorderGray
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.Ink
import com.example.capstone.ui.theme.SurfaceWhite
import kotlin.math.abs
import kotlin.math.roundToInt

/** 평소 범위 띠 */
private val NormalBand = Color(0xFFE6E6E6)

/**
 * 04 확인 요청: 감지 전후 생체신호 변화.
 * 모델 입력과 같은 피부 반응·심박수·움직임을 그래프마다 따로 그린다 (단위가 달라 한 축에 겹치지 않음).
 * 같은 시간축이고, 누르거나 좌우로 밀면 모든 그래프가 같은 시점을 함께 가리킨다.
 * 스트레스 가능성(prob_stress)은 classified 윈도우에만 있어 듬성듬성하고 보호자에게 오해 소지가 있어 그리지 않는다.
 * "감지 근거"가 아니라 "변화 추이 참고 자료" — 모델은 여러 값을 조합해 판단하므로.
 */
@Composable
fun SignalTrendCard(trend: SignalTrend, modifier: Modifier = Modifier) {
    val points = trend.points
    if (points.size < 2) return
    val alertIdx = points.indexOfLast { it.alert }.takeIf { it >= 0 } ?: points.lastIndex
    var selected by remember(trend) { mutableStateOf<Int?>(null) }
    val focus = selected ?: alertIdx

    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SurfaceWhite)
            .border(1.dp, BorderGray, shape)
            .padding(16.dp)
            .semantics { contentDescription = describe(trend, alertIdx) },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("감지 전후 생체신호 변화", style = AppType.label)
            Text(timeLabel(focus, alertIdx), style = AppType.captionMedium.copy(color = Ink))
        }

        MiniChart(
            title = "피부 반응",
            values = points.map { it.edaMean },
            band = trend.edaNormal,
            alertIdx = alertIdx,
            focus = focus,
            onSelect = { selected = it },
            format = { "%.2f μS".format(it) },
        )
        MiniChart(
            title = "심박수",
            values = points.map { it.hrMean },
            band = trend.hrNormal,
            alertIdx = alertIdx,
            focus = focus,
            onSelect = { selected = it },
            format = { "${it.roundToInt()} bpm" },
        )
        MiniChart(
            title = "움직임",
            values = points.map { it.accStd },
            band = trend.accStdNormal,
            alertIdx = alertIdx,
            focus = focus,
            onSelect = { selected = it },
            format = { movementLabel(it) },
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${alertIdx}분 전", style = AppType.caption)
            Text("알림", style = AppType.caption.copy(color = Ink))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(width = 14.dp, height = 8.dp).background(NormalBand, RoundedCornerShape(2.dp)))
            Text("평소 범위", style = AppType.caption)
        }
        Text(
            "심박수가 끊긴 구간은 측정 품질이 낮아 제외했어요. 그래프는 변화 추이를 보여 주는 참고용 정보이며 의학적 진단이 아니에요.",
            style = AppType.caption,
        )
    }
}

@Composable
private fun MiniChart(
    title: String,
    values: List<Double?>,
    band: ClosedFloatingPointRange<Double>?,
    alertIdx: Int,
    focus: Int,
    onSelect: (Int?) -> Unit,
    format: (Double) -> String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = AppType.captionMedium)
            Text(
                values.getOrNull(focus)?.let(format) ?: "측정 안 됨",
                style = AppType.captionMedium.copy(color = Ink),
            )
        }

        val range = autoRange(values.filterNotNull(), band)
        val select by rememberUpdatedState(onSelect)
        val n = values.size

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .pointerInput(n, alertIdx) {
                    val inset = 6.dp.toPx()
                    fun pick(x: Float) {
                        val step = (size.width - inset * 2) / (n - 1)
                        val i = ((x - inset) / step).roundToInt().coerceIn(0, n - 1)
                        select(if (i == alertIdx) null else i)
                    }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(n, alertIdx) {
                    val inset = 6.dp.toPx()
                    detectHorizontalDragGestures { change, _ ->
                        val step = (size.width - inset * 2) / (n - 1)
                        val i = ((change.position.x - inset) / step).roundToInt().coerceIn(0, n - 1)
                        select(if (i == alertIdx) null else i)
                    }
                },
        ) {
            val inset = 6.dp.toPx()
            val top = 4.dp.toPx()
            val bottom = size.height - 4.dp.toPx()
            val step = (size.width - inset * 2) / (n - 1)
            fun x(i: Int) = inset + step * i
            fun y(v: Double): Float {
                val t = ((v - range.start) / (range.endInclusive - range.start)).toFloat().coerceIn(0f, 1f)
                return bottom - (bottom - top) * t
            }

            // 바닥선
            drawLine(BorderGray, Offset(0f, bottom), Offset(size.width, bottom), strokeWidth = 1.dp.toPx())

            // 평소 범위 띠
            if (band != null) {
                val y1 = y(band.endInclusive)
                val y2 = y(band.start)
                drawRect(NormalBand, topLeft = Offset(0f, y1), size = androidx.compose.ui.geometry.Size(size.width, y2 - y1))
            }

            // 알림 시점 세로 점선
            drawLine(
                AlertBorder,
                Offset(x(alertIdx), 0f),
                Offset(x(alertIdx), size.height),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
            )

            // 선택한 시점 세로선
            if (focus != alertIdx) {
                drawLine(BorderGray, Offset(x(focus), 0f), Offset(x(focus), size.height), strokeWidth = 1.dp.toPx())
            }

            // 값 선 (null 이면 끊는다)
            val path = Path()
            var penDown = false
            values.forEachIndexed { i, v ->
                if (v == null) {
                    penDown = false
                } else {
                    if (penDown) path.lineTo(x(i), y(v)) else path.moveTo(x(i), y(v))
                    penDown = true
                }
            }
            drawPath(path, Ink, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // 앞뒤가 비어 선이 안 그려지는 외딴 점
            values.forEachIndexed { i, v ->
                if (v != null && values.getOrNull(i - 1) == null && values.getOrNull(i + 1) == null) {
                    drawCircle(Ink, radius = 2.5.dp.toPx(), center = Offset(x(i), y(v)))
                }
            }

            // 현재 가리키는 시점 표시 (흰 테두리 링)
            values.getOrNull(focus)?.let { v ->
                val c = Offset(x(focus), y(v))
                drawCircle(SurfaceWhite, radius = 6.dp.toPx(), center = c)
                drawCircle(Ink, radius = 4.dp.toPx(), center = c)
            }
        }
    }
}

/** acc_std 는 단위가 보호자에게 의미가 없어서 정도로만 보여 준다. 운동 판정은 대략 20 이상 */
private fun movementLabel(std: Double): String = when {
    std < 3 -> "적음"
    std < 10 -> "보통"
    std < 20 -> "많음"
    else -> "활발함 (운동 수준)"
}


private fun autoRange(values: List<Double>, band: ClosedFloatingPointRange<Double>?): ClosedFloatingPointRange<Double> {
    val all = values + listOfNotNull(band?.start, band?.endInclusive)
    if (all.isEmpty()) return 0.0..1.0
    val lo = all.min()
    val hi = all.max()
    val pad = ((hi - lo) * 0.15).coerceAtLeast(abs(hi) * 0.02 + 1e-6)
    return (lo - pad)..(hi + pad)
}

private fun timeLabel(i: Int, alertIdx: Int): String = when {
    i == alertIdx -> "알림 시점"
    i < alertIdx -> "${alertIdx - i}분 전"
    else -> "${i - alertIdx}분 후"
}

/** 화면 읽기(TalkBack)용 요약 */
private fun describe(trend: SignalTrend, alertIdx: Int): String {
    val first = trend.points.first()
    val last = trend.points[alertIdx]
    fun change(name: String, a: Double?, b: Double?, f: (Double) -> String) =
        if (a != null && b != null) "$name ${f(a)}에서 ${f(b)}로 변화" else "$name 일부 측정 안 됨"
    return listOf(
        "감지 전 ${alertIdx}분 동안의 생체신호 변화",
        change("피부 반응", first.edaMean, last.edaMean) { "%.2f".format(it) },
        change("심박수", first.hrMean, last.hrMean) { "${it.roundToInt()}" },
        change("움직임", first.accStd, last.accStd) { movementLabel(it) },
        "참고용 정보이며 진단이 아님",
    ).joinToString(", ")
}

@Preview(showBackground = true, widthDp = 390)
@Composable
private fun SignalTrendCardPreview() {
    // replay_S2.json 앞부분과 비슷한 값
    val eda = listOf(0.16, 0.14, 0.12, 0.1, 0.11, 0.12, 0.1, 0.1, 0.09, 0.11, 0.12, 0.71, 0.61, 0.59, 0.68, 0.81)
    val accStd = listOf(2.8, 1.3, 1.8, 0.7, 1.1, 0.4, 1.9, 2.5, 1.9, 2.7, 5.1, 2.6, 2.7, 3.9, 3.8, 5.0)
    val hr = listOf(74.6, 72.3, 73.7, 71.5, 72.6, 70.4, 72.7, 70.4, 71.7, 74.5, 74.3, null, null, null, null, null)
    val points = eda.indices.map { i ->
        SignalPoint(
            hrMean = hr[i],
            edaMean = eda[i],
            accMean = 63.2,
            accStd = accStd[i],
            probStress = if (i >= 11) listOf(0.55, 0.62, 0.7, 0.78, 0.86)[i - 11] else null,
            status = if (i < 11) "normal" else "classified",
            alert = i == eda.lastIndex,
        )
    }
    CapstoneTheme {
        Box(Modifier.padding(16.dp)) {
            SignalTrendCard(SignalTrend(points, hrNormal = 70.9..74.5, edaNormal = 0.09..0.14, accStdNormal = 0.9..3.1))
        }
    }
}
