package com.davoa.doramalist.ui.detail

import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.davoa.doramalist.App
import com.davoa.doramalist.data.CastMember
import com.davoa.doramalist.data.Episode
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.ShowEntity
import com.davoa.doramalist.data.TvDetails
import com.davoa.doramalist.data.WatchStatus
import com.davoa.doramalist.data.asianCountries
import com.davoa.doramalist.data.countryTitle
import com.davoa.doramalist.data.posterUrl
import com.davoa.doramalist.ui.components.KeyCard
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.Message
import com.davoa.doramalist.ui.components.PetalRain
import com.davoa.doramalist.ui.components.Poster
import com.davoa.doramalist.ui.components.PosterRow
import com.davoa.doramalist.ui.components.ProgressLine
import com.davoa.doramalist.ui.components.Score
import com.davoa.doramalist.ui.components.SectionTitle
import com.davoa.doramalist.ui.components.StatusBarScrim
import com.davoa.doramalist.ui.components.openUrl
import com.davoa.doramalist.ui.components.pressable
import com.davoa.doramalist.ui.formatDate
import com.davoa.doramalist.ui.parseDate
import com.davoa.doramalist.ui.player.PlayerActivity
import com.davoa.doramalist.ui.plural
import java.time.LocalDate
import java.util.Locale

@Composable
fun DetailScreen(
    id: Int,
    onBack: () -> Unit,
    onOpen: (Int) -> Unit,
    onPerson: (Int) -> Unit,
    onTelegram: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as App
    val vm = viewModel { DetailViewModel(app, id) }
    val state by vm.details.collectAsStateWithLifecycle()
    val celebrate by vm.celebrate.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        when (val s = state) {
            Load.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            is Load.Failed -> Box(Modifier.statusBarsPadding().padding(top = 56.dp)) {
                if (s.needsKey) KeyCard(Modifier.padding(16.dp))
                else Message("Не загрузилось", s.message, action = "Повторить", onAction = vm::reload)
            }
            is Load.Ready -> Content(s.data, vm, onOpen, onPerson, onTelegram)
        }
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .statusBarsPadding()
                .padding(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f)),
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }

        if (celebrate) PetalRain { vm.celebrate.value = false }
    }
}

@Composable
private fun Content(
    d: TvDetails,
    vm: DetailViewModel,
    onOpen: (Int) -> Unit,
    onPerson: (Int) -> Unit,
    onTelegram: () -> Unit,
) {
    val show by vm.show.collectAsStateWithLifecycle()
    val watched by vm.watched.collectAsStateWithLifecycle()
    val season by vm.season.collectAsStateWithLifecycle()
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val files by vm.files.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showFiles by rememberSaveable { mutableStateOf(false) }
    var askThrough by remember { mutableStateOf<EpisodeRef?>(null) }

    LazyColumn(
        Modifier.fillMaxSize().navigationBarsPadding(),
        state = list,
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "header") { Header(d, list) }
        item(key = "status") { StatusRow(show, vm) }
        item(key = "links") { Links(d) }
        if (show != null) item(key = "mine") { Mine(show!!, vm) }
        item(key = "overview") { Overview(d) }
        item(key = "cast") { Cast(d.aggregateCredits.cast.distinctBy { it.id }.take(20), onPerson) }

        if (d.realSeasons.isNotEmpty()) {
            item(key = "episodes") {
                SectionTitle("Серии")
                if (d.realSeasons.size > 1) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        d.realSeasons.forEach { s ->
                            FilterChip(
                                selected = s.seasonNumber == season,
                                onClick = { vm.selectSeason(s.seasonNumber) },
                                label = { Text("Сезон ${s.seasonNumber}") },
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = { showFiles = true },
                    modifier = Modifier.padding(horizontal = 20.dp),
                ) {
                    Icon(Icons.Rounded.VideoLibrary, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (files.isEmpty()) "Добавить видео" else "Файлы и озвучки")
                }
                Text(
                    "Зажми серию, чтобы отметить и все предыдущие",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            when (val e = episodes) {
                Load.Loading -> item(key = "ep-loading") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is Load.Failed -> item(key = "ep-error") {
                    Message("Серии не загрузились", e.message, action = "Повторить") { vm.selectSeason(season) }
                }
                is Load.Ready -> items(e.data, key = { "ep-${it.seasonNumber}-${it.episodeNumber}" }) { ep ->
                    val ref = EpisodeRef(ep.seasonNumber, ep.episodeNumber)
                    EpisodeRow(ep, ref in watched, { vm.toggle(ref) }, { askThrough = ref },
                        dubs = files.count { it.season == ref.season && it.episode == ref.episode },
                        progress = playback[ref]?.takeIf { it.duration > 0 }
                            ?.let { it.position.toFloat() / it.duration } ?: 0f,
                        onPlay = { PlayerActivity.start(context, d.id, ref) },
                    )
                }
            }
        }
        item(key = "similar") {
            val similar = remember(d) {
                d.recommendations.results
                    .filter { it.posterPath != null && it.originCountry.any { c -> c in asianCountries } }
                    .distinctBy { it.id }
            }
            PosterRow("Похожие", similar, onOpen = onOpen)
        }
    }

    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    StatusBarScrim(scrolled)

    if (showFiles) {
        FilesSheet(vm, files, onTelegram = {
            showFiles = false
            onTelegram()
        }) { showFiles = false }
    }

    askThrough?.let { ref ->
        AlertDialog(
            onDismissRequest = { askThrough = null },
            title = { Text("Отметить до ${ref.episode}-й серии?") },
            text = { Text("Все серии по эту включительно станут просмотренными.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.markThrough(ref)
                    askThrough = null
                }) { Text("Отметить") }
            },
            dismissButton = { TextButton(onClick = { askThrough = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun Header(d: TvDetails, list: LazyListState) {
    val background = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(400.dp).clipToBounds()) {
        AsyncImage(
            model = posterUrl(d.backdropPath ?: d.posterPath, "w1280"),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                if (list.firstVisibleItemIndex == 0) translationY = list.firstVisibleItemScrollOffset * 0.45f
            },
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.3f),
                    0.3f to Color.Transparent,
                    0.9f to background,
                    1f to background,
                )
            )
        )
        Row(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Poster(d.posterPath, d.name, Modifier.width(116.dp))
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    d.name.ifBlank { d.originalName },
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(
                        d.year,
                        d.originCountry.firstOrNull()?.let(::countryTitle).orEmpty(),
                        d.realSeasons.sumOf { it.episodeCount }
                            .takeIf { it > 0 }?.let { plural(it, "серия", "серии", "серий") }.orEmpty(),
                    ).filter { it.isNotBlank() }.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Score(d.voteAverage)
            }
        }
    }
}

@Composable
private fun StatusRow(show: ShowEntity?, vm: DetailViewModel) {
    var askRemove by remember { mutableStateOf(false) }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WatchStatus.entries.forEach { status ->
            val selected = show?.watchStatus == status
            FilterChip(
                selected = selected,
                onClick = { if (selected) askRemove = true else vm.setStatus(status) },
                label = { Text(status.title) },
                leadingIcon = if (selected) {
                    { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                } else null,
                modifier = Modifier.animateContentSize(),
            )
        }
    }
    if (askRemove) {
        AlertDialog(
            onDismissRequest = { askRemove = false },
            title = { Text("Убрать из списков?") },
            text = { Text("Отметки серий, оценка и заметка тоже удалятся.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.remove()
                    askRemove = false
                }) { Text("Убрать") }
            },
            dismissButton = { TextButton(onClick = { askRemove = false }) { Text("Оставить") } },
        )
    }
}

@Composable
private fun Links(d: TvDetails) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var copyMenu by remember { mutableStateOf(false) }
    val names = remember(d) {
        listOf(d.name, d.englishName, d.originalName).filter { it.isNotBlank() }.distinct()
    }
    val searchName = d.englishName.ifBlank { d.name.ifBlank { d.originalName } }

    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        d.trailerKey?.let { key ->
            AssistChip(
                onClick = { context.openUrl("https://www.youtube.com/watch?v=$key") },
                label = { Text("Трейлер") },
                leadingIcon = { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)) },
            )
        }
        Box {
            AssistChip(
                onClick = { copyMenu = true },
                label = { Text("Скопировать название") },
                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)) },
            )
            DropdownMenu(expanded = copyMenu, onDismissRequest = { copyMenu = false }) {
                names.forEach { name ->
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        clipboard.setText(AnnotatedString(name))
                        copyMenu = false
                        Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
                    })
                }
            }
        }
        AssistChip(
            onClick = {
                val q = Uri.encode("$searchName kdrama reaction")
                context.openUrl("https://www.youtube.com/results?search_query=$q")
            },
            label = { Text("Реакции") },
            leadingIcon = { Icon(Icons.Rounded.Forum, null, Modifier.size(18.dp)) },
        )
    }
}

@Composable
private fun Mine(show: ShowEntity, vm: DetailViewModel) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable(show.note) { mutableStateOf(show.note) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text(
            if (show.rating > 0) "Моя оценка: ${show.rating} из 10" else "Моя оценка",
            fontWeight = FontWeight.SemiBold,
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            for (i in 1..10) {
                val filled = i <= show.rating
                val scale by animateFloatAsState(
                    if (filled) 1.1f else 0.92f,
                    spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "heart",
                )
                Icon(
                    if (filled) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    "Оценка $i",
                    tint = if (filled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        // Повторное нажатие на свою оценку снимает её.
                        .clickable { vm.setRating(if (show.rating == i) 0 else i) }
                        .padding(vertical = 8.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale },
                )
            }
        }
        if (editing) {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Заметка") },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = {
                vm.setNote(note.trim())
                editing = false
            }) { Text("Сохранить") }
        } else {
            if (show.note.isNotBlank()) Text(show.note, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { editing = true }, contentPadding = PaddingValues(0.dp)) {
                Text(if (show.note.isBlank()) "Добавить заметку" else "Изменить заметку")
            }
        }
    }
}

@Composable
private fun Overview(d: TvDetails) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val genres = d.genres.joinToString(", ") { it.name }
        if (genres.isNotBlank()) {
            Text(genres, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
        }
        Text(
            d.bestOverview.ifBlank { "Описания пока нет." },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = if (expanded) Int.MAX_VALUE else 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.animateContentSize().clickable { expanded = !expanded },
        )
        val context = LocalContext.current
        val official = d.providers.results[Locale.getDefault().country]
        if (official != null && official.names.isNotEmpty()) {
            Text(
                "Официально: " + official.names.joinToString(", ") + " (данные JustWatch)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.clickable(enabled = official.link.isNotBlank()) { context.openUrl(official.link) },
            )
        }
        val next = d.nextEpisodeToAir
        val date = formatDate(next?.airDate)
        if (next != null && date != null) {
            Text(
                "Серия ${next.episodeNumber} выйдет $date",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun Cast(cast: List<CastMember>, onPerson: (Int) -> Unit) {
    if (cast.isEmpty()) return
    SectionTitle("Актёры")
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(cast, key = { it.id }) { person ->
            Column(
                Modifier.width(88.dp).pressable { onPerson(person.id) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AsyncImage(
                    model = posterUrl(person.profilePath, "w185"),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    person.name,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    person.roles.firstOrNull()?.character.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpisodeRow(
    ep: Episode,
    watched: Boolean,
    onToggle: () -> Unit,
    onLong: () -> Unit,
    dubs: Int,
    progress: Float,
    onPlay: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val aired = parseDate(ep.airDate)?.let { !it.isAfter(LocalDate.now()) } ?: false
    val circle by animateColorAsState(
        if (watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        label = "circle",
    )
    val scale by animateFloatAsState(
        if (watched) 1f else 0.88f,
        spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMedium),
        label = "check",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = aired || watched || dubs > 0,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLong()
                },
            )
            .graphicsLayer { alpha = if (aired || watched) 1f else 0.5f }
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .background(circle),
            contentAlignment = Alignment.Center,
        ) {
            if (watched) Icon(Icons.Rounded.Check, "Просмотрено", tint = MaterialTheme.colorScheme.onPrimary)
            else Text("${ep.episodeNumber}", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(ep.name.ifBlank { "Серия ${ep.episodeNumber}" }, style = MaterialTheme.typography.bodyLarge)
            val info = listOfNotNull(formatDate(ep.airDate), ep.runtime?.takeIf { it > 0 }?.let { "$it мин" })
            if (info.isNotEmpty()) {
                Text(
                    info.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (dubs > 1) {
                Text(
                    plural(dubs, "озвучка", "озвучки", "озвучек"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            if (dubs > 0 && progress in 0.01f..0.95f) ProgressLine(progress, Modifier.padding(top = 6.dp))
        }
        if (dubs > 0) {
            Spacer(Modifier.width(10.dp))
            FilledIconButton(onClick = onPlay) { Icon(Icons.Rounded.PlayArrow, "Смотреть") }
        }
    }
}
