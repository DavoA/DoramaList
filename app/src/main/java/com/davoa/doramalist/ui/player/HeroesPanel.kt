package com.davoa.doramalist.ui.player

import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.davoa.doramalist.data.posterUrl

/** Шпаргалка: лицо, имя героя, актёр и своя подпись. */
@Composable
fun HeroesPanel(state: PlayerState, actions: PlayerActions) {
    var editing by remember { mutableStateOf<Int?>(null) }
    // Гость серии может быть сюрпризом, поэтому сам не показывается.
    var showGuests by remember(state.index) { mutableStateOf(false) }
    val row: @Composable (Hero) -> Unit = { hero ->
        HeroRow(
            hero, editing == hero.id,
            onEdit = { editing = if (editing == hero.id) null else hero.id },
            onSave = {
                actions.setHeroNote(hero.id, it)
                editing = null
            },
        )
    }
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "hint") {
            Text(
                "Нажми на героя и подпиши его, например «её муж».",
                Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(state.heroes, key = { it.id }) { row(it) }
        if (state.guests.isNotEmpty()) {
            item(key = "guests") {
                if (showGuests) {
                    Text(
                        "Гости этой серии", Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.titleLarge,
                    )
                } else {
                    TextButton(onClick = { showGuests = true }) { Text("Показать гостей серии, возможен спойлер") }
                }
            }
            if (showGuests) items(state.guests, key = { "g${it.id}" }) { row(it) }
        }
    }
}

@Composable
private fun HeroRow(hero: Hero, editing: Boolean, onEdit: () -> Unit, onSave: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (editing) scheme.surfaceVariant else scheme.surface)
            .clickable(onClick = onEdit).padding(8.dp).animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(64.dp, 80.dp).clip(RoundedCornerShape(12.dp)).background(scheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Person, null, tint = scheme.onSurfaceVariant)
                if (hero.photo != null) {
                    AsyncImage(
                        posterUrl(hero.photo, "w185"), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    hero.character.ifBlank { hero.actor }, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (hero.note.isNotBlank()) {
                    Text(hero.note, color = scheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
                if (hero.character.isNotBlank()) {
                    Text(hero.actor, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            Icon(
                Icons.Rounded.Edit, "Подписать", Modifier.padding(horizontal = 8.dp).size(18.dp),
                tint = scheme.onSurfaceVariant,
            )
        }
        if (editing) {
            var text by remember { mutableStateOf(hero.note) }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    text, { text = it }, Modifier.weight(1f), label = { Text("Кто это") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(text) }),
                )
                TextButton(onClick = { onSave(text) }) { Text("Готово") }
            }
        }
    }
}
