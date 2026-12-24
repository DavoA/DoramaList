package com.davoa.doramalist.ui.detail

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoa.doramalist.App
import com.davoa.doramalist.data.Episode
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.FileEntity
import com.davoa.doramalist.data.TvDetails
import com.davoa.doramalist.data.WatchStatus
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.loadCatching
import com.davoa.doramalist.ui.plural
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DetailViewModel(private val app: App, private val id: Int) : ViewModel() {
    val details = MutableStateFlow<Load<TvDetails>>(Load.Loading)
    val season = MutableStateFlow(1)
    val episodes = MutableStateFlow<Load<List<Episode>>>(Load.Loading)
    val celebrate = MutableStateFlow(false)
    private var seasonJob: Job? = null

    val show = app.library.show(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val watched = app.library.watchedOf(id)
        .map { list -> list.map { EpisodeRef(it.season, it.episode) }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val files = app.files.ofShow(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val playback = app.files.playbackOf(id)
        .map { list -> list.associateBy { EpisodeRef(it.season, it.episode) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val filesMessage = MutableStateFlow<String?>(null)

    init { reload() }

    fun addFiles(uris: List<Uri>, dub: String) = add(uris.isNotEmpty()) { app.files.addFiles(it, uris, dub) }
    fun addFolder(uri: Uri?, dub: String) = add(uri != null) { app.files.addFolder(it, uri!!, dub) }

    private fun add(picked: Boolean, block: suspend (TvDetails) -> Int) {
        if (!picked) return
        withDetails { d ->
            filesMessage.value = when (val result = loadCatching { block(d) }) {
                is Load.Ready -> if (result.data == 0) "Видео здесь не нашлось" else {
                    app.library.ensureAdded(d)
                    "Добавлено: " + plural(result.data, "файл", "файла", "файлов")
                }
                else -> "Не получилось открыть. Попробуй выбрать сами файлы."
            }
        }
    }

    fun updateFile(file: FileEntity) = viewModelScope.launch { app.files.update(file) }
    fun forgetFile(file: FileEntity) = viewModelScope.launch { app.files.forget(file) }
    fun numberFiles() = viewModelScope.launch { app.files.numberInOrder(id) }

    fun reload() {
        viewModelScope.launch {
            details.value = Load.Loading
            val result = loadCatching { app.api.details(id) }
            details.value = result
            if (result is Load.Ready) {
                app.library.refreshMeta(result.data)
                result.data.realSeasons.firstOrNull()?.let { selectSeason(it.seasonNumber) }
            }
        }
    }

    fun selectSeason(number: Int) {
        season.value = number
        seasonJob?.cancel()
        seasonJob = viewModelScope.launch {
            episodes.value = Load.Loading
            episodes.value = loadCatching { app.api.season(id, number).episodes }
        }
    }

    private fun withDetails(block: suspend (TvDetails) -> Unit) {
        val data = (details.value as? Load.Ready)?.data ?: return
        viewModelScope.launch { block(data) }
    }

    fun setStatus(status: WatchStatus) = withDetails { app.library.setStatus(it, status) }

    fun toggle(ref: EpisodeRef) = withDetails {
        if (app.library.setWatched(it, ref, ref !in watched.value)) celebrate.value = true
    }

    fun markThrough(ref: EpisodeRef) = withDetails {
        if (app.library.markThrough(it, ref)) celebrate.value = true
    }

    fun setRating(value: Int) = withDetails { app.library.setRating(id, value) }
    fun setNote(value: String) = withDetails { app.library.setNote(id, value) }
    fun remove() = withDetails { app.library.remove(id) }
}
