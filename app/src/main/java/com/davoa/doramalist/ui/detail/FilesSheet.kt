package com.davoa.doramalist.ui.detail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davoa.doramalist.data.FileEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesSheet(vm: DetailViewModel, files: List<FileEntity>, onTelegram: () -> Unit, onClose: () -> Unit) {
    var dub by rememberSaveable { mutableStateOf("") }
    val message by vm.filesMessage.collectAsStateWithLifecycle()
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        vm.addFiles(it, dub)
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        vm.addFolder(it, dub)
    }

    ModalBottomSheet(
        onDismissRequest = {
            vm.filesMessage.value = null
            onClose()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "add") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Файлы и озвучки", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Добавь одну серию в разных озвучках, и в плеере их можно будет переключать.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = dub,
                        onValueChange = { dub = it },
                        label = { Text("Озвучка, если знаешь") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { pickFiles.launch(arrayOf("video/*", "application/octet-stream")) }) {
                            Text("Выбрать файлы")
                        }
                        OutlinedButton(onClick = { pickFolder.launch(null) }) { Text("Папку") }
                    }
                    OutlinedButton(onClick = onTelegram) { Text("Выбрать из Telegram") }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    if (files.any { it.episode == 0 }) {
                        Text(
                            "У некоторых файлов номер серии в названии не указан. Поставь его кнопками + и −.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { vm.numberFiles() }, contentPadding = PaddingValues(0.dp)) {
                            Text("Пронумеровать по порядку")
                        }
                    }
                }
            }
            items(files.sortedWith(compareBy({ it.season }, { it.episode }, { it.name })), key = { it.uri }) { file ->
                FileRow(file, vm, Modifier.animateItem())
            }
        }
    }
}

@Composable
private fun FileRow(file: FileEntity, vm: DetailViewModel, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                file.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                file.dubTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            enabled = file.episode > 0,
            onClick = { vm.updateFile(file.copy(episode = file.episode - 1)) },
        ) { Icon(Icons.Rounded.Remove, "Номер серии меньше") }
        Text(if (file.episode == 0) "?" else "${file.episode}", style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = { vm.updateFile(file.copy(episode = file.episode + 1)) }) {
            Icon(Icons.Rounded.Add, "Номер серии больше")
        }
        IconButton(onClick = { vm.forgetFile(file) }) { Icon(Icons.Rounded.Close, "Убрать из приложения") }
    }
}
