package com.kafinet.asannet

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * سرویس زنگ: صدای آلارم (حلقه‌ای) + ویبره + نوتیفیکیشن تمام‌صفحه با دکمه‌های «توقف» و «چرت».
 * بعد از ۲ دقیقه خودش خاموش می‌شود.
 */
class AlarmService : Service() {

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { stopRinging() }

    private var title = ""
    private var text = ""
    private var time = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopRinging()
            ACTION_SNOOZE -> {
                AlarmScheduler.scheduleSnooze(this, title, text, SNOOZE_MINUTES)
                stopRinging()
            }
            else -> startRinging(intent)
        }
        return START_NOT_STICKY
    }

    private fun startRinging(intent: Intent?) {
        title = intent?.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "آلارم"
        text = intent?.getStringExtra(AlarmScheduler.EXTRA_TEXT) ?: ""
        time = intent?.getStringExtra(AlarmScheduler.EXTRA_TIME) ?: ""
        ringing = true

        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notification)
        }

        playSound()
        vibrate()
        launchRingScreen()
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, AUTO_STOP_MS)
    }

    /**
     * صفحه‌ی مشکی زنگ را مستقیم روی هر چیزی که باز است می‌آورد.
     * (با اجازه‌ی «نمایش روی سایر برنامه‌ها» کار می‌کند؛ روی قفل صفحه هم نوتیفیکیشن تمام‌صفحه هست.)
     */
    private fun launchRingScreen() {
        try {
            val ring = Intent(this, AlarmRingActivity::class.java).apply {
                putExtra(AlarmScheduler.EXTRA_TITLE, title)
                putExtra(AlarmScheduler.EXTRA_TEXT, text)
                putExtra(AlarmScheduler.EXTRA_TIME, time)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(ring)
        } catch (e: Exception) {
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "زنگ آلارم", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "آلارم‌ها و یادآوری‌ها"
            setSound(null, null)          // صدا را خود سرویس پخش می‌کند
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun buildNotification(): android.app.Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val ring = Intent(this, AlarmRingActivity::class.java).apply {
            putExtra(AlarmScheduler.EXTRA_TITLE, title)
            putExtra(AlarmScheduler.EXTRA_TEXT, text)
            putExtra(AlarmScheduler.EXTRA_TIME, time)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val fullPi = PendingIntent.getActivity(this, 1, ring, flags)
        val stopPi = PendingIntent.getService(
            this, 2, Intent(this, AlarmService::class.java).setAction(ACTION_STOP), flags
        )
        val snoozePi = PendingIntent.getService(
            this, 3, Intent(this, AlarmService::class.java).setAction(ACTION_SNOOZE), flags
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (time.isEmpty()) title else "$title  $time")
            .setContentText(text.ifEmpty { title })
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.ifEmpty { title }))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(fullPi, true)
            .setContentIntent(fullPi)
            .addAction(0, "توقف", stopPi)
            .addAction(0, "$SNOOZE_MINUTES دقیقه بعد", snoozePi)
            .build()
    }

    private fun playSound() {
        stopSound()
        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setDataSource(this, uri)
            mp.isLooping = true
            mp.setWakeMode(this, android.os.PowerManager.PARTIAL_WAKE_LOCK)
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: Exception) {
            player = null
        }
    }

    private fun stopSound() {
        try {
            player?.stop()
        } catch (e: Exception) {
        }
        player?.release()
        player = null
    }

    @Suppress("DEPRECATION")
    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    private fun vibrate() {
        try {
            vibrator()?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
        } catch (e: Exception) {
        }
    }

    private fun stopRinging() {
        ringing = false
        handler.removeCallbacks(autoStop)
        stopSound()
        try {
            vibrator()?.cancel()
        } catch (e: Exception) {
        }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(FALLBACK_NOTIF_ID)
        // اگر صفحه‌ی زنگ باز است، بسته شود
        sendBroadcast(Intent(ACTION_RING_STOPPED).setPackage(packageName))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        ringing = false
        handler.removeCallbacks(autoStop)
        stopSound()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.kafinet.asannet.RING_START"
        const val ACTION_STOP = "com.kafinet.asannet.RING_STOP"
        const val ACTION_SNOOZE = "com.kafinet.asannet.RING_SNOOZE"
        const val ACTION_RING_STOPPED = "com.kafinet.asannet.RING_STOPPED"

        const val SNOOZE_MINUTES = 10
        private const val AUTO_STOP_MS = 2 * 60 * 1000L
        private const val CHANNEL_ID = "kafinet_alarm_ring"
        private const val NOTIF_ID = 7001

        @Volatile var ringing = false

        private const val FALLBACK_CHANNEL_ID = "kafinet_alarm_fallback"
        private const val FALLBACK_NOTIF_ID = 7002

        fun start(context: Context, title: String, text: String, time: String) {
            val i = Intent(context, AlarmService::class.java).setAction(ACTION_START)
                .putExtra(AlarmScheduler.EXTRA_TITLE, title)
                .putExtra(AlarmScheduler.EXTRA_TEXT, text)
                .putExtra(AlarmScheduler.EXTRA_TIME, time)
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (e: Exception) {
                // سیستم اجازه‌ی شروع سرویس را نداد (مثلاً آلارم تقریبی): حداقل نوتیفیکیشن با صدا نشان بده
                postFallbackNotification(context, title, text, time)
            }
        }

        private fun postFallbackNotification(context: Context, title: String, text: String, time: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                androidx.core.app.ActivityCompat.checkSelfPermission(
                    context, android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    FALLBACK_CHANNEL_ID, "زنگ آلارم (جایگزین)", NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                    )
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
            val ring = Intent(context, AlarmRingActivity::class.java).apply {
                putExtra(AlarmScheduler.EXTRA_TITLE, title)
                putExtra(AlarmScheduler.EXTRA_TEXT, text)
                putExtra(AlarmScheduler.EXTRA_TIME, time)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pi = PendingIntent.getActivity(
                context, 1, ring, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(context, FALLBACK_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(if (time.isEmpty()) title else "$title  $time")
                .setContentText(text.ifEmpty { title })
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .build()
            manager.notify(FALLBACK_NOTIF_ID, n)
        }
    }
}
