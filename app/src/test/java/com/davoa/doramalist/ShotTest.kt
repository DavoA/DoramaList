package com.davoa.doramalist

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.FileEntity
import com.davoa.doramalist.ui.player.*
import com.davoa.doramalist.ui.theme.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, qualifiers = "w873dp-h393dp-land-420dpi")
class ShotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun f(ep: Int, dub: String) = FileEntity("content://$ep$dub", 1, 1, ep, "f", dub)
    private val items = (1..8).map {
        PlayItem(EpisodeRef(1, it), "Серия $it", if (it % 2 == 0) "Последнее желание" else "", listOf(f(it, "SoftBox"), f(it, "DubLik")),
            progress = if (it == 3) 0.4f else 0f, watched = it < 3)
    }
    private val base = PlayerState("Если ты загадаешь желание", items, 3, file = items[3].dubs[0], playing = false,
        heroes = listOf(Hero(1, "Yoon Gyeo-re", "Чи Чан Ук", null, "главный, попал в хоспис"), Hero(2, "Seo Yeon-ju", "Чхве Су Ён", null, "медсестра"), Hero(3, "Kang Tae-sik", "Сон Дон Иль", null), Hero(4, "Ha Jun-kyung", "Вон Джи Ан", null)), position = 1_325_000, duration = 3_905_000, buffered = 1_900_000)
    private val actions = object : PlayerActions {
        override fun togglePlay() {} ; override fun seekBy(ms: Long) {} ; override fun seekTo(ms: Long) {}
        override fun playAt(index: Int) {} ; override fun switchDub(file: FileEntity) {}
        override fun select(option: TrackOption) {} ; override fun subtitlesOff() {}
        override fun setSpeed(value: Float) {} ; override fun setFast(on: Boolean) {}
        override fun setResize(value: Resize) {} ; override fun setAutoNext(on: Boolean) {}
        override fun setBoost(db: Int) {} ; override fun setSubtitleScale(value: Float) {}
        override fun setSleep(value: Sleep?) {} ; override fun dismissNext() {} ; override fun setHeroNote(id: Int, note: String) {}
        override suspend fun frame(ms: Long): Bitmap? = null
    }
    private val device = object : DeviceControls {
        override var brightness = 0.5f ; override var volume = 0.5f
        override fun back() {} ; override fun pip() {} ; override fun rotate() {}
    }

    private fun shot(name: String, state: PlayerState, panel: Panel? = null) {
        rule.setContent {
            DoramaTheme(AppTheme.SEOUL) {
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF5B7C99), Color(0xFFD9B08C), Color(0xFF6B4B5E))))) {
                    PlayerUi(state, actions, device, panel)
                }
            }
        }
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(Canvas(b)) }
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun controls() = shot("controls", base)
    @Test fun episodes() = shot("episodes", base, Panel.EPISODES)
    @Test fun heroes() = shot("heroes", base, Panel.HEROES)
    @Test @Config(qualifiers = "w393dp-h873dp-port-420dpi") fun heroesportrait() = shot("heroesportrait", base, Panel.HEROES)
    @Test fun audio() = shot("audio", base, Panel.AUDIO)
    @Test fun settings() = shot("settings", base.copy(sleep = Sleep.EndOfEpisode), Panel.SETTINGS)
    @Test @Config(qualifiers = "w393dp-h873dp-port-420dpi") fun portraitpanel() = shot("portraitpanel", base, Panel.EPISODES)
    @Test fun next() = shot("next", base.copy(position = 3_890_000))
    @Test @Config(qualifiers = "w393dp-h873dp-port-420dpi") fun portrait() = shot("portrait", base)
}
