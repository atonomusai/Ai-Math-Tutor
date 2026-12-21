package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files.book

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.autonoumus.ai.aitutormathhelpertimeline.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps the app alive while a big book is read (tens of thousands of pages can take many minutes),
 * with a notification showing the pages read. Stops itself when [BookLibrary] is done.
 */
@AndroidEntryPoint
class BookReadingService : Service() {

    @Inject lateinit var library: BookLibrary

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var lastShown = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(library.state.value), type)
        if (job == null) {
            job = scope.launch {
                library.state.collect { state ->
                    if (!state.reading) {
                        ServiceCompat.stopForeground(this@BookReadingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else if (state.pagesRead / 100 != lastShown) {
                        lastShown = state.pagesRead / 100
                        show(notification(state))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(state: BookImport) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_book)
            .setContentTitle(getString(R.string.book_reading_title, state.name.orEmpty()))
            .setContentText(
                if (state.totalPages > 0) getString(R.string.book_reading_progress, "%,d".format(state.pagesRead), "%,d".format(state.totalPages))
                else getString(R.string.book_reading_parts, "%,d".format(state.pagesRead)),
            )
            .setProgress(state.totalPages, state.pagesRead, state.totalPages == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                },
            )
            .build()

    private fun show(n: android.app.Notification) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, n)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.book_reading_channel), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private companion object {
        const val CHANNEL_ID = "book_reading"
        const val NOTIFICATION_ID = 4101
    }
}
