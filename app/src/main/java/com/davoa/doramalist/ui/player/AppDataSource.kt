package com.davoa.doramalist.ui.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import com.davoa.doramalist.data.ApiException
import com.davoa.doramalist.data.telegram.Telegram
import com.davoa.doramalist.data.telegram.TgVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile

/** Файлы телефона читает обычный источник, ссылки tgvideo:// читает источник Telegram. */
@OptIn(UnstableApi::class)
class AppDataSource private constructor(
    private val local: DataSource,
    private val telegram: DataSource,
) : DataSource {
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        local.addTransferListener(transferListener)
        telegram.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val source = if (dataSpec.uri.scheme == TgVideo.SCHEME) telegram else local
        active = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = active!!.read(buffer, offset, length)

    override fun getUri(): Uri? = active?.uri

    override fun close() {
        active?.close()
        active = null
    }

    class Factory(private val context: Context, private val telegram: Telegram) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            AppDataSource(DefaultDataSource.Factory(context).createDataSource(), TelegramDataSource(telegram))
    }
}

@OptIn(UnstableApi::class)
private class TelegramDataSource(private val telegram: Telegram) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var fileId = 0
    private var input: RandomAccessFile? = null
    private var position = 0L
    private var ready = 0L
    private var remaining = 0L
    private var opened = false

    private fun <T> call(block: suspend () -> T): T = try {
        runBlocking { block() }
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException()
    } catch (e: ApiException) {
        throw IOException(e.message, e)
    }

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        val chatId = dataSpec.uri.authority?.toLongOrNull() ?: throw IOException("Неверная ссылка на видео")
        val messageId = dataSpec.uri.lastPathSegment?.toLongOrNull() ?: throw IOException("Неверная ссылка на видео")
        val file = call { telegram.videoFile(chatId, messageId) }
        fileId = file.id
        position = dataSpec.position
        ready = position
        val size = if (file.size > 0) file.size else file.expectedSize
        remaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else (size - position).coerceAtLeast(0)
        if (!file.local.isDownloadingCompleted) call { telegram.download(fileId, position) }
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (position >= ready) waitForData()
        val source = input ?: openLocal()
        val count = minOf(length.toLong(), remaining, ready - position).toInt()
        source.seek(position)
        val read = source.read(buffer, offset, count)
        if (read <= 0) throw IOException("Видео прочиталось не полностью")
        position += read
        remaining -= read
        bytesTransferred(read)
        return read
    }

    private fun waitForData() = call {
        var idle = 0
        while (true) {
            val available = telegram.availableFrom(fileId, position)
            if (available > 0) {
                ready = position + available
                return@call
            }
            delay(120)
            idle++
            // Загрузку мог перехватить другой запрос плеера, напоминаем о своём месте.
            if (idle % 25 == 0) telegram.download(fileId, position)
            if (idle > 400) throw ApiException("Telegram долго не отвечает, проверь интернет")
        }
    }

    private fun openLocal(): RandomAccessFile {
        val path = call { telegram.file(fileId).local.path }
        if (path.isBlank()) throw IOException("Видео ещё не начало загружаться")
        return RandomAccessFile(path, "r").also { input = it }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        input?.close()
        input = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}
