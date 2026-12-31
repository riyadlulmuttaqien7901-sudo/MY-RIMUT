package com.example.receiver

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.PrayerPrefsManager
import com.example.util.PrayerTimeCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.TimeZone

/**
 * Reschedules regional Adzan alarms automatically after reboot, app update,
 * clock/timezone changes, or when the user grants Exact Alarm permission.
 */
class AdzanBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in ALLOWED_ACTIONS) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = PrayerPrefsManager(appContext)
                val activeUserId = prefs.readActiveUserId().let { if (it > 0) it else 0 }
                var settings = prefs.observePrayerSettings(activeUserId).first()

                if (action == Intent.ACTION_TIMEZONE_CHANGED && settings.locationMode == "AUTO") {
                    val resolvedTz = PrayerTimeCalculator.resolveTimezoneId(
                        lat = settings.latitude,
                        lng = settings.longitude,
                        fallbackTzId = TimeZone.getDefault().id
                    )
                    if (resolvedTz != settings.timezoneId) {
                        settings = settings.copy(
                            timezoneId = resolvedTz,
                            syncedPrayerDateIso = "",
                            syncedImsak = "",
                            syncedSubuh = "",
                            syncedTerbit = "",
                            syncedDzuhur = "",
                            syncedAshar = "",
                            syncedMaghrib = "",
                            syncedIsya = "",
                            prayerSource = "Kalkulasi Astronomis"
                        )
                        prefs.savePrayerSettings(activeUserId, settings)
                    }
                }

                AdzanAlarmReceiver.scheduleForUser(appContext, settings)
            } catch (_: Exception) {
                // Keep receiver crash-free on early direct-boot states
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val ALLOWED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
    }
}
