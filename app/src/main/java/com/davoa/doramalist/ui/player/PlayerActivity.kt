package com.davoa.doramalist.ui.player

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.davoa.doramalist.App
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.FileEntity
import com.davoa.doramalist.ui.theme.AppTheme
import com.davoa.doramalist.ui.theme.DoramaTheme
import kotlin.math.roundToInt

class PlayerActivity : ComponentActivity(), DeviceControls {
    private var inPip by mutableStateOf(false)
    private val audio by lazy { getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    private val vm: PlayerViewModel by viewModels {
        viewModelFactory {
            initializer {
                PlayerViewModel(
                    application as App,
                    intent.getIntExtra(SHOW, 0),
                    EpisodeRef(intent.getIntExtra(SEASON, 1), intent.getIntExtra(EPISODE, 1)),
                    direct = intent.getStringExtra(DIRECT)?.let {
                        FileEntity(it, 0, 1, 0, intent.getStringExtra(TITLE).orEmpty(), "")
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
            // Плеер всегда тёмный, вместо светлой темы берём запасную.
            val theme = AppTheme.of(settings?.theme.orEmpty()).let { if (it.dark) it else AppTheme.SEOUL }
            val state by vm.state.collectAsStateWithLifecycle()
            DoramaTheme(theme) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AndroidView(
                        factory = {
                            PlayerView(it).apply {
                                useController = false
                                player = vm.player
                            }
                        },
                        update = {
                            it.keepScreenOn = state.playing || state.buffering
                            it.resizeMode = when (state.resize) {
                                Resize.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                Resize.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                Resize.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            }
                            it.subtitleView?.setFractionalTextSize(
                                SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * state.subtitleScale
                            )
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (!inPip) PlayerUi(state, vm, this@PlayerActivity)
                }
            }
        }
    }

    override var brightness: Float
        get() = window.attributes.screenBrightness.takeIf { it >= 0 } ?: 0.5f
        set(value) {
            window.attributes = window.attributes.apply { screenBrightness = value.coerceAtLeast(0.01f) }
        }

    override var volume: Float
        get() = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        set(value) {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * max).roundToInt(), 0)
        }

    override fun back() = finish()

    override fun rotate() {
        val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        requestedOrientation = if (portrait) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    override fun pip() {
        try {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        } catch (e: IllegalStateException) {
            // На некоторых прошивках маленькое окно запрещено, остаёмся в полном экране.
            inPip = false
        }
    }

    /** Свернул приложение во время просмотра: видео уходит в маленькое окно. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (vm.state.value.playing) pip()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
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
