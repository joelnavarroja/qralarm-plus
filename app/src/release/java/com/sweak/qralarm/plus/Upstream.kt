package com.sweak.qralarm.plus

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import com.sweak.qralarm.alarm.ALARM_NOTIFICATION_CHANNEL_ID
import com.sweak.qralarm.alarm.activity.AlarmActivity
import com.sweak.qralarm.alarm.service.AlarmService
import com.sweak.qralarm.alarm.service.AlarmServiceRingingState
import com.sweak.qralarm.app.activity.MainActivity
import com.sweak.qralarm.core.domain.alarm.Alarm
import com.sweak.qralarm.core.domain.alarm.AlarmsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/**
 * The only place where Despertar Plus touches upstream QRAlarm code.
 *
 * Upstream files are never edited: if an upstream update renames something used here, the build
 * fails in this file and nowhere else, and the daily build opens an issue to fix it.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface UpstreamEntryPoint {
    fun ringingState(): AlarmServiceRingingState
    fun alarmsRepository(): AlarmsRepository
}

object Upstream {

    val alarmActivityClassName: String = AlarmActivity::class.java.name

    private const val RESUME_REQUEST_CODE_BASE = 500_000

    private fun entryPoint(context: Context): UpstreamEntryPoint =
        EntryPointAccessors.fromApplication(context.applicationContext, UpstreamEntryPoint::class.java)

    fun ringingNotification(context: Context): StatusBarNotification? = try {
        context.getSystemService(NotificationManager::class.java)
            .activeNotifications
            .firstOrNull { it.notification.channelId == ALARM_NOTIFICATION_CHANNEL_ID }
    } catch (_: Throwable) {
        null
    }

    fun isAlarmRinging(context: Context): Boolean {
        val inProcessState = try {
            entryPoint(context).ringingState().isAnyAlarmRinging
        } catch (_: Throwable) {
            false
        }
        return inProcessState
    }

    /** The id of the ringing alarm: upstream posts its notification with id = alarmId. */
    fun ringingAlarmId(context: Context): Long? = ringingNotification(context)?.id?.toLong()

    /** Shows the upstream alarm screen again, with the same extras its notification uses. */
    fun bringAlarmToFront(context: Context) {
        val alarmId = ringingAlarmId(context) ?: return
        val intent = Intent(context, AlarmActivity::class.java).apply {
            putExtra(AlarmActivity.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmActivity.EXTRA_LAUNCHED_FROM_MAIN_ACTIVITY, false)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            /* no-op */
        }
    }

    suspend fun allAlarms(context: Context): List<Alarm> =
        entryPoint(context).alarmsRepository().getAllAlarms().first()

    suspend fun alarm(context: Context, alarmId: Long): Alarm? =
        entryPoint(context).alarmsRepository().getAlarm(alarmId = alarmId)

    /** An alarm that was ringing when the phone was switched off is still marked as running. */
    suspend fun interruptedAlarm(context: Context): Alarm? =
        allAlarms(context).firstOrNull { it.isAlarmRunning }

    /** The next time any alarm (or snoozed alarm) will ring, or null. */
    suspend fun nextAlarmTimeMillis(context: Context): Long? {
        val now = System.currentTimeMillis()
        return allAlarms(context).mapNotNull { alarm ->
            when {
                alarm.snoozeConfig.isAlarmSnoozed -> alarm.snoozeConfig.nextSnoozedAlarmTimeInMillis
                alarm.isAlarmEnabled -> alarm.nextAlarmTimeInMillis
                else -> null
            }
        }.filter { it > now - 60_000 }.minOrNull()
    }

    fun isAlarmSnoozed(alarm: Alarm?): Boolean = alarm?.snoozeConfig?.isAlarmSnoozed == true

    /**
     * Makes an interrupted alarm ring again in a few seconds. It goes through AlarmManager because
     * Android does not let a boot receiver start a media playback service directly. Delivered as a
     * snooze-type alarm with no snooze time, which upstream rings immediately.
     */
    fun scheduleImmediateRing(context: Context, alarmId: Long) {
        val alarmIntent = Intent(context, AlarmService::class.java).apply {
            putExtra(AlarmService.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmService.EXTRA_IS_SNOOZE_ALARM, true)
        }
        val requestCode = RESUME_REQUEST_CODE_BASE + alarmId.toInt()
        val alarmPendingIntent = PendingIntent.getForegroundService(
            context,
            requestCode,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val showIntent = PendingIntent.getActivity(
            context,
            requestCode,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        context.getSystemService(AlarmManager::class.java).setAlarmClock(
            AlarmManager.AlarmClockInfo(System.currentTimeMillis() + 3_000, showIntent),
            alarmPendingIntent
        )
    }
}
