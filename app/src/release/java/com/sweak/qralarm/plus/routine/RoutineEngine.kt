package com.sweak.qralarm.plus.routine

import java.util.Calendar
import com.sweak.qralarm.plus.mind.CelebrateActivity
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.alert.AlarmLike
import com.sweak.qralarm.plus.alert.ReminderActivity
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.stats.Wins
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Runs a routine (morning or night) one step at a time. Its state lives in [PlusPrefs], so the
 * routine survives the process being restarted; step timers and scan deadlines are exact alarms.
 * In the morning, a code not scanned in time makes the alarm ring again; once it is dismissed,
 * the routine carries on from the same step.
 */
object RoutineEngine {

    const val ACTION_STEP_END = "com.sweak.qralarm.plus.ROUTINE_STEP_END"
    const val ACTION_NEXT = "com.sweak.qralarm.plus.ROUTINE_NEXT"
    const val ACTION_STOP = "com.sweak.qralarm.plus.ROUTINE_STOP"
    const val ACTION_PAUSE = "com.sweak.qralarm.plus.ROUTINE_PAUSE"
    const val ACTION_RESUME = "com.sweak.qralarm.plus.ROUTINE_RESUME"
    /** With a code still to scan (a real alarm behind), a pause ends on its own after this. */
    const val LOCKED_PAUSE_MINUTES = 20
    const val EXTRA_STEP = "step"

    private const val CHANNEL_ID = "despertar_routine"
    private const val NOTIFICATION_ID = 7_700
    private const val STEP_END_REQUEST_CODE = 7_701
    private const val ALERT_ID = 7_710
    private const val ALERT_REQUEST_CODE = 7_711
    /** The night routine's alarm-like reminders (its sound is chosen in Sonido). */
    const val ALERT_CHANNEL_ID = "plus_night_routine_alert"

    private val handler = Handler(Looper.getMainLooper())

    private val _version = MutableStateFlow(0L)
    /** Changes whenever the routine moves on, so the routine screen can redraw. */
    val version: StateFlow<Long> = _version.asStateFlow()

    data class Snapshot(
        val active: Boolean,
        val kind: RoutineKind,
        val index: Int,
        val total: Int,
        val step: RoutineStep?,
        val endsAt: Long,
        val canStop: Boolean,
        /** The step waits for its time (night routine) until then; 0 = it is on now. */
        val waitUntil: Long = 0,
        /** Paused since then; 0 = going. */
        val pausedAt: Long = 0,
        /** Time the paused step's timer still has, in ms. */
        val pausedLeft: Long = 0,
        val canPause: Boolean = false,
        /** A pause that ends on its own then (a code is still to scan); 0 = until "Seguir". */
        val pauseEndsAt: Long = 0
    ) {
        val paused: Boolean get() = pausedAt > 0
    }

    private fun kind(prefs: PlusPrefs) = RoutineKind.of(prefs.routineKind)

    /** The running routine's own copy of its steps (settings edits apply from the next run). */
    private fun steps(prefs: PlusPrefs): List<RoutineStep> =
        RoutineStore.decode(prefs.routineRunningJson) ?: RoutineStore.load(prefs, kind(prefs))

    /** A routine left running for hours (e.g. a manual step never tapped) no longer counts. */
    fun isStale(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Boolean {
        if (!prefs.routineActive) return false
        val wait = prefs.routineWaitUntil
        if (wait > 0) return now - wait !in -12 * 3_600_000L until resumeWindowMs(null)
        val since = maxOf(prefs.routineStartedAt, prefs.routineTouchedAt)
        return now - since !in 0 until resumeWindowMs(steps(prefs).getOrNull(prefs.routineStepIndex))
    }

    /** When a step with its own time is due: tonight (after midnight counts as tonight), or 0 if due now. */
    private fun dueAt(step: RoutineStep, kind: RoutineKind, now: Long): Long {
        if (step.waitMinutes > 0 && (kind != RoutineKind.NIGHT || step.atMinute < 0)) return now + step.waitMinutes * 60_000L
        if (kind != RoutineKind.NIGHT || step.atMinute < 0) return 0
        val at = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, step.atMinute / 60)
            set(Calendar.MINUTE, step.atMinute % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis < now - 12 * 3_600_000L) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        return if (at > now + 30_000L) at else 0
    }

    fun snapshot(context: Context): Snapshot {
        val prefs = PlusPrefs(context)
        val kind = kind(prefs)
        val steps = steps(prefs)
        val index = prefs.routineStepIndex
        return Snapshot(
            active = prefs.routineActive,
            kind = kind,
            index = index,
            total = steps.size,
            step = steps.getOrNull(index),
            endsAt = prefs.routineStepEndsAt,
            canStop = !prefs.isRoutineLockActive(),
            waitUntil = prefs.routineWaitUntil,
            pausedAt = prefs.routinePausedAt,
            pausedLeft = prefs.routinePausedLeft,
            canPause = canPause(prefs, steps.getOrNull(index)),
            pauseEndsAt = if (prefs.routinePausedAt > 0) prefs.routineStepEndsAt else 0
        )
    }

    /** What comes after the current step, or null on the last one. */
    fun nextTitle(context: Context): String? {
        val prefs = PlusPrefs(context)
        return steps(prefs).getOrNull(prefs.routineStepIndex + 1)?.title
    }

    /** Any step can be paused except a code with a deadline: that one is what gets you up. */
    private fun canPause(prefs: PlusPrefs, step: RoutineStep?): Boolean =
        prefs.routineActive && prefs.routineWaitUntil <= 0 && step != null &&
            !(step.isProof && kind(prefs) == RoutineKind.MORNING && step.minutes > 0 && prefs.routineAlarmId >= 0)

    /** Pauses the routine: the step timer stops where it is, and so does the music. */
    fun pause(context: Context): Boolean {
        val prefs = PlusPrefs(context)
        if (prefs.routinePausedAt > 0) return true
        val steps = steps(prefs)
        val index = prefs.routineStepIndex
        val step = steps.getOrNull(index)
        if (!canPause(prefs, step) || step == null) return false
        val now = System.currentTimeMillis()
        handler.removeCallbacksAndMessages(null)
        prefs.lastUserActionAt = now
        prefs.routinePausedLeft = (prefs.routineStepEndsAt - now).coerceAtLeast(0).takeIf { prefs.routineStepEndsAt > 0 } ?: 0
        prefs.routinePausedAt = now
        prefs.routineTouchedAt = now
        // Still a code to scan after this (a real alarm behind): the pause has a limit.
        val limit = if (prefs.routineLocked) now + LOCKED_PAUSE_MINUTES * 60_000L else 0L
        prefs.routineStepEndsAt = limit
        if (limit > 0) scheduleStepEnd(context, index, limit) else cancelStepEnd(context)
        pauseMedia(context, step)
        showPaused(context, step, index, steps.size, limit, canStop = !prefs.isRoutineLockActive())
        _version.value = System.nanoTime()
        return true
    }

    /** Carries on where the pause left it: the same time left, the music where it was. */
    fun resume(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive || prefs.routinePausedAt <= 0) return
        val steps = steps(prefs)
        val index = prefs.routineStepIndex
        val step = steps.getOrNull(index) ?: return
        val now = System.currentTimeMillis()
        val left = prefs.routinePausedLeft
        prefs.routinePausedAt = 0
        prefs.routinePausedLeft = 0
        prefs.routineTouchedAt = now
        prefs.lastUserActionAt = now
        val endsAt = if (left > 0) now + left else 0L
        prefs.routineStepEndsAt = endsAt
        if (endsAt > 0) scheduleStepEnd(context, index, endsAt) else cancelStepEnd(context)
        showNotification(context, step, index, steps.size, endsAt, canStop = !prefs.isRoutineLockActive())
        resumeMedia(context, step, endsAt)
        _version.value = System.nanoTime()
    }

    private fun clearPause(prefs: PlusPrefs) {
        if (prefs.routinePausedAt > 0) prefs.routinePausedAt = 0
        if (prefs.routinePausedLeft > 0) prefs.routinePausedLeft = 0
    }

    /** A timed step (the meditation, say) runs [minutes] from now instead: "exprés 5" or "10". */
    fun setDuration(context: Context, minutes: Int) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive || prefs.routineWaitUntil > 0) return
        val steps = steps(prefs)
        val index = prefs.routineStepIndex
        val step = steps.getOrNull(index) ?: return
        if (step.mode != StepMode.TIMER || minutes <= 0) return
        if (prefs.routinePausedAt > 0) {
            // Paused: the new length counts when it carries on.
            prefs.routinePausedLeft = minutes * 60_000L
            _version.value = System.nanoTime()
            return
        }
        val endsAt = System.currentTimeMillis() + minutes * 60_000L
        prefs.routineStepEndsAt = endsAt
        scheduleStepEnd(context, index, endsAt)
        showNotification(context, step, index, steps.size, endsAt, canStop = !prefs.isRoutineLockActive())
        // A guided practice follows the new length too.
        com.sweak.qralarm.plus.mind.Guide.of(step.mediaLink)?.let { com.sweak.qralarm.plus.mind.PracticeActivity.launch(context, it, minutes) }
        _version.value = System.nanoTime()
    }

    /**
     * Starts a routine, ending one already running unless it still has a code to scan. [alert]:
     * it starts on its own (the night routine at its time), so it comes like an alarm.
     */
    fun start(context: Context, kind: RoutineKind = RoutineKind.MORNING, alarmId: Long = -1, alert: Boolean = false): Boolean {
        val prefs = PlusPrefs(context)
        val steps = RoutineStore.load(prefs, kind)
        if (steps.isEmpty() || prefs.isRoutineLockActive()) return false
        if (prefs.routineActive) finish(context, steps(prefs).getOrNull(prefs.routineStepIndex), completed = false)
        prefs.routineRunningJson = RoutineStore.encode(steps)
        prefs.routineKind = kind.key
        prefs.routineStartedAt = System.currentTimeMillis()
        if (kind == RoutineKind.MORNING) WakeLog.onRoutineStart(prefs, prefs.routineStartedAt)
        prefs.routineAlarmId = alarmId
        prefs.routineActive = true
        goTo(context, 0, previous = null, alert = alert && kind == RoutineKind.NIGHT)
        return true
    }

    /** After the alarm is dismissed: carry on with a morning routine the alarm interrupted, or start it. */
    fun resumeOrStart(context: Context, alarmId: Long?) {
        val prefs = PlusPrefs(context)
        val interrupted = prefs.routineActive && kind(prefs) == RoutineKind.MORNING && !isStale(prefs)
        if (interrupted) {
            if (alarmId != null) prefs.routineAlarmId = alarmId
            goTo(context, prefs.routineStepIndex, previous = null)
        } else if (prefs.earlyMorningDone == com.sweak.qralarm.plus.plan.DayPlans.dayKey(prefs, 0)) {
            // Already done before the alarm: nothing to repeat.
        } else {
            start(context, RoutineKind.MORNING, alarmId ?: -1)
        }
    }

    /** The alarm rings: a morning routine waits (it resumes after the dismissal); a night one ends. */
    fun pauseForAlarm(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        val current = steps(prefs).getOrNull(prefs.routineStepIndex)
        if (kind(prefs) != RoutineKind.MORNING || isStale(prefs)) {
            finish(context, current, completed = false)
            return
        }
        handler.removeCallbacksAndMessages(null)
        current?.let { pauseMedia(context, it) }
        cancelStepEnd(context)
        prefs.routineStepEndsAt = 0
        clearPause(prefs)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        _version.value = System.nanoTime()
    }

    /**
     * Moves on to the next step. [byUser] is false when a step timer ran out; a tap by the user
     * also proves they are awake. A step with a code only moves on when [scanned].
     */
    fun next(context: Context, byUser: Boolean = true, scanned: Boolean = false) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        val index = prefs.routineStepIndex
        if (prefs.routineWaitUntil > 0) {
            // A step waiting for its time: "Empezar ya".
            if (byUser) prefs.lastUserActionAt = System.currentTimeMillis()
            goTo(context, index, previous = null, now = true, alert = !byUser && kind(prefs) == RoutineKind.NIGHT)
            return
        }
        val current = steps(prefs).getOrNull(index)
        if (current?.isProof == true && !scanned) {
            openScreen(context)
            return
        }
        if (byUser) prefs.lastUserActionAt = System.currentTimeMillis()
        // A night step that comes after a timer, with nobody looking: like an alarm.
        goTo(context, index + 1, previous = current, alert = !byUser && kind(prefs) == RoutineKind.NIGHT)
    }

    /** A step timer or scan deadline ran out. */
    fun onStepEnd(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        if (prefs.routinePausedAt > 0) {
            // A pause with a code still to scan has run out: it carries on, like an alarm.
            resume(context)
            vibrate(context)
            openScreen(context)
            return
        }
        if (prefs.routineWaitUntil > 0) {
            // Its time has come.
            goTo(context, prefs.routineStepIndex, previous = null, now = true, alert = kind(prefs) == RoutineKind.NIGHT)
            return
        }
        val current = steps(prefs).getOrNull(prefs.routineStepIndex)
        if (current?.isProof != true) {
            next(context, byUser = false)
            return
        }
        // Code not scanned in time: the alarm rings again; the routine resumes on dismissal.
        val alarmId = prefs.routineAlarmId
        if (kind(prefs) == RoutineKind.MORNING && alarmId >= 0 && !Upstream.isAlarmRinging(context)) {
            WakeLog.onWakeCheck(prefs, passed = false)
            Upstream.scheduleImmediateRing(context, alarmId)
        }
    }

    /**
     * After a reboot or an app update the step timer may be gone: set it again, or act on it now
     * if it ran out meanwhile (switching the phone off does not skip a scan deadline).
     */
    fun restore(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        if (isStale(prefs)) {
            finish(context, steps(prefs).getOrNull(prefs.routineStepIndex), completed = false)
            return
        }
        val endsAt = prefs.routineStepEndsAt
        if (endsAt <= 0) return
        if (endsAt <= System.currentTimeMillis()) onStepEnd(context)
        else scheduleStepEnd(context, prefs.routineStepIndex, endsAt)
    }

    /** Returns false when the routine cannot be stopped now (a required code is still to scan). */
    fun stop(context: Context): Boolean {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return true
        if (prefs.isRoutineLockActive()) return false
        val steps = steps(prefs)
        // Only the last step was missing: that is «casi», not nothing.
        if (stopIsAlmost(prefs.routineStepIndex, steps.size)) Wins.onRoutineAlmost(prefs, night = kind(prefs) == RoutineKind.NIGHT)
        finish(context, previous = steps.getOrNull(prefs.routineStepIndex), completed = false)
        return true
    }

    private fun goTo(context: Context, index: Int, previous: RoutineStep?, now: Boolean = false, alert: Boolean = false) {
        val prefs = PlusPrefs(context)
        val kind = kind(prefs)
        val steps = steps(prefs)
        handler.removeCallbacksAndMessages(null)
        // Moved on by hand: an alert still ringing for the previous step is answered.
        if (!alert) dismissAlert(context)

        if (index >= steps.size) {
            finish(context, previous, completed = true)
            return
        }
        clearPause(prefs)
        val step = steps[index]
        // The previous step's music stops, unless this step goes on with the very same one.
        if (previous != null && previous.mediaLink.isNotBlank() && previous.mediaLink.trim() != step.mediaLink.trim()) {
            stopMedia(context, previous)
        }
        prefs.routineTouchedAt = System.currentTimeMillis()
        val due = if (now) 0L else dueAt(step, kind, System.currentTimeMillis())
        if (due > 0) {
            // Not yet: the step waits for its time, quietly, and comes then (screen + vibration).
            prefs.routineStepIndex = index
            prefs.routineStepEndsAt = due
            prefs.routineWaitUntil = due
            prefs.routineLocked = kind == RoutineKind.MORNING && prefs.routineAlarmId >= 0 &&
                steps.drop(index).any { it.isProof && it.minutes > 0 }
            scheduleStepEnd(context, index, due)
            showWaiting(context, step, due)
            _version.value = System.nanoTime()
            // Show once what comes next and when ("Vale" closes it); it stays quiet until then.
            if (alert) alert(context, step, index, steps.size, waitingUntil = due) else openScreen(context)
            return
        }
        prefs.routineWaitUntil = 0
        val hasDeadline = step.isProof && kind == RoutineKind.MORNING && step.minutes > 0
        val endsAt = if ((step.mode == StepMode.TIMER || hasDeadline) && step.minutes > 0) {
            System.currentTimeMillis() + step.minutes * 60_000L
        } else 0L

        prefs.routineStepIndex = index
        prefs.routineStepEndsAt = endsAt
        // Locked only when a missed code can make a real alarm ring again (not on "Probar").
        prefs.routineLocked = kind == RoutineKind.MORNING && prefs.routineAlarmId >= 0 &&
            steps.drop(index).any { it.isProof && it.minutes > 0 }
        if (endsAt > 0) scheduleStepEnd(context, index, endsAt) else cancelStepEnd(context)

        showNotification(context, step, index, steps.size, endsAt, canStop = !prefs.isRoutineLockActive())
        if (alert) {
            // Rings until answered; the music or guide starts with "Empezar".
            alert(context, step, index, steps.size, waitingUntil = 0)
        } else {
            vibrate(context)
            openScreen(context)
            if (step.mediaLink.isNotBlank()) startMedia(context, step)
        }
        _version.value = System.nanoTime()
    }

    const val SNOOZE_MINUTES = 10

    /** «Aplazar» on a night routine alert: this step comes back, ringing, in [minutes]. */
    fun snooze(context: Context, minutes: Int = SNOOZE_MINUTES) {
        val prefs = PlusPrefs(context)
        if (!prefs.routineActive) return
        val steps = steps(prefs)
        val index = prefs.routineStepIndex
        val step = steps.getOrNull(index) ?: return
        handler.removeCallbacksAndMessages(null)
        clearPause(prefs)
        val at = System.currentTimeMillis() + minutes * 60_000L
        prefs.routineStepEndsAt = at
        prefs.routineWaitUntil = at
        scheduleStepEnd(context, index, at)
        showWaiting(context, step, at)
        _version.value = System.nanoTime()
    }

    /** "Empezar" on a night routine alert: the routine screen, and the step's music or guide. */
    fun answerAlert(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.routineActive && prefs.routineWaitUntil <= 0) {
            prefs.lastUserActionAt = System.currentTimeMillis()
            steps(prefs).getOrNull(prefs.routineStepIndex)?.let { if (it.mediaLink.isNotBlank()) startMedia(context, it) }
        }
        openScreen(context)
    }

    fun ensureAlertChannel(context: Context) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager.getNotificationChannel(ALERT_CHANNEL_ID) != null) return
        notificationManager.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL_ID, "Rutina de noche", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    /** The night routine's step comes like the bedtime reminder: full screen, ringing until answered. */
    private fun alert(context: Context, step: RoutineStep, index: Int, total: Int, waitingUntil: Long) {
        val prefs = PlusPrefs(context)
        val time = { at: Long -> java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(at)) }
        // Started with the bedtime heads-up: this alert says it too (one screen, not two).
        val bedtime = if (index == 0 && prefs.nightStartMinute < 0) {
            com.sweak.qralarm.plus.sleep.Bedtime.nextBedtime(prefs, prefs.nextAlarmMillis)
                .takeIf { it > 0 }?.let { " A las ${time(it)} en la cama." }.orEmpty()
        } else ""
        val title = if (index == 0) "Empieza tu rutina de noche" else step.title
        val text = when {
            waitingUntil > 0 -> (if (index == 0) "Lo primero, a las ${time(waitingUntil)}: ${step.title}." else "A las ${time(waitingUntil)}.") + bedtime
            index == 0 -> "Paso 1 de $total: ${step.title}." + step.instructions.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty() + bedtime + dayLine(prefs)
            else -> "Paso ${index + 1} de $total de tu rutina de noche." + step.instructions.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
        }
        ensureAlertChannel(context)
        val builder = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setTimeoutAfter(3 * 3_600_000L)
        val screen = ReminderActivity.intent(
            context,
            ReminderActivity.KIND_ROUTINE,
            ALERT_CHANNEL_ID,
            ALERT_ID,
            title,
            text,
            primary = ReminderActivity.Answer(if (waitingUntil > 0) "Ver la rutina" else "Empezar", ReminderActivity.ACTION_ROUTINE),
            secondary = if (waitingUntil > 0) null else ReminderActivity.Answer("Aplazar $SNOOZE_MINUTES min", ReminderActivity.ACTION_SNOOZE_ROUTINE),
            close = "Vale"
        )
        AlarmLike.show(context, ALERT_ID, builder, screen, ALERT_REQUEST_CODE, quietAtNight = false)
    }

    /** How the day goes, to close it well: " Hoy llevas 3 de 5 victorias: la rutina suma otra." */
    private fun dayLine(prefs: PlusPrefs): String = runCatching {
        val day = com.sweak.qralarm.plus.stats.Wins.forDay(prefs, com.sweak.qralarm.plus.plan.DayPlans.dayKey(prefs, 0))
        if (day.possible == 0) "" else " Hoy llevas ${day.achieved} de ${day.possible} victorias: la rutina suma otra."
    }.getOrDefault("")

    /** Stops a night routine alert that is still ringing or waiting to ring again. */
    private fun dismissAlert(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // Silenced even without the notification (no permission, or tapped and auto-cancelled):
        manager.cancel(ALERT_ID)
        AlarmLike.silence(context)
    }

    private fun finish(context: Context, previous: RoutineStep?, completed: Boolean) {
        val prefs = PlusPrefs(context)
        val kind = kind(prefs)
        handler.removeCallbacksAndMessages(null)
        previous?.let { stopMedia(context, it) }
        StepPlayer.stop()
        cancelStepEnd(context)
        clearPause(prefs)
        prefs.routineActive = false
        prefs.routineLocked = false
        prefs.routineStepEndsAt = 0
        prefs.routineWaitUntil = 0
        prefs.routineRunningJson = null
        dismissAlert(context)
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.cancel(NOTIFICATION_ID)
        if (completed) {
            if (kind == RoutineKind.MORNING && !WakeLog.onRoutineDone(prefs)) {
                prefs.earlyMorningDone = com.sweak.qralarm.plus.plan.DayPlans.dayKey(prefs, 0)
            }
            if (kind == RoutineKind.NIGHT) Wins.onNightRoutineDone(prefs)
            CelebrateActivity.launch(
                context,
                if (kind == RoutineKind.NIGHT) CelebrateActivity.KIND_NIGHT else CelebrateActivity.KIND_MORNING,
                kind.label
            )
            vibrate(context)
            ensureChannel(context)
            notificationManager.notify(
                NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_qralarm)
                    .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                    .setContentTitle(
                        if (kind == RoutineKind.NIGHT) "Buenas noches"
                        else context.getString(R.string.plus_routine_done_title)
                    )
                    .setContentText(
                        if (kind == RoutineKind.NIGHT) "Rutina de noche completada."
                        else context.getString(R.string.plus_routine_done_text)
                    )
                    .setAutoCancel(true)
                    .setTimeoutAfter(15 * 60_000L)
                    .build()
            )
        }
        _version.value = System.nanoTime()
    }

    // --- Music -----------------------------------------------------------------------------

    private fun startMedia(context: Context, step: RoutineStep) {
        com.sweak.qralarm.plus.mind.Guide.of(step.mediaLink)?.let { guide ->
            com.sweak.qralarm.plus.mind.PracticeActivity.launch(context, guide, step.minutes.takeIf { step.mode == StepMode.TIMER && it > 0 })
            return
        }
        if (StepPlayer.isLocal(step.mediaLink)) {
            StepPlayer.play(context, step.mediaLink, step.volumePercent)
            return
        }
        val audioManager = context.getSystemService(AudioManager::class.java)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val volume = (max * step.volumePercent / 100).coerceIn(1, max)
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
        } catch (_: SecurityException) {
            /* no-op */
        }

        val uri = Uri.parse(step.mediaLink.trim())
        val view = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Straight into the Spotify app (not a browser or a chooser) when it is installed:
        val spotify = "com.spotify.music"
        val isSpotify = uri.host?.endsWith("spotify.com") == true || uri.scheme == "spotify"
        if (isSpotify && context.packageManager.getLaunchIntentForPackage(spotify) != null) view.setPackage(spotify)
        try {
            context.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            view.setPackage(null)
            if (runCatching { context.startActivity(view) }.isFailure) return
        } catch (_: SecurityException) {
            return
        }

        // Pressing the play button on the page that opened plays exactly that meditation or
        // playlist. The page takes a while to load: try a few times until something plays.
        val wasPlaying = audioManager.isMusicActive
        var tries = 0
        val press = object : Runnable {
            override fun run() {
                if (audioManager.isMusicActive && !wasPlaying) return
                if (GuardService.instance?.clickPlayButton() == true) return
                if (++tries < 6) handler.postDelayed(this, 1_500)
                // Last resort: the play key (resumes what played last).
                else if (!audioManager.isMusicActive) sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY)
            }
        }
        handler.postDelayed(press, 2_500)
        handler.postDelayed({ openScreen(context) }, 14_000)
    }

    /** The step's music pauses (a song from the phone, or Spotify via the pause key). */
    private fun pauseMedia(context: Context, step: RoutineStep) {
        when {
            step.mediaLink.isBlank() || com.sweak.qralarm.plus.mind.Guide.isGuide(step.mediaLink) -> Unit
            StepPlayer.isLocal(step.mediaLink) -> StepPlayer.pause()
            else -> sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        }
    }

    private fun resumeMedia(context: Context, step: RoutineStep, endsAt: Long) {
        val guide = com.sweak.qralarm.plus.mind.Guide.of(step.mediaLink)
        when {
            step.mediaLink.isBlank() -> openScreen(context)
            guide != null -> {
                // The guide starts again for the time that is left.
                val minutes = if (endsAt > 0) ((endsAt - System.currentTimeMillis() + 59_999) / 60_000L).toInt() else null
                com.sweak.qralarm.plus.mind.PracticeActivity.launch(context, guide, minutes)
            }
            StepPlayer.isLocal(step.mediaLink) -> StepPlayer.play(context, step.mediaLink, step.volumePercent)
            else -> sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY)
        }
    }

    private fun stopMedia(context: Context, step: RoutineStep) {
        when {
            step.mediaLink.isBlank() || com.sweak.qralarm.plus.mind.Guide.isGuide(step.mediaLink) -> Unit
            StepPlayer.isLocal(step.mediaLink) -> StepPlayer.stop()
            else -> sendMediaKey(context, KeyEvent.KEYCODE_MEDIA_PAUSE)
        }
    }

    private fun sendMediaKey(context: Context, keyCode: Int) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    // --- Screen, notification, vibration, timers -------------------------------------------

    private fun openScreen(context: Context) {
        try {
            context.startActivity(
                Intent(context, RoutineActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                )
            )
        } catch (_: Throwable) {
            /* the notification is still there */
        }
    }

    private fun ensureChannel(context: Context) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.plus_routine_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
    }

    private fun showNotification(
        context: Context,
        step: RoutineStep,
        index: Int,
        total: Int,
        endsAt: Long,
        canStop: Boolean
    ) {
        ensureChannel(context)
        val isLast = index == total - 1
        val text = step.instructions.ifBlank {
            when {
                step.isScan -> "Escanea el código para seguir."
                step.mode == StepMode.AWAY -> "Cuando vuelvas, sigue con el resto."
                step.isMove -> "${step.reps} ${Exercise.of(step.exercise).unit}: el móvil las cuenta."
                endsAt > 0 -> context.getString(R.string.plus_routine_timer_hint)
                else -> context.getString(R.string.plus_routine_manual_hint)
            }
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle(
                context.getString(R.string.plus_routine_step_title, index + 1, total, step.title)
            )
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, RoutineActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        if (!step.isProof) {
            builder.addAction(
                0,
                if (step.mode == StepMode.AWAY) "Ya he vuelto"
                else context.getString(if (isLast) R.string.plus_routine_finish else R.string.plus_routine_done),
                receiverIntent(context, ACTION_NEXT, 1)
            )
        }
        if (step.mode != StepMode.AWAY && canPause(PlusPrefs(context), step)) {
            builder.addAction(0, "Pausar", receiverIntent(context, ACTION_PAUSE, 3))
        }
        if (canStop) {
            builder.addAction(0, context.getString(R.string.plus_routine_stop), receiverIntent(context, ACTION_STOP, 2))
        }

        builder.setProgress(total, index + 1, false)
        if (endsAt > 0) {
            builder.setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(endsAt)
                .setShowWhen(true)
        }
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, builder.build())
    }

    private fun showPaused(context: Context, step: RoutineStep, index: Int, total: Int, until: Long, canStop: Boolean) {
        ensureChannel(context)
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(until))
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle("En pausa · paso ${index + 1} de $total: ${step.title}")
            .setContentText(if (until > 0) "Sigue sola a las $time (aún queda un código por escanear)." else "Sigue cuando quieras, donde lo dejaste.")
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setProgress(total, index + 1, false)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, Intent(context, RoutineActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(0, "Seguir", receiverIntent(context, ACTION_RESUME, 4))
        if (canStop) builder.addAction(0, context.getString(R.string.plus_routine_stop), receiverIntent(context, ACTION_STOP, 2))
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, builder.build())
    }

    private fun showWaiting(context: Context, step: RoutineStep, at: Long) {
        ensureChannel(context)
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(at))
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qralarm)
            .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
            .setContentTitle("A las $time: ${step.title}")
            .setContentText("Hasta entonces, tranquilo. Te aviso a su hora.")
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, 0, Intent(context, RoutineActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(0, "Empezar ya", receiverIntent(context, ACTION_NEXT, 1))
            .addAction(0, context.getString(R.string.plus_routine_stop), receiverIntent(context, ACTION_STOP, 2))
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, builder.build())
    }

    private fun receiverIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, RoutineReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun stepEndIntent(context: Context, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            STEP_END_REQUEST_CODE,
            Intent(context, RoutineReceiver::class.java)
                .setAction(ACTION_STEP_END)
                .putExtra(EXTRA_STEP, index),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun scheduleStepEnd(context: Context, index: Int, endsAt: Long) {
        context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            endsAt,
            stepEndIntent(context, index)
        )
    }

    private fun cancelStepEnd(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(stepEndIntent(context, 0))
    }

    private fun vibrate(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1)
        // Alarm usage, or Android drops vibrations from apps that are not on screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = PlusPrefs(context)
        when (intent.action) {
            RoutineEngine.ACTION_STEP_END -> {
                val step = intent.getIntExtra(RoutineEngine.EXTRA_STEP, -1)
                if (prefs.routineActive && prefs.routineStepIndex == step) RoutineEngine.onStepEnd(context)
            }
            RoutineEngine.ACTION_NEXT -> RoutineEngine.next(context)
            RoutineEngine.ACTION_STOP -> RoutineEngine.stop(context)
            RoutineEngine.ACTION_PAUSE -> RoutineEngine.pause(context)
            RoutineEngine.ACTION_RESUME -> RoutineEngine.resume(context)
        }
    }
}
