package com.davoa.doramalist.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.davoa.doramalist.App
import com.davoa.doramalist.data.LibraryItem
import com.davoa.doramalist.data.WatchStatus
import com.davoa.doramalist.data.countryTitle
import com.davoa.doramalist.ui.components.Message
import com.davoa.doramalist.ui.components.Poster
import com.davoa.doramalist.ui.components.ProgressLine
import com.davoa.doramalist.ui.components.pressable
import com.davoa.doramalist.ui.plural
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(bottom: PaddingValues, onOpen: (Int) -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val flow = remember { app.library.items }
    val loaded by flow.collectAsStateWithLifecycle(initialValue = null as List<LibraryItem>?)
    val all = loaded ?: return
    val tabs = WatchStatus.entries
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            "Мои дорамы",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 20.dp, top = 18.dp),
        )
        val episodes = all.sumOf { it.watchedCount }
        Text(
            plural(episodes, "серия посмотрена", "серии посмотрено", "серий посмотрено"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 10.dp),
        )
        ScrollableTabRow(
            selectedTabIndex = pager.currentPage,
            containerColor = MaterialTheme.colorScheme.background,
            edgePadding = 12.dp,
        ) {
            tabs.forEachIndexed { index, status ->
                val count = all.count { it.show.watchStatus == status }
                Tab(
                    selected = pager.currentPage == index,
                    onClick = { scope.launch { pager.animateScrollToPage(index) } },
                    text = { Text(if (count > 0) "${status.title} $count" else status.title) },
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            val list = all.filter { it.show.watchStatus == tabs[page] }
            if (list.isEmpty()) {
                Column(Modifier.fillMaxSize()) { Message("Пока пусто", emptyText(tabs[page])) }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp, top = 16.dp,
                        bottom = bottom.calculateBottomPadding() + 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.show.id }) { item ->
                        LibraryRow(item, Modifier.animateItem()) { onOpen(item.show.id) }
                    }
                }
            }
        }
    }
}

private fun emptyText(status: WatchStatus) = when (status) {
    WatchStatus.WATCHING -> "Отметь первую серию, и дорама появится здесь."
    WatchStatus.PLANNED -> "Складывай сюда всё, до чего ещё не дошли руки."
    WatchStatus.COMPLETED -> "Досмотренные дорамы попадают сюда сами."
    WatchStatus.ON_HOLD -> "Место для тех, к кому ещё вернёшься."
    WatchStatus.DROPPED -> "Не зашло за две серии? Без угрызений совести."
}

@Composable
private fun LibraryRow(item: LibraryItem, modifier: Modifier, onClick: () -> Unit) {
    val show = item.show
    Surface(
        modifier.pressable(onClick),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Poster(show.posterPath, show.title, Modifier.width(72.dp), "w185")
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    show.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(show.year, countryTitle(show.country)).filter { it.isNotBlank() }.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (show.totalEpisodes > 0) {
                    ProgressLine(item.progress)
                    Text(
                        "${item.watchedCount} из ${plural(show.totalEpisodes, "серии", "серий", "серий")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (show.rating > 0) {
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Favorite, null, tint = MaterialTheme.colorScheme.primary)
                    Text("${show.rating}", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
