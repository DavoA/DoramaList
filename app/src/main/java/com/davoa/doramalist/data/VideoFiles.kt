package com.davoa.doramalist.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.davoa.doramalist.data.telegram.TgVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

private data class Found(val uri: Uri, val name: String)

/** Серии, которые лежат на телефоне: привязка к дорамам и место, где остановился. */
class VideoFiles(private val context: Context, private val dao: ShowDao) {
    private val prefs = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    private val videoExt = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "ts", "3gp")

    fun ofShow(id: Int): Flow<List<FileEntity>> = dao.files(id)
    fun playbackOf(id: Int): Flow<List<PlaybackEntity>> = dao.playback(id)
    suspend fun list(id: Int): List<FileEntity> = dao.fileList(id)

    fun preferredDub(showId: Int): String? = prefs.getString("dub_$showId", null)
    fun rememberDub(showId: Int, dub: String) = prefs.edit().putString("dub_$showId", dub).apply()

    private fun keepAccess(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    suspend fun addFiles(show: TvDetails, uris: List<Uri>, dub: String): Int = withContext(Dispatchers.IO) {
        val found = uris.map { uri ->
            keepAccess(uri)
            Found(uri, displayName(uri))
        }
        bind(show, found, dub)
    }

    suspend fun addFolder(show: TvDetails, tree: Uri, dub: String): Int = withContext(Dispatchers.IO) {
        keepAccess(tree)
        val all = mutableListOf<Found>()
        scan(tree, DocumentsContract.getTreeDocumentId(tree), 0, all)
        // В общей папке берём только файлы с названием этой дорамы. Если таких нет, папка целиком про неё.
        val names = listOf(show.name, show.englishName, show.originalName)
            .map(FileNames::normalize).filter { it.length > 2 }
        val own = all.filter { f -> names.any { it in FileNames.normalize(f.name) } }
        bind(show, own.ifEmpty { all }, dub)
    }

    /** Видео из Telegram: сам файл не скачивается, хранится только ссылка на сообщение. */
    suspend fun addTelegram(show: TvDetails, videos: List<TgVideo>): Int {
        val items = videos.map { v ->
            val byCaption = FileNames.parseText(v.caption.replace('\n', ' '))
            val byFile = FileNames.parse(v.fileName)
            val best = if (byCaption.episode > 0) byCaption else byFile
            FileEntity(
                uri = v.uri,
                showId = show.id,
                season = best.season,
                episode = best.episode,
                name = v.title,
                dub = byCaption.dub.ifBlank { byFile.dub },
            )
        }
        dao.saveFiles(items)
        return items.size
    }

    suspend fun byUri(uri: String): FileEntity? = dao.fileByUri(uri)

    /** Место в видео, которое не привязано ни к какой дораме. */
    fun loosePosition(uri: String): Long = prefs.getLong("pos_$uri", 0)
    fun saveLoosePosition(uri: String, position: Long) = prefs.edit().putLong("pos_$uri", position).apply()

    private suspend fun bind(show: TvDetails, found: List<Found>, dub: String): Int {
        val items = found.distinctBy { it.uri }.map { f ->
            val parsed = FileNames.parse(f.name)
            FileEntity(
                uri = f.uri.toString(),
                showId = show.id,
                season = parsed.season,
                episode = parsed.episode,
                name = f.name,
                dub = dub.trim().ifBlank { parsed.dub },
            )
        }
        dao.saveFiles(items)
        return items.size
    }

    private fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment ?: "Видео"

    private fun scan(tree: Uri, documentId: String, depth: Int, out: MutableList<Found>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val folders = mutableListOf<String>()
        context.contentResolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1).orEmpty()
                val mime = c.getString(2).orEmpty()
                when {
                    mime == DocumentsContract.Document.MIME_TYPE_DIR -> folders += id
                    mime.startsWith("video/") || name.substringAfterLast('.', "").lowercase() in videoExt ->
                        out += Found(DocumentsContract.buildDocumentUriUsingTree(tree, id), name)
                }
            }
        }
        if (depth < 3) folders.forEach { scan(tree, it, depth + 1, out) }
    }

    suspend fun update(file: FileEntity) = dao.saveFiles(listOf(file))
    suspend fun forget(file: FileEntity) = dao.deleteFile(file.uri)

    /** Раздаёт номера нераспознанным файлам по порядку имён. */
    suspend fun numberInOrder(showId: Int) {
        val all = dao.fileList(showId)
        val taken = all.filter { it.season == 1 && it.episode > 0 }.map { it.episode }.toSet()
        val free = generateSequence(1) { it + 1 }.filter { it !in taken }.iterator()
        dao.saveFiles(all.filter { it.episode == 0 }.sortedBy { it.name }.map {
            it.copy(season = 1, episode = free.next())
        })
    }

    suspend fun position(showId: Int, ref: EpisodeRef): Long {
        val p = dao.playbackAt(showId, ref.season, ref.episode) ?: return 0
        // Почти досмотренную серию начинаем сначала.
        return if (p.duration > 0 && p.position > p.duration * 0.95) 0 else p.position
    }

    suspend fun savePosition(showId: Int, ref: EpisodeRef, position: Long, duration: Long) =
        dao.savePlayback(PlaybackEntity(showId, ref.season, ref.episode, position, duration))
}
