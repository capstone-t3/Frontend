package com.example.capstone.ui.components

import android.media.MediaPlayer
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.capstone.model.AudioHighlight
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.BorderGray
import com.example.capstone.ui.theme.Ink
import com.example.capstone.ui.theme.SurfaceMuted
import com.example.capstone.ui.theme.SurfaceWhite
import com.example.capstone.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.io.File

private const val TAG = "HighlightPlayer"

/**
 * 녹음 하이라이트 구간 듣기 카드. [highlight] 구간만 재생하고 끝나면 처음으로 돌아간다.
 * 폰에 녹음 파일([file])이 있을 때만 보여준다.
 */
@Composable
fun HighlightPlayerCard(
    file: File,
    highlight: AudioHighlight,
    modifier: Modifier = Modifier,
) {
    var player by remember(file) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(file, highlight) { mutableStateOf(false) }
    var failed by remember(file) { mutableStateOf(false) }
    /** 구간 안에서 재생한 위치 (0 ~ length) */
    var progressMs by remember(file, highlight) { mutableLongStateOf(0L) }
    var endMs by remember(file, highlight) { mutableLongStateOf(highlight.endMs) }
    val lengthMs = (endMs - highlight.startMs).coerceAtLeast(1)

    DisposableEffect(file) {
        onDispose {
            player?.release()
            player = null
        }
    }

    fun preparedPlayer(): MediaPlayer? = player ?: runCatching {
        MediaPlayer().apply {
            setDataSource(file.path)
            prepare() // 수백 KB 로컬 파일이라 바로 끝남
        }
    }.onFailure {
        Log.e(TAG, "재생 준비 실패: ${file.name}", it)
        failed = true
    }.getOrNull()?.also { mp ->
        player = mp
        // 버퍼 유실 등으로 파일이 더 짧으면 파일 끝까지만
        if (mp.duration > 0) endMs = minOf(highlight.endMs, mp.duration.toLong())
    }

    fun toggle() {
        val mp = preparedPlayer() ?: return
        if (isPlaying) {
            mp.pause()
            isPlaying = false
        } else {
            if (progressMs >= lengthMs) progressMs = 0
            mp.seekTo(highlight.startMs + progressMs, MediaPlayer.SEEK_CLOSEST)
            mp.start()
            isPlaying = true
        }
    }

    // 재생 위치 갱신 + 구간 끝에서 멈춤
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            val mp = player ?: break
            val pos = mp.currentPosition.toLong()
            if (pos >= endMs || !mp.isPlaying) {
                mp.pause()
                progressMs = 0
                isPlaying = false
                break
            }
            progressMs = (pos - highlight.startMs).coerceIn(0, lengthMs)
            delay(100)
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceMuted)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("녹음 다시 듣기", style = AppType.captionMedium)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PlayPauseButton(isPlaying = isPlaying, enabled = !failed, onClick = ::toggle)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { progressMs.toFloat() / lengthMs },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = Ink,
                    trackColor = BorderGray,
                    drawStopIndicator = {},
                )
                Text(
                    "${formatMs(progressMs)} / ${formatMs(lengthMs)}",
                    style = AppType.caption.copy(color = TextSecondary),
                )
            }
        }
        Text(
            when {
                failed -> "녹음 파일을 재생할 수 없어요."
                highlight.isFallback -> "뚜렷한 단서를 찾지 못해 감지 직전 소리를 들려드려요."
                highlight.reasons.isNotEmpty() -> "들어볼 부분: ${highlight.reasons.joinToString(", ")}"
                else -> "상황 정리에 쓰인 부분이에요."
            },
            style = AppType.caption.copy(color = TextSecondary),
        )
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (enabled) Ink else BorderGray)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = if (isPlaying) "일시정지" else "재생" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(16.dp)) {
            if (isPlaying) {
                val bar = size.width * 0.32f
                val r = CornerRadius(2.dp.toPx())
                drawRoundRect(SurfaceWhite, Offset(size.width * 0.08f, 0f), Size(bar, size.height), r)
                drawRoundRect(SurfaceWhite, Offset(size.width * 0.6f, 0f), Size(bar, size.height), r)
            } else {
                val path = Path().apply {
                    moveTo(size.width * 0.15f, 0f)
                    lineTo(size.width, size.height / 2)
                    lineTo(size.width * 0.15f, size.height)
                    close()
                }
                drawPath(path, SurfaceWhite)
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
