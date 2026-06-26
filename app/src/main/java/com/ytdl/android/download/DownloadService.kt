package com.ytdl.android.download

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.ytdl.android.R
import com.ytdl.android.ui.MainActivity
import kotlinx.coroutines.*

class DownloadService : Service() {

    private val channelId = "ytdl_download"
    private val notificationId = 1
    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val url = intent?.getStringExtra("url") ?: return START_NOT_STICKY
        val quality = intent.getIntExtra("quality", 720)

        val notification = buildNotification("Starting download...", 0)
        startForeground(notificationId, notification)

        val engine = DownloadEngine(this)

        job = scope.launch {
            engine.state.collect { state ->
                when (state) {
                    is DownloadState.Downloading -> {
                        val percent = (state.progress * 100).toInt()
                        updateNotification("Downloading... $percent% — ETA: ${state.eta}", percent)
                    }
                    is DownloadState.Done -> {
                        updateNotification("Download complete!", 100)
                        delay(2000)
                        stopSelf()
                    }
                    is DownloadState.Error -> {
                        updateNotification("Failed: ${state.message}", 0)
                        delay(3000)
                        stopSelf()
                    }
                    else -> {}
                }
            }
        }

        scope.launch {
            engine.download(url, quality)
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Video download progress"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String, progress: Int): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, channelId)
            .setContentTitle("YTDL")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_download)
            .setContentIntent(pendingIntent)
            .setProgress(100, progress, progress == 0)
            .build()
    }

    private fun updateNotification(text: String, progress: Int) {
        val notification = buildNotification(text, progress)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(notificationId, notification)
    }
}
