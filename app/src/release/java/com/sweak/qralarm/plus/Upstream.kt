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
import com.sweak.qralarm.core.domain.alarm.AddOrEditAlarm
import com.sweak.qralarm.core.domain.alarm.RescheduleAlarms
import java.io.File
import com.sweak.qralarm.core.domain.alarm.AVAILABLE_GENTLE_WAKE_UP_DURATIONS_IN_SECONDS
import com.sweak.qralarm.core.domain.alarm.AVAILABLE_TEMPORARY_MUTE_DURATIONS_IN_SECONDS
import com.sweak.qralarm.R
import android.media.RingtoneManager
import android.net.Uri
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first

/**
 * Adapter between Despertar Plus and QRAlarm services and repositories.
 *
 * The shared scan sequence and code retention hooks are in core/domain/alarm/ScanSequence.kt.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface UpstreamEntryPoint {
    fun ringingState(): AlarmServiceRingingState
    fun alarmsRepository(): AlarmsRepository
    fun addOrEditAlarm(): AddOrEditAlarm
    fun rescheduleAlarms(): RescheduleAlarms
    fun codesRepository(): com.sweak.qralarm.core.domain.alarm.CodesRepository
    fun dismissAlarm(): com.sweak.qralarm.core.domain.alarm.DismissAlarm
    fun stopAlarmRinging(): com.sweak.qralarm.core.domain.alarm.StopAlarmRinging
}

object Upstream {

    val alarmActivityClassName: String = AlarmActivity::class.java.name

    /** QRAlarm's database file name (Room, in device-protected storage). */
    private const val DATABASE = "QRAlarmDatabase"

    /**
     * QRAlarm's own storage (alarms and settings), as backup entry name to file: the backup copies
     * these files as they are, so it keeps working whatever upstream stores in them.
     */
    fun storageFiles(context: Context): List<Pair<String, File>> {
        val protectedContext = context.createDeviceProtectedStorageContext()
        val database = protectedContext.getDatabasePath(DATABASE).path
        val databaseFiles = listOf("", "-wal", "-shm").map { "db/$DATABASE$it" to File(database + it) }
        val dataStoreDir = File(protectedContext.filesDir, "datastore")
        val dataStores = dataStoreDir.listFiles().orEmpty().filter { it.isFile }.map { "datastore/${it.name}" to it }
        return databaseFiles + dataStores
    }

    /** Where a backup entry of [storageFiles] goes back to, or null if it is not one of them. */
    fun storageFile(context: Context, entry: String): File? {
        val protectedContext = context.createDeviceProtectedStorageContext()
        val name = entry.substringAfter('/')
        if (name.isBlank() || name.contains('/') || name.contains("..")) return null
        return when {
            entry.startsWith("db/") && name.startsWith(DATABASE) -> File(protectedContext.getDatabasePath(DATABASE).parentFile, name)
            entry.startsWith("datastore/") -> File(File(protectedContext.filesDir, "datastore").apply { mkdirs() }, name)
            else -> null
        }
    }

    /** Sets every alarm again in Android, as QRAlarm does after a reboot (e.g. after restoring a backup). */
    suspend fun rescheduleAlarms(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        // Without the exact-alarm permission QRAlarm would switch every alarm off instead.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) return
        entryPoint(context).rescheduleAlarms().invoke()
    }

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

    // --- Spare code and silences while ringing -------------------------------------------------

    /** How long one emergency mute of QRAlarm lasts; it can be sent again to make it longer. */
    const val EMERGENCY_MUTE_SECONDS: Int = com.sweak.qralarm.core.domain.alarm.EMERGENCY_TASK_ALARM_MUTE_DURATION_IN_SECONDS

    /** Silences the ringing alarm (sound and its vibration) for [EMERGENCY_MUTE_SECONDS], as many times as asked. */
    fun emergencyMute(context: Context) {
        context.sendBroadcast(
            Intent(com.sweak.qralarm.alarm.ACTION_EMERGENCY_TASK_ALARM_MUTE).setPackage(context.packageName)
        )
    }

    /** Dismisses the ringing alarm as if its code had been scanned (the spare code was). */
    suspend fun dismissRinging(context: Context, alarmId: Long) {
        val entry = entryPoint(context)
        entry.dismissAlarm().invoke(alarmId, com.sweak.qralarm.core.domain.alarm.DismissAlarm.Reason.CodeScanned)
        entry.stopAlarmRinging().invoke(alarmId)
    }

    @Volatile
    private var alarmScreen: java.lang.ref.WeakReference<android.app.Activity>? = null
    @Volatile
    private var watching = false

    /** Keeps track of QRAlarm's alarm screen, so it can be closed after [dismissRinging]. */
    fun watchAlarmScreen(app: android.app.Application) {
        if (watching) return
        watching = true
        app.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {
                if (activity is AlarmActivity) alarmScreen = java.lang.ref.WeakReference(activity)
            }
            override fun onActivityStarted(activity: android.app.Activity) {
                if (activity is AlarmActivity) alarmScreen = java.lang.ref.WeakReference(activity)
            }
            override fun onActivityResumed(activity: android.app.Activity) = Unit
            override fun onActivityPaused(activity: android.app.Activity) = Unit
            override fun onActivityStopped(activity: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: android.app.Activity) {
                if (alarmScreen?.get() === activity) alarmScreen = null
            }
        })
    }

    fun closeAlarmScreen() {
        alarmScreen?.get()?.let { if (!it.isFinishing) it.finish() }
        alarmScreen = null
    }

    /** Codes saved in QRAlarm (the ones its alarms use or used): name (if any) and value. */
    suspend fun savedCodes(context: Context): List<Pair<String?, String>> = runCatching {
        entryPoint(context).codesRepository().getCodesFlow().first().map { it.name to it.value }
    }.getOrDefault(emptyList())

    /** Return only after Room has saved it. Keep names already chosen. */
    suspend fun rememberCode(context: Context, value: String, name: String) {
        val repo = entryPoint(context).codesRepository()
        val id = repo.findOrCreateCode(value)
        if (name.isNotBlank() && repo.getCode(id)?.name.isNullOrBlank()) {
            repo.updateCodeName(id, name)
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
        // Safety net: never more than 3 re-rings in half an hour, whatever asked for them.
        val prefs = com.sweak.qralarm.plus.PlusPrefs(context)
        val now = System.currentTimeMillis()
        val recent = prefs.reRings.filter { now - it in 0 until 30 * 60_000L }
        if (recent.size >= 3) return
        prefs.reRings = recent + now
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

    // --- Alarm sound (Despertar's sound screen edits these fields of QRAlarm's alarms) --------

    /** The sounds QRAlarm ships (the user's own file is [Alarm.Ringtone.CUSTOM_SOUND]). */
    val builtInRingtones: List<Alarm.Ringtone>
        get() = Alarm.Ringtone.entries.filter { it != Alarm.Ringtone.CUSTOM_SOUND }

    val customRingtone: Alarm.Ringtone get() = Alarm.Ringtone.CUSTOM_SOUND

    /** The gradual volume rise QRAlarm offers, in seconds. */
    val gentleWakeUpSeconds: List<Int> get() = AVAILABLE_GENTLE_WAKE_UP_DURATIONS_IN_SECONDS.sorted()

    /** How long QRAlarm mutes the alarm after "Stop" so the code can be scanned, in seconds. */
    val temporaryMuteSeconds: List<Int> get() = AVAILABLE_TEMPORARY_MUTE_DURATIONS_IN_SECONDS.sorted()

    /**
     * Stops the ringing alarm's sound (and QRAlarm's own vibration) for [seconds], then it rings
     * again. QRAlarm grants this once per ringing; later requests are ignored.
     */
    fun muteRingingFor(context: Context, seconds: Int) {
        context.sendBroadcast(
            Intent(com.sweak.qralarm.alarm.ACTION_TEMPORARY_ALARM_MUTE)
                .setPackage(context.packageName)
                .putExtra(com.sweak.qralarm.alarm.EXTRA_TEMPORARY_MUTE_DURATION_SECONDS, seconds)
        )
    }

    /** What to play to preview [ringtone]: QRAlarm's own sound file, the phone's alarm or the user's file. */
    fun ringtoneUri(context: Context, ringtone: Alarm.Ringtone, customUri: String?): Uri? {
        fun raw(id: Int) = Uri.parse("android.resource://${context.packageName}/$id")
        return when (ringtone) {
            Alarm.Ringtone.GENTLE_GUITAR -> raw(R.raw.gentle_guitar)
            Alarm.Ringtone.KALIMBA -> raw(R.raw.kalimba)
            Alarm.Ringtone.CLASSIC_ALARM -> raw(R.raw.classic_alarm)
            Alarm.Ringtone.ALARM_CLOCK -> raw(R.raw.alarm_clock)
            Alarm.Ringtone.ROOSTER -> raw(R.raw.rooster)
            Alarm.Ringtone.AIR_HORN -> raw(R.raw.air_horn)
            Alarm.Ringtone.SYSTEM_DEFAULT ->
                RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            Alarm.Ringtone.CUSTOM_SOUND -> customUri?.let(Uri::parse)
            else -> null
        }
    }

    /** The alarm's volume when it rings: a percentage, or null for the phone's alarm volume. */
    fun volumePercent(alarm: Alarm): Int? = (alarm.alarmVolumeMode as? Alarm.AlarmVolumeMode.Custom)?.volumePercentage

    fun volumeMode(percent: Int?): Alarm.AlarmVolumeMode =
        if (percent == null) Alarm.AlarmVolumeMode.System else Alarm.AlarmVolumeMode.Custom(volumePercentage = percent)

    /** Whether it takes a code to turn this alarm off; [codeOf] is which one (null: any). */
    fun usesCode(alarm: Alarm): Boolean = alarm.isUsingCode

    fun codeOf(alarm: Alarm): String? = alarm.assignedCode?.value

    /** Save the primary code and every following value in the same Room upsert. */
    suspend fun setAlarmCodes(context: Context, alarmId: Long, values: List<String>): Boolean {
        val repo = entryPoint(context).codesRepository()
        val codes = values.map { value ->
            repo.getCode(repo.findOrCreateCode(value)) ?: return false
        }
        return editAlarmSound(context, alarmId) {
            it.copy(isUsingCode = true, assignedCode = codes.first(), additionalCodes = codes.drop(1))
        }
    }

    fun codeNames(context: Context) = entryPoint(context).codesRepository().getCodesFlow()

    suspend fun renameCode(context: Context, value: String, name: String) {
        require(name.isNotBlank())
        val repo = entryPoint(context).codesRepository()
        val id = repo.findOrCreateCode(value)
        repo.updateCodeName(id, name.trim())
        check(repo.getCode(id)?.name == name.trim())
    }

    /**
     * Changes an alarm's sound: [change] gets the alarm as it is now (read again just before, so a
     * snooze saved meanwhile is kept). [newSoundFile] is a file the user picked, copied by QRAlarm.
     */
    suspend fun editAlarmSound(
        context: Context,
        alarmId: Long,
        newSoundFile: String? = null,
        change: (Alarm) -> Alarm
    ): Boolean {
        val current = alarm(context, alarmId) ?: return false
        val result = entryPoint(context).addOrEditAlarm().invoke(change(current), newSoundFile)
        return result is AddOrEditAlarm.Result.Success
    }
}
