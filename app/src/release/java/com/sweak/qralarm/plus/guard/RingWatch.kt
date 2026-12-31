package com.sweak.qralarm.plus.guard

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.stats.MorningDiary
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.wake.GoodMorningActivity
import com.sweak.qralarm.plus.wake.WakeMission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A second pair of eyes on the alarm, inside the app's own process (where the alarm itself rings):
 * when the protection service is not running (switched off by the system, not yet back after an
 * update), the morning is still logged and the challenges still start. With the service on, it
 * does nothing: the service does all of this and more.
 */
object RingWatch {

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var app: Context? = null
    private var started = false
    private var ringing = false
    private var since = 0L
    private var alarmId: Long? = null
    private var startedAt = 0L
    private var lastLook = 0L

    fun start(context: Context) {
        if (started) return
        started = true
        startedAt = android.os.SystemClock.elapsedRealtime()
        app = context.applicationContext
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            val ctx = app ?: return
            val delayMs = runCatching { check(ctx) }.getOrDefault(2_000L)
            handler.postDelayed(this, delayMs)
        }
    }

    /** One look; returns when to look again. */
    private fun check(ctx: Context): Long {
        if (GuardService.isRunning()) {
            ringing = false
            return 3_000L
        }
        val prefs = PlusPrefs(ctx)
        val now = System.currentTimeMillis()
        val up = android.os.SystemClock.elapsedRealtime()
        if (lastLook == 0L || up - lastLook > 30_000L) {
            lastLook = up
            scope.launch { runCatching { GuardWatch.look(ctx, upFor = up - startedAt) } }
        }
        val ringingNow = Upstream.isAlarmRinging(ctx)
        if (ringingNow && !ringing) {
            ringing = true
            since = now
            alarmId = Upstream.ringingAlarmId(ctx)
            prefs.ringingSince = now
            MorningDiary.log(prefs, "Empieza a sonar (la protección no está activa: la vigila la app)", now)
            WakeLog.onRing(prefs, now)
        } else if (!ringingNow && ringing) {
            ringing = false
            val start = since
            val id = alarmId
            prefs.ringingSince = 0L
            scope.launch {
                delay(1_500)
                if (Upstream.isAlarmRinging(ctx)) return@launch
                val alarm = id?.let { runCatching { Upstream.alarm(ctx, it) }.getOrNull() }
                if (Upstream.isAlarmSnoozed(alarm)) {
                    MorningDiary.log(prefs, "Pospuesta")
                    WakeLog.onSnooze(prefs)
                } else {
                    up(ctx, prefs, id, start)
                }
            }
        }
        return if (ringingNow) 700L else 2_000L
    }

    private fun up(ctx: Context, prefs: PlusPrefs, id: Long?, start: Long) {
        val first = WakeLog.onDismiss(prefs, ringStartedAt = start)
        MorningDiary.log(prefs, if (first) "Apagada con el código: ¡en pie! (sin protección)" else "Apagada otra vez (sin protección)")
        when {
            WakeMission.isActive(prefs) -> WakeMission.resume(ctx)
            first && WakeMission.isEnabled(prefs) -> WakeMission.start(ctx, id)
            else -> {
                if (id != null && com.sweak.qralarm.plus.wake.WakeTrial.active(prefs)) {
                    com.sweak.qralarm.plus.wake.WakeCheck.schedule(ctx, id)
                }
                if (first) GoodMorningActivity.launch(ctx, withRoutine = prefs.routineEnabled, alarmId = id)
            }
        }
    }
}
