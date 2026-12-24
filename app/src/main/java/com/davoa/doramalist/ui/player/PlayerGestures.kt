package com.davoa.doramalist.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs

enum class Side { LEFT, CENTER, RIGHT }

/** Что плеер умеет делать пальцами. Значения в [vertical] и [horizontal] это доля экрана. */
interface GestureHandler {
    /** Палец удерживается, видео идёт ускоренно. */
    var holding: Boolean
    fun tap()
    fun doubleTap(side: Side)
    fun hold(on: Boolean)
    fun verticalStart(left: Boolean)
    fun vertical(left: Boolean, delta: Float)
    fun horizontalStart()
    fun horizontal(delta: Float)
    fun horizontalEnd()
    fun pinch(out: Boolean)
}

private enum class Drag { NONE, VERTICAL, HORIZONTAL, PINCH }

fun Modifier.playerGestures(handler: GestureHandler): Modifier =
    this
        .pointerInput(handler) {
            detectTapGestures(
                onPress = {
                    tryAwaitRelease()
                    if (handler.holding) {
                        handler.holding = false
                        handler.hold(false)
                    }
                },
                onTap = { handler.tap() },
                onDoubleTap = {
                    handler.doubleTap(
                        when {
                            it.x < size.width * 0.36f -> Side.LEFT
                            it.x > size.width * 0.64f -> Side.RIGHT
                            else -> Side.CENTER
                        }
                    )
                },
                onLongPress = {
                    handler.holding = true
                    handler.hold(true)
                },
            )
        }
        .pointerInput(handler) {
            val slop = viewConfiguration.touchSlop * 1.5f
            val edge = 28.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // Свайп от самого края оставляем системе: там шторка и кнопки навигации.
                if (down.position.y < edge || down.position.y > size.height - edge) return@awaitEachGesture
                val left = down.position.x < size.width / 2
                var mode = Drag.NONE
                var total = Offset.Zero
                var zoom = 1f
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (handler.holding) continue
                    if (pressed.size > 1 && (mode == Drag.NONE || mode == Drag.PINCH)) {
                        mode = Drag.PINCH
                        zoom *= event.calculateZoom()
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    if (mode == Drag.PINCH) continue
                    val change = pressed.first()
                    val delta = change.positionChange()
                    total += delta
                    if (mode == Drag.NONE && total.getDistance() > slop) {
                        if (abs(total.x) > abs(total.y)) {
                            mode = Drag.HORIZONTAL
                            handler.horizontalStart()
                        } else {
                            mode = Drag.VERTICAL
                            handler.verticalStart(left)
                        }
                    }
                    if (mode != Drag.NONE) change.consume()
                    if (mode == Drag.HORIZONTAL) handler.horizontal(delta.x / size.width)
                    if (mode == Drag.VERTICAL) handler.vertical(left, -delta.y / size.height)
                }
                if (mode == Drag.HORIZONTAL) handler.horizontalEnd()
                if (mode == Drag.PINCH && abs(zoom - 1f) > 0.08f) handler.pinch(zoom > 1f)
            }
        }
