package com.autonoumus.ai.aitutormathhelpertimeline.data.local.files

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.autonoumus.ai.aitutormathhelpertimeline.R
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * The text scanner (OCR model) comes from Google Play services, not inside our APK.
 * Play normally installs it together with the app (manifest meta-data). If it is missing,
 * we download it ourselves and show the download in a notification with progress.
 *
 * - [prepare]: start the download in the background if needed (app start). Never blocks.
 * - [isReady]: quick check; a photo scan that finds the model missing uses the server instead
 *   (no waiting) while the download runs.
 * - [ensureReady]: wait for the download (scanned PDF pages: no server fallback for many pages).
 * All calls except [prepare] must run off the main thread.
 */
object OcrModel {
    private const val TAG = "OcrModel"
    private const val CHANNEL_ID = "downloads"
    private const val NOTIFICATION_ID = 4102
    private const val WAIT_MINUTES = 3L

    private val lock = Any()
    /** Open while a download is running; null when none is running. */
    private var inFlight: CountDownLatch? = null
    @Volatile private var ready = false

    private fun api(): OptionalModuleApi = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun isReady(context: Context): Boolean {
        if (ready) return true
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            runCatching {
                Tasks.await(ModuleInstall.getClient(context).areModulesAvailable(recognizer), 10, TimeUnit.SECONDS)
                    .areModulesAvailable()
            }.getOrDefault(false).also { if (it) ready = true }
        } finally {
            recognizer.close()
        }
    }

    /** Starts the download if it is needed and not already running. Safe on any thread. */
    fun prepare(context: Context) {
        val app = context.applicationContext
        Thread({ runCatching { if (!isReady(app)) startDownload(app) } }, "ocr-model").apply { isDaemon = true }.start()
    }

    /** Waits (up to a few minutes) until the scanner is installed. False if it could not be installed. */
    fun ensureReady(context: Context): Boolean {
        val app = context.applicationContext
        if (isReady(app)) return true
        val latch = startDownload(app) ?: return isReady(app)
        latch.await(WAIT_MINUTES, TimeUnit.MINUTES)
        return isReady(app)
    }

    /**
     * Runs one recognition. If ML Kit still answers "model not available" right after install,
     * retry briefly (a few seconds) before giving up.
     */
    fun <T> await(call: () -> Task<T>): T {
        var pause = 500L
        repeat(3) {
            try {
                return Tasks.await(call())
            } catch (e: ExecutionException) {
                if ((e.cause as? MlKitException)?.errorCode != MlKitException.UNAVAILABLE) throw e
                Thread.sleep(pause)
                pause *= 2
            }
        }
        return Tasks.await(call())
    }

    /** Returns the latch of the running download (new or existing), or null if nothing to download. */
    private fun startDownload(app: Context): CountDownLatch? {
        synchronized(lock) {
            inFlight?.let { return it }
            val latch = CountDownLatch(1)
            inFlight = latch
            val client = ModuleInstall.getClient(app)
            lateinit var listener: InstallStatusListener
            val closed = java.util.concurrent.atomic.AtomicBoolean(false)
            fun finish(state: Int) {
                if (!closed.compareAndSet(false, true)) return
                client.unregisterListener(listener)
                when (state) {
                    InstallState.STATE_COMPLETED -> { ready = true; notify(app, done(app)) }
                    else -> notify(app, failed(app))
                }
                synchronized(lock) { inFlight = null }
                latch.countDown()
            }
            listener = InstallStatusListener { update: ModuleInstallStatusUpdate ->
                when (update.installState) {
                    InstallState.STATE_COMPLETED, InstallState.STATE_FAILED, InstallState.STATE_CANCELED -> finish(update.installState)
                    else -> {
                        val p = update.progressInfo
                        val total = p?.totalBytesToDownload ?: 0L
                        val percent = if (total > 0) ((p!!.bytesDownloaded * 100) / total).toInt() else -1
                        notify(app, downloading(app, percent))
                    }
                }
            }
            val request = ModuleInstallRequest.newBuilder().addApi(api()).setListener(listener).build()
            notify(app, downloading(app, -1))
            client.installModules(request)
                .addOnSuccessListener { response ->
                    // Already there: nothing was downloaded, no "ready" message needed.
                    if (response.areModulesAlreadyInstalled() && closed.compareAndSet(false, true)) {
                        client.unregisterListener(listener)
                        ready = true
                        cancel(app)
                        synchronized(lock) { inFlight = null }
                        latch.countDown()
                    }
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "text scanner download failed", e)
                    finish(InstallState.STATE_FAILED)
                }
            return latch
        }
    }

    // --- Notification -------------------------------------------------------------------------

    private fun builder(app: Context) = NotificationCompat.Builder(app, CHANNEL_ID)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setContentIntent(
            app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                PendingIntent.getActivity(app, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            },
        )

    private fun downloading(app: Context, percent: Int) = builder(app)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(app.getString(R.string.ocr_downloading_title))
        .setContentText(
            if (percent >= 0) app.getString(R.string.ocr_downloading_percent, percent)
            else app.getString(R.string.ocr_downloading_text),
        )
        .setProgress(100, percent.coerceAtLeast(0), percent < 0)
        .setOngoing(true)
        .build()

    private fun done(app: Context) = builder(app)
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setContentTitle(app.getString(R.string.ocr_ready))
        .setAutoCancel(true)
        .setTimeoutAfter(5_000)
        .build()

    private fun failed(app: Context) = builder(app)
        .setSmallIcon(android.R.drawable.stat_notify_error)
        .setContentTitle(app.getString(R.string.ocr_failed_title))
        .setContentText(app.getString(R.string.ocr_failed_text))
        .setStyle(NotificationCompat.BigTextStyle().bigText(app.getString(R.string.ocr_failed_text)))
        .setAutoCancel(true)
        .build()

    private fun notify(app: Context, n: android.app.Notification) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!allowed) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = app.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, app.getString(R.string.ocr_channel), NotificationManager.IMPORTANCE_LOW),
                )
            }
        }
        runCatching { NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, n) }
    }

    private fun cancel(app: Context) {
        runCatching { NotificationManagerCompat.from(app).cancel(NOTIFICATION_ID) }
    }
}
