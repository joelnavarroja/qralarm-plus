package com.sweak.qralarm.plus.guard

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import android.widget.Toast
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.alert.AlarmLike
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.BlockActivity
import com.sweak.qralarm.plus.focus.BlockSchedules
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.routine.NightRoutine
import com.sweak.qralarm.plus.routine.RoutineEngine
import com.sweak.qralarm.plus.sleep.Bedtime
import com.sweak.qralarm.plus.stats.MorningDiary
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.update.UpdateScheduler
import com.sweak.qralarm.plus.wake.WakeCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The guard: an accessibility service that, while the alarm rings, keeps the alarm on screen,
 * closes the power menu and quick settings, stops the volume from going down and, around alarm
 * time, stops the app from being force-stopped, uninstalled or having this guard switched off.
 * It also notices when the alarm is dismissed and starts the morning routine.
 */
class GuardService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var prefs: PlusPrefs
    private lateinit var audioManager: AudioManager

    private var ringing = false
    private var ringingSince = 0L
    private var ringingAlarmId: Long? = null
    private var alarmVolumeFloor = -1
    private var lastNextAlarmRefresh = 0L
    private var lastBringBack = 0L
    private var lastSettingsCheck = 0L
    /** Alarm snoozed this morning: scanning its code before the snooze ends is a dismissal too. */
    private var snoozedAlarmId: Long? = null
    private var lastSnoozeCheck = 0L
    private var lastWindowsCheck = 0L
    private var lastSiteCheck = 0L

    /** The clock changed: a time set by hand does not move the blocking or protection hours. */
    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!::prefs.isInitialized) return
            if (ClockGuard.onTimeChanged(this@GuardService, prefs) && prefs.isLocked()) {
                toast("Hora cambiada a mano: Despertar sigue la hora real")
            }
        }
    }

    /** Unlocked: an unanswered reminder (its screen went dark) shows again. */
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                com.sweak.qralarm.plus.focus.AppLimit.onScreenOff(this@GuardService)
                com.sweak.qralarm.plus.focus.AppUsage.onWindow(this@GuardService, null)
                return
            }
            AlarmLike.reopenPending(this@GuardService)
        }
    }

    /** The app in front, as the accessibility service sees it. */
    fun frontPackage(): String? = try {
        rootInActiveWindow?.packageName?.toString()
    } catch (_: Throwable) {
        null
    }

    private val tick = object : Runnable {
        override fun run() {
            onTick()
            handler.postDelayed(this, if (ringing) 700L else nextTickDelay())
        }
    }

    /** Every 15 s, or right when a block starts, so it is in force on the minute. */
    private fun nextTickDelay(): Long {
        if (!::prefs.isInitialized || !prefs.blockEnabled) return 15_000L
        val now = System.currentTimeMillis()
        // In a block: look every 2 s (an app brought back from recents may send no window event).
        if (prefs.isInBlockWindow()) return 2_000L
        val start = prefs.blockSchedules.mapNotNull { BlockSchedules.startWithin(it, prefs, now, 15_000L) }.minOrNull()
            ?: return 15_000L
        return (start - prefs.clockOffset - now + 150L).coerceIn(200L, 15_000L)
    }

    // --- Cover: hides a blocked app at once, until the block screen is up ---------------------

    private var cover: View? = null
    private var coverPackage: String? = null
    private val coverTimeout = Runnable {
        // The block screen did not come up: leave the app for the home screen instead.
        val front = rootInActiveWindow?.packageName?.toString()
        if (front != null && front == coverPackage && AppBlocker.isBlocked(this, prefs, front)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
        hideCover()
    }

    /** Covers the screen while the block screen for [pkg] opens. */
    fun showCover(pkg: String) {
        if (!::prefs.isInitialized) return
        handler.post {
            coverPackage = pkg
            handler.removeCallbacks(coverTimeout)
            handler.postDelayed(coverTimeout, 6_000L)
            if (cover != null) return@post
            val view = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(getColor(R.color.plus_window))
                addView(TextView(context).apply {
                    text = "En pausa"
                    textSize = 28f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(0xFFFFFFFF.toInt())
                    gravity = Gravity.CENTER
                })
                addView(TextView(context).apply {
                    text = AppBlocker.cachedLabel(context, pkg) + " está bloqueada ahora"
                    textSize = 16f
                    setTextColor(0xCCFFFFFF.toInt())
                    gravity = Gravity.CENTER
                    setPadding(48, 24, 48, 0)
                })
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE
            )
            try {
                getSystemService(WindowManager::class.java).addView(view, params)
                cover = view
            } catch (_: Throwable) {
                /* no overlay: the block screen alone does it */
            }
        }
    }

    /** Removes the cover: the block screen is up, or the blocked app is gone. */
    fun hideCover() {
        handler.post {
            handler.removeCallbacks(coverTimeout)
            val view = cover ?: return@post
            cover = null
            coverPackage = null
            try {
                getSystemService(WindowManager::class.java).removeView(view)
            } catch (_: Throwable) {
                /* already gone */
            }
        }
    }

    /** The block screen could not be started: send the user home and drop the cover. */
    fun coverFailed() {
        handler.post {
            performGlobalAction(GLOBAL_ACTION_HOME)
            hideCover()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = PlusPrefs(this)
        Upstream.watchAlarmScreen(application)
        audioManager = getSystemService(AudioManager::class.java)
        // A ringing state saved before the service (or the phone) stopped is stale:
        val wasRingingSince = prefs.ringingSince
        if (!Upstream.isAlarmRinging(this)) prefs.ringingSince = 0L
        GuardWatch.onConnected(this, prefs)
        MorningDiary.log(prefs, GuardWatch.STARTED + if (wasRingingSince > 0) " (estaba sonando al pararse)" else "")
        recoverMissedMorning()
        prefs.bedtimeScheduledFor = -1L // reminders do not survive a reboot or an update
        prefs.planReminderAt = -1L
        UpdateScheduler.ensureScheduled(this)
        raiseGentleWakeUp()
        handOverScanMute()
        capCancelLock()
        ClockGuard.onTick(this, prefs)
        if (com.sweak.qralarm.plus.wake.WakeMission.isActive(prefs)) com.sweak.qralarm.plus.wake.WakeMission.resume(this)
        ContextCompat.registerReceiver(
            this,
            timeReceiver,
            IntentFilter(Intent.ACTION_TIME_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_OFF) },
            ContextCompat.RECEIVER_EXPORTED // a system broadcast
        )
        GuardAlert.clear(this)
        GuardAlert.monitor(this, prefs.guardReminders)
        handler.post(tick)
    }

    /** The guard is being switched off: if that happens while it should protect, say so loudly. */
    override fun onUnbind(intent: Intent?): Boolean {
        if (::prefs.isInitialized) GuardWatch.onUnbound(this, prefs, lastWindow.contains("settings"))
        if (::prefs.isInitialized && System.currentTimeMillis() >= prefs.updateExemptUntil &&
            (ringing || prefs.isLocked() || prefs.protectAlways)
        ) {
            GuardAlert.guardStopped(this)
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        RingBar.hide()
        ScanHush.stop()
        AlarmChaos.stop()
        AlarmGlow.stop()
        AlarmFlash.stop()
        cover?.let { view -> runCatching { getSystemService(WindowManager::class.java).removeView(view) } }
        cover = null
        try {
            unregisterReceiver(timeReceiver)
            unregisterReceiver(unlockReceiver)
        } catch (_: Throwable) {
            /* never registered */
        }
        instance = null
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    private fun wakeTick() {
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun onTick() {
        val now = System.currentTimeMillis()
        val ringingNow = Upstream.isAlarmRinging(this)

        if (ringingNow && !ringing) onRingingStarted(now)
        else if (!ringingNow && ringing) onRingingStopped()

        if (ringing && guardsActive(now)) enforceWhileRinging(now)
        ClockGuard.onTick(this, prefs)
        Pomodoro.checkDue(this) // a pomodoro whose alarm came late (or never) still ends on time
        enforceBlockOnForeground()
        if (!ringing) frontPackage()?.let { com.sweak.qralarm.plus.focus.AppLimit.check(this, prefs, it) }
        // Safety net for a protected page that loaded too slowly to be caught when it opened:
        rootInActiveWindow?.packageName?.toString()?.let { protectAppIfNeeded(it, now, force = true, retries = 0) }
        if (!ringing && snoozedAlarmId != null && now - lastSnoozeCheck > 10_000L) {
            lastSnoozeCheck = now
            checkSnoozedAlarm()
        }

        if (now - lastNextAlarmRefresh > 60_000L) {
            lastNextAlarmRefresh = now
            if (RoutineEngine.isStale(prefs)) RoutineEngine.restore(this)
            scope.launch {
                val next = try {
                    Upstream.nextAlarmTimeMillis(this@GuardService) ?: 0L
                } catch (_: Throwable) {
                    0L
                }
                prefs.nextAlarmMillis = next
                prefs.guardSeenAt = now
                GuardWatch.schedule(this@GuardService, prefs, next.takeIf { it > 0 })
                try {
                    capCancelLock()
                prefs.alarmsWithoutCancelLock = Upstream.allAlarms(this@GuardService).count {
                        it.isAlarmEnabled && (!it.isUsingCode || it.cancelLockDurationInMinutes == 0)
                    }
                } catch (_: Throwable) {
                    /* upstream changed: the setup screen just shows the last value */
                }
                if (next != prefs.bedtimeScheduledFor) {
                    Bedtime.reschedule(this@GuardService, next)
                    NightRoutine.reschedule(this@GuardService, next)
                }
                DayPlans.ensureScheduled(this@GuardService)
            }
        }
    }

    /** Every alarm starts soft and rises to full volume over a minute (once; later choices stay). */
    private fun raiseGentleWakeUp() {
        if (prefs.gentleRaised) return
        scope.launch {
            if (Upstream.isAlarmRinging(this@GuardService)) return@launch
            val longest = Upstream.gentleWakeUpSeconds.maxOrNull() ?: return@launch
            val ok = runCatching {
                Upstream.allAlarms(this@GuardService)
                    .filter { it.gentleWakeUpDurationInSeconds < longest && !it.isAlarmRunning }
                    .all { alarm -> Upstream.editAlarmSound(this@GuardService, alarm.alarmId) { it.copy(gentleWakeUpDurationInSeconds = longest) } }
            }.getOrDefault(false)
            if (ok) prefs.gentleRaised = true
        }
    }

    /**
     * Once: QRAlarm's own mute after «Detener» (15 s or more, and it also stops the vibration) is
     * switched off on every alarm, so Despertar's shorter one ([ScanHush]) is the only one.
     */
    private fun handOverScanMute() {
        if (prefs.scanMuteMigrated) return
        scope.launch {
            if (Upstream.isAlarmRinging(this@GuardService)) return@launch
            val ok = runCatching {
                Upstream.allAlarms(this@GuardService)
                    .filter { it.temporaryMuteDurationInSeconds > 0 && !it.isAlarmRunning }
                    .all { alarm -> Upstream.editAlarmSound(this@GuardService, alarm.alarmId) { it.copy(temporaryMuteDurationInSeconds = 0) } }
            }.getOrDefault(false)
            if (ok) prefs.scanMuteMigrated = true
        }
    }

    /**
     * No alarm stays uneditable for more than [PlusPrefs.alarmEditLockMinutes] before it rings:
     * a long «Bloqueo de cancelación» would keep the alarm out of reach all night.
     */
    fun capCancelLock() {
        val cap = prefs.alarmEditLockMinutes
        scope.launch {
            if (Upstream.isAlarmRinging(this@GuardService)) return@launch
            runCatching {
                Upstream.allAlarms(this@GuardService)
                    .filter { it.isUsingCode && it.cancelLockDurationInMinutes > cap && !it.isAlarmRunning }
                    .forEach { alarm -> Upstream.editAlarmSound(this@GuardService, alarm.alarmId) { it.copy(cancelLockDurationInMinutes = cap) } }
            }
        }
    }

    private fun guardsActive(now: Long) = now - ringingSince < prefs.maxGuardMinutes * 60_000L

    private fun onRingingStarted(now: Long) {
        ringing = true
        ringingSince = now
        prefs.ringingSince = now
        ringingAlarmId = Upstream.ringingAlarmId(this)
        alarmVolumeFloor = -1
        snoozedAlarmId = null
        MorningDiary.log(prefs, "Empieza a sonar" + (ringingAlarmId?.let { " (alarma $it)" } ?: ""), now)
        WakeLog.onRing(prefs, now)
        if (prefs.wakeCheckDueAt > 0 || prefs.wakeCheckDeadline > 0) WakeCheck.cancel(this)
        RoutineEngine.pauseForAlarm(this)
        if (prefs.alarmFlash) AlarmFlash.start(this)
        AlarmGlow.start(this, prefs)
        ScanHush.start(this, prefs)
        AlarmChaos.start(this, prefs)
        RingBar.show(this, prefs)
    }

    private fun onRingingStopped() {
        RingBar.hide()
        ScanHush.stop()
        AlarmChaos.stop()
        AlarmFlash.stop()
        AlarmGlow.stop()
        ringing = false
        val ringStartedAt = ringingSince
        ringingSince = 0L
        prefs.ringingSince = 0L
        val alarmId = ringingAlarmId
        ringingAlarmId = null

        scope.launch {
            // Give upstream a moment to save whether this was a snooze or a dismissal:
            delay(1_500)
            if (Upstream.isAlarmRinging(this@GuardService)) return@launch
            val alarm = alarmId?.let {
                try {
                    Upstream.alarm(this@GuardService, it)
                } catch (_: Throwable) {
                    null
                }
            }
            if (Upstream.isAlarmSnoozed(alarm)) {
                MorningDiary.log(prefs, "Pospuesta")
                WakeLog.onSnooze(prefs)
                snoozedAlarmId = alarmId
                return@launch
            }
            onUp(alarmId, ringStartedAt)
        }
    }

    /** The user got the alarm off for good: log it, plan the wake-up check, start the routine. */
    private fun onUp(alarmId: Long?, ringStartedAt: Long = 0) {
        val firstUp = WakeLog.onDismiss(prefs, ringStartedAt = ringStartedAt)
        MorningDiary.log(prefs, if (firstUp) "Apagada con el código: ¡en pie!" else "Apagada otra vez con el código")
        // The code is only the first half: Despertar keeps ringing until the challenges are done.
        if (com.sweak.qralarm.plus.wake.WakeMission.isActive(prefs)) {
            com.sweak.qralarm.plus.wake.WakeMission.resume(this)
            return
        }
        if (firstUp && com.sweak.qralarm.plus.wake.WakeMission.isEnabled(prefs)) {
            com.sweak.qralarm.plus.wake.WakeMission.start(this, alarmId)
            return
        }
        afterUp(alarmId, firstUp)
    }

    /** The challenges are done: on with the morning as after a plain dismissal. */
    fun afterMission(alarmId: Long?) = afterUp(alarmId, firstUp = true)

    private fun afterUp(alarmId: Long?, firstUp: Boolean) {
        if (alarmId != null) WakeCheck.schedule(this, alarmId)
        val routine = prefs.routineEnabled || prefs.routineActive
        val interrupted = prefs.routineActive && !RoutineEngine.isStale(prefs)
        if (routine && (!firstUp || interrupted)) {
            // Back from a re-ring: straight on with the routine.
            RoutineEngine.resumeOrStart(this, alarmId)
            return
        }
        // The morning's score first; the routine starts when that screen closes (or in 2 min anyway).
        com.sweak.qralarm.plus.wake.GoodMorningActivity.launch(this, withRoutine = routine, alarmId = alarmId)
        if (routine) handler.postDelayed({ com.sweak.qralarm.plus.wake.GoodMorningActivity.startPendingRoutine(this) }, 120_000L)
    }

    /**
     * The guard was stopped (an update, the system) while a morning was being played: if the alarm
     * was switched off meanwhile, that morning still counts. Still snoozed: watch it again.
     */
    private fun recoverMissedMorning() {
        scope.launch {
            delay(3_000)
            if (ringing || Upstream.isAlarmRinging(this@GuardService)) return@launch
            val current = WakeLog.current(prefs) ?: return@launch
            if (current.isUp) return@launch
            val alarms = runCatching { Upstream.allAlarms(this@GuardService) }.getOrNull() ?: return@launch
            alarms.firstOrNull { Upstream.isAlarmSnoozed(it) }?.let {
                snoozedAlarmId = it.alarmId
                MorningDiary.log(prefs, "Sigue pospuesta: vigilando")
                return@launch
            }
            if (alarms.any { it.isAlarmRunning }) return@launch
            val late = System.currentTimeMillis() - current.ringAt > 90 * 60_000L
            MorningDiary.log(prefs, "Se apagó mientras la protección estaba parada: cuenta igual")
            if (late) {
                // Too late for challenges or a good-morning screen: only the morning is counted.
                WakeLog.onDismiss(prefs)
            } else {
                onUp(null, current.ringAt)
            }
        }
    }

    private fun checkSnoozedAlarm() {
        val alarmId = snoozedAlarmId ?: return
        scope.launch {
            val alarm = try {
                Upstream.alarm(this@GuardService, alarmId)
            } catch (_: Throwable) {
                return@launch
            }
            if (ringing || snoozedAlarmId != alarmId) return@launch
            // Upstream marks the alarm running before it clears the snooze, so a snooze that is
            // just starting to ring is not mistaken for a dismissal.
            if (alarm == null || (!Upstream.isAlarmSnoozed(alarm) && !alarm.isAlarmRunning)) {
                snoozedAlarmId = null
                if (!Upstream.isAlarmRinging(this@GuardService)) onUp(alarmId)
            }
        }
    }

    private fun enforceWhileRinging(now: Long) {
        if (prefs.blockVolumeDown && !AlarmGlow.wavesActive) {
            val current = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
            if (alarmVolumeFloor < 0) {
                // Upstream sets its own alarm volume when ringing starts, so read it a bit later:
                if (now - ringingSince > 2_500) alarmVolumeFloor = current
            } else if (current < alarmVolumeFloor) {
                try {
                    audioManager.setStreamVolume(AudioManager.STREAM_ALARM, alarmVolumeFloor, 0)
                } catch (_: SecurityException) {
                    /* no-op */
                }
            }
        }

        if (prefs.blockLeaveAlarm) {
            val foreground = rootInActiveWindow?.packageName?.toString()
            if (foreground != null && foreground != packageName && !isAllowedWhileRinging(foreground)) {
                bringAlarmBack(now)
            }
        }
    }

    private fun bringAlarmBack(now: Long = System.currentTimeMillis()) {
        if (now - lastBringBack < 800) return
        lastBringBack = now
        Upstream.bringAlarmToFront(this)
    }

    /** The phone app stays reachable so an emergency call is always possible. */
    /** The phone or a call screen: never covered or brought back over. */
    fun isCallApp(pkg: String): Boolean = pkg !in SYSTEM_UI_PACKAGES && isAllowedWhileRinging(pkg)

    private fun isAllowedWhileRinging(pkg: String): Boolean {
        if (pkg in SYSTEM_UI_PACKAGES) return true // handled by the window events
        if (pkg.contains("dialer") || pkg.contains("telecom") || pkg.contains("emergency")) return true
        val defaultDialer = try {
            getSystemService(TelecomManager::class.java).defaultDialerPackage
        } catch (_: Throwable) {
            null
        }
        return pkg == defaultDialer
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!::prefs.isInitialized) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: ""
        val now = System.currentTimeMillis()

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (!cls.contains("Toast")) lastWindow = pkg
                if (prefs.calibrateUntil > now) recordCalibration(pkg, cls)

                if (pkg == packageName && cls == Upstream.alarmActivityClassName && !ringing) {
                    wakeTick()
                }
                if (ringing && guardsActive(now)) handleWindowWhileRinging(pkg, cls, now)
                if (cover != null) onWindowWhileCovered(pkg, cls)
                if (!ringing && !cls.contains("Toast")) AppBlocker.enforce(this, prefs, pkg)
                if (!ringing && !cls.contains("Toast") && prefs.isInBlockWindow()) enforceBlockOnForeground()
                if (!ringing && !cls.contains("Toast")) com.sweak.qralarm.plus.focus.AppLimit.check(this, prefs, pkg)
                if (!ringing && !cls.contains("Toast")) checkPause(pkg)
                if (!cls.contains("Toast")) com.sweak.qralarm.plus.focus.AppUsage.onWindow(this, pkg)
                protectAppIfNeeded(pkg, now, force = true)
                checkSite(pkg, now, force = true)
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                protectAppIfNeeded(pkg, now, force = false)
                checkSite(pkg, now, force = false)
            }

            // Split screen, pop-up windows and picture-in-picture:
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> if (now - lastWindowsCheck > 500) {
                lastWindowsCheck = now
                enforceBlockOnForeground()
            }
        }
    }

    /** The last window opened: tells, when the protection goes off, whether Settings was open. */
    private var lastWindow = ""
    private var lastForeground: String? = null

    /** Only an actual foreground transition counts, never a toast, a timer tick or a child window. */
    private fun onForeground(pkg: String) {
        if (pkg in SYSTEM_UI_PACKAGES || pkg == "android" || pkg == lastForeground) return
        lastForeground = pkg
        BlockSchedules.onOpen(prefs, pkg, System.currentTimeMillis()).forEach {
            toast("Modo ${it.name} · ${it.durationMinutes} min")
        }
    }

    private fun checkPause(pkg: String, retries: Int = 3) {
        if (ringing) return
        val front = frontPackage()
        if (front == pkg) onForeground(pkg)
        if (front == null || front == pkg) com.sweak.qralarm.plus.focus.PauseGate.check(this, prefs, pkg)
        // The new foreground window may not have a root yet when its first event arrives.
        if (front != pkg && retries > 0) handler.postDelayed({ checkPause(pkg, retries - 1) }, 150)
    }

    /** The block screen is up, or the user left for an app that is not blocked: the cover goes. */
    private fun onWindowWhileCovered(pkg: String, cls: String) {
        when {
            pkg == packageName && cls == BlockActivity::class.java.name -> hideCover()
            pkg == packageName || pkg == coverPackage || pkg in SYSTEM_UI_PACKAGES -> Unit
            cls.contains("Toast") || cls.contains("Keyboard") || cls.contains("InputMethod") -> Unit
            !AppBlocker.isBlocked(this, prefs, pkg) -> hideCover()
        }
    }

    /** The website of a blocked app in a browser (TikTok on tiktok.com) is blocked like the app. */
    private fun checkSite(pkg: String, now: Long, force: Boolean) {
        if (ringing || pkg == packageName || !prefs.blockEnabled) return
        if (!force && now - lastSiteCheck < 700) return
        lastSiteCheck = now
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        AppBlocker.enforceSite(this, prefs, pkg, root) { performGlobalAction(GLOBAL_ACTION_BACK) }
    }

    private fun handleWindowWhileRinging(pkg: String, cls: String, now: Long) {
        if (!prefs.blockPowerMenu) return
        if (isPowerMenu(pkg, cls)) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            handler.postDelayed({ bringAlarmBack() }, 300)
            toast(getString(R.string.plus_toast_power_blocked))
            return
        }
        if (pkg in SYSTEM_UI_PACKAGES && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        }
    }

    private fun isPowerMenu(pkg: String, cls: String): Boolean {
        if ("$pkg|$cls" in prefs.powerMenuSignatures) return true
        val looksSystem = pkg in SYSTEM_UI_PACKAGES || pkg == "android" || pkg.contains("globalactions")
        val lowerCls = cls.lowercase()
        return looksSystem && POWER_MENU_HINTS.any { lowerCls.contains(it) }
    }

    private fun recordCalibration(pkg: String, cls: String) {
        val candidate = pkg in SYSTEM_UI_PACKAGES || pkg == "android" ||
            pkg.contains("globalactions") || POWER_MENU_HINTS.any { cls.lowercase().contains(it) }
        if (!candidate || pkg == packageName) return
        prefs.powerMenuSignatures = prefs.powerMenuSignatures + "$pkg|$cls"
        prefs.calibrateUntil = 0
        toast(getString(R.string.plus_toast_calibrated))
    }

    /**
     * Around alarm time, sends the user back from screens that would switch the alarm off:
     * this app's info page (force stop, uninstall), the uninstall dialog and this guard's own
     * accessibility page.
     */
    private fun protectAppIfNeeded(pkg: String, now: Long, force: Boolean, retries: Int = 2) {
        if (pkg == packageName) return
        if (!PROTECTED_UI_HINTS.any { pkg.contains(it) }) return
        if (now < prefs.updateExemptUntil) return
        val strict = (ringing && guardsActive(now)) || prefs.isLocked(now)
        if (!strict && !prefs.protectAlways) return
        if (!force && now - lastSettingsCheck < 350) return
        lastSettingsCheck = now

        val root = rootInActiveWindow ?: return
        val guardLabel = getString(R.string.plus_guard_label)
        val appLabel = getString(R.string.plus_app_name)

        val page = root.allText()
        fun has(text: String) = page.contains(text.lowercase())
        val onGuardPage = has(guardLabel)
        // Outside the strict hours only what removes the app: permission pages stay open.
        val danger = if (strict) DANGER_WORDS else REMOVE_WORDS
        val onAppPage = has(appLabel) && (pkg.contains("packageinstaller") || danger.any { has(it) })

        // Setting the clock back would end the blocking hours early or delay the alarm; with
        // USB or wireless debugging a computer could switch the guard off.
        val inSettings = pkg.contains("settings")
        val onClockPage = strict && inSettings && CLOCK_WORDS.any { has(it) }
        val onDebugPage = strict && inSettings && DEBUG_WORDS.any { has(it) }

        if (!(onGuardPage || onAppPage || onClockPage || onDebugPage)) {
            // A page that just opened may still be loading its texts: look once more.
            if (force && retries > 0) {
                handler.postDelayed({
                    if (rootInActiveWindow?.packageName?.toString() == pkg) {
                        protectAppIfNeeded(pkg, System.currentTimeMillis(), force = true, retries = retries - 1)
                    }
                }, if (retries == 2) 700L else 1_500L)
            }
            return
        }
        performGlobalAction(GLOBAL_ACTION_BACK)
        toast(
            when {
                onClockPage -> "La hora no se puede cambiar ahora"
                onDebugPage -> "Opciones de desarrollador bloqueadas ahora"
                else -> getString(R.string.plus_toast_protected)
            }
        )
        if (ringing) handler.postDelayed({ bringAlarmBack() }, 300)
    }

    /**
     * Every text and description on screen, lower-cased. Walks the tree instead of asking the
     * system to search it, because pages made with Compose (app info on Android 14+) do not
     * answer text searches.
     */
    private fun AccessibilityNodeInfo.allText(): String {
        val texts = StringBuilder()
        val pending = ArrayDeque<AccessibilityNodeInfo>().apply { add(this@allText) }
        var budget = 1_500
        while (pending.isNotEmpty() && budget-- > 0) {
            val node = pending.removeLast()
            node.text?.let { texts.append(it).append('\n') }
            node.contentDescription?.let { texts.append(it).append('\n') }
            for (i in 0 until node.childCount) node.getChild(i)?.let(pending::add)
        }
        return texts.toString().lowercase()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!::prefs.isInitialized) return false
        if (!ringing || !prefs.blockVolumeDown) return false
        if (!guardsActive(System.currentTimeMillis())) return false
        return event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
    }

    /** Used by the routine when sending a play key is not enough to start the music. */
    /** Blocks the app in front if it is blocked now (also re-checked shortly after a block). */
    fun enforceBlockOnForeground() {
        if (ringing || !::prefs.isInitialized) return
        val front = rootInActiveWindow?.packageName?.toString()
        front?.let { onForeground(it); AppBlocker.enforce(this, prefs, it) }
        if (!prefs.isInBlockWindow()) return
        // Swipe up and hold (recents): the blocked app stays live behind the overview and keeps
        // playing. Seen just before the launcher came up → its sound stops and the phone goes home.
        val blockedFront = front != null && front != packageName && AppBlocker.isBlocked(this, prefs, front)
        if (blockedFront) {
            lastBlockedFront = front
            lastBlockedFrontAt = System.currentTimeMillis()
        } else if (front != null && front == homePackage() && System.currentTimeMillis() - lastBlockedFrontAt < 20_000L) {
            lastBlockedFrontAt = 0L
            pauseMedia()
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
        // A blocked app may be on screen without being in front: split screen, pop-up or picture-in-picture.
        val visible = try {
            windows
        } catch (_: Throwable) {
            emptyList()
        }
        for (window in visible) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val pkg = window.root?.packageName?.toString() ?: continue
            if (pkg == front || pkg == packageName || !AppBlocker.isBlocked(this, prefs, pkg)) continue
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && window.isInPictureInPictureMode) {
                pauseMedia() // the floating video stops; the block screen covers the rest
            } else {
                performGlobalAction(GLOBAL_ACTION_HOME) // leaves split screen
            }
            handler.postDelayed({ AppBlocker.enforce(this, prefs, pkg) }, 250)
            break
        }
    }

    private var lastBlockedFront: String? = null
    private var lastBlockedFrontAt = 0L
    private var home: String? = null

    /** The launcher (home screen and recents on most phones). */
    private fun homePackage(): String? = home ?: runCatching {
        packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.packageName
    }.getOrNull()?.also { home = it }

    private fun pauseMedia() {
        val audio = getSystemService(AudioManager::class.java) ?: return
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
    }

    fun clickPlayButton(): Boolean {
        val root = rootInActiveWindow ?: return false
        // Walk the whole page (text searches miss Compose screens) and name each node.
        val named = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        val pending = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var budget = 2_000
        while (pending.isNotEmpty() && budget-- > 0) {
            val node = pending.removeFirst()
            (node.contentDescription ?: node.text)?.toString()?.trim()?.lowercase()?.let { named += it to node }
            for (i in 0 until node.childCount) node.getChild(i)?.let(pending::add)
        }
        fun click(node: AccessibilityNodeInfo): Boolean {
            var target: AccessibilityNodeInfo? = node
            while (target != null && !target.isClickable) target = target.parent
            return target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        // The exact label first ("Reproducir"), then the longer ones ("Reproducir episodio…").
        for (label in PLAY_LABELS) {
            named.firstOrNull { it.first == label.lowercase() }?.let { if (click(it.second)) return true }
        }
        val prefixed = named.firstOrNull { (name, _) ->
            PLAY_PREFIXES.any { name.startsWith(it) } && NOT_PLAY_WORDS.none { name.contains(it) }
        }
        return prefixed != null && click(prefixed.second)
    }

    private fun toast(text: String) {
        handler.post { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }
    }

    companion object {
        @Volatile
        var instance: GuardService? = null
            private set

        fun isRunning() = instance != null

        /** Settings changed: apply the blocks to the app in front now, not at the next check. */
        fun poke() {
            val service = instance ?: return
            service.handler.post {
                service.enforceBlockOnForeground()
                service.wakeTick()
            }
        }

        val SYSTEM_UI_PACKAGES = setOf(
            "com.android.systemui",
            "com.oplus.systemui",
            "com.coloros.systemui",
            "com.oneplus.systemui"
        )
        private val POWER_MENU_HINTS = listOf(
            "globalaction", "shutdown", "powermenu", "power_menu", "poweroff", "restartdialog"
        )
        private val PROTECTED_UI_HINTS = listOf(
            "settings", "packageinstaller", "permissioncontroller", "securitypermission",
            "appdetail", "safecenter", "launcher"
        )
        private val DANGER_WORDS = listOf(
            "Forzar detención", "Forzar cierre", "Force stop", "Desinstalar", "Uninstall",
            "Desactivar", "Disable", "Borrar almacenamiento", "Borrar datos", "Clear storage", "Clear data",
            "Alarmas y recordatorios", "Alarms & reminders", "Restringida", "Restricted",
            "Mostrar sobre otras", "Display over other"
        )
        private val REMOVE_WORDS = listOf(
            "Forzar detención", "Forzar cierre", "Force stop", "Desinstalar", "Uninstall",
            "Borrar almacenamiento", "Borrar datos", "Clear storage", "Clear data"
        )
        /** Only on the Date & time page (the System page lists "Date & time" but none of these). */
        private val CLOCK_WORDS = listOf(
            "Zona horaria", "Time zone", "Fecha y hora automáticas", "Automatic date", "Establecer hora automáticamente",
            "Set time automatically", "Usar hora proporcionada por la red", "Use network-provided time"
        )
        private val DEBUG_WORDS = listOf(
            "Depuración por USB", "USB debugging", "Depuración inalámbrica", "Wireless debugging"
        )
        private val PLAY_LABELS = listOf(
            "Reproducir", "Play", "Reproducción aleatoria", "Reproducir aleatoriamente",
            "Shuffle play", "Shuffle"
        )
        private val PLAY_PREFIXES = listOf("reproducir ", "play ")
        private val NOT_PLAY_WORDS = listOf(
            "siguiente", "next", "cola", "queue", "pausa", "pause", "después", "later", "anterior", "previous"
        )

        /** Intent to the system accessibility settings, where the guard is switched on. */
        fun settingsIntent() = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
