package com.davoa.doramalist

import android.app.Application
import com.davoa.doramalist.data.AppDatabase
import com.davoa.doramalist.data.FileEntity
import com.davoa.doramalist.data.Library
import com.davoa.doramalist.data.SettingsRepository
import com.davoa.doramalist.data.TmdbApi
import com.davoa.doramalist.data.VideoFiles
import com.davoa.doramalist.data.telegram.Telegram
import com.davoa.doramalist.work.NewEpisodesWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first

class App : Application() {
    val settings by lazy { SettingsRepository(this) }
    val api by lazy { TmdbApi(this) { settings.settings.first().apiKey } }
    private val dao by lazy { AppDatabase.create(this).dao() }
    val library by lazy { Library(dao) }
    val files by lazy { VideoFiles(this, dao) }

    val telegram by lazy { Telegram(this, settings, scope) }

    /** Видео из открытого чата по порядку, чтобы плеер знал, что играть дальше. */
    var playQueue: List<FileEntity> = emptyList()

    /** Для записей, которые должны закончиться, даже если экран уже закрыт. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        NewEpisodesWorker.schedule(this)
    }
}
