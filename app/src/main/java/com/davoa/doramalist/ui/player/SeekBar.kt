package com.davoa.doramalist.ui.player

import android.graphics.Bitmap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Полоса перемотки: загруженное, просмотренное и кадр над пальцем. */
@Composable
fun SeekBar(
    position: Long,
    buffered: Long,
    duration: Long,
    target: Long?,
    onTarget: (Long?) -> Unit,
    onSeek: (Long) -> Unit,
    frame: suspend (Long) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    val total = rememberUpdatedState(duration)
    val seek = rememberUpdatedState(onSeek)
    val preview = rememberUpdatedState(onTarget)
    val thickness by animateDpAsState(if (target != null) 8.dp else 4.dp, label = "track")
    val knob by animateDpAsState(if (target != null) 11.dp else 7.dp, label = "knob")
    val accent = MaterialTheme.colorScheme.primary
    val shown = target ?: position
    val fraction = if (duration > 0) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f

    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (target != null) {
            val bubble = 176.dp
            val x = (maxWidth * fraction - bubble / 2).coerceIn(0.dp, (maxWidth - bubble).coerceAtLeast(0.dp))
            Preview(target, position, frame, Modifier.width(bubble).offset(x = x, y = 0.dp))
        }
        Canvas(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(36.dp)
                .semantics { contentDescription = "Перемотка, ${clock(shown)} из ${clock(duration)}" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        fun at(px: Float) = ((px / size.width).coerceIn(0f, 1f) * total.value).toLong()
                        val down = awaitFirstDown()
                        if (total.value <= 0) return@awaitEachGesture
                        down.consume()
                        var value = at(down.position.x)
                        preview.value(value)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            value = at(change.position.x)
                            if (!change.pressed) break
                            preview.value(value)
                        }
                        seek.value(value)
                        preview.value(null)
                    }
                }
        ) {
            val h = thickness.toPx()
            val top = center.y - h / 2
            val radius = CornerRadius(h / 2)
            fun line(to: Float, color: Color) =
                drawRoundRect(color, Offset(0f, top), Size(size.width * to, h), radius)
            line(1f, Color.White.copy(alpha = 0.24f))
            if (duration > 0) line((buffered.toFloat() / duration).coerceIn(0f, 1f), Color.White.copy(alpha = 0.38f))
            line(fraction, accent)
            drawCircle(accent, knob.toPx(), Offset(size.width * fraction, center.y))
        }
    }
}

@Composable
private fun Preview(target: Long, position: Long, frame: suspend (Long) -> Bitmap?, modifier: Modifier) {
    var image by remember { mutableStateOf<Bitmap?>(null) }
    // Кадр ищем раз в две секунды видео, чаще не успевает.
    LaunchedEffect(target / 2000) { frame(target)?.let { image = it } }
    Column(modifier.padding(bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        image?.let {
            Image(
                it.asImageBitmap(), null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(176.dp, 99.dp).clip(RoundedCornerShape(12.dp))
                    .border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(12.dp)),
            )
        }
        Box(
            Modifier.padding(top = 8.dp).clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 12.dp, vertical = 5.dp)
        ) {
            val delta = target - position
            val sign = if (delta < 0) "−" else "+"
            Text(
                "${clock(target)}  $sign${clock(kotlin.math.abs(delta))}",
                style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1,
            )
        }
    }
}
