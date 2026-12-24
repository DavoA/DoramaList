package com.davoa.doramalist

import android.app.Application
import com.davoa.doramalist.data.AppDatabase
import com.davoa.doramalist.data.Library
import com.davoa.doramalist.data.SettingsRepository
import com.davoa.doramalist.data.TmdbApi
import com.davoa.doramalist.work.NewEpisodesWorker
import kotlinx.coroutines.flow.first

class App : Application() {
    val settings by lazy { SettingsRepository(this) }
    val api by lazy { TmdbApi(this) { settings.settings.first().apiKey } }
    val library by lazy { Library(AppDatabase.create(this).dao()) }

    override fun onCreate() {
        super.onCreate()
        NewEpisodesWorker.schedule(this)
    }
}
