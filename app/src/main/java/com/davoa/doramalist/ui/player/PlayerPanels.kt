package com.davoa.doramalist.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.davoa.doramalist.data.posterUrl
import com.davoa.doramalist.ui.components.ProgressLine

enum class Panel(val title: String) {
    EPISODES("Серии"), HEROES("Герои"), AUDIO("Озвучка"), SUBTITLES("Субтитры"), SETTINGS("Настройки просмотра")
}

private val Item = RoundedCornerShape(14.dp)

@Composable
fun PanelContent(panel: Panel, state: PlayerState, actions: PlayerActions, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val title = if (panel == Panel.EPISODES && state.title.isBlank()) "Видео из чата" else panel.title
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть") }
        }
        when (panel) {
            Panel.EPISODES -> Episodes(state, actions, onClose)
            Panel.HEROES -> HeroesPanel(state, actions)
            Panel.AUDIO -> Options {
                state.item?.dubs.orEmpty().forEach { file ->
                    Choice(file.dubTitle, file.uri == state.file?.uri) { actions.switchDub(file) }
                }
                if (state.audio.size > 1) {
                    Caption("Дорожки внутри файла")
                    state.audio.forEach { Choice(it.title, it.selected) { actions.select(it) } }
                }
                if (state.item?.dubs.orEmpty().size < 2 && state.audio.size < 2) {
                    Note("У этой серии одна озвучка. Добавь её же в другой озвучке на странице дорамы, и здесь появится выбор.")
                }
            }
            Panel.SUBTITLES -> Options {
                Choice("Без субтитров", state.subtitles.none { it.selected }) { actions.subtitlesOff() }
                state.subtitles.forEach { Choice(it.title, it.selected) { actions.select(it) } }
                Caption("Размер")
                Segments(
                    listOf(0.75f to "Мелкий", 1f to "Обычный", 1.35f to "Крупный"), state.subtitleScale,
                    actions::setSubtitleScale,
                )
            }
            Panel.SETTINGS -> Settings(state, actions)
        }
    }
}

@Composable
private fun Options(content: @Composable () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 20.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
) { content() }

@Composable
private fun Caption(text: String) = Text(
    text,
    Modifier.padding(start = 8.dp, top = 14.dp, bottom = 6.dp),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Note(text: String) = Text(
    text, Modifier.padding(8.dp),
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Choice(title: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(Item)
            .background(if (selected) scheme.primary.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title, Modifier.weight(1f), color = if (selected) scheme.primary else scheme.onSurface,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (selected) Icon(Icons.Rounded.Check, "Выбрано", tint = scheme.primary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Segments(options: List<Pair<T, String>>, selected: T?, onPick: (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    FlowRow(
        Modifier.padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, title) ->
            val on = value == selected
            Text(
                title,
                Modifier.clip(Item).background(if (on) scheme.primary else scheme.surfaceVariant)
                    .clickable { onPick(value) }.padding(horizontal = 14.dp, vertical = 10.dp),
                color = if (on) scheme.onPrimary else scheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun Settings(state: PlayerState, actions: PlayerActions) = Options {
    Caption("Скорость")
    Segments(
        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).map { it to "${it.toString().removeSuffix(".0")}×" },
        state.speed, actions::setSpeed,
    )
    Caption("Картинка")
    Segments(Resize.entries.map { it to it.title }, state.resize, actions::setResize)
    Caption("Громче обычного")
    Segments(listOf(0 to "Выкл", 6 to "+6 дБ", 12 to "+12 дБ"), state.boost, actions::setBoost)
    Caption("Таймер сна")
    val sleep = when (val s = state.sleep) {
        null -> 0
        Sleep.EndOfEpisode -> -1
        is Sleep.At -> s.minutes
    }
    Segments(listOf(0 to "Выкл", -1 to "До конца серии", 15 to "15 мин", 30 to "30 мин", 60 to "1 час"), sleep) {
        actions.setSleep(
            when (it) {
                0 -> null
                -1 -> Sleep.EndOfEpisode
                else -> Sleep.At(it, System.currentTimeMillis() + it * 60_000L)
            }
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Включать следующую серию", Modifier.weight(1f))
        Switch(state.autoNext, actions::setAutoNext)
    }
}

@Composable
private fun Episodes(state: PlayerState, actions: PlayerActions, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { if (state.index > 1) list.scrollToItem(state.index - 1) }
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 20.dp, top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(state.items, key = { i, _ -> i }) { index, item ->
            val current = index == state.index
            Row(
                Modifier.fillMaxWidth().clip(Item)
                    .background(if (current) scheme.primary.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable {
                        if (!current) actions.playAt(index)
                        onClose()
                    }
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.label.isNotBlank()) {
                    Box(
                        Modifier.size(104.dp, 58.dp).clip(RoundedCornerShape(10.dp)).background(scheme.surfaceVariant)
                            .then(if (current) Modifier.border(2.dp, scheme.primary, RoundedCornerShape(10.dp)) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${item.ref.episode}", style = MaterialTheme.typography.titleLarge, color = scheme.onSurfaceVariant)
                        if (item.still != null) {
                            AsyncImage(posterUrl(item.still, "w300"), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        item.label.ifBlank { item.title }, maxLines = if (item.label.isBlank()) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (current) scheme.primary else scheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (item.label.isNotBlank() && item.title.isNotBlank()) {
                        Text(
                            item.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                        )
                    }
                    if (!item.watched && item.progress > 0.01f) {
                        Spacer(Modifier.height(6.dp))
                        ProgressLine(item.progress)
                    }
                }
                when {
                    current -> Icon(Icons.Rounded.GraphicEq, "Сейчас играет", Modifier.padding(start = 8.dp), tint = scheme.primary)
                    item.watched -> Icon(Icons.Rounded.Check, "Просмотрено", Modifier.padding(start = 8.dp), tint = scheme.secondary)
                }
            }
        }
    }
}
