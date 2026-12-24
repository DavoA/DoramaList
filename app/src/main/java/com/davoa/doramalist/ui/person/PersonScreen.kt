package com.davoa.doramalist.ui.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.davoa.doramalist.App
import com.davoa.doramalist.data.Person
import com.davoa.doramalist.data.TvItem
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.Message
import com.davoa.doramalist.ui.components.Poster
import com.davoa.doramalist.ui.components.PosterCard
import com.davoa.doramalist.ui.components.loadCatching
import com.davoa.doramalist.ui.parseDate
import com.davoa.doramalist.ui.plural
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Period

class PersonViewModel(private val app: App, private val id: Int) : ViewModel() {
    val person = MutableStateFlow<Load<Person>>(Load.Loading)

    init { reload() }

    fun reload() {
        viewModelScope.launch {
            person.value = Load.Loading
            person.value = loadCatching { app.api.person(id) }
        }
    }
}

// Ток-шоу, реалити и новости в фильмографии только мешают.
private val notDrama = setOf(99, 10763, 10764, 10767)

private fun Person.dramas(): List<TvItem> = tvCredits.cast
    .filter { it.genreIds.none { g -> g in notDrama } && it.posterPath != null }
    .distinctBy { it.id }
    .sortedByDescending { it.firstAirDate?.ifBlank { null } ?: "9999" }

@Composable
fun PersonScreen(id: Int, onBack: () -> Unit, onOpen: (Int) -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val vm = viewModel { PersonViewModel(app, id) }
    val state by vm.person.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        IconButton(onClick = onBack, modifier = Modifier.padding(6.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад")
        }
        when (val s = state) {
            Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is Load.Failed -> Message("Не загрузилось", s.message, action = "Повторить", onAction = vm::reload)
            is Load.Ready -> Content(s.data, onOpen)
        }
    }
}

@Composable
private fun Content(person: Person, onOpen: (Int) -> Unit) {
    val dramas = person.dramas()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        modifier = Modifier.navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Poster(person.profilePath, person.name, Modifier.width(128.dp))
                    Spacer(Modifier.width(18.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(person.name, style = MaterialTheme.typography.headlineSmall)
                        val korean = person.alsoKnownAs.firstOrNull { n -> n.any { it in '\uAC00'..'\uD7A3' } }
                        if (korean != null) Text(korean, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val born = parseDate(person.birthday)
                        if (born != null) {
                            val age = Period.between(born, parseDate(person.deathday) ?: LocalDate.now()).years
                            Text(
                                "${born.year}, ${plural(age, "год", "года", "лет")}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (person.biography.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        person.biography,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    if (dramas.isEmpty()) "Дорам в базе нет" else "Где ещё играет",
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
        items(dramas, key = { it.id }) { item ->
            val role = item.character?.takeIf { it.isNotBlank() }
            PosterCard(item, subtitle = role ?: item.year) { onOpen(item.id) }
        }
    }
}
