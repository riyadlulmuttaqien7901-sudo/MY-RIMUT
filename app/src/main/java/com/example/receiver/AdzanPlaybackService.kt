package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.util.AdzanAudioHelper
import com.example.util.AdzanToneOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AdzanPlaybackService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoStopRunnable = Runnable {
        stopAdzanPlayback()
        stopSelf()
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                stopAdzanPlayback()
                stopSelf()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopAdzanPlayback()
            stopSelf()
            return START_NOT_STICKY
        }

        val prayerName = intent?.getStringExtra(EXTRA_PRAYER_NAME).orEmpty().ifBlank { "Sholat" }
        val city = intent?.getStringExtra(EXTRA_CITY).orEmpty().ifBlank { "Lokasi Anda" }
        val soundMode = intent?.getStringExtra(EXTRA_SOUND_MODE).orEmpty().ifBlank { AdzanToneOptions.ADZAN_MAKKAH }
        val customUri = intent?.getStringExtra(EXTRA_CUSTOM_URI).orEmpty()
        val autoStopMinutes = (intent?.getIntExtra(EXTRA_AUTO_STOP_MINUTES, DEFAULT_AUTO_STOP_MINUTES)
            ?: DEFAULT_AUTO_STOP_MINUTES).coerceIn(0, 15)

        ensureChannel(this)
        val notification = buildNotification(prayerName, city, soundMode, autoStopMinutes)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notification)
            }
        } catch (_: Exception) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID, notification)
            stopSelf()
            return START_NOT_STICKY
        }

        _activePrayerName.value = prayerName
        startMediaPlayback(soundMode, customUri, autoStopMinutes)
        return START_NOT_STICKY
    }

    private fun startMediaPlayback(soundMode: String, customUri: String, autoStopMinutes: Int) {
        stopAdzanPlayback(clearActiveState = false)

        val timeoutMs = if (autoStopMinutes > 0) {
            autoStopMinutes * 60_000L + 15_000L
        } else {
            MAX_WAKE_LOCK_MS
        }
        acquireWakeLock(timeoutMs)
        requestAlarmAudioFocus()

        if (autoStopMinutes > 0) {
            mainHandler.postDelayed(autoStopRunnable, autoStopMinutes * 60_000L)
        }

        val fallback = Uri.parse("android.resource://$packageName/${R.raw.adzan_makkah}")
        val resolved = AdzanAudioHelper.resolvePlaybackUri(
            context = this,
            soundMode = soundMode,
            customUri = customUri,
            allowStream = false
        ) ?: fallback

        val ok = tryPlayUri(resolved) || (resolved != fallback && tryPlayUri(fallback))
        if (!ok) {
            stopAdzanPlayback()
            stopSelf()
        }
    }

    private fun tryPlayUri(uri: Uri): Boolean {
        return try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(applicationContext, uri)
                isLooping = false
                setOnPreparedListener { player ->
                    runCatching { player.start() }.onFailure {
                        stopAdzanPlayback()
                        stopSelf()
                    }
                }
                setOnCompletionListener {
                    stopAdzanPlayback()
                    stopSelf()
                }
                setOnErrorListener { _, _, _ ->
                    stopAdzanPlayback()
                    stopSelf()
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "myrimut:adzan_playback").apply {
                    setReferenceCounted(false)
                }
            }
            wakeLock?.acquire(timeoutMs)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
        }
    }

    private fun requestAlarmAudioFocus() {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager = am
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(audioFocusListener)
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_ALARM,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
        }
    }

    private fun abandonAlarmAudioFocus() {
        runCatching {
            val am = audioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusListener)
            }
        }
    }

    private fun stopAdzanPlayback(clearActiveState: Boolean = true) {
        mainHandler.removeCallbacks(autoStopRunnable)
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        mediaPlayer = null
        abandonAlarmAudioFocus()
        releaseWakeLock()
        if (clearActiveState) {
            _activePrayerName.value = null
        }
    }

    private fun buildNotification(
        prayerName: String,
        city: String,
        soundMode: String,
        autoStopMinutes: Int
    ) = buildAdzanNotification(this, prayerName, city, soundMode, autoStopMinutes)

    override fun onDestroy() {
        stopAdzanPlayback()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_FG_ID = "my_rimut_adzan_fg_channel"
        const val NOTIF_ID = 9401
        const val ACTION_PLAY = "id.riyadlulmuttaqien.myrimut.action.PLAY_ADZAN"
        const val ACTION_STOP = "id.riyadlulmuttaqien.myrimut.action.STOP_ADZAN"
        const val EXTRA_PRAYER_NAME = "extra_prayer_name"
        const val EXTRA_CITY = "extra_city"
        const val EXTRA_SOUND_MODE = "extra_sound_mode"
        const val EXTRA_CUSTOM_URI = "extra_custom_uri"
        const val EXTRA_AUTO_STOP_MINUTES = "extra_auto_stop_minutes"
        const val DEFAULT_AUTO_STOP_MINUTES = 3
        private const val MAX_WAKE_LOCK_MS = 6L * 60_000L

        private val _activePrayerName = MutableStateFlow<String?>(null)
        val activePrayerName: StateFlow<String?> = _activePrayerName.asStateFlow()

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_FG_ID) == null) {
                    val ch = NotificationChannel(
                        CHANNEL_FG_ID,
                        "Pemutaran Adzan MY RIMUT",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Notifikasi kontrol pemutaran suara adzan penuh saat waktu sholat tiba"
                        setSound(null, null)
                        enableVibration(false)
                        lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                    }
                    nm.createNotificationChannel(ch)
                }
            }
        }

        private fun buildAdzanNotification(
            context: Context,
            prayerName: String,
            city: String,
            soundMode: String,
            autoStopMinutes: Int
        ) = run {
            val stopIntent = Intent(context, AdzanPlaybackService::class.java).apply {
                action = ACTION_STOP
            }
            val stopPi = PendingIntent.getService(
                context,
                NOTIF_ID + 1,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val contentPi = PendingIntent.getActivity(
                context,
                NOTIF_ID,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val autoLabel = if (autoStopMinutes > 0) " • Otomatis berhenti $autoStopMinutes mnt" else ""
            NotificationCompat.Builder(context, CHANNEL_FG_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Waktunya Sholat $prayerName")
                .setContentText("${AdzanToneOptions.labelFor(soundMode)} • $city$autoLabel")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(contentPi)
                .setDeleteIntent(stopPi)
                .addAction(
                    android.R.drawable.ic_media_pause,
                    "Hentikan Adzan",
                    stopPi
                )
                .build()
        }

        fun startAdzan(
            context: Context,
            prayerName: String,
            city: String,
            soundMode: String,
            customUri: String,
            autoStopMinutes: Int = DEFAULT_AUTO_STOP_MINUTES
        ) {
            ensureChannel(context)
            val intent = Intent(context, AdzanPlaybackService::class.java).apply {
                action = ACTION_PLAY
                putExtra(EXTRA_PRAYER_NAME, prayerName)
                putExtra(EXTRA_CITY, city)
                putExtra(EXTRA_SOUND_MODE, soundMode)
                putExtra(EXTRA_CUSTOM_URI, customUri)
                putExtra(EXTRA_AUTO_STOP_MINUTES, autoStopMinutes.coerceIn(0, 15))
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Fallback high-priority notification when OS blocks background FGS start on edge OEM devices
                runCatching {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    val fallbackNotif = buildAdzanNotification(context, prayerName, city, soundMode, autoStopMinutes)
                    nm.notify(NOTIF_ID, fallbackNotif)
                }
            }
        }

        fun stopAdzan(context: Context) {
            _activePrayerName.value = null
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIF_ID)
            }
            runCatching {
                context.stopService(Intent(context, AdzanPlaybackService::class.java))
            }
        }
    }
}
