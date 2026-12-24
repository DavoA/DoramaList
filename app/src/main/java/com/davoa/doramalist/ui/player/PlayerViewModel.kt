package com.davoa.doramalist.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import com.davoa.doramalist.App
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.FileEntity
import com.davoa.doramalist.data.telegram.TgVideo
import com.davoa.doramalist.ui.components.Load
import com.davoa.doramalist.ui.components.loadCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

/** Если [direct] задан, играем видео без привязки к дораме, а очередь берём из списка чата. */
class PlayerViewModel(
    private val app: App,
    private val showId: Int,
    start: EpisodeRef,
    private val direct: FileEntity? = null,
) : ViewModel(), PlayerActions {
    private val prefs = app.getSharedPreferences("player_ui", Context.MODE_PRIVATE)

    val state = MutableStateFlow(
        PlayerState(
            resize = Resize.entries.getOrElse(prefs.getInt("resize", 0)) { Resize.FIT },
            autoNext = prefs.getBoolean("auto_next", true),
            boost = prefs.getInt("boost", 0),
            subtitleScale = prefs.getFloat("subtitles", 1f),
        )
    )

    val player: ExoPlayer = ExoPlayer.Builder(app)
        .setMediaSourceFactory(DefaultMediaSourceFactory(AppDataSource.Factory(app, app.telegram)))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    // Кнопки наушников и управление в маленьком окне.
    private val session = MediaSession.Builder(app, player).setId(UUID.randomUUID().toString()).build()

    private var enhancer: LoudnessEnhancer? = null
    private var marked: String? = null
    private var countdownJob: Job? = null

    private val frameLock = Mutex()
    private var retriever: MediaMetadataRetriever? = null
    private var retrieverUri: String? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = state.update { it.copy(playing = isPlaying) }

        override fun onPlaybackStateChanged(playbackState: Int) {
            state.update { it.copy(buffering = playbackState == Player.STATE_BUFFERING) }
            if (playbackState == Player.STATE_ENDED) onEnded()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) = applyBoost()

        override fun onTracksChanged(tracks: Tracks) = state.update {
            it.copy(
                audio = options(tracks, C.TRACK_TYPE_AUDIO, "Дорожка"),
                subtitles = options(tracks, C.TRACK_TYPE_TEXT, "Субтитры"),
                error = if (tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO))
                    "Телефон не умеет играть звук этого файла. Попробуй другую озвучку." else it.error,
            )
        }

        override fun onPlayerError(error: PlaybackException) = state.update {
            it.copy(
                error = if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION
                ) "Файл не найден. Возможно, его удалили или перенесли."
                else if (error.errorCode in 2000..2999 && it.file?.uri?.startsWith(TgVideo.SCHEME) == true)
                    (error.cause?.message ?: "Telegram не отдаёт это видео")
                else "Этот файл не воспроизводится (${error.errorCodeName})"
            )
        }
    }

    init {
        player.addListener(listener)
        viewModelScope.launch {
            if (direct != null) prepareQueue(direct) else prepareShow(start)
        }
        viewModelScope.launch { watchProgress() }
    }

    private fun prepareQueue(first: FileEntity) {
        val queue = app.playQueue.takeIf { q -> q.any { it.uri == first.uri } } ?: listOf(first)
        val items = queue.mapIndexed { i, f -> PlayItem(EpisodeRef(0, i + 1), "", f.name, listOf(f)) }
        state.update { it.copy(items = items) }
        playAt(queue.indexOfFirst { it.uri == first.uri })
    }

    private suspend fun prepareShow(start: EpisodeRef) {
        val title = app.library.show(showId).first()?.title.orEmpty()
        val playback = app.files.playbackOf(showId).first().associateBy { EpisodeRef(it.season, it.episode) }
        val watched = app.library.watchedOf(showId).first().map { EpisodeRef(it.season, it.episode) }.toSet()
        val groups = app.files.list(showId).filter { it.episode > 0 }.groupBy { EpisodeRef(it.season, it.episode) }
            .toSortedMap(compareBy({ it.season }, { it.episode }))
        val manySeasons = groups.keys.map { it.season }.distinct().size > 1
        val items = groups.map { (ref, files) ->
            val p = playback[ref]
            PlayItem(
                ref = ref,
                label = if (manySeasons) "Сезон ${ref.season}, серия ${ref.episode}" else "Серия ${ref.episode}",
                title = "",
                dubs = files.sortedBy { it.dub },
                progress = if (p == null || p.duration <= 0) 0f else p.position.toFloat() / p.duration,
                watched = ref in watched,
            )
        }
        state.update { it.copy(title = title, items = items) }
        val index = items.indexOfFirst { it.ref == start }
        if (index < 0) state.update { it.copy(error = "Для этой серии нет видео") } else playAt(index)
        loadHeroes()
        loadNames(items.map { it.ref.season }.distinct())
    }

    private val notes = app.getSharedPreferences("hero_notes", Context.MODE_PRIVATE)
    private fun noteOf(id: Int) = notes.getString("${showId}_$id", null).orEmpty()

    private suspend fun loadHeroes() {
        val details = (loadCatching { app.api.details(showId) } as? Load.Ready)?.data ?: return
        val heroes = details.aggregateCredits.cast.distinctBy { it.id }.take(30).map { p ->
            val character = p.roles.map { it.character }.filter { it.isNotBlank() }.distinct().take(2).joinToString(", ")
            Hero(p.id, character, p.name, p.profilePath, noteOf(p.id))
        }
        state.update { it.copy(heroes = heroes) }
    }

    override fun setHeroNote(id: Int, note: String) {
        val text = note.trim()
        notes.edit().putString("${showId}_$id", text).apply()
        fun List<Hero>.noted() = map { if (it.id == id) it.copy(note = text) else it }
        state.update { s ->
            s.copy(heroes = s.heroes.noted(), items = s.items.map { it.copy(guests = it.guests.noted()) })
        }
    }

    /** Названия и кадры серий подтягиваются потом, без них плеер тоже работает. */
    private suspend fun loadNames(seasons: List<Int>) {
        for (season in seasons) {
            val loaded = loadCatching { app.api.season(showId, season).episodes } as? Load.Ready ?: continue
            val byNumber = loaded.data.associateBy { it.episodeNumber }
            state.update { s ->
                s.copy(items = s.items.map { item ->
                    val ep = byNumber[item.ref.episode]
                    if (item.ref.season != season || ep == null) item
                    else item.copy(title = ep.name.takeUnless(::isGenericName).orEmpty(), still = ep.stillPath,
                        guests = ep.guestStars.distinctBy { it.id }
                            .map { Hero(it.id, it.character, it.name, it.profilePath, noteOf(it.id)) },
                    )
                })
            }
        }
    }

    private fun isGenericName(name: String) = Regex("""(серия|эпизод|episode)?\s*\d+(-?я)?\s*(серия)?""", RegexOption.IGNORE_CASE)
        .matches(name.trim())

    private suspend fun watchProgress() {
        var tick = 0
        while (true) {
            delay(250)
            val duration = player.duration.coerceAtLeast(0)
            val position = player.currentPosition.coerceAtLeast(0)
            state.update { it.copy(position = position, duration = duration, buffered = player.bufferedPosition) }
            (state.value.sleep as? Sleep.At)?.let {
                if (System.currentTimeMillis() >= it.time) {
                    player.pause()
                    setSleep(null)
                }
            }
            if (player.isPlaying) {
                if (++tick % 20 == 0) save()
                if (duration > 0 && position > duration * 0.92) mark()
            }
        }
    }

    private fun onEnded() {
        save()
        mark()
        val s = state.value
        if (s.sleep == Sleep.EndOfEpisode) {
            setSleep(null)
            return
        }
        if (s.next == null || !s.autoNext || s.nextDismissed) return
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (n in 7 downTo 1) {
                state.update { it.copy(countdown = n) }
                delay(1000)
            }
            playAt(state.value.index + 1)
        }
    }

    override fun dismissNext() {
        countdownJob?.cancel()
        state.update { it.copy(countdown = null, nextDismissed = true) }
    }

    private fun options(tracks: Tracks, type: Int, fallback: String): List<TrackOption> =
        tracks.groups.filter { it.type == type && it.isSupported }.flatMapIndexed { n, group ->
            (0 until group.length).map { i ->
                val format = group.getTrackFormat(i)
                val language = format.language?.takeIf { it != "und" }
                    ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale("ru")) }
                    ?.replaceFirstChar(Char::titlecase)
                val title = listOfNotNull(format.label, language).distinct().joinToString(", ")
                TrackOption(title.ifBlank { "$fallback ${n + 1}" }, group.isTrackSelected(i), group, i)
            }
        }

    override fun playAt(index: Int) {
        val item = state.value.items.getOrNull(index) ?: return
        save()
        leaveVideo()
        countdownJob?.cancel()
        val preferred = app.files.preferredDub(showId)
        val file = item.dubs.firstOrNull { it.dub == preferred } ?: item.dubs.first()
        state.update { it.copy(index = index, countdown = null, nextDismissed = false) }
        viewModelScope.launch {
            open(file, if (direct != null) app.files.loosePosition(file.uri) else app.files.position(showId, item.ref))
        }
    }

    private fun open(file: FileEntity, position: Long) {
        state.update {
            it.copy(file = file, error = null, audio = emptyList(), subtitles = emptyList(), position = position)
        }
        val item = state.value.item
        val metadata = MediaMetadata.Builder()
            .setTitle(item?.label?.ifBlank { null } ?: file.name)
            .setArtist(state.value.title)
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides().build()
        player.setMediaItem(
            MediaItem.Builder().setUri(Uri.parse(file.uri)).setMediaMetadata(metadata).build(), position,
        )
        player.prepare()
        player.play()
    }

    /** Другая озвучка той же серии, с того же места. */
    override fun switchDub(file: FileEntity) {
        if (file.uri == state.value.file?.uri) return
        app.files.rememberDub(showId, file.dub)
        open(file, player.currentPosition)
    }

    override fun select(option: TrackOption) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(option.group.type, false)
            .setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.index))
            .build()
    }

    override fun subtitlesOff() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    override fun setSpeed(value: Float) {
        player.setPlaybackSpeed(value)
        state.update { it.copy(speed = value) }
    }

    /** Ускорение, пока палец на экране. */
    override fun setFast(on: Boolean) {
        if (on == state.value.fast) return
        player.setPlaybackSpeed(if (on) 2f else state.value.speed)
        state.update { it.copy(fast = on) }
    }

    override fun setResize(value: Resize) {
        prefs.edit().putInt("resize", value.ordinal).apply()
        state.update { it.copy(resize = value) }
    }

    override fun setAutoNext(on: Boolean) {
        prefs.edit().putBoolean("auto_next", on).apply()
        state.update { it.copy(autoNext = on) }
    }

    override fun setBoost(db: Int) {
        prefs.edit().putInt("boost", db).apply()
        state.update { it.copy(boost = db) }
        applyBoost()
    }

    private fun applyBoost() {
        enhancer?.release()
        enhancer = null
        val id = player.audioSessionId
        val db = state.value.boost
        if (db == 0 || id == C.AUDIO_SESSION_ID_UNSET) return
        enhancer = try {
            LoudnessEnhancer(id).apply {
                setTargetGain(db * 100)
                enabled = true
            }
        } catch (e: RuntimeException) {
            // Не на всех прошивках есть этот эффект.
            null
        }
    }

    override fun setSubtitleScale(value: Float) {
        prefs.edit().putFloat("subtitles", value).apply()
        state.update { it.copy(subtitleScale = value) }
    }

    override fun setSleep(value: Sleep?) = state.update { it.copy(sleep = value) }

    override fun togglePlay() {
        if (player.playbackState == Player.STATE_ENDED) {
            dismissNext()
            player.seekTo(0)
            player.play()
        } else if (state.value.error != null) {
            state.update { it.copy(error = null) }
            player.prepare()
            player.play()
        } else if (player.playWhenReady) player.pause() else player.play()
    }

    override fun seekBy(ms: Long) = seekTo(player.currentPosition + ms)

    override fun seekTo(ms: Long) {
        countdownJob?.cancel()
        val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = ms.coerceIn(0, end)
        player.seekTo(target)
        state.update { it.copy(position = target, countdown = null) }
    }

    /** Кадр для перемотки. Для Telegram не показываем: это потребовало бы лишней загрузки. */
    override suspend fun frame(ms: Long): Bitmap? {
        val uri = state.value.file?.uri ?: return null
        if (uri.startsWith(TgVideo.SCHEME)) return null
        return frameLock.withLock {
            withContext(Dispatchers.IO) {
                try {
                    if (retrieverUri != uri) {
                        retriever?.release()
                        retriever = null
                        retrieverUri = uri
                        retriever = MediaMetadataRetriever().apply { setDataSource(app, Uri.parse(uri)) }
                    }
                    val source = retriever ?: return@withContext null
                    val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    if (android.os.Build.VERSION.SDK_INT >= 27) source.getScaledFrameAtTime(ms * 1000, option, 320, 180)
                    else source.getFrameAtTime(ms * 1000, option)
                } catch (e: RuntimeException) {
                    null
                }
            }
        }
    }

    fun save() {
        val file = state.value.file ?: return
        val position = player.currentPosition
        val duration = player.duration
        if (duration <= 0) return
        if (direct != null) {
            app.files.saveLoosePosition(file.uri, if (position > duration * 0.95) 0 else position)
            return
        }
        val ref = EpisodeRef(file.season, file.episode)
        state.update { s ->
            s.copy(items = s.items.map {
                if (it.ref == ref) it.copy(progress = position.toFloat() / duration) else it
            })
        }
        app.scope.launch { app.files.savePosition(showId, ref, position, duration) }
    }

    private fun mark() {
        val file = state.value.file ?: return
        if (direct != null || marked == file.uri) return
        marked = file.uri
        val ref = EpisodeRef(file.season, file.episode)
        state.update { s -> s.copy(items = s.items.map { if (it.ref == ref) it.copy(watched = true) else it }) }
        app.scope.launch { app.library.markFromPlayer(showId, ref) }
    }

    /** Вызывается, пока плеер ещё помнит место в уходящем видео. */
    private fun leaveVideo() {
        val uri = state.value.file?.uri ?: return
        if (!uri.startsWith(TgVideo.SCHEME)) return
        val duration = player.duration
        val watched = duration > 0 && player.currentPosition > duration * 0.92
        val streamId = app.telegram.takeStreaming()
        app.scope.launch { app.telegram.afterVideo(uri, streamId, watched) }
    }

    override fun onCleared() {
        save()
        leaveVideo()
        enhancer?.release()
        session.release()
        player.release()
        val frames = retriever
        app.scope.launch {
            frameLock.withLock { frames?.release() }
        }
    }
}
