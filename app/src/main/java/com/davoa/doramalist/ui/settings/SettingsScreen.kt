package com.davoa.doramalist.ui.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davoa.doramalist.App
import com.davoa.doramalist.BuildConfig
import com.davoa.doramalist.data.AppSettings
import com.davoa.doramalist.ui.components.KeyCard
import com.davoa.doramalist.ui.components.pressable
import com.davoa.doramalist.ui.plural
import com.davoa.doramalist.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(bottom: PaddingValues) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    val flow = remember { app.settings.settings }
    val settings by flow.collectAsStateWithLifecycle(initialValue = AppSettings(apiKey = "…"))

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun withFile(uri: Uri?, block: suspend (Uri) -> String) {
        if (uri == null) return
        scope.launch {
            val message = try {
                withContext(Dispatchers.IO) { block(uri) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Не получилось: файл не читается или это не копия DoramaList"
            }
            toast(message)
        }
    }

    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        withFile(uri) {
            val data = app.library.export()
            context.contentResolver.openOutputStream(it, "wt")!!.use { out -> out.write(data.toByteArray()) }
            "Копия сохранена"
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        withFile(uri) {
            val text = context.contentResolver.openInputStream(it)!!.use { s -> s.readBytes().decodeToString() }
            "Загружено: " + plural(app.library.restore(text), "дорама", "дорамы", "дорам")
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = bottom.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Настройки",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 4.dp),
        )

        Block("Оформление") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTheme.entries.forEach { theme ->
                    ThemeCard(theme, settings.theme == theme.name, Modifier.weight(1f)) {
                        scope.launch { app.settings.setTheme(theme.name) }
                    }
                }
            }
        }

        Block("Новые серии") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Присылать уведомление, когда у дорамы из «Смотрю» или «Буду смотреть» выходит серия",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
                Switch(
                    checked = settings.notifications,
                    onCheckedChange = { scope.launch { app.settings.setNotifications(it) } },
                )
            }
        }

        if (settings.apiKey.isBlank()) {
            KeyCard()
        } else {
            Block("База дорам") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ключ TMDB подключён", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { scope.launch { app.settings.setApiKey("") } }) { Text("Заменить") }
                }
            }
        }

        StorageBlock(app, settings)

        Block("Резервная копия") {
            Text(
                "Списки, оценки и отметки серий в одном файле. Пригодится при смене телефона.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { export.launch("doramalist-backup.json") }) { Text("Сохранить") }
                OutlinedButton(onClick = { restore.launch(arrayOf("*/*")) }) { Text("Загрузить") }
            }
        }

        Text(
            "DoramaList ${BuildConfig.VERSION_NAME}\n" +
                "This product uses the TMDB API but is not endorsed or certified by TMDB.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
internal fun Block(title: String, content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun ThemeCard(theme: AppTheme, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.pressable(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(MaterialTheme.shapes.large)
                .background(theme.background)
                .border(
                    if (selected) 3.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    MaterialTheme.shapes.large,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Dot(theme.primary)
                Dot(theme.secondary)
                Dot(theme.raised)
            }
        }
        Text(theme.title, style = MaterialTheme.typography.labelMedium, minLines = 2)
    }
}

@Composable
private fun Dot(color: Color) = Box(Modifier.size(18.dp).clip(CircleShape).background(color))
