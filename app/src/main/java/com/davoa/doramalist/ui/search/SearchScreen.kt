package com.davoa.doramalist.ui.search

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.davoa.doramalist.App
import com.davoa.doramalist.data.Country
import com.davoa.doramalist.data.SortBy
import com.davoa.doramalist.data.TvItem
import com.davoa.doramalist.data.asianCountries
import com.davoa.doramalist.data.dramaGenres
import com.davoa.doramalist.ui.components.KeyCard
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.Message
import com.davoa.doramalist.ui.components.PosterCard
import com.davoa.doramalist.ui.components.PosterShape
import com.davoa.doramalist.ui.components.loadCatching
import com.davoa.doramalist.ui.components.shimmer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class Filters(
    val query: String = "",
    val country: Country = Country.KR,
    val genre: Int? = null,
    val year: Int? = null,
    val sort: SortBy = SortBy.POPULAR,
)

data class SearchState(
    val items: List<TvItem> = emptyList(),
    val loading: Boolean = true,
    val hasMore: Boolean = false,
    val error: Load.Failed? = null,
)

class SearchViewModel(private val app: App) : ViewModel() {
    val filters = MutableStateFlow(Filters())
    val state = MutableStateFlow(SearchState())
    private var job: Job? = null
    private var page = 0

    init {
        viewModelScope.launch {
            app.settings.settings.map { it.apiKey }.distinctUntilChanged().collect { restart(0) }
        }
    }

    fun change(transform: (Filters) -> Filters) {
        val old = filters.value
        filters.update(transform)
        val new = filters.value
        if (new != old) restart(if (new.query != old.query) 400 else 0)
    }

    fun restart(wait: Long = 0) {
        job?.cancel()
        page = 0
        state.value = SearchState(loading = true)
        job = viewModelScope.launch {
            delay(wait)
            fetch()
        }
    }

    fun more() {
        val s = state.value
        if (s.loading || !s.hasMore) return
        state.update { it.copy(loading = true) }
        job = viewModelScope.launch { fetch() }
    }

    private suspend fun fetch() {
        val f = filters.value
        val next = page + 1
        val result = loadCatching {
            if (f.query.isNotBlank()) {
                app.api.search(f.query.trim(), next)
            } else {
                app.api.discover(
                    country = f.country.code,
                    sort = f.sort,
                    genre = f.genre,
                    year = f.year,
                    page = next,
                    to = if (f.sort == SortBy.NEW) LocalDate.now() else null,
                    minVotes = if (f.sort == SortBy.RATING) 50 else 0,
                )
            }
        }
        when (result) {
            is Load.Ready -> {
                page = next
                val found = result.data.results.filter {
                    f.query.isBlank() || it.originCountry.any { c -> c in asianCountries }
                }
                state.update { s ->
                    s.copy(
                        items = (s.items + found).distinctBy { it.id },
                        loading = false,
                        hasMore = next < result.data.totalPages,
                        error = null,
                    )
                }
                // В выдаче поиска бывает целая страница неазиатских сериалов, тогда берём следующую.
                if (state.value.items.isEmpty() && state.value.hasMore && next < 4) fetch()
            }
            is Load.Failed -> state.update { it.copy(loading = false, hasMore = false, error = result) }
            Load.Loading -> Unit
        }
    }
}

@Composable
fun SearchScreen(bottom: PaddingValues, onOpen: (Int) -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val vm = viewModel { SearchViewModel(app) }
    val filters by vm.filters.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf(filters.query) }
    val grid = rememberLazyGridState()

    LaunchedEffect(grid) {
        snapshotFlow {
            val info = grid.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 7
        }.distinctUntilChanged().collect { nearEnd -> if (nearEnd) vm.more() }
    }
    // Если страница не заполнила экран, подгружаем дальше сами.
    LaunchedEffect(state.items.size) {
        val info = grid.layoutInfo
        if ((info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 7) vm.more()
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                text = value
                vm.change { it.copy(query = value) }
            },
            placeholder = { Text("Название на любом языке") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (text.isNotEmpty()) {
                    IconButton(onClick = {
                        text = ""
                        vm.change { it.copy(query = "") }
                    }) { Icon(Icons.Rounded.Close, "Очистить") }
                }
            },
            singleLine = true,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        )
        if (filters.query.isBlank()) FilterRow(filters, vm::change)

        val error = state.error
        when {
            error != null && state.items.isEmpty() ->
                if (error.needsKey) KeyCard(Modifier.padding(16.dp))
                else Message("Не загрузилось", error.message, action = "Повторить", onAction = { vm.restart() })

            !state.loading && state.items.isEmpty() -> Message(
                "Ничего не нашлось",
                if (filters.query.isBlank()) "Попробуй убрать год или жанр."
                else "Попробуй английское или корейское название: в базе не все дорамы переведены.",
            )

            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(108.dp),
                state = grid,
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom.calculateBottomPadding() + 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(state.items, key = { it.id }) { item ->
                    PosterCard(item, Modifier.animateItem()) { onOpen(item.id) }
                }
                if (state.loading) {
                    items(if (state.items.isEmpty()) 12 else 3) {
                        Box(Modifier.aspectRatio(2f / 3f).clip(PosterShape).shimmer())
                    }
                }
                if (error != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            error.message,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterRow(filters: Filters, change: ((Filters) -> Filters) -> Unit) {
    val thisYear = LocalDate.now().year
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Choice(filters.country.title, true, Country.entries.map { it.title to it }) { c ->
            change { it.copy(country = c) }
        }
        Choice(filters.sort.title, filters.sort != SortBy.POPULAR, SortBy.entries.map { it.title to it }) { s ->
            change { it.copy(sort = s) }
        }
        Choice(
            dramaGenres.firstOrNull { it.id == filters.genre }?.name ?: "Жанр",
            filters.genre != null,
            listOf<Pair<String, Int?>>("Любой жанр" to null) + dramaGenres.map { it.name to it.id },
        ) { g -> change { it.copy(genre = g) } }
        Choice(
            filters.year?.toString() ?: "Год",
            filters.year != null,
            listOf<Pair<String, Int?>>("Любой год" to null) + (thisYear + 1 downTo 2000).map { "$it" to it },
        ) { y -> change { it.copy(year = y) } }
    }
}

@Composable
private fun <T> Choice(label: String, active: Boolean, options: List<Pair<String, T>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected = active, onClick = { open = true }, label = { Text(label) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (title, value) ->
                DropdownMenuItem(text = { Text(title) }, onClick = {
                    open = false
                    onPick(value)
                })
            }
        }
    }
}
