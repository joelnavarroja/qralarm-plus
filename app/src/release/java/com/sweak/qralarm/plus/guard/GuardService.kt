package com.sweak.qralarm.plus.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.routine.NightRoutine
import com.sweak.qralarm.plus.routine.RoutineEngine
import com.sweak.qralarm.plus.sleep.Bedtime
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

    private val tick = object : Runnable {
        override fun run() {
            onTick()
            handler.postDelayed(this, if (ringing) 700L else 15_000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = PlusPrefs(this)
        audioManager = getSystemService(AudioManager::class.java)
        // A ringing state saved before the service (or the phone) stopped is stale:
        if (!Upstream.isAlarmRinging(this)) prefs.ringingSince = 0L
        prefs.bedtimeScheduledFor = -1L // reminders do not survive a reboot or an update
        UpdateScheduler.ensureScheduled(this)
        handler.post(tick)
    }

    override fun onDestroy() {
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
        enforceBlockOnForeground()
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
                if (next != prefs.bedtimeScheduledFor) {
                    Bedtime.reschedule(this@GuardService, next)
                    NightRoutine.reschedule(this@GuardService, next)
                }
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
        WakeLog.onRing(prefs, now)
        if (prefs.wakeCheckDueAt > 0 || prefs.wakeCheckDeadline > 0) WakeCheck.cancel(this)
        RoutineEngine.pauseForAlarm(this)
    }

    private fun onRingingStopped() {
        ringing = false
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
                WakeLog.onSnooze(prefs)
                snoozedAlarmId = alarmId
                return@launch
            }
            onUp(alarmId)
        }
    }

    /** The user got the alarm off for good: log it, plan the wake-up check, start the routine. */
    private fun onUp(alarmId: Long?) {
        WakeLog.onDismiss(prefs)
        if (alarmId != null) WakeCheck.schedule(this, alarmId)
        if (prefs.routineEnabled || prefs.routineActive) RoutineEngine.resumeOrStart(this, alarmId)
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
        if (prefs.blockVolumeDown) {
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
                if (prefs.calibrateUntil > now) recordCalibration(pkg, cls)

                if (pkg == packageName && cls == Upstream.alarmActivityClassName && !ringing) {
                    wakeTick()
                }
                if (ringing && guardsActive(now)) handleWindowWhileRinging(pkg, cls, now)
                if (!ringing && !cls.contains("Toast")) AppBlocker.enforce(this, prefs, pkg)
                protectAppIfNeeded(pkg, now, force = true)
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> protectAppIfNeeded(pkg, now, force = false)
        }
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
    private fun protectAppIfNeeded(pkg: String, now: Long, force: Boolean) {
        if (pkg == packageName || !prefs.protectApp) return
        if (!PROTECTED_UI_HINTS.any { pkg.contains(it) }) return
        if (now < prefs.updateExemptUntil) return
        if (!ringing && !prefs.isInProtectionWindow(now)) return
        if (!force && now - lastSettingsCheck < 350) return
        lastSettingsCheck = now

        val root = rootInActiveWindow ?: return
        val guardLabel = getString(R.string.plus_guard_label)
        val appLabel = getString(R.string.plus_app_name)

        val onGuardPage = root.hasText(guardLabel)
        val onAppPage = root.hasText(appLabel) &&
            (pkg.contains("packageinstaller") || DANGER_WORDS.any { root.hasText(it) })

        if (onGuardPage || onAppPage) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            toast(getString(R.string.plus_toast_protected))
            if (ringing) handler.postDelayed({ bringAlarmBack() }, 300)
        }
    }

    private fun AccessibilityNodeInfo.hasText(text: String): Boolean =
        findAccessibilityNodeInfosByText(text).isNotEmpty()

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
        if (!ringing) rootInActiveWindow?.packageName?.toString()?.let { AppBlocker.enforce(this, prefs, it) }
    }

    fun clickPlayButton(): Boolean {
        val root = rootInActiveWindow ?: return false
        for (label in PLAY_LABELS) {
            val nodes = root.findAccessibilityNodeInfosByText(label)
            val exact = nodes.firstOrNull { node ->
                val name = (node.contentDescription ?: node.text)?.toString()?.trim() ?: ""
                name.equals(label, ignoreCase = true)
            } ?: continue
            var target: AccessibilityNodeInfo? = exact
            while (target != null && !target.isClickable) target = target.parent
            if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return true
        }
        return false
    }

    private fun toast(text: String) {
        handler.post { Toast.makeText(this, text, Toast.LENGTH_SHORT).show() }
    }

    companion object {
        @Volatile
        var instance: GuardService? = null
            private set

        fun isRunning() = instance != null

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
            "Desactivar", "Disable"
        )
        private val PLAY_LABELS = listOf(
            "Reproducir", "Play", "Reproducción aleatoria", "Reproducir aleatoriamente",
            "Shuffle play", "Shuffle"
        )

        /** Intent to the system accessibility settings, where the guard is switched on. */
        fun settingsIntent() = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
