package com.davoa.doramalist.ui.telegram

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoa.doramalist.App
import com.davoa.doramalist.data.FileEntity
import com.davoa.doramalist.data.telegram.TgChat
import com.davoa.doramalist.data.telegram.TgCursor
import com.davoa.doramalist.data.telegram.TgState
import com.davoa.doramalist.data.telegram.TgVideo
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.loadCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideosState(
    val items: List<TgVideo> = emptyList(),
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val cursor: TgCursor = TgCursor(),
    val error: String? = null,
)

class TelegramViewModel(private val app: App, private val showId: Int?) : ViewModel() {
    val auth = app.telegram.state
    val settings = app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    val choosing = MutableStateFlow(false)
    val chats = MutableStateFlow<Load<List<TgChat>>>(Load.Loading)
    val videos = MutableStateFlow(VideosState())
    val query = MutableStateFlow("")
    val picked = MutableStateFlow<Set<TgVideo>>(emptySet())

    private var chatsJob: Job? = null
    private var videosJob: Job? = null
    private var loadedChat = 0L

    init {
        viewModelScope.launch { app.telegram.start() }
        viewModelScope.launch {
            auth.collect { if (it == TgState.Ready) loadChats("") }
        }
        viewModelScope.launch {
            app.telegram.arrived.collect { video ->
                if (video.chatId == loadedChat && query.value.isBlank()) videos.update { it.withNew(listOf(video)) }
            }
        }
        viewModelScope.launch {
            app.telegram.removed.collect { gone ->
                if (gone.chatId == loadedChat) {
                    videos.update { s -> s.copy(items = s.items.filter { it.messageId !in gone.messageIds }) }
                }
            }
        }
    }

    fun act(block: suspend () -> Unit) {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            error.value = null
            (loadCatching(block) as? Load.Failed)?.let { error.value = it.message }
            busy.value = false
        }
    }

    fun saveKeys(id: String, hash: String) = act { app.telegram.saveKeys(id.trim().toIntOrNull() ?: 0, hash) }
    fun resetKeys() = act { app.telegram.resetKeys() }
    fun sendPhone(phone: String) = act { app.telegram.sendPhone(phone) }
    fun sendCode(code: String) = act { app.telegram.sendCode(code) }
    fun sendPassword(password: String) = act { app.telegram.sendPassword(password) }
    fun clearCache() = act { app.telegram.clearCache() }
    fun logOut() = act {
        app.telegram.logOut()
        loadedChat = 0
        videos.value = VideosState()
    }

    fun loadChats(text: String) {
        chatsJob?.cancel()
        chatsJob = viewModelScope.launch {
            if (text.isNotEmpty()) delay(300)
            chats.value = Load.Loading
            chats.value = loadCatching { app.telegram.chats(text) }
        }
    }

    fun choose(chat: TgChat) {
        choosing.value = false
        query.value = ""
        viewModelScope.launch { app.settings.setTelegramChat(chat.id, chat.title) }
    }

    fun openChat(chatId: Long) {
        if (chatId == loadedChat) return
        loadedChat = chatId
        reload(0)
    }

    fun search(text: String) {
        query.value = text
        reload(400)
    }

    fun reload(wait: Long = 0) {
        videosJob?.cancel()
        videos.value = VideosState(loading = true)
        videosJob = viewModelScope.launch {
            delay(wait)
            fetch()
        }
    }

    private fun VideosState.withNew(new: List<TgVideo>) =
        copy(items = (new + items).distinctBy { it.messageId }.sortedByDescending { it.date })

    /** Подтягивает свежие видео сверху. Сам список и место прокрутки не сбрасываются. */
    fun refresh() {
        val chat = loadedChat
        val text = query.value
        val s = videos.value
        if (chat == 0L || s.loading || s.refreshing) return
        if (s.error != null) {
            reload()
            return
        }
        videos.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val page = loadCatching {
                app.telegram.wake()
                app.telegram.videos(chat, text, TgCursor())
            }
            // Пока ждали ответа, могли открыть другой чат или начать поиск.
            if (chat != loadedChat || text != query.value) return@launch
            videos.update {
                val fresh = (page as? Load.Ready)?.data?.items.orEmpty()
                it.withNew(fresh).copy(refreshing = false)
            }
            error.value = (page as? Load.Failed)?.message
        }
    }

    fun more() {
        val s = videos.value
        if (s.loading || s.cursor.finished || s.error != null || loadedChat == 0L) return
        videos.update { it.copy(loading = true) }
        videosJob = viewModelScope.launch { fetch() }
    }

    private suspend fun fetch() {
        val cursor = videos.value.cursor
        when (val page = loadCatching { app.telegram.videos(loadedChat, query.value, cursor) }) {
            is Load.Ready -> {
                videos.update { s ->
                    s.copy(
                        items = (s.items + page.data.items).distinctBy { it.messageId }.sortedByDescending { it.date },
                        cursor = page.data.next,
                        loading = false,
                    )
                }
                // Страница могла состоять из одних картинок и архивов.
                if (page.data.items.isEmpty() && !page.data.next.finished) more()
            }
            is Load.Failed -> videos.update { it.copy(loading = false, error = page.message) }
            Load.Loading -> Unit
        }
    }

    fun toggle(video: TgVideo) = picked.update { if (video in it) it - video else it + video }

    fun attach(onDone: () -> Unit) = act {
        val show = app.api.details(showId ?: return@act)
        app.library.ensureAdded(show)
        app.files.addTelegram(show, picked.value.sortedBy { it.date })
        picked.value = emptySet()
        onDone()
    }

    /** Если видео уже привязано к дораме, открываем его там, чтобы серия отметилась. */
    fun play(video: TgVideo, open: (showFile: FileEntity?) -> Unit) {
        app.playQueue = videos.value.items.sortedBy { it.date }.map { FileEntity(it.uri, 0, 1, 0, it.title, "") }
        viewModelScope.launch { open(app.files.byUri(video.uri)?.takeIf { it.episode > 0 }) }
    }

    suspend fun image(id: Int): String? = (loadCatching { app.telegram.smallFile(id) } as? Load.Ready)?.data
}
