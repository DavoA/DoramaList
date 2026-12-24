package com.davoa.doramalist.ui.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.ui.PlayerView
import com.davoa.doramalist.App
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.FileEntity
import com.davoa.doramalist.ui.theme.AppTheme
import com.davoa.doramalist.ui.theme.DoramaTheme
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

class PlayerActivity : ComponentActivity() {
    private var inPip by mutableStateOf(false)

    private val vm: PlayerViewModel by viewModels {
        viewModelFactory {
            initializer {
                PlayerViewModel(
                    application as App,
                    intent.getIntExtra(SHOW, 0),
                    EpisodeRef(intent.getIntExtra(SEASON, 1), intent.getIntExtra(EPISODE, 1)),
                    direct = intent.getStringExtra(DIRECT)?.let {
                        FileEntity(it, 0, 1, 0, intent.getStringExtra(TITLE).orEmpty(), "Telegram")
                    },
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as App
        setContent {
            val flow = remember { app.settings.settings }
            val settings by flow.collectAsStateWithLifecycle(initialValue = null)
            // Плеер всегда тёмный, от светлой темы берём запасную.
            val theme = AppTheme.of(settings?.theme.orEmpty()).let { if (it.dark) it else AppTheme.SEOUL }
            DoramaTheme(theme) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    PlayerScreen(vm, inPip, onBack = ::finish, onPip = ::pip)
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun pip() {
        try {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        } catch (e: IllegalStateException) {
            // На некоторых прошивках окно поверх других запрещено, остаёмся в полном экране.
            inPip = false
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        vm.save()
        vm.player.pause()
    }

    companion object {
        private const val SHOW = "show"
        private const val SEASON = "season"
        private const val EPISODE = "episode"
        private const val DIRECT = "direct"
        private const val TITLE = "title"

        fun startDirect(context: Context, uri: String, title: String) = context.startActivity(
            Intent(context, PlayerActivity::class.java).putExtra(DIRECT, uri).putExtra(TITLE, title)
        )

        fun start(context: Context, showId: Int, ref: EpisodeRef) = context.startActivity(
            Intent(context, PlayerActivity::class.java)
                .putExtra(SHOW, showId)
                .putExtra(SEASON, ref.season)
                .putExtra(EPISODE, ref.episode)
        )
    }
}

private fun time(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}

@Composable
private fun PlayerActivity.PlayerScreen(vm: PlayerViewModel, inPip: Boolean, onBack: () -> Unit, onPip: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    var controls by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    val audio = remember { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    LaunchedEffect(controls, touches, state.playing, menuOpen) {
        if (controls && state.playing && !menuOpen) {
            delay(3500)
            controls = false
        }
    }
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(700)
            hint = null
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    useController = false
                    keepScreenOn = true
                    player = vm.player
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (inPip) return@Box

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controls = !controls },
                        onDoubleTap = {
                            if (it.x < size.width / 2) {
                                vm.seekBy(-10_000)
                                hint = "−10 секунд"
                            } else {
                                vm.seekBy(10_000)
                                hint = "+10 секунд"
                            }
                        },
                    )
                }
                .pointerInput(Unit) {
                    var left = false
                    var level = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            left = it.x < size.width / 2
                            level = if (left) window.attributes.screenBrightness.takeIf { b -> b >= 0 } ?: 0.5f
                            else audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                                audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        },
                    ) { _, drag ->
                        level = (level - drag / size.height).coerceIn(0f, 1f)
                        val percent = (level * 100).roundToInt()
                        if (left) {
                            window.attributes = window.attributes.apply {
                                screenBrightness = level.coerceAtLeast(0.01f)
                            }
                            hint = "Яркость $percent%"
                        } else {
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max).roundToInt(), 0)
                            hint = "Громкость $percent%"
                        }
                    }
                }
        )

        AnimatedVisibility(controls || state.error != null, enter = fadeIn(), exit = fadeOut()) {
            Controls(state, vm, onBack, onPip, { touches++ }, { menuOpen = it })
        }
        if (state.buffering) CircularProgressIndicator(Modifier.align(Alignment.Center).size(72.dp))
        hint?.let {
            Text(
                it,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun Controls(
    state: PlayerState,
    vm: PlayerViewModel,
    onBack: () -> Unit,
    onPip: () -> Unit,
    onTouch: () -> Unit,
    onMenu: (Boolean) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .displayCutoutPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
            Column(Modifier.weight(1f)) {
                Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                state.file?.takeIf { it.episode > 0 }?.let {
                    Text(
                        "Серия ${it.episode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }
            }
            IconButton(onClick = onPip) { Icon(Icons.Rounded.PictureInPictureAlt, "Маленькое окно") }
        }

        if (state.error != null) {
            Text(
                state.error,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 48.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(20.dp),
            )
        } else {
            Row(
                Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(36.dp),
            ) {
                SeekButton(Icons.Rounded.Replay10, "Назад на 10 секунд") { onTouch(); vm.seekBy(-10_000) }
                PlayButton(state.playing) { onTouch(); vm.togglePlay() }
                SeekButton(Icons.Rounded.Forward10, "Вперёд на 10 секунд") { onTouch(); vm.seekBy(10_000) }
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .displayCutoutPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
        ) {
            var dragging by remember { mutableStateOf(false) }
            var drag by remember { mutableFloatStateOf(0f) }
            val duration = state.duration.coerceAtLeast(1)
            val value = if (dragging) drag else (state.position.toFloat() / duration).coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(time((value * duration).toLong()), style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = value,
                    onValueChange = {
                        dragging = true
                        drag = it
                        onTouch()
                    },
                    onValueChangeFinished = {
                        vm.seekTo((drag * duration).toLong())
                        dragging = false
                    },
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Text(time(state.duration), style = MaterialTheme.typography.labelMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Menu("Озвучка: " + currentDub(state), onMenu) { close ->
                    state.dubs.forEach { file ->
                        Option(file.dubTitle, file.uri == state.file?.uri) {
                            vm.switchDub(file)
                            close()
                        }
                    }
                    if (state.audio.size > 1) {
                        HorizontalDivider()
                        state.audio.forEach { track ->
                            Option(track.title, track.selected) {
                                vm.select(track)
                                close()
                            }
                        }
                    }
                }
                if (state.subtitles.isNotEmpty()) {
                    Menu("Субтитры", onMenu) { close ->
                        Option("Выключить", state.subtitles.none { it.selected }) {
                            vm.subtitlesOff()
                            close()
                        }
                        state.subtitles.forEach { track ->
                            Option(track.title, track.selected) {
                                vm.select(track)
                                close()
                            }
                        }
                    }
                }
                Menu("${state.speed}x", onMenu) { close ->
                    listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { speed ->
                        Option("${speed}x", speed == state.speed) {
                            vm.setSpeed(speed)
                            close()
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                state.next?.let { next ->
                    TextButton(onClick = { vm.play(next) }) { Text("Серия ${next.episode}") }
                }
            }
        }
    }
}

private fun currentDub(state: PlayerState): String {
    val track = state.audio.firstOrNull { it.selected }?.title
    val file = state.file ?: return ""
    return if (state.dubs.size == 1 && state.audio.size > 1 && track != null) track else file.dubTitle
}

@Composable
private fun SeekButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)),
    ) { Icon(icon, label, Modifier.size(34.dp)) }
}

@Composable
private fun PlayButton(playing: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
    ) {
        Icon(
            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (playing) "Пауза" else "Играть",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(44.dp),
        )
    }
}

@Composable
private fun Menu(label: String, onOpen: (Boolean) -> Unit, content: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val close = {
        open = false
        onOpen(false)
    }
    Box {
        TextButton(onClick = {
            open = true
            onOpen(true)
        }) { Text(label, color = Color.White, maxLines = 1) }
        DropdownMenu(expanded = open, onDismissRequest = close) { content(close) }
    }
}

@Composable
private fun Option(title: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(title) },
        onClick = onClick,
        trailingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, "Выбрано") }
        } else null,
    )
}
