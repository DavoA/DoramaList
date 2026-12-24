package com.davoa.doramalist.ui.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.davoa.doramalist.App
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.FileEntity
import com.davoa.doramalist.data.telegram.TgVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class TrackOption(val title: String, val selected: Boolean, val group: Tracks.Group, val index: Int)

data class PlayerState(
    val title: String = "",
    val file: FileEntity? = null,
    val dubs: List<FileEntity> = emptyList(),
    val next: EpisodeRef? = null,
    val audio: List<TrackOption> = emptyList(),
    val subtitles: List<TrackOption> = emptyList(),
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val position: Long = 0,
    val duration: Long = 0,
    val speed: Float = 1f,
    val error: String? = null,
)

/** Если [direct] задан, играем одно видео без привязки к дораме. */
class PlayerViewModel(
    private val app: App,
    private val showId: Int,
    start: EpisodeRef,
    private val direct: FileEntity? = null,
) : ViewModel() {
    val state = MutableStateFlow(PlayerState())

    val player: ExoPlayer = ExoPlayer.Builder(app)
        .setMediaSourceFactory(DefaultMediaSourceFactory(AppDataSource.Factory(app, app.telegram)))
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    private var files: List<FileEntity> = emptyList()
    private var marked: EpisodeRef? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = state.update { it.copy(playing = isPlaying) }

        override fun onPlaybackStateChanged(playbackState: Int) {
            state.update { it.copy(buffering = playbackState == Player.STATE_BUFFERING) }
            if (playbackState == Player.STATE_ENDED) {
                save()
                mark()
            }
        }

        override fun onTracksChanged(tracks: Tracks) = state.update {
            it.copy(
                audio = options(tracks, C.TRACK_TYPE_AUDIO, "Дорожка"),
                subtitles = options(tracks, C.TRACK_TYPE_TEXT, "Субтитры"),
                error = if (tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO))
                    "Телефон не умеет играть звук этого файла" else it.error,
            )
        }

        override fun onPlayerError(error: PlaybackException) = state.update {
            it.copy(
                error = if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION
                ) "Файл не найден. Возможно, его удалили или перенесли."
                else if (error.errorCode in 2000..2999 && state.value.file?.uri?.startsWith(TgVideo.SCHEME) == true)
                    (error.cause?.message ?: "Telegram не отдаёт это видео")
                else "Этот файл не воспроизводится (${error.errorCodeName})"
            )
        }
    }

    init {
        player.addListener(listener)
        viewModelScope.launch {
            if (direct != null) {
                state.update { it.copy(title = direct.name, dubs = listOf(direct)) }
                open(direct, app.files.loosePosition(direct.uri))
                return@launch
            }
            files = app.files.list(showId)
            val title = app.library.show(showId).first()?.title.orEmpty()
            state.update { it.copy(title = title) }
            play(start)
        }
        viewModelScope.launch {
            var tick = 0
            while (true) {
                delay(500)
                val duration = player.duration.coerceAtLeast(0)
                val position = player.currentPosition.coerceAtLeast(0)
                state.update { it.copy(position = position, duration = duration) }
                if (player.isPlaying) {
                    if (++tick % 10 == 0) save()
                    if (duration > 0 && position > duration * 0.92) mark()
                }
            }
        }
    }

    private fun options(tracks: Tracks, type: Int, fallback: String): List<TrackOption> =
        tracks.groups.filter { it.type == type && it.isSupported }.flatMapIndexed { n, group ->
            (0 until group.length).map { i ->
                val format = group.getTrackFormat(i)
                val language = format.language?.takeIf { it != "und" }
                    ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale("ru")) }
                val title = listOfNotNull(format.label, language).distinct().joinToString(", ")
                TrackOption(title.ifBlank { "$fallback ${n + 1}" }, group.isTrackSelected(i), group, i)
            }
        }

    private val FileEntity.ref get() = EpisodeRef(season, episode)

    fun play(ref: EpisodeRef) {
        save()
        val dubs = files.filter { it.ref == ref }
        val preferred = app.files.preferredDub(showId)
        val file = dubs.firstOrNull { it.dub == preferred } ?: dubs.firstOrNull()
        if (file == null) {
            state.update { it.copy(error = "Для этой серии нет файла") }
            return
        }
        val next = files.map { it.ref }.distinct()
            .filter { it.episode > 0 }
            .sortedWith(compareBy({ it.season }, { it.episode }))
            .firstOrNull { it.season > ref.season || (it.season == ref.season && it.episode > ref.episode) }
        state.update { it.copy(dubs = dubs, next = next) }
        viewModelScope.launch { open(file, app.files.position(showId, ref)) }
    }

    private fun open(file: FileEntity, position: Long) {
        state.update { it.copy(file = file, error = null, audio = emptyList(), subtitles = emptyList()) }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides().build()
        player.setMediaItem(MediaItem.fromUri(Uri.parse(file.uri)), position)
        player.prepare()
        player.play()
    }

    /** Другая озвучка той же серии, с того же места. */
    fun switchDub(file: FileEntity) {
        if (file.uri == state.value.file?.uri) return
        app.files.rememberDub(showId, file.dub)
        val position = player.currentPosition
        open(file, position)
    }

    fun select(option: TrackOption) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(option.group.type, false)
            .setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.index))
            .build()
    }

    fun subtitlesOff() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
    }

    fun setSpeed(value: Float) {
        player.setPlaybackSpeed(value)
        state.update { it.copy(speed = value) }
    }

    fun togglePlay() {
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekBy(ms: Long) = seekTo(player.currentPosition + ms)

    fun seekTo(ms: Long) {
        val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = ms.coerceIn(0, end)
        player.seekTo(target)
        state.update { it.copy(position = target) }
    }

    fun save() {
        val ref = state.value.file?.ref ?: return
        val position = player.currentPosition
        val duration = player.duration
        if (duration <= 0) return
        if (direct != null) {
            app.files.saveLoosePosition(direct.uri, if (position > duration * 0.95) 0 else position)
            return
        }
        app.scope.launch { app.files.savePosition(showId, ref, position, duration) }
    }

    private fun mark() {
        if (direct != null) return
        val ref = state.value.file?.ref ?: return
        if (marked == ref) return
        marked = ref
        app.scope.launch { app.library.markFromPlayer(showId, ref) }
    }

    override fun onCleared() {
        save()
        player.release()
        app.scope.launch { app.telegram.stopStreaming() }
    }
}
