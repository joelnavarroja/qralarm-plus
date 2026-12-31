package com.sweak.qralarm.plus.guard

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.ApplicationExitInfo
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.alert.AlarmLike
import com.sweak.qralarm.plus.alert.ReminderActivity
import com.sweak.qralarm.plus.sleep.Bedtime
import com.sweak.qralarm.plus.stats.MorningDiary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Notices that the protection is gone, without needing the protection: writes down when it was lost
 * and what Android says about it, and, before bed, warns that the coming alarm has no protection.
 * It has its own system alarm, because the other night reminders are set by the protection itself.
 */
object GuardWatch {

    const val ACTION_CHECK = "com.sweak.qralarm.plus.GUARD_CHECK"
    const val STARTED = "Protección en marcha"

    private const val CHANNEL_ID = "despertar_guard_night"
    private const val NOTIFICATION_ID = 7_310
    private const val REQUEST_CODE = 7_310
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    /** Android may take a while to connect the service after a start or an update. */
    private const val CONNECT_GRACE = MINUTE

    /** What the system alarm is set for. In memory: a new process (update, force stop) sets it again. */
    @Volatile
    private var scheduledAt = 0L

    // --- When it was lost, and why ---------------------------------------------------------------

    /** The protection has been on at some point: only then is its absence news. */
    private fun everOn(prefs: PlusPrefs) = lastSeen(prefs) > 0

    /** When the protection was last known to be on (before this was kept: when it last started), or 0. */
    private fun lastSeen(prefs: PlusPrefs): Long = prefs.guardSeenAt.takeIf { it > 0 }
        ?: MorningDiary.events(prefs).lastOrNull { it.text.startsWith(STARTED) }?.at ?: 0L

    fun onConnected(context: Context, prefs: PlusPrefs) {
        prefs.guardSeenAt = System.currentTimeMillis()
        prefs.guardLossLogged = false
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    /** Switched off while the app was running: by hand, or by Android. */
    fun onUnbound(context: Context, prefs: PlusPrefs, settingsOpen: Boolean) {
        if (prefs.guardLossLogged) return
        prefs.guardLossLogged = true
        MorningDiary.log(prefs, unboundText(inList(context), settingsOpen))
    }

    internal fun unboundText(inList: Boolean?, settingsOpen: Boolean): String = "Protección apagada: " +
        (if (inList == true) "Android la desconectó, sigue en Accesibilidad" else "la quitaron de Accesibilidad") +
        if (settingsOpen) " (con Ajustes abierto)" else " (sin Ajustes abierto)"

    /** Found missing later on, for example after a force stop, which leaves no time to write anything. */
    private fun noteLoss(context: Context, prefs: PlusPrefs) {
        if (GuardService.isRunning() || prefs.guardLossLogged || !everOn(prefs)) return
        prefs.guardLossLogged = true
        val since = lastSeen(prefs)
        MorningDiary.log(prefs, lossText(since, inList(context), exitsSince(context, since)))
    }

    internal fun lossText(lastSeen: Long, inList: Boolean?, exits: List<Pair<Long, String>>): String {
        val state = when (inList) {
            true -> "sigue en Accesibilidad pero no conecta"
            false -> "ya no está en Accesibilidad"
            null -> "no se sabe si sigue en Accesibilidad"
        }
        val reasons = if (exits.isEmpty()) "Android no da motivo"
        else "Android cerró la app: " + exits.joinToString(", ") { (at, why) -> "$why (${stamp(at)})" }
        return "Protección perdida, vista por última vez ${stamp(lastSeen)}: $state. $reasons"
    }

    private fun stamp(at: Long) = SimpleDateFormat("EEE d · HH:mm", Locale.forLanguageTag("es-ES")).format(Date(at))

    private fun inList(context: Context): Boolean? = runCatching { GuardHeal.isEnabled(context) }.getOrNull()

    /** The first times Android ended the app after [since] (the minute-old mark may be a bit late). */
    private fun exitsSince(context: Context, since: Long): List<Pair<Long, String>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return runCatching {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, 0, 0)
                .filter { it.processName == context.packageName && it.timestamp >= since }
                .sortedBy { it.timestamp }
                .take(3)
                .map { it.timestamp to exitLabel(it.reason) }
        }.getOrDefault(emptyList())
    }

    internal fun exitLabel(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_USER_REQUESTED -> "forzar detención o cierre a mano"
        ApplicationExitInfo.REASON_USER_STOPPED -> "usuario del móvil detenido"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "fallo de la app"
        ApplicationExitInfo.REASON_ANR -> "la app no respondía"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "poca memoria"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "cambio de permisos"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "gastaba demasiado"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "actualización"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "app desactivada o cambiada"
        else -> "otro motivo, código $reason"
    }

    /** One line for the reports. */
    fun status(context: Context): String = when {
        GuardService.isRunning() -> "activa"
        inList(context) == true -> "en Accesibilidad, pero sin conectar"
        else -> "apagada"
    } + if (GuardHeal.canHeal(context)) " · se reactiva sola" else " · no puede reactivarse sola"

    // --- Before bed ------------------------------------------------------------------------------

    /** When to look: 10 min before the bedtime heads-up, so the two never ring at once. */
    internal fun checkAt(alarmAt: Long, bedtime: Long, leadMinutes: Int): Long {
        val bed = bedtime.takeIf { it < alarmAt && alarmAt - it <= 16 * HOUR } ?: (alarmAt - 8 * HOUR)
        return bed - (leadMinutes.coerceAtLeast(0) + 10) * MINUTE
    }

    private fun checkAt(prefs: PlusPrefs, alarmAt: Long): Long =
        checkAt(alarmAt, Bedtime.nextBedtime(prefs, alarmAt, alarmAt - 16 * HOUR), prefs.bedtimeLeadMinutes)

    /** Sets the look for the alarm at [alarmAt] (null: none), if it is not set already. */
    fun schedule(context: Context, prefs: PlusPrefs, alarmAt: Long?) {
        val at = alarmAt?.let { checkAt(prefs, it) }?.takeIf { it > System.currentTimeMillis() } ?: 0L
        if (at == scheduledAt) return
        val manager = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context, REQUEST_CODE, Intent(context, GuardCheckReceiver::class.java).setAction(ACTION_CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            if (at > 0) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent) else manager.cancel(intent)
            scheduledAt = at
        }
    }

    /**
     * With the protection off: writes the loss down, sets the look before bed and, if that time has
     * gone by, tells right away with a plain notification. [upFor]: how long the app has been running.
     */
    suspend fun look(context: Context, upFor: Long) {
        val prefs = PlusPrefs(context)
        val next = Upstream.nextAlarmTimeMillis(context)
        schedule(context, prefs, next)
        if (GuardService.isRunning() || (inList(context) != false && upFor < CONNECT_GRACE)) return
        noteLoss(context, prefs)
        val now = System.currentTimeMillis()
        if (next == null || next - now < HOUR || now < checkAt(prefs, next)) return
        if (!shouldWarn(prefs, next)) return
        prefs.guardWarnedFor = next
        GuardAlert.guardStopped(context, reminder = true)
    }

    /** Once per alarm. */
    private fun shouldWarn(prefs: PlusPrefs, alarmAt: Long) =
        prefs.guardReminders && everOn(prefs) && prefs.guardWarnedFor != alarmAt

    /** The time to look has come. */
    internal suspend fun check(context: Context) {
        scheduledAt = 0L
        val prefs = PlusPrefs(context)
        val next = Upstream.nextAlarmTimeMillis(context) ?: return
        // The alarm or the bedtime moved since this was set:
        if (System.currentTimeMillis() < checkAt(prefs, next) - MINUTE) return schedule(context, prefs, next)
        val healed = GuardHeal.heal(context)
        // The app may have just been started for this: give Android a moment to connect the service.
        if (healed || inList(context) != false) {
            repeat(16) { if (!GuardService.isRunning()) delay(500) }
        }
        if (GuardService.isRunning()) return
        noteLoss(context, prefs)
        if (!shouldWarn(prefs, next)) return
        prefs.guardWarnedFor = next
        warn(context, next, inList(context) == true)
    }

    private fun warn(context: Context, alarmAt: Long, connectedButIdle: Boolean) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Alarma sin protección", NotificationManager.IMPORTANCE_HIGH)
        )
        val title = "La protección está apagada"
        val text = "La alarma de las ${Bedtime.timeLabel(alarmAt)} sonará igual, pero sin bloqueo de apps ni alarma blindada. " +
            if (connectedButIdle) "En Accesibilidad, apaga y vuelve a encender «Despertar · Protección»."
            else "En Accesibilidad, enciende «Despertar · Protección»."
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
        val screen = ReminderActivity.intent(
            context, ReminderActivity.KIND_PROTECTION, CHANNEL_ID, NOTIFICATION_ID, title, text,
            primary = ReminderActivity.Answer("Activarla ahora", ReminderActivity.ACTION_PROTECTION),
            close = "Dormir sin ella"
        )
        // Not repeated: by then it may be on again.
        AlarmLike.show(context, NOTIFICATION_ID, builder, screen, REQUEST_CODE, canRepeat = false)
    }
}

class GuardCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != GuardWatch.ACTION_CHECK) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                runCatching { GuardWatch.check(context.applicationContext) }
            } finally {
                pending.finish()
            }
        }
    }
}
