package com.davoa.doramalist.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class EpisodeRef(val season: Int, val episode: Int)

data class LibraryItem(val show: ShowEntity, val watched: Set<EpisodeRef>) {
    val watchedCount: Int get() = watched.size
    val progress: Float
        get() = if (show.totalEpisodes == 0) 0f
        else (watchedCount.toFloat() / show.totalEpisodes).coerceIn(0f, 1f)

    val next: EpisodeRef?
        get() {
            for ((season, count) in show.seasonList) {
                for (e in 1..count) {
                    val ref = EpisodeRef(season, e)
                    if (ref !in watched) return ref
                }
            }
            return null
        }

    /** Сколько вышедших серий ещё не посмотрено. */
    val available: Int get() = (show.airedEpisodes - watchedCount).coerceAtLeast(0)
}

@Serializable
data class Backup(
    val version: Int = 1,
    val shows: List<ShowEntity> = emptyList(),
    val watched: List<WatchedEntity> = emptyList(),
)

/** Всё, что касается личных списков: статусы, оценки, отметки серий. */
class Library(private val dao: ShowDao) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val items: Flow<List<LibraryItem>> = combine(dao.shows(), dao.watched()) { shows, watched ->
        val byShow = watched.groupBy { it.showId }
        shows.map { s ->
            LibraryItem(s, byShow[s.id].orEmpty().map { EpisodeRef(it.season, it.episode) }.toSet())
        }
    }

    fun show(id: Int): Flow<ShowEntity?> = dao.show(id)
    fun watchedOf(id: Int): Flow<List<WatchedEntity>> = dao.watchedOf(id)
    suspend fun allShows(): List<ShowEntity> = dao.allShows()

    private fun seasonsString(d: TvDetails) =
        d.realSeasons.joinToString(",") { "${it.seasonNumber}:${it.episodeCount}" }

    private fun total(d: TvDetails) = d.realSeasons.sumOf { it.episodeCount }

    private suspend fun entity(d: TvDetails, status: WatchStatus): ShowEntity {
        val old = dao.find(d.id)
        return ShowEntity(
            id = d.id,
            title = d.name.ifBlank { d.originalName },
            originalTitle = d.originalName,
            englishTitle = d.englishName,
            posterPath = d.posterPath,
            backdropPath = d.backdropPath,
            year = d.year,
            country = d.originCountry.firstOrNull().orEmpty(),
            status = status.name,
            rating = old?.rating ?: 0,
            note = old?.note.orEmpty(),
            seasons = seasonsString(d),
            totalEpisodes = total(d),
            airedEpisodes = d.airedEpisodes,
            nextAirDate = d.nextEpisodeToAir?.airDate,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun setStatus(d: TvDetails, status: WatchStatus) {
        dao.save(entity(d, status))
        // «Посмотрел» отмечает и все вышедшие серии.
        if (status == WatchStatus.COMPLETED) markUpTo(d, d.airedEpisodes)
    }

    private suspend fun markUpTo(d: TvDetails, limit: Int) {
        val now = System.currentTimeMillis()
        val all = d.realSeasons.sortedBy { it.seasonNumber }.flatMap { s ->
            (1..s.episodeCount).map { WatchedEntity(d.id, s.seasonNumber, it, now) }
        }
        dao.mark(all.take(limit))
    }

    /** Возвращает true, если этой отметкой дорама досмотрена. */
    suspend fun setWatched(d: TvDetails, ref: EpisodeRef, watched: Boolean): Boolean {
        if (!watched) {
            dao.unmark(d.id, ref.season, ref.episode)
            val show = dao.find(d.id) ?: return false
            val status = if (show.watchStatus == WatchStatus.COMPLETED) WatchStatus.WATCHING else show.watchStatus
            dao.save(entity(d, status))
            return false
        }
        dao.mark(listOf(WatchedEntity(d.id, ref.season, ref.episode, System.currentTimeMillis())))
        return afterMark(d)
    }

    suspend fun markThrough(d: TvDetails, ref: EpisodeRef): Boolean {
        val before = d.realSeasons.filter { it.seasonNumber < ref.season }.sumOf { it.episodeCount }
        markUpTo(d, before + ref.episode)
        return afterMark(d)
    }

    private suspend fun afterMark(d: TvDetails): Boolean {
        val old = dao.find(d.id)
        val count = dao.watchedCount(d.id)
        val finished = total(d) > 0 && count >= total(d) && d.nextEpisodeToAir == null
        dao.save(entity(d, if (finished) WatchStatus.COMPLETED else WatchStatus.WATCHING))
        return finished && old?.watchStatus != WatchStatus.COMPLETED
    }

    /** Быстрая отметка с главной, без загрузки подробностей. */
    suspend fun markNext(item: LibraryItem) {
        val ref = item.next ?: return
        val now = System.currentTimeMillis()
        dao.mark(listOf(WatchedEntity(item.show.id, ref.season, ref.episode, now)))
        val done = item.watchedCount + 1 >= item.show.totalEpisodes && item.show.nextAirDate == null
        dao.save(
            item.show.copy(
                status = if (done) WatchStatus.COMPLETED.name else WatchStatus.WATCHING.name,
                updatedAt = now,
            )
        )
    }

    /** Отметка из плеера, когда серия почти досмотрена. */
    suspend fun markFromPlayer(showId: Int, ref: EpisodeRef) {
        val show = dao.find(showId) ?: return
        val now = System.currentTimeMillis()
        dao.mark(listOf(WatchedEntity(showId, ref.season, ref.episode, now)))
        val done = show.totalEpisodes > 0 && dao.watchedCount(showId) >= show.totalEpisodes &&
            show.nextAirDate == null
        val status = if (done) WatchStatus.COMPLETED else WatchStatus.WATCHING
        dao.save(show.copy(status = status.name, updatedAt = now))
    }

    suspend fun ensureAdded(d: TvDetails) {
        if (dao.find(d.id) == null) dao.save(entity(d, WatchStatus.WATCHING))
    }

    suspend fun setRating(id: Int, rating: Int) {
        dao.find(id)?.let { dao.save(it.copy(rating = rating)) }
    }

    suspend fun setNote(id: Int, note: String) {
        dao.find(id)?.let { dao.save(it.copy(note = note)) }
    }

    suspend fun remove(id: Int) = dao.remove(id)

    suspend fun refreshMeta(d: TvDetails) =
        dao.updateMeta(d.id, seasonsString(d), total(d), d.airedEpisodes, d.nextEpisodeToAir?.airDate)

    suspend fun export(): String =
        json.encodeToString(Backup(shows = dao.allShows(), watched = dao.allWatched()))

    suspend fun restore(text: String): Int {
        val backup = json.decodeFromString<Backup>(text)
        dao.importAll(backup.shows, backup.watched)
        return backup.shows.size
    }
}
