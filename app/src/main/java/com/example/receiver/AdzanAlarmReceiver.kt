package com.example.receiver

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.PersonalPrayerSettings
import com.example.data.local.PrayerPrefsManager
import com.example.util.AdzanToneOptions
import com.example.util.Formatters
import com.example.util.PrayerTimeCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class AdzanAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != null && action != ACTION_ADZAN_ALARM) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = runCatching {
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "myrimut:adzan_alarm").apply {
                setReferenceCounted(false)
                acquire(15_000L)
            }
        }.getOrNull()

        val prayerName = intent.getStringExtra(EXTRA_PRAYER_NAME) ?: "Sholat"
        val city = intent.getStringExtra(EXTRA_CITY) ?: "Lokasi Anda"
        val soundMode = AdzanToneOptions.normalize(
            intent.getStringExtra(EXTRA_SOUND_MODE) ?: AdzanToneOptions.ADZAN_MAKKAH
        )
        val customAdzanUri = intent.getStringExtra(EXTRA_CUSTOM_ADZAN_URI).orEmpty()
        val isPreReminder = intent.getBooleanExtra(EXTRA_PRE_REMINDER, false)
        val reminderMins = intent.getIntExtra(EXTRA_REMINDER_MINUTES, 10)
        val autoStopMinutes = intent.getIntExtra(
            EXTRA_AUTO_STOP_MINUTES,
            AdzanPlaybackService.DEFAULT_AUTO_STOP_MINUTES
        ).coerceIn(0, 15)

        try {
            ensureChannel(appContext)
            val tapIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentPi = PendingIntent.getActivity(
                appContext,
                prayerName.hashCode() + if (isPreReminder) 17 else 0,
                tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (isPreReminder) {
                // Pre-adzan reminder: vibration-only notification (no adzan sound)
                val preNotif = NotificationCompat.Builder(appContext, CHANNEL_PRE_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("$reminderMins menit menuju waktu $prayerName")
                    .setContentText("Bersiap untuk sholat • Wilayah $city")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setVibrate(longArrayOf(0L, 350L, 200L, 350L))
                    .setSound(null)
                    .setAutoCancel(true)
                    .setContentIntent(contentPi)
                    .build()
                nm.notify((prayerName + "_pre").hashCode(), preNotif)
            } else {
                when (soundMode) {
                    AdzanToneOptions.SENYAP -> {
                        val silentNotif = NotificationCompat.Builder(appContext, CHANNEL_PRE_ID)
                            .setSmallIcon(R.mipmap.ic_launcher)
                            .setContentTitle("Waktunya Sholat $prayerName")
                            .setContentText("Mode senyap (getar) • Wilayah $city")
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setCategory(NotificationCompat.CATEGORY_ALARM)
                            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                            .setVibrate(longArrayOf(0L, 400L, 200L, 400L))
                            .setSound(null)
                            .setAutoCancel(true)
                            .setContentIntent(contentPi)
                            .build()
                        nm.notify(prayerName.hashCode(), silentNotif)
                    }
                    AdzanToneOptions.PENGINGAT_SINGKAT -> {
                        val shortTone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                        val shortNotif = NotificationCompat.Builder(appContext, CHANNEL_SHORT_ID)
                            .setSmallIcon(R.mipmap.ic_launcher)
                            .setContentTitle("Waktunya Sholat $prayerName")
                            .setContentText("Jadwal wilayah $city • MY RIMUT Riyadlul Muttaqien")
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setCategory(NotificationCompat.CATEGORY_ALARM)
                            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                            .setSound(shortTone)
                            .setAutoCancel(true)
                            .setContentIntent(contentPi)
                            .build()
                        nm.notify(prayerName.hashCode(), shortNotif)
                    }
                    else -> {
                        // Exact prayer time: play full bundled/selected adzan via Foreground Service
                        AdzanPlaybackService.startAdzan(
                            context = appContext,
                            prayerName = prayerName,
                            city = city,
                            soundMode = soundMode,
                            customUri = customAdzanUri,
                            autoStopMinutes = autoStopMinutes
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Ensure rescheduling below still runs even if notification/playback throws
        }

        // Recalculate tomorrow's real regional prayer times from DataStore (never drift by blind +24h)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = PrayerPrefsManager(appContext)
                val activeUserId = prefs.readActiveUserId().let { if (it > 0) it else 0 }
                val latestSettings = prefs.observePrayerSettings(activeUserId).first()
                scheduleForUser(appContext, latestSettings)
            } catch (_: Exception) {
                // Keep receiver crash-free
            } finally {
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_ADZAN_ALARM = "id.riyadlulmuttaqien.myrimut.action.ADZAN_ALARM"
        const val CHANNEL_ID = "my_rimut_adzan_channel"
        const val CHANNEL_PRE_ID = "my_rimut_adzan_pre_channel"
        const val CHANNEL_EXACT_ID = "my_rimut_adzan_exact_channel"
        const val CHANNEL_SHORT_ID = "my_rimut_adzan_short_channel"
        const val EXTRA_PRAYER_NAME = "prayer_name"
        const val EXTRA_CITY = "city"
        const val EXTRA_SOUND_MODE = "sound_mode"
        const val EXTRA_CUSTOM_ADZAN_URI = "custom_adzan_uri"
        const val EXTRA_PRE_REMINDER = "pre_reminder"
        const val EXTRA_REMINDER_MINUTES = "reminder_minutes"
        const val EXTRA_AUTO_STOP_MINUTES = "auto_stop_minutes"
        const val EXTRA_REQ_CODE = "req_code"
        const val EXTRA_TRIGGER_MILLIS = "trigger_millis"

        fun canScheduleExactAlarms(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            return am.canScheduleExactAlarms()
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_PRE_ID) == null) {
                    val preCh = NotificationChannel(
                        CHANNEL_PRE_ID,
                        "Pengingat Sebelum Adzan (Getar)",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Notifikasi getar sebelum masuk waktu sholat"
                        setSound(null, null)
                        enableVibration(true)
                        vibrationPattern = longArrayOf(0L, 350L, 200L, 350L)
                        lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                    }
                    nm.createNotificationChannel(preCh)
                }
                if (nm.getNotificationChannel(CHANNEL_EXACT_ID) == null) {
                    val exactCh = NotificationChannel(
                        CHANNEL_EXACT_ID,
                        "Notifikasi Waktu Adzan",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Notifikasi tepat waktu adzan (suara adzan diputar penuh oleh layanan adzan)"
                        setSound(null, null)
                        enableVibration(true)
                        lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                    }
                    nm.createNotificationChannel(exactCh)
                }
                if (nm.getNotificationChannel(CHANNEL_SHORT_ID) == null) {
                    val shortSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    val audioAttrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    val shortCh = NotificationChannel(
                        CHANNEL_SHORT_ID,
                        "Pengingat Singkat Waktu Adzan",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Nada pendek saat masuk waktu sholat jika mode Pengingat Singkat dipilih"
                        setSound(shortSound, audioAttrs)
                        enableVibration(true)
                        lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                    }
                    nm.createNotificationChannel(shortCh)
                }
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        "Pengingat Adzan & Sholat MY RIMUT",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = "Notifikasi personal waktu sholat berdasarkan lokasi masing-masing pengguna"
                        enableVibration(true)
                        lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                    }
                    nm.createNotificationChannel(ch)
                }
            }
            AdzanPlaybackService.ensureChannel(context)
        }

        fun scheduleForUser(context: Context, settings: PersonalPrayerSettings) {
            ensureChannel(context)
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val resolvedTzId = PrayerTimeCalculator.resolveTimezoneId(
                settings.latitude,
                settings.longitude,
                settings.timezoneId
            )
            val tz = TimeZone.getTimeZone(resolvedTzId)
            val now = Formatters.nowCalendar(tz)
            val tomorrow = Calendar.getInstance(tz).apply {
                timeInMillis = now.timeInMillis
                add(Calendar.DAY_OF_MONTH, 1)
            }
            val effectiveSettings = if (resolvedTzId != settings.timezoneId) {
                settings.copy(timezoneId = resolvedTzId)
            } else {
                settings
            }
            val todaySchedule = PrayerTimeCalculator.calculate(effectiveSettings, now)
            val tomorrowSchedule = PrayerTimeCalculator.calculate(effectiveSettings, tomorrow)

            val enabledMap = mapOf(
                "Subuh" to effectiveSettings.alarmSubuh,
                "Dzuhur" to effectiveSettings.alarmDzuhur,
                "Ashar" to effectiveSettings.alarmAshar,
                "Maghrib" to effectiveSettings.alarmMaghrib,
                "Isya" to effectiveSettings.alarmIsya
            )
            val tomorrowMap = tomorrowSchedule.timesMinutes.toMap()
            val minFutureMillis = now.timeInMillis + 1_500L

            todaySchedule.timesMinutes.forEachIndexed { idx, (name, todayMins) ->
                val isEnabled = enabledMap[name] == true
                val exactReq = 2000 + idx
                val preReq = 2100 + idx

                if (!isEnabled) {
                    cancelAlarm(context, alarmManager, exactReq)
                    cancelAlarm(context, alarmManager, preReq)
                    return@forEachIndexed
                }

                val tomorrowMins = tomorrowMap[name] ?: todayMins
                val todayExactMillis = calendarMillisFor(tz, now, todayMins)
                val tomorrowExactMillis = calendarMillisFor(tz, tomorrow, tomorrowMins)
                val exactTriggerMillis = if (todayExactMillis > minFutureMillis) todayExactMillis else tomorrowExactMillis

                scheduleSingle(
                    context = context,
                    alarmManager = alarmManager,
                    reqCode = exactReq,
                    triggerAtMillis = exactTriggerMillis,
                    prayerName = name,
                    settings = effectiveSettings,
                    isPre = false
                )

                if (effectiveSettings.reminderMinutes > 0) {
                    val offsetMs = effectiveSettings.reminderMinutes * 60_000L
                    val todayPreMillis = todayExactMillis - offsetMs
                    val tomorrowPreMillis = tomorrowExactMillis - offsetMs
                    val preTriggerMillis = if (todayPreMillis > minFutureMillis) todayPreMillis else tomorrowPreMillis
                    scheduleSingle(
                        context = context,
                        alarmManager = alarmManager,
                        reqCode = preReq,
                        triggerAtMillis = preTriggerMillis,
                        prayerName = name,
                        settings = effectiveSettings,
                        isPre = true
                    )
                } else {
                    cancelAlarm(context, alarmManager, preReq)
                }
            }
        }

        fun nextScheduledSummary(settings: PersonalPrayerSettings): String? {
            val enabledMap = mapOf(
                "Subuh" to settings.alarmSubuh,
                "Dzuhur" to settings.alarmDzuhur,
                "Ashar" to settings.alarmAshar,
                "Maghrib" to settings.alarmMaghrib,
                "Isya" to settings.alarmIsya
            )
            if (enabledMap.values.none { it }) return null

            val resolvedTzId = PrayerTimeCalculator.resolveTimezoneId(
                settings.latitude,
                settings.longitude,
                settings.timezoneId
            )
            val tz = TimeZone.getTimeZone(resolvedTzId)
            val now = Formatters.nowCalendar(tz)
            val tomorrow = Calendar.getInstance(tz).apply {
                timeInMillis = now.timeInMillis
                add(Calendar.DAY_OF_MONTH, 1)
            }
            val effectiveSettings = if (resolvedTzId != settings.timezoneId) {
                settings.copy(timezoneId = resolvedTzId)
            } else {
                settings
            }
            val today = PrayerTimeCalculator.calculate(effectiveSettings, now)
            val tom = PrayerTimeCalculator.calculate(effectiveSettings, tomorrow)
            val tomorrowMap = tom.timesMinutes.toMap()

            val next = today.timesMinutes
                .filter { enabledMap[it.first] == true }
                .map { (name, todayMins) ->
                    val todayMillis = calendarMillisFor(tz, now, todayMins)
                    if (todayMillis > now.timeInMillis + 1_500L) {
                        Triple(name, todayMillis, "Hari ini")
                    } else {
                        val tomMins = tomorrowMap[name] ?: todayMins
                        Triple(name, calendarMillisFor(tz, tomorrow, tomMins), "Besok")
                    }
                }
                .minByOrNull { it.second } ?: return null

            val cal = Calendar.getInstance(tz).apply { timeInMillis = next.second }
            val hhmm = String.format(
                Locale.US,
                "%02d:%02d",
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE)
            )
            return "${next.first} • $hhmm (${next.third}, ${settings.city} • $resolvedTzId)"
        }

        private fun calendarMillisFor(tz: TimeZone, baseDay: Calendar, totalMins: Int): Long {
            val normalized = ((totalMins % 1440) + 1440) % 1440
            return Calendar.getInstance(tz).apply {
                timeInMillis = baseDay.timeInMillis
                set(Calendar.HOUR_OF_DAY, normalized / 60)
                set(Calendar.MINUTE, normalized % 60)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }

        private fun scheduleSingle(
            context: Context,
            alarmManager: AlarmManager,
            reqCode: Int,
            triggerAtMillis: Long,
            prayerName: String,
            settings: PersonalPrayerSettings,
            isPre: Boolean
        ) {
            scheduleRaw(
                context = context,
                alarmManager = alarmManager,
                reqCode = reqCode,
                triggerAtMillis = triggerAtMillis,
                prayerName = prayerName,
                city = settings.city,
                soundMode = settings.soundMode,
                customAdzanUri = settings.customAdzanUri,
                isPre = isPre,
                reminderMins = settings.reminderMinutes,
                autoStopMinutes = settings.autoStopMinutes
            )
        }

        private fun scheduleRaw(
            context: Context,
            alarmManager: AlarmManager,
            reqCode: Int,
            triggerAtMillis: Long,
            prayerName: String,
            city: String,
            soundMode: String,
            customAdzanUri: String,
            isPre: Boolean,
            reminderMins: Int,
            autoStopMinutes: Int
        ) {
            val intent = Intent(context, AdzanAlarmReceiver::class.java).apply {
                action = ACTION_ADZAN_ALARM
                putExtra(EXTRA_PRAYER_NAME, prayerName)
                putExtra(EXTRA_CITY, city)
                putExtra(EXTRA_SOUND_MODE, soundMode)
                putExtra(EXTRA_CUSTOM_ADZAN_URI, customAdzanUri)
                putExtra(EXTRA_PRE_REMINDER, isPre)
                putExtra(EXTRA_REMINDER_MINUTES, reminderMins)
                putExtra(EXTRA_AUTO_STOP_MINUTES, autoStopMinutes.coerceIn(0, 15))
                putExtra(EXTRA_REQ_CODE, reqCode)
                putExtra(EXTRA_TRIGGER_MILLIS, triggerAtMillis)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                if (canScheduleExactAlarms(context)) {
                    if (!isPre) {
                        val showIntent = Intent(context, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        val showPi = PendingIntent.getActivity(
                            context,
                            3000 + reqCode,
                            showIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        alarmManager.setAlarmClock(
                            AlarmManager.AlarmClockInfo(triggerAtMillis, showPi),
                            pi
                        )
                    } else {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                    }
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
                }
            } catch (_: SecurityException) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }

        private fun cancelAlarm(context: Context, alarmManager: AlarmManager, reqCode: Int) {
            val intent = Intent(context, AdzanAlarmReceiver::class.java).apply {
                action = ACTION_ADZAN_ALARM
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
    }
}
