package com.davoa.doramalist.ui.telegram

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.davoa.doramalist.App
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.telegram.TgState
import com.davoa.doramalist.data.telegram.TgVideo
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.Message
import com.davoa.doramalist.ui.components.openUrl
import com.davoa.doramalist.ui.components.pressable
import com.davoa.doramalist.ui.formatDate
import com.davoa.doramalist.ui.player.PlayerActivity
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** showId задан, когда видео выбирают для конкретной дорамы. */
@Composable
fun TelegramScreen(bottom: PaddingValues, showId: Int?, onDone: () -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val vm = viewModel { TelegramViewModel(app, showId) }
    val auth by vm.auth.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val choosing by vm.choosing.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        when (val state = auth) {
            TgState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            TgState.NoKeys -> KeysForm(vm)
            TgState.Phone -> InputForm(
                vm, "Вход в Telegram", "Номер телефона с кодом страны. Код придёт в сам Telegram.",
                "Телефон", KeyboardType.Phone, "Получить код", vm::sendPhone, showReset = true,
            )
            TgState.Code -> InputForm(
                vm, "Введи код", "Он пришёл в Telegram от официального чата или по СМС.",
                "Код", KeyboardType.Number, "Войти", vm::sendCode,
            )
            is TgState.Password -> InputForm(
                vm, "Облачный пароль",
                if (state.hint.isBlank()) "У тебя включена двухэтапная защита." else "Подсказка: ${state.hint}",
                "Пароль", KeyboardType.Password, "Войти", vm::sendPassword,
            )
            is TgState.Failed -> Message("Не получилось", state.message, action = "Ввести ключи заново") { vm.resetKeys() }
            TgState.Ready -> {
                val current = settings
                when {
                    current == null -> Unit
                    current.tgChatId == 0L || choosing -> ChatPicker(vm, bottom)
                    else -> Videos(vm, current.tgChatId, current.tgChatTitle, showId, bottom, onDone)
                }
            }
        }
    }
}

@Composable
private fun FormColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        content()
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun Hint(text: String) = Text(
    text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun KeysForm(vm: TelegramViewModel) {
    val context = LocalContext.current
    val error by vm.error.collectAsStateWithLifecycle()
    var id by rememberSaveable { mutableStateOf("") }
    var hash by rememberSaveable { mutableStateOf("") }
    FormColumn {
        Text("Подключить Telegram", style = MaterialTheme.typography.headlineMedium)
        Hint(
            "Чтобы смотреть видео из своих чатов, нужны личные ключи. Войди на my.telegram.org, открой " +
                "API development tools, создай приложение и скопируй api_id и api_hash."
        )
        Hint("Ключи и вход хранятся только на этом телефоне. Никому их не показывай.")
        OutlinedTextField(
            id, { id = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("api_id") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(
            hash, { hash = it }, Modifier.fillMaxWidth(), label = { Text("api_hash") }, singleLine = true,
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { vm.saveKeys(id, hash) },
                enabled = id.toIntOrNull() != null && hash.trim().length == 32,
            ) { Text("Дальше") }
            TextButton(onClick = { context.openUrl("https://my.telegram.org/apps") }) { Text("Получить ключи") }
        }
    }
}

@Composable
private fun InputForm(
    vm: TelegramViewModel, title: String, text: String, label: String, keyboard: KeyboardType,
    action: String, onSend: (String) -> Unit, showReset: Boolean = false,
) {
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    // Код и пароль намеренно не сохраняются при пересоздании экрана.
    var value by remember(title) { mutableStateOf("") }
    FormColumn {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Hint(text)
        OutlinedTextField(
            value, { value = it }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            visualTransformation = if (keyboard == KeyboardType.Password) PasswordVisualTransformation()
            else VisualTransformation.None,
            isError = error != null,
            supportingText = error?.let { message -> { Text(message) } },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSend(value) }, enabled = value.isNotBlank() && !busy) {
                Text(if (busy) "Секунду…" else action)
            }
            if (showReset) TextButton(onClick = { vm.resetKeys() }) { Text("Другие ключи") }
        }
    }
}

@Composable
private fun TgImage(vm: TelegramViewModel, id: Int?, modifier: Modifier) {
    val path by produceState<String?>(null, id) { value = id?.let { vm.image(it) } }
    AsyncImage(
        model = path?.let(::File), contentDescription = null, contentScale = ContentScale.Crop,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
private fun SearchField(value: String, hint: String, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    placeholder = { Text(hint) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
    singleLine = true, shape = CircleShape,
)

@Composable
private fun ChatPicker(vm: TelegramViewModel, bottom: PaddingValues) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Откуда брать видео?", style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 6.dp),
        )
        SearchField(text, "Чат, канал или бот") {
            text = it
            vm.loadChats(it)
        }
        when (val s = chats) {
            Load.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            is Load.Failed -> Message("Чаты не загрузились", s.message, action = "Повторить") { vm.loadChats(text) }
            is Load.Ready -> LazyColumn(contentPadding = PaddingValues(bottom = bottom.calculateBottomPadding() + 16.dp)) {
                items(s.data, key = { it.id }) { chat ->
                    Row(
                        Modifier.fillMaxWidth().pressable { vm.choose(chat) }.padding(horizontal = 20.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TgImage(vm, chat.photoId, Modifier.size(50.dp).clip(CircleShape))
                        Spacer(Modifier.width(14.dp))
                        Text(chat.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Videos(
    vm: TelegramViewModel, chatId: Long, title: String, showId: Int?, bottom: PaddingValues, onDone: () -> Unit,
) {
    val context = LocalContext.current
    val state by vm.videos.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val picked by vm.picked.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    val list = rememberLazyListState()

    LaunchedEffect(chatId) { vm.openChat(chatId) }
    // Вернулся из Telegram: сразу смотрим, не пришло ли что-то новое.
    LifecycleResumeEffect(chatId) {
        vm.refresh()
        onPauseOrDispose { }
    }
    // Новое видео встаёт сверху. Если список не прокручен, показываем его.
    val top = state.items.firstOrNull()?.messageId
    var lastTop by remember(chatId) { mutableStateOf(top) }
    LaunchedEffect(top) {
        val added = state.items.indexOfFirst { it.messageId == lastTop }
        if (added > 0 && list.firstVisibleItemIndex <= added) list.animateScrollToItem(0)
        lastTop = top
    }
    LaunchedEffect(list, state.items.size) {
        snapshotFlow {
            val info = list.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 6
        }.distinctUntilChanged().collect { if (it) vm.more() }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Сменить чат",
                    Modifier.clip(MaterialTheme.shapes.small).clickable { vm.choosing.value = true }
                        .padding(vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                )
                if (showId != null) Hint("Отметь серии для этой дорамы")
            }
            IconButton(onClick = vm::refresh, enabled = !state.refreshing) {
                if (state.refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh, "Обновить список")
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "Ещё") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Очистить загруженные видео") }, {
                        menu = false
                        vm.clearCache()
                    })
                    DropdownMenuItem({ Text("Выйти из Telegram") }, {
                        menu = false
                        vm.logOut()
                    })
                }
            }
        }
        SearchField(query, "Поиск по подписи", vm::search)
        error?.let { Text(it, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error) }

        Box(Modifier.weight(1f)) {
            when {
                state.items.isEmpty() && state.loading ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.items.isEmpty() && state.error != null ->
                    Message("Видео не загрузились", state.error.orEmpty(), action = "Повторить") { vm.reload() }
                state.items.isEmpty() -> Message(
                    "Видео здесь нет",
                    if (query.isBlank()) "Возможно, в этом чате присылают ссылки, а не сами видео." else "Попробуй другое слово.",
                )
                else -> PullToRefreshBox(state.refreshing, vm::refresh, Modifier.fillMaxSize()) { LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp, top = 8.dp,
                        bottom = bottom.calculateBottomPadding() + if (showId != null) 96.dp else 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.items, key = { it.messageId }) { video ->
                        VideoRow(vm, video, if (showId != null) video in picked else null) {
                            if (showId != null) vm.toggle(video)
                            else vm.play(video) { file ->
                                if (file != null) PlayerActivity.start(context, file.showId, EpisodeRef(file.season, file.episode))
                                else PlayerActivity.startDirect(context, video.uri, video.title)
                            }
                        }
                    }
                } }
            }
            if (picked.isNotEmpty()) {
                Button(
                    onClick = { vm.attach(onDone) },
                    enabled = !busy,
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = bottom.calculateBottomPadding() + 20.dp).height(52.dp),
                ) { Text(if (busy) "Добавляю…" else "Добавить: ${picked.size}") }
            }
        }
    }
}

@Composable
private fun VideoRow(vm: TelegramViewModel, video: TgVideo, selected: Boolean?, onClick: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().pressable(onClick),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(120.dp).height(68.dp).clip(MaterialTheme.shapes.medium)) {
                TgImage(vm, video.thumbId, Modifier.fillMaxSize())
                Icon(
                    Icons.Rounded.PlayArrow, null, tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f)).padding(5.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    video.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                val day = Instant.ofEpochSecond(video.date.toLong()).atZone(ZoneId.systemDefault()).toLocalDate()
                Text(
                    listOfNotNull(
                        video.duration.takeIf { it > 0 }?.let { "${(it + 30) / 60} мин" },
                        String.format(Locale.US, "%.0f МБ", video.size / 1_048_576.0),
                        formatDate(day.toString()),
                    ).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected != null) {
                Icon(
                    if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    if (selected) "Выбрано" else "Не выбрано",
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}
