package com.davoa.doramalist.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.davoa.doramalist.App
import com.davoa.doramalist.MainActivity
import com.davoa.doramalist.R
import com.davoa.doramalist.data.WatchStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Дважды в день проверяет, не вышли ли серии у дорам из «Смотрю» и «Буду смотреть». */
class NewEpisodesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as App
        val settings = app.settings.settings.first()
        if (settings.apiKey.isBlank()) return Result.success()

        val shows = app.library.allShows().filter {
            it.watchStatus == WatchStatus.WATCHING || it.watchStatus == WatchStatus.PLANNED
        }
        for (show in shows) {
            try {
                val details = app.api.details(show.id)
                app.library.refreshMeta(details)
                val last = details.lastEpisodeToAir
                if (settings.notifications && last != null && details.airedEpisodes > show.airedEpisodes) {
                    notify(show.id, show.title, "Вышла серия ${last.episodeNumber}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Одна неудачная дорама не должна мешать проверить остальные.
                continue
            }
        }
        return Result.success()
    }

    private fun notify(id: Int, title: String, text: String) {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Новые серии", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SHOW, id)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(id, notification)
    }

    companion object {
        private const val CHANNEL = "episodes"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<NewEpisodesWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("new_episodes", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
