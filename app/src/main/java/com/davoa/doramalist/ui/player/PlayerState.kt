package com.davoa.doramalist.ui.player

import android.graphics.Bitmap
import androidx.media3.common.Tracks
import com.davoa.doramalist.data.EpisodeRef
import com.davoa.doramalist.data.FileEntity

data class TrackOption(val title: String, val selected: Boolean, val group: Tracks.Group, val index: Int)

/** Герой дорамы: кто это, кто играет и личная подпись вроде «её муж». */
data class Hero(
    val id: Int,
    val character: String,
    val actor: String,
    val photo: String?,
    val note: String = "",
)

/** Серия или отдельное видео в очереди. */
data class PlayItem(
    val ref: EpisodeRef,
    val label: String,
    val title: String,
    val dubs: List<FileEntity>,
    val still: String? = null,
    val progress: Float = 0f,
    val watched: Boolean = false,
    val guests: List<Hero> = emptyList(),
)

enum class Resize(val title: String) { FIT("Вписать"), ZOOM("Обрезать края"), STRETCH("Растянуть") }

sealed interface Sleep {
    data object EndOfEpisode : Sleep
    data class At(val minutes: Int, val time: Long) : Sleep
}

data class PlayerState(
    val title: String = "",
    val items: List<PlayItem> = emptyList(),
    val index: Int = -1,
    val heroes: List<Hero> = emptyList(),
    val file: FileEntity? = null,
    val audio: List<TrackOption> = emptyList(),
    val subtitles: List<TrackOption> = emptyList(),
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val position: Long = 0,
    val duration: Long = 0,
    val buffered: Long = 0,
    val speed: Float = 1f,
    val fast: Boolean = false,
    val resize: Resize = Resize.FIT,
    val autoNext: Boolean = true,
    val boost: Int = 0,
    val subtitleScale: Float = 1f,
    val sleep: Sleep? = null,
    val nextDismissed: Boolean = false,
    val countdown: Int? = null,
    val error: String? = null,
) {
    val item: PlayItem? get() = items.getOrNull(index)
    val previous: PlayItem? get() = items.getOrNull(index - 1)
    val next: PlayItem? get() = items.getOrNull(index + 1)

    /** Гости этой серии, которых нет в основном составе. */
    val guests: List<Hero> get() = item?.guests.orEmpty().filter { g -> heroes.none { it.id == g.id } }

    /** Карточка следующей серии появляется под конец. */
    val offerNext: Boolean
        get() = next != null && !nextDismissed && duration > 120_000 && duration - position < 25_000
}

interface PlayerActions {
    fun togglePlay()
    fun seekBy(ms: Long)
    fun seekTo(ms: Long)
    fun playAt(index: Int)
    fun switchDub(file: FileEntity)
    fun select(option: TrackOption)
    fun subtitlesOff()
    fun setSpeed(value: Float)
    fun setFast(on: Boolean)
    fun setResize(value: Resize)
    fun setAutoNext(on: Boolean)
    fun setBoost(db: Int)
    fun setSubtitleScale(value: Float)
    fun setSleep(value: Sleep?)
    fun dismissNext()
    fun setHeroNote(id: Int, note: String)
    suspend fun frame(ms: Long): Bitmap?
}

fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    val h = s / 3600
    val m = s / 60 % 60
    val sec = (s % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$sec" else "$m:$sec"
}
