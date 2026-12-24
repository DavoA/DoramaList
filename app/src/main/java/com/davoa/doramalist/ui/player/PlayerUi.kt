package com.davoa.doramalist.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Яркость и громкость живут в системе, поэтому ими занимается активность. */
interface DeviceControls {
    var brightness: Float
    var volume: Float
    fun back()
    fun pip()
    fun rotate()
}

private sealed interface Osd {
    data class Level(val left: Boolean, val value: Float) : Osd
    data class Note(val text: String) : Osd
}

@Composable
fun PlayerUi(
    state: PlayerState,
    actions: PlayerActions,
    device: DeviceControls,
    startPanel: Panel? = null,
) {
    var visible by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf(startPanel) }
    var touches by remember { mutableIntStateOf(0) }
    var target by remember { mutableStateOf<Long?>(null) }
    var osd by remember { mutableStateOf<Osd?>(null) }
    var skip by remember { mutableIntStateOf(0) }
    val now by rememberUpdatedState(state)

    LaunchedEffect(visible, touches, state.playing, panel, target) {
        if (visible && state.playing && panel == null && target == null) {
            delay(3500)
            visible = false
        }
    }
    LaunchedEffect(osd) {
        if (osd != null) {
            delay(900)
            osd = null
        }
    }
    LaunchedEffect(skip) {
        if (skip != 0) {
            delay(750)
            skip = 0
        }
    }
    // Пока смотришь, кто есть кто, серия ждёт на паузе и потом продолжается сама.
    var resume by remember { mutableStateOf(false) }
    LaunchedEffect(panel) {
        if (panel == Panel.HEROES && now.playing) {
            resume = true
            actions.togglePlay()
        } else if (panel != Panel.HEROES && resume) {
            resume = false
            if (!now.playing) actions.togglePlay()
        }
    }
    BackHandler(enabled = panel != null || locked) {
        if (panel != null) panel = null else visible = true
    }

    val gestures = remember(actions, device) {
        object : GestureHandler {
            override var holding = false
            private val blocked get() = locked || panel != null
            private var level = 0f
            private var origin = 0L
            private var moved = 0f

            override fun tap() {
                if (panel != null) panel = null else visible = !visible
            }

            override fun doubleTap(side: Side) {
                if (blocked) return
                if (side == Side.CENTER) {
                    actions.togglePlay()
                    return
                }
                // Быстрые двойные тапы складываются: 10, 20, 30 секунд.
                val step = if (side == Side.LEFT) -10 else 10
                skip = if (skip * step > 0) skip + step else step
                actions.seekBy(step * 1000L)
            }

            override fun hold(on: Boolean) {
                if (!on || !blocked) actions.setFast(on)
            }

            override fun verticalStart(left: Boolean) {
                level = if (left) device.brightness else device.volume
            }

            override fun vertical(left: Boolean, delta: Float) {
                if (blocked) return
                level = (level + delta * 1.3f).coerceIn(0f, 1f)
                if (left) device.brightness = level else device.volume = level
                osd = Osd.Level(left, level)
            }

            override fun horizontalStart() {
                origin = now.position
                moved = 0f
            }

            override fun horizontal(delta: Float) {
                if (blocked || now.duration <= 0) return
                moved += delta
                // Ширина экрана это три минуты, так удобно искать момент.
                target = (origin + (moved * 180_000).toLong()).coerceIn(0, now.duration)
            }

            override fun horizontalEnd() {
                target?.let(actions::seekTo)
                target = null
            }

            override fun pinch(out: Boolean) {
                if (blocked) return
                val value = if (out) Resize.ZOOM else Resize.FIT
                actions.setResize(value)
                osd = Osd.Note(value.title)
            }
        }
    }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        BoxWithConstraints(Modifier.fillMaxSize().playerGestures(gestures)) {
            val wide = maxWidth > maxHeight
            val offer = (state.offerNext || state.countdown != null) && panel == null && !locked && target == null
            val show = visible || target != null || state.error != null

            SkipRipple(skip)

            AnimatedVisibility(show && !locked && panel == null, enter = fadeIn(tween(180)), exit = fadeOut(tween(260))) {
                Controls(
                    state, actions, device, wide, target, compact = offer,
                    onTarget = { target = it },
                    onTouch = { touches++ },
                    onLock = {
                        locked = true
                        visible = true
                    },
                    onPanel = { panel = it },
                )
            }
            AnimatedVisibility(
                visible && locked, Modifier.align(Alignment.CenterStart).displayCutoutPadding().padding(start = 24.dp),
                enter = fadeIn(), exit = fadeOut(),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                        onClick = { locked = false },
                        modifier = Modifier.size(60.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)),
                    ) { Icon(Icons.Rounded.LockOpen, "Разблокировать экран") }
                    Text("Разблокировать", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall)
                }
            }

            if (state.buffering && state.error == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(88.dp), strokeWidth = 3.dp)
            }
            OsdLayer(osd, state.fast)

            AnimatedVisibility(
                offer,
                Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter)
                    .displayCutoutPadding().padding(end = if (wide) 24.dp else 0.dp, bottom = if (wide) 0.dp else 190.dp),
                enter = slideInHorizontally { it / 2 } + fadeIn(), exit = slideOutHorizontally { it / 2 } + fadeOut(),
            ) { NextCard(state, actions) }

            SidePanel(panel, wide, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter)) {
                PanelContent(it, state, actions) { panel = null }
            }
        }
    }
}

@Composable
private fun SidePanel(panel: Panel?, wide: Boolean, modifier: Modifier, content: @Composable (Panel) -> Unit) {
    // Помним последнюю панель, чтобы она не пустела, пока уезжает.
    var last by remember { mutableStateOf(panel) }
    if (panel != null) last = panel
    AnimatedVisibility(
        panel != null, modifier,
        enter = if (wide) slideInHorizontally(tween(260)) { it } else slideInVertically(tween(260)) { it },
        exit = if (wide) slideOutHorizontally(tween(200)) { it } else slideOutVertically(tween(200)) { it },
    ) {
        Surface(
            if (wide) Modifier.fillMaxHeight().width(380.dp).pointerInput(Unit) { detectTapGestures {} }
            else Modifier.fillMaxWidth().fillMaxHeight(0.58f).pointerInput(Unit) { detectTapGestures {} },
            shape = if (wide) RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp)
            else RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) { last?.let { content(it) } }
    }
}

@Composable
private fun Controls(
    state: PlayerState, actions: PlayerActions, device: DeviceControls, wide: Boolean, target: Long?,
    // Рядом с карточкой следующей серии оставляем в центре только паузу.
    compact: Boolean,
    onTarget: (Long?) -> Unit, onTouch: () -> Unit, onLock: () -> Unit, onPanel: (Panel) -> Unit,
) {
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.78f),
                    0.32f to Color.Black.copy(alpha = 0.18f),
                    0.58f to Color.Black.copy(alpha = 0.18f),
                    1f to Color.Black.copy(alpha = 0.88f),
                )
            )
        }.displayCutoutPadding()
    ) {
        val side = if (wide) 28.dp else 16.dp
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .padding(start = side - 12.dp, end = side - 12.dp, top = if (wide) 12.dp else 40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = device::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                val item = state.item
                val heading = state.title.ifBlank { item?.title.orEmpty() }
                Text(heading, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item != null && item.label.isNotBlank()) {
                    Text(
                        listOf(item.label, item.title).filter { it.isNotBlank() }.joinToString(". "),
                        style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            state.sleep?.let {
                Icon(Icons.Rounded.Bedtime, "Включён таймер сна", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onLock) { Icon(Icons.Rounded.Lock, "Заблокировать экран") }
            IconButton(onClick = device::rotate) { Icon(Icons.Rounded.ScreenRotation, "Повернуть") }
            IconButton(onClick = device::pip) { Icon(Icons.Rounded.PictureInPictureAlt, "Маленькое окно") }
        }

        if (state.error != null) {
            Column(
                Modifier.align(Alignment.Center).widthIn(max = 420.dp).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(state.error, style = MaterialTheme.typography.bodyLarge)
                Button(onClick = actions::togglePlay) { Text("Попробовать ещё раз") }
            }
        } else if (target == null) {
            Row(
                Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (wide) 30.dp else 12.dp),
            ) {
                fun act(block: () -> Unit) = { onTouch(); block() }
                if (!compact) RoundIcon(Icons.Rounded.SkipPrevious, "Предыдущая", 34.dp, state.previous != null, act { actions.playAt(state.index - 1) })
                if (!compact) RoundIcon(Icons.Rounded.Replay10, "Назад на 10 секунд", 40.dp, true, act { actions.seekBy(-10_000) })
                PlayButton(state.playing, act(actions::togglePlay))
                if (!compact) RoundIcon(Icons.Rounded.Forward10, "Вперёд на 10 секунд", 40.dp, true, act { actions.seekBy(10_000) })
                if (!compact) RoundIcon(Icons.Rounded.SkipNext, "Следующая", 34.dp, state.next != null, act { actions.playAt(state.index + 1) })
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(start = side, end = side, bottom = if (wide) 12.dp else 36.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    clock(target ?: state.position), Modifier.padding(bottom = 9.dp, end = 14.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
                SeekBar(
                    state.position, state.buffered, state.duration, target, onTarget, actions::seekTo, actions::frame,
                    Modifier.weight(1f),
                )
                Text(
                    "−" + clock(state.duration - (target ?: state.position)),
                    Modifier.padding(bottom = 9.dp, start = 14.dp),
                    style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.75f),
                )
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.items.size > 1) {
                    Pill(Icons.AutoMirrored.Rounded.PlaylistPlay, if (state.title.isBlank()) "Очередь" else "Серии") {
                        onPanel(Panel.EPISODES)
                    }
                }
                if (state.heroes.isNotEmpty()) {
                    Pill(Icons.Rounded.Groups, "Герои") { onPanel(Panel.HEROES) }
                }
                Pill(Icons.Rounded.RecordVoiceOver, dubLabel(state)) { onPanel(Panel.AUDIO) }
                if (state.subtitles.isNotEmpty()) {
                    Pill(Icons.Rounded.Subtitles, "Субтитры") { onPanel(Panel.SUBTITLES) }
                }
                Pill(Icons.Rounded.FastForward, "Заставка +1:25") {
                    onTouch()
                    actions.seekBy(85_000)
                }
                Pill(Icons.Rounded.AspectRatio, state.resize.title) {
                    onTouch()
                    actions.setResize(Resize.entries[(state.resize.ordinal + 1) % Resize.entries.size])
                }
                val speed = if (state.speed == 1f) "Настройки" else "${state.speed.toString().removeSuffix(".0")}×"
                Pill(Icons.Rounded.Tune, speed) { onPanel(Panel.SETTINGS) }
            }
        }
    }
}

private fun dubLabel(state: PlayerState): String {
    val dubs = state.item?.dubs.orEmpty()
    val track = state.audio.firstOrNull { it.selected }?.title
    return when {
        dubs.size < 2 && state.audio.size > 1 && track != null -> track
        state.file?.dub.isNullOrBlank() || state.title.isBlank() -> "Озвучка"
        else -> state.file!!.dub
    }
}

@Composable
private fun Pill(icon: ImageVector, label: String, onClick: () -> Unit) = Row(
    Modifier.height(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
        .clickable(onClick = onClick).padding(start = 12.dp, end = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, size: Dp, enabled: Boolean, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(56.dp), enabled = enabled) {
        Icon(icon, label, Modifier.size(size), tint = Color.White.copy(alpha = if (enabled) 1f else 0.3f))
    }

/** Пока играет, кнопка квадратная, на паузе становится кругом. */
@Composable
private fun PlayButton(playing: Boolean, onClick: () -> Unit) {
    val corner by animateDpAsState(if (playing) 24.dp else 40.dp, label = "corner")
    Box(
        Modifier.size(80.dp).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.primary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Пауза" else "Играть",
            Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

/** Полукруг у края экрана при двойном тапе. */
@Composable
private fun SkipRipple(skip: Int) {
    val wave = remember { Animatable(0f) }
    var last by remember { mutableIntStateOf(0) }
    if (skip != 0) last = skip
    LaunchedEffect(skip) { if (skip != 0) { wave.snapTo(0.55f); wave.animateTo(1f, tween(260)) } }
    AnimatedVisibility(skip != 0, enter = fadeIn(tween(80)), exit = fadeOut(tween(300))) {
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                val radius = size.height * 0.95f
                val x = if (last < 0) size.width * 0.3f - radius else size.width * 0.7f + radius
                drawCircle(Color.White.copy(alpha = 0.16f), radius * wave.value, Offset(x, center.y))
            }
            Column(
                Modifier.align(if (last < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(if (last < 0) Icons.Rounded.Replay10 else Icons.Rounded.Forward10, null, Modifier.size(38.dp))
                Text(if (last < 0) "−${-last} сек" else "+$last сек", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun OsdLayer(osd: Osd?, fast: Boolean) = Box(Modifier.fillMaxSize()) {
    if (fast) OsdText("Скорость 2×", Modifier.align(Alignment.TopCenter))
    when (osd) {
        is Osd.Note -> OsdText(osd.text, Modifier.align(Alignment.TopCenter))
        is Osd.Level -> Column(
            Modifier.align(if (osd.left) Alignment.CenterStart else Alignment.CenterEnd).displayCutoutPadding()
                .padding(horizontal = 32.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("${(osd.value * 100).roundToInt()}", style = MaterialTheme.typography.labelLarge)
            val accent = MaterialTheme.colorScheme.primary
            Box(
                Modifier.padding(vertical = 10.dp).size(8.dp, 120.dp).clip(CircleShape).drawBehind {
                    drawRect(Color.White.copy(alpha = 0.24f))
                    val h = size.height * osd.value
                    drawRect(accent, Offset(0f, size.height - h), size.copy(height = h))
                }
            )
            Icon(
                if (osd.left) Icons.Rounded.BrightnessMedium else Icons.AutoMirrored.Rounded.VolumeUp,
                if (osd.left) "Яркость" else "Громкость", Modifier.size(22.dp),
            )
        }
        null -> Unit
    }
}

@Composable
private fun OsdText(text: String, modifier: Modifier) = Text(
    text,
    modifier.padding(top = 28.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.66f))
        .padding(horizontal = 18.dp, vertical = 9.dp),
    style = MaterialTheme.typography.labelLarge,
)

@Composable
private fun NextCard(state: PlayerState, actions: PlayerActions) {
    val next = state.next ?: return
    Surface(
        Modifier.width(290.dp).pointerInput(Unit) { detectTapGestures {} },
        shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (state.countdown != null) "Дальше через ${state.countdown}" else "Дальше",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                next.label.ifBlank { next.title }, style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = { actions.playAt(state.index + 1) }) { Text("Смотреть") }
                TextButton(onClick = actions::dismissNext) { Text("Не сейчас") }
            }
        }
    }
}
