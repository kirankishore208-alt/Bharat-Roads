package com.kkats.bharatroads.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kkats.bharatroads.MainActivity

object BharatChannels {
    const val NAV_CHANNEL_ID = "bharat_roads_navigation"
    const val DOWNLOAD_CHANNEL_ID = "bharat_roads_downloads"
    const val ACTION_STOP_NAV = "com.kkats.bharatroads.ACTION_STOP_NAV"

    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val navChannel = NotificationChannel(
                NAV_CHANNEL_ID,
                "Active Navigation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live turn-by-turn route, distance, and ETA while driving."
                setShowBadge(false)
            }
            val dlChannel = NotificationChannel(
                DOWNLOAD_CHANNEL_ID,
                "Offline Map Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live download progress for offline Indian state map packs."
                setShowBadge(false)
            }
            nm.createNotificationChannel(navChannel)
            nm.createNotificationChannel(dlChannel)
        }
    }
}

class BharatNavigationService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        BharatChannels.ensureCreated(this)

        if (intent?.action == ACTION_STOP) {
            sendBroadcast(Intent(BharatChannels.ACTION_STOP_NAV).setPackage(packageName))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val destination = intent?.getStringExtra(EXTRA_DEST) ?: "Destination"
        val eta = intent?.getStringExtra(EXTRA_ETA) ?: ""
        val distance = intent?.getStringExtra(EXTRA_DIST) ?: ""
        val instruction = intent?.getStringExtra(EXTRA_INSTRUCTION) ?: "Follow route guidance"

        val notif = buildNotification(destination, eta, distance, instruction)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }
        return START_STICKY
    }

    private fun buildNotification(dest: String, eta: String, dist: String, instruction: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, BharatNavigationService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (eta.isNotBlank() && dist.isNotBlank()) {
            "To $dest \u2022 $eta ($dist)"
        } else {
            "Navigating to $dest"
        }

        return NotificationCompat.Builder(this, BharatChannels.NAV_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(instruction)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .build()
    }

    companion object {
        private const val NOTIF_ID = 4101
        private const val ACTION_STOP = "STOP_NAV_SERVICE"
        private const val EXTRA_DEST = "extra_dest"
        private const val EXTRA_ETA = "extra_eta"
        private const val EXTRA_DIST = "extra_dist"
        private const val EXTRA_INSTRUCTION = "extra_instruction"

        fun update(context: Context, destination: String, eta: String, distance: String, instruction: String) {
            val intent = Intent(context, BharatNavigationService::class.java).apply {
                putExtra(EXTRA_DEST, destination)
                putExtra(EXTRA_ETA, eta)
                putExtra(EXTRA_DIST, distance)
                putExtra(EXTRA_INSTRUCTION, instruction)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, BharatNavigationService::class.java)) }
        }
    }
}

class PackDownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        BharatChannels.ensureCreated(this)

        val done = intent?.getBooleanExtra(EXTRA_DONE, false) ?: false
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Offline Map Pack"
        val detail = intent?.getStringExtra(EXTRA_DETAIL) ?: "Preparing download..."
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0

        if (done) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val doneNotif = NotificationCompat.Builder(this, BharatChannels.DOWNLOAD_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(detail)
                .setAutoCancel(true)
                .build()
            runCatching { nm.notify(NOTIF_DONE_ID, doneNotif) }
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = NotificationCompat.Builder(this, BharatChannels.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading $title")
            .setContentText("$detail ($progress%)")
            .setProgress(100, progress.coerceIn(0, 100), progress <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val NOTIF_ID = 4201
        private const val NOTIF_DONE_ID = 4202
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_DETAIL = "extra_detail"
        private const val EXTRA_PROGRESS = "extra_progress"
        private const val EXTRA_DONE = "extra_done"

        fun reportProgress(context: Context, title: String, detail: String, progress: Int) {
            val intent = Intent(context, PackDownloadService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_DETAIL, detail)
                putExtra(EXTRA_PROGRESS, progress)
                putExtra(EXTRA_DONE, false)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun reportComplete(context: Context, title: String, detail: String) {
            val intent = Intent(context, PackDownloadService::class.java).apply {
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_DETAIL, detail)
                putExtra(EXTRA_DONE, true)
            }
            runCatching { context.startService(intent) }
        }

        fun cancel(context: Context) {
            runCatching { context.stopService(Intent(context, PackDownloadService::class.java)) }
        }
    }
}

object SupportUpiHelper {
    const val UPI_ID = "kirankishore907@oksbi"
    const val DISPLAY_NAME = "Support me"

    fun openAllUpiApps(context: Context, amountInr: String? = null): Boolean {
        val builder = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", UPI_ID)
            .appendQueryParameter("pn", DISPLAY_NAME)
            .appendQueryParameter("tn", "Support Bharat Roads by KK ATS")
            .appendQueryParameter("cu", "INR")
        if (!amountInr.isNullOrBlank()) {
            builder.appendQueryParameter("am", amountInr)
        }
        val upiIntent = Intent(Intent.ACTION_VIEW, builder.build())
        val chooser = Intent.createChooser(upiIntent, "Support me via UPI").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun copyUpiId(context: Context) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("UPI ID", UPI_ID))
    }
}