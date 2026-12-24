package com.davoa.doramalist.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.davoa.doramalist.App
import com.davoa.doramalist.data.AppSettings
import com.davoa.doramalist.data.diskUsage
import com.davoa.doramalist.data.formatSize
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.loadCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StorageBlock(app: App, settings: AppSettings) {
    val scope = rememberCoroutineScope()
    var videos by remember { mutableStateOf<Long?>(null) }
    var pictures by remember { mutableStateOf<Long?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        videos = app.telegram.usedBytes()
        pictures = withContext(Dispatchers.IO) { diskUsage(app.cacheDir) }
    }

    fun clean(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            error = (loadCatching(block) as? Load.Failed)?.message
            refresh++
            busy = false
        }
    }

    Block("Память") {
        UsageRow("Видео из Telegram", videos, !busy) { ask = true }
        UsageRow("Картинки и описания", pictures, !busy) {
            clean { withContext(Dispatchers.IO) { app.cacheDir.listFiles()?.forEach { it.deleteRecursively() } } }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Удалять видео после просмотра")
                Text(
                    "Досмотрел серию и закрыл её, загруженная копия удалится. В чате видео останется.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(settings.deleteWatched, { scope.launch { app.settings.setDeleteWatched(it) } })
        }
        Text("Сколько места можно занять видео")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(1, 2, 4, 10).forEach { gb ->
                FilterChip(settings.cacheLimitGb == gb, {
                    clean {
                        app.settings.setCacheLimit(gb)
                        app.telegram.trimToLimit()
                    }
                }, { Text("$gb ГБ") })
            }
        }
    }

    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("Удалить загруженные видео?") },
            text = { Text("Отметки серий и место просмотра останутся, а сами видео снова загрузятся из чата, когда понадобятся.") },
            confirmButton = {
                TextButton(onClick = {
                    ask = false
                    clean { app.telegram.clearCache() }
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun UsageRow(title: String, bytes: Long?, enabled: Boolean, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(
                bytes?.let(::formatSize) ?: "Считаю…",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = onClear, enabled = enabled && (bytes ?: 0) > 1_048_576) { Text("Удалить") }
    }
}
