package com.davoa.doramalist.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private class Petal(
    val x: Float,
    val delay: Float,
    val speed: Float,
    val size: Float,
    val sway: Float,
    val spin: Float,
    val color: Color,
)

/** Лепестки вишни, которые падают, когда дорама досмотрена. */
@Composable
fun PetalRain(onDone: () -> Unit) {
    val time = remember { Animatable(0f) }
    val petals = remember {
        val colors = listOf(Color(0xFFFFB3C6), Color(0xFFFF8FAB), Color(0xFFFFD6E0))
        List(46) {
            Petal(
                x = Random.nextFloat(),
                delay = Random.nextFloat() * 0.4f,
                speed = 1.7f + Random.nextFloat() * 0.8f,
                size = 9f + Random.nextFloat() * 9f,
                sway = 14f + Random.nextFloat() * 30f,
                spin = (Random.nextFloat() - 0.5f) * 900f,
                color = colors.random(),
            )
        }
    }
    LaunchedEffect(Unit) {
        time.animateTo(1f, tween(4200, easing = LinearEasing))
        onDone()
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = time.value
        petals.forEach { p ->
            val life = t - p.delay
            if (life > 0f) {
                val w = p.size.dp.toPx()
                val y = -w + life * p.speed * size.height
                val x = p.x * size.width + sin(life * 4 * PI).toFloat() * p.sway.dp.toPx()
                rotate(life * p.spin, Offset(x, y)) {
                    drawOval(
                        p.color,
                        topLeft = Offset(x - w / 2, y - w / 3),
                        size = Size(w, w * 0.62f),
                        alpha = ((1f - t) * 5f).coerceIn(0f, 1f),
                    )
                }
            }
        }
    }
}
