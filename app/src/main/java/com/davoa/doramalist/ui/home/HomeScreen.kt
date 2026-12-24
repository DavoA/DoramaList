package com.davoa.doramalist.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.davoa.doramalist.App
import com.davoa.doramalist.data.LibraryItem
import com.davoa.doramalist.data.SortBy
import com.davoa.doramalist.data.TvItem
import com.davoa.doramalist.data.WatchStatus
import com.davoa.doramalist.data.posterUrl
import com.davoa.doramalist.ui.components.KeyCard
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.Message
import com.davoa.doramalist.ui.components.Poster
import com.davoa.doramalist.ui.components.PosterRow
import com.davoa.doramalist.ui.components.PosterRowSkeleton
import com.davoa.doramalist.ui.components.ProgressLine
import com.davoa.doramalist.ui.components.SectionTitle
import com.davoa.doramalist.ui.components.StatusBarScrim
import com.davoa.doramalist.ui.components.loadCatching
import com.davoa.doramalist.ui.components.pressable
import com.davoa.doramalist.ui.components.shimmer
import com.davoa.doramalist.ui.formatDate
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.absoluteValue

data class HomeFeed(
    val fresh: List<TvItem>,
    val soon: List<TvItem>,
    val popular: List<TvItem>,
    val best: List<TvItem>,
    val china: List<TvItem>,
)

class HomeViewModel(private val app: App) : ViewModel() {
    val feed = MutableStateFlow<Load<HomeFeed>>(Load.Loading)

    val watching = app.library.items
        .map { all -> all.filter { it.show.watchStatus == WatchStatus.WATCHING && it.next != null } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            app.settings.settings.map { it.apiKey }.distinctUntilChanged().collect { load() }
        }
    }

    fun reload() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        feed.value = Load.Loading
        feed.value = loadCatching {
            coroutineScope {
                val today = LocalDate.now()
                val fresh = async { app.api.discover("KR", from = today.minusDays(90), to = today) }
                val soon = async {
                    app.api.discover("KR", from = today.plusDays(1), to = today.plusDays(180), ascendingDate = true)
                }
                val popular = async { app.api.discover("KR", minVotes = 50) }
                val best = async { app.api.discover("KR", sort = SortBy.RATING, minVotes = 200) }
                val china = async { app.api.discover("CN", minVotes = 10) }
                HomeFeed(
                    fresh = fresh.await().clean(),
                    soon = soon.await().clean(),
                    popular = popular.await().clean(),
                    best = best.await().clean(),
                    china = china.await().clean(),
                )
            }
        }
    }

    private fun com.davoa.doramalist.data.TvPage.clean() =
        results.filter { it.posterPath != null }.distinctBy { it.id }

    fun markNext(item: LibraryItem) {
        viewModelScope.launch { app.library.markNext(item) }
    }
}

@Composable
fun HomeScreen(bottom: PaddingValues, onOpen: (Int) -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val vm = viewModel { HomeViewModel(app) }
    val feed by vm.feed.collectAsStateWithLifecycle()
    val watching by vm.watching.collectAsStateWithLifecycle()

    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(bottom = bottom.calculateBottomPadding() + 24.dp),
        ) {
            when (val state = feed) {
                is Load.Ready -> {
                    item(key = "hero") { Hero(state.data.fresh.filter { it.backdropPath != null }.take(6), onOpen) }
                    item(key = "watching") { Continue(watching, onOpen, vm::markNext) }
                    item(key = "fresh") { PosterRow("Недавно вышли", state.data.fresh, onOpen = onOpen) }
                    item(key = "soon") {
                        PosterRow("Скоро", state.data.soon, { formatDate(it.firstAirDate) }, onOpen)
                    }
                    item(key = "popular") { PosterRow("Сейчас на слуху", state.data.popular, onOpen = onOpen) }
                    item(key = "best") { PosterRow("С самой высокой оценкой", state.data.best, onOpen = onOpen) }
                    item(key = "china") { PosterRow("Китайские", state.data.china, onOpen = onOpen) }
                }

                Load.Loading -> {
                    item { Box(Modifier.fillMaxWidth().height(420.dp).shimmer()) }
                    item { Continue(watching, onOpen, vm::markNext) }
                    item { PosterRowSkeleton() }
                    item { PosterRowSkeleton() }
                }

                is Load.Failed -> {
                    item { Spacer(Modifier.statusBarsPadding().height(16.dp)) }
                    item {
                        if (state.needsKey) KeyCard(Modifier.padding(horizontal = 16.dp))
                        else Message("Не загрузилось", state.message, action = "Повторить", onAction = vm::reload)
                    }
                    item { Continue(watching, onOpen, vm::markNext) }
                }
            }
        }
        StatusBarScrim(scrolled)
    }
}

@Composable
private fun Hero(items: List<TvItem>, onOpen: (Int) -> Unit) {
    if (items.isEmpty()) {
        Spacer(Modifier.statusBarsPadding())
        return
    }
    val pager = rememberPagerState { items.size }
    val background = MaterialTheme.colorScheme.background
    HorizontalPager(pager, Modifier.fillMaxWidth().height(440.dp)) { page ->
        val item = items[page]
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.extraSmall).pressable { onOpen(item.id) }) {
            AsyncImage(
                model = posterUrl(item.backdropPath, "w1280"),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Картинка едет медленнее страницы, получается глубина.
                    val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
                    translationX = offset * size.width * 0.35f
                    val zoom = 1f + offset.absoluteValue.coerceAtMost(1f) * 0.12f
                    scaleX = zoom
                    scaleY = zoom
                },
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.35f),
                        0.25f to Color.Transparent,
                        0.5f to background.copy(alpha = 0.2f),
                        1f to background,
                    )
                )
            )
            Column(
                Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    item.name.ifBlank { item.originalName },
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.overview.isNotBlank()) {
                    Text(
                        item.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun Continue(items: List<LibraryItem>, onOpen: (Int) -> Unit, onMark: (LibraryItem) -> Unit) {
    if (items.isEmpty()) return
    Column {
        SectionTitle("Продолжить")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.show.id }) { item ->
                Surface(
                    Modifier.width(310.dp).animateItem().pressable { onOpen(item.show.id) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Poster(item.show.posterPath, item.show.title, Modifier.width(64.dp), "w185")
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                item.show.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                nextLabel(item),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ProgressLine(item.progress)
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(onClick = { onMark(item) }, enabled = item.available > 0) {
                            Icon(Icons.Rounded.Check, "Отметить следующую серию")
                        }
                    }
                }
            }
        }
    }
}

private fun nextLabel(item: LibraryItem): String {
    val next = item.next ?: return "Всё посмотрено"
    if (item.available == 0) {
        val date = formatDate(item.show.nextAirDate)
        return if (date.isNullOrBlank()) "Ждём новую серию" else "Новая серия $date"
    }
    val season = if (item.show.seasonList.size > 1) "Сезон ${next.season}, серия" else "Серия"
    return "$season ${next.episode} из ${item.show.seasonList.first { it.first == next.season }.second}"
}
