package com.davoa.doramalist.data.telegram

import android.content.Context
import android.os.Build
import com.davoa.doramalist.BuildConfig
import com.davoa.doramalist.data.ApiException
import com.davoa.doramalist.data.SettingsRepository
import com.davoa.doramalist.data.diskUsage
import dev.g000sha256.tdl.TdlClient
import dev.g000sha256.tdl.TdlResult
import dev.g000sha256.tdl.dto.AuthorizationState
import dev.g000sha256.tdl.dto.AuthorizationStateClosed
import dev.g000sha256.tdl.dto.AuthorizationStateClosing
import dev.g000sha256.tdl.dto.AuthorizationStateLoggingOut
import dev.g000sha256.tdl.dto.AuthorizationStateReady
import dev.g000sha256.tdl.dto.AuthorizationStateWaitCode
import dev.g000sha256.tdl.dto.AuthorizationStateWaitPassword
import dev.g000sha256.tdl.dto.AuthorizationStateWaitPhoneNumber
import dev.g000sha256.tdl.dto.AuthorizationStateWaitTdlibParameters
import dev.g000sha256.tdl.dto.ChatListMain
import dev.g000sha256.tdl.dto.File
import dev.g000sha256.tdl.dto.Message
import dev.g000sha256.tdl.dto.MessageDocument
import dev.g000sha256.tdl.dto.MessageVideo
import dev.g000sha256.tdl.dto.NetworkTypeOther
import dev.g000sha256.tdl.dto.SearchMessagesFilter
import dev.g000sha256.tdl.dto.SearchMessagesFilterDocument
import dev.g000sha256.tdl.dto.SearchMessagesFilterVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

sealed interface TgState {
    data object NoKeys : TgState
    data object Loading : TgState
    data object Phone : TgState
    data object Code : TgState
    data class Password(val hint: String) : TgState
    data object Ready : TgState
    data class Failed(val message: String) : TgState
}

data class TgChat(val id: Long, val title: String, val photoId: Int?)

data class TgVideo(
    val chatId: Long,
    val messageId: Long,
    val caption: String,
    val fileName: String,
    val duration: Int,
    val size: Long,
    val date: Int,
    val thumbId: Int?,
) {
    val uri: String get() = "$SCHEME://$chatId/$messageId"

    val title: String
        get() = caption.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(2).joinToString(" ")
            .take(160).ifBlank { fileName }.ifBlank { "Видео" }

    companion object {
        const val SCHEME = "tgvideo"
    }
}

data class TgRemoved(val chatId: Long, val messageIds: Set<Long>)

/** Откуда читать следующую страницу. null значит, что всё прочитано. */
data class TgCursor(val videos: Long? = 0, val documents: Long? = 0) {
    val finished: Boolean get() = videos == null && documents == null
}

data class TgPage(val items: List<TgVideo>, val next: TgCursor)

/** Вход в Telegram и чтение видео из выбранного чата. */
class Telegram(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow<TgState>(TgState.Loading)
    val state: StateFlow<TgState> = mutableState

    /** Видео, которые только что пришли в любой чат, и удалённые сообщения. */
    val arrived = MutableSharedFlow<TgVideo>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val removed = MutableSharedFlow<TgRemoved>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val startLock = Mutex()
    private var client: TdlClient? = null
    private var myId = 0L

    suspend fun start() = startLock.withLock {
        if (client != null) return@withLock
        val keys = settings.settings.first()
        if (keys.tgApiId == 0 || keys.tgApiHash.isBlank()) {
            mutableState.value = TgState.NoKeys
            return@withLock
        }
        mutableState.value = TgState.Loading
        val created = TdlClient.create()
        client = created
        // Подписаться нужно до первого запроса: пропущенные обновления не повторяются.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            created.authorizationStateUpdates.collect { onAuth(created, it.authorizationState) }
        }
        listen(created)
        created.setLogVerbosityLevel(1)
        when (val current = created.getAuthorizationState()) {
            is TdlResult.Success -> onAuth(created, current.result)
            is TdlResult.Failure -> mutableState.value = TgState.Failed(explain(current.code, current.message))
        }
    }

    private fun listen(source: TdlClient) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            source.newMessageUpdates.collect { toVideo(it.message)?.let(arrived::tryEmit) }
        }
        // Боты часто сначала пишут «загружаю», а потом заменяют это сообщение на видео.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            source.messageContentUpdates.collect { update ->
                if (update.newContent !is MessageVideo && update.newContent !is MessageDocument) return@collect
                val message = source.getMessage(chatId = update.chatId, messageId = update.messageId)
                (message as? TdlResult.Success)?.result?.let(::toVideo)?.let(arrived::tryEmit)
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            source.deleteMessagesUpdates.collect {
                if (it.isPermanent && !it.fromCache) removed.tryEmit(TgRemoved(it.chatId, it.messageIds.toSet()))
            }
        }
    }

    /** После сна телефона просит движок переподключиться сразу, а не ждать своей очереди. */
    suspend fun wake() {
        client?.setNetworkType(type = NetworkTypeOther())
    }

    private suspend fun onAuth(source: TdlClient, auth: AuthorizationState) {
        if (source !== client) return
        when (auth) {
            is AuthorizationStateWaitTdlibParameters -> sendParameters(source)
            is AuthorizationStateWaitPhoneNumber -> mutableState.value = TgState.Phone
            is AuthorizationStateWaitCode -> mutableState.value = TgState.Code
            is AuthorizationStateWaitPassword -> mutableState.value = TgState.Password(auth.passwordHint)
            is AuthorizationStateReady -> {
                (source.getMe() as? TdlResult.Success)?.let { myId = it.result.id }
                mutableState.value = TgState.Ready
                scope.launch { runCatchingApi { trimToLimit() } }
            }
            is AuthorizationStateLoggingOut, is AuthorizationStateClosing -> mutableState.value = TgState.Loading
            is AuthorizationStateClosed -> {
                client = null
                scope.launch { start() }
            }
            else -> mutableState.value = TgState.Failed(
                "Telegram просит шаг входа, который здесь не поддерживается. Войди сначала в обычном Telegram."
            )
        }
    }

    private suspend fun sendParameters(source: TdlClient) {
        val keys = settings.settings.first()
        // noBackupFilesDir: сессия не должна попасть в резервную копию Google.
        val root = context.noBackupFilesDir
        val result = source.setTdlibParameters(
            useTestDc = false,
            databaseDirectory = root.resolve("telegram").path,
            filesDirectory = filesDir.path,
            databaseEncryptionKey = ByteArray(0),
            useFileDatabase = true,
            useChatInfoDatabase = true,
            useMessageDatabase = true,
            useSecretChats = false,
            apiId = keys.tgApiId,
            apiHash = keys.tgApiHash,
            systemLanguageCode = Locale.getDefault().language.ifBlank { "ru" },
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            systemVersion = "Android ${Build.VERSION.RELEASE}",
            applicationVersion = BuildConfig.VERSION_NAME,
        )
        // Код 400 приходит, если параметры уже отправлены: обновление и ответ могут прийти оба.
        if (result is TdlResult.Failure && result.code != 400) {
            mutableState.value = TgState.Failed(explain(result.code, result.message))
        }
    }

    private fun explain(code: Int, message: String): String = when {
        "PHONE_NUMBER_INVALID" in message -> "Неверный номер. Введи его с кодом страны, например +374…"
        "PHONE_CODE_INVALID" in message -> "Неверный код"
        "PHONE_CODE_EXPIRED" in message -> "Код устарел, запроси новый"
        "PASSWORD_HASH_INVALID" in message -> "Неверный пароль"
        "aborted" in message -> "Telegram прервал удаление, попробуй ещё раз"
        "API_ID" in message -> "Telegram не принял api_id или api_hash. Проверь их."
        code == 429 || "FLOOD" in message -> "Слишком много попыток, Telegram просит подождать"
        else -> "Telegram: $message"
    }

    private fun <T> TdlResult<T>.value(): T = when (this) {
        is TdlResult.Success -> result
        is TdlResult.Failure -> throw ApiException(explain(code, message))
    }

    private suspend fun ready(): TdlClient {
        start()
        val ok = withTimeoutOrNull(20_000) { state.first { it != TgState.Loading } }
        if (ok != TgState.Ready) throw ApiException("Сначала войди в Telegram на вкладке Telegram")
        return client ?: throw ApiException("Telegram не запущен")
    }

    private fun current() = client ?: throw ApiException("Telegram не запущен")

    /** Уборка в фоне: неудача не должна ничего ломать, попробуем в следующий раз. */
    private suspend fun runCatchingApi(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: ApiException) {
            android.util.Log.w("Telegram", "Очистка не удалась: ${e.message}")
        }
    }

    /** Плеер закрыл видео: останавливаем загрузку, убираем просмотренное и лишнее. */
    suspend fun afterVideo(uri: String, streamId: Int, watched: Boolean) = runCatchingApi {
        if (streamId != 0) client?.cancelDownloadFile(fileId = streamId, onlyIfPending = false)
        if (watched && settings.settings.first().deleteWatched) deleteDownloaded(uri)
        trimToLimit()
    }

    suspend fun sendPhone(phone: String) {
        current().setAuthenticationPhoneNumber(phoneNumber = phone.filter { it.isDigit() || it == '+' }).value()
    }

    suspend fun sendCode(code: String) { current().checkAuthenticationCode(code = code.trim()).value() }
    suspend fun sendPassword(password: String) { current().checkAuthenticationPassword(password = password).value() }

    suspend fun logOut() {
        settings.setTelegramChat(0, "")
        ready().logOut().value()
    }

    suspend fun saveKeys(id: Int, hash: String) {
        settings.setTelegramKeys(id, hash)
        start()
    }

    /** Забыть ключи. Клиент закроется, и вход начнётся заново. */
    suspend fun resetKeys() {
        settings.setTelegramKeys(0, "")
        val old = client
        if (old == null) mutableState.value = TgState.NoKeys else old.close()
    }

    suspend fun chats(query: String): List<TgChat> {
        val c = ready()
        val ids = if (query.isBlank()) {
            // Ошибка 404 здесь означает, что все чаты уже загружены.
            c.loadChats(chatList = ChatListMain(), limit = 100)
            c.getChats(chatList = ChatListMain(), limit = 100).value().chatIds
        } else {
            c.searchChats(query = query.trim(), limit = 50).value().chatIds
        }
        return ids.toList().distinct().mapNotNull { id ->
            (c.getChat(chatId = id) as? TdlResult.Success)?.result?.let {
                TgChat(it.id, if (it.id == myId) "Избранное" else it.title.ifBlank { "Без имени" }, it.photo?.small?.id)
            }
        }
    }

    suspend fun videos(chatId: Long, query: String, cursor: TgCursor): TgPage {
        val c = ready()
        c.getChat(chatId = chatId).value()
        val (videos, nextVideos) = search(c, chatId, query, cursor.videos, SearchMessagesFilterVideo())
        // Некоторые боты шлют серии как файлы, их тоже показываем.
        val (documents, nextDocuments) = search(c, chatId, query, cursor.documents, SearchMessagesFilterDocument())
        return TgPage((videos + documents).mapNotNull(::toVideo), TgCursor(nextVideos, nextDocuments))
    }

    private suspend fun search(
        c: TdlClient, chatId: Long, query: String, from: Long?, filter: SearchMessagesFilter,
    ): Pair<List<Message>, Long?> {
        if (from == null) return emptyList<Message>() to null
        val found = c.searchChatMessages(
            chatId = chatId, query = query.trim(), fromMessageId = from, offset = 0, limit = 50, filter = filter,
        ).value()
        return found.messages.toList() to found.nextFromMessageId.takeIf { it != 0L }
    }

    private fun toVideo(m: Message): TgVideo? = when (val content = m.content) {
        is MessageVideo -> TgVideo(
            m.chatId, m.id, content.caption.text, content.video.fileName, content.video.duration,
            content.video.video.size, m.date, content.video.thumbnail?.file?.id,
        )
        is MessageDocument -> if (!content.document.mimeType.startsWith("video/")) null else TgVideo(
            m.chatId, m.id, content.caption.text, content.document.fileName, 0,
            content.document.document.size, m.date, content.document.thumbnail?.file?.id,
        )
        else -> null
    }

    /** Маленький файл целиком: аватарка или превью. */
    suspend fun smallFile(id: Int): String? {
        val file = ready().downloadFile(fileId = id, priority = 8, offset = 0, limit = 0, synchronous = true)
        return (file as? TdlResult.Success)?.result?.local?.path?.takeIf { it.isNotBlank() }
    }

    // Дальше методы для плеера: видео читается, пока докачивается.

    /** Номера файлов живут до перезапуска, поэтому каждый раз находим файл через сообщение. */
    suspend fun videoFile(chatId: Long, messageId: Long): File {
        val c = ready()
        c.getChat(chatId = chatId).value()
        val file = when (val content = c.getMessage(chatId = chatId, messageId = messageId).value().content) {
            is MessageVideo -> content.video.video
            is MessageDocument -> content.document.document
            else -> throw ApiException("В этом сообщении больше нет видео")
        }
        // Копию могла стереть уборка, а движок об этом ещё не знает: начинаем загрузку с нуля.
        val lost = file.local.path.isNotBlank() && !java.io.File(file.local.path).exists()
        if (!lost) return file
        c.deleteFile(fileId = file.id)
        return c.getFile(fileId = file.id).value()
    }

    @Volatile
    private var streaming = 0

    suspend fun download(fileId: Int, offset: Long): File {
        streaming = fileId
        return ready()
            .downloadFile(fileId = fileId, priority = 32, offset = offset, limit = 0, synchronous = false)
            .value()
    }

    /** Номер файла запоминаем сразу, иначе можно остановить загрузку уже следующей серии. */
    fun takeStreaming(): Int = streaming.also { streaming = 0 }

    suspend fun file(fileId: Int): File = ready().getFile(fileId = fileId).value()

    suspend fun availableFrom(fileId: Int, offset: Long): Long =
        ready().getFileDownloadedPrefixSize(fileId = fileId, offset = offset).value().size


    private val filesDir get() = context.noBackupFilesDir.resolve("telegram_files")

    /** Сколько места на диске занимают загруженные видео и превью. */
    suspend fun usedBytes(): Long = withContext(Dispatchers.IO) { diskUsage(filesDir) }

    suspend fun clearCache() {
        start()
        val active = client
        if (active == null) {
            // Вход не выполнен, движок не запущен, поэтому папку можно удалить напрямую.
            withContext(Dispatchers.IO) { filesDir.deleteRecursively() }
        } else {
            trimCache(ready(), 0)
        }
    }

    /** Старые видео удаляются, когда их набралось больше, чем разрешено в настройках. */
    suspend fun trimToLimit() {
        val active = client ?: return
        if (mutableState.value == TgState.Ready) {
            trimCache(active, settings.settings.first().cacheLimitGb * 1024L * 1024 * 1024)
        }
    }

    /** Удаляет только загруженную копию. Сообщение в чате остаётся, видео можно посмотреть снова. */
    suspend fun deleteDownloaded(uri: String) {
        val (chatId, messageId) = uri.removePrefix("${TgVideo.SCHEME}://").split("/").map { it.toLong() }
        ready().deleteFile(fileId = videoFile(chatId, messageId).id)
    }

    private val cleanLock = Mutex()

    /**
     * Уборки идут строго по одной: новая отменяет предыдущую с ошибкой «Request aborted».
     * Такую же отмену может вызвать и сам движок, поэтому пробуем несколько раз.
     */
    private suspend fun trimCache(c: TdlClient, limit: Long) = cleanLock.withLock {
        var attempt = 1
        while (true) {
            val result = c.optimizeStorage(
                size = limit,
                // Значение -1 удаляло бы всё, что не открывали сутки, даже недосмотренное.
                ttl = if (limit == 0L) 0 else Int.MAX_VALUE,
                count = if (limit == 0L) 0 else Int.MAX_VALUE,
                // При обычной уборке не трогаем то, что открывали только что.
                immunityDelay = if (limit == 0L) 0 else 600,
                // Пустой список: все видео, включая недокачанные. Аватарки и превью остаются.
                fileTypes = emptyArray(),
                chatIds = LongArray(0),
                excludeChatIds = LongArray(0),
                returnDeletedFileStatistics = false,
                chatLimit = 0,
            )
            if (result is TdlResult.Failure && "aborted" in result.message && attempt < 4) {
                delay(700L * attempt++)
                continue
            }
            result.value()
            break
        }
    }
}
