package com.sweak.qralarm.plus.wake

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.AlarmChaos
import com.sweak.qralarm.plus.guard.GuardService
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The code is only the first half of switching the alarm off. After it, Despertar keeps ringing
 * until the wake-up challenges are done: squats counted by the phone, the light on (the light
 * sensor must see it) and cold water on the face (proved with a code stuck by the washbasin).
 *
 * While you do them it goes quiet by itself (after every squat, after each challenge, while
 * scanning), and there are a few one-minute silences for walking to the light or the bathroom.
 * Leave the screen and it comes back. After [GIVE_UP_MS] it gives up, so it never rings forever.
 */
object WakeMission {

    const val LIGHT_LUX = 40f
    private const val QUIET_AFTER_REP_MS = 12_000L
    private const val QUIET_AFTER_DONE_MS = 8_000L
    private const val QUIET_WHILE_SCANNING_MS = 25_000L
    private const val GIVE_UP_MS = 30 * 60_000L
    private const val BRING_BACK_EVERY_MS = 10_000L

    /** Bumped on every change, for the screen. */
    val version = MutableStateFlow(0)

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var player: MediaPlayer? = null
    private var quietUntil = 0L
    private var lastBroughtBack = 0L
    private var volumeFloor = -1
    private var running = false

    fun squatsNeeded(prefs: PlusPrefs) = prefs.missionSquats.coerceAtLeast(0)
    fun waterNeeded(prefs: PlusPrefs) = prefs.missionWater && !prefs.missionWaterCode.isNullOrBlank()

    fun isEnabled(prefs: PlusPrefs) =
        prefs.missionEnabled && (squatsNeeded(prefs) > 0 || prefs.missionLight || waterNeeded(prefs))

    fun isActive(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) =
        prefs.missionSince > 0 && now - prefs.missionSince < GIVE_UP_MS

    fun allDone(prefs: PlusPrefs) =
        prefs.missionSquatsDone >= squatsNeeded(prefs) &&
            (!prefs.missionLight || prefs.missionLightDone) &&
            (!waterNeeded(prefs) || prefs.missionWaterDone)

    fun mutesLeft(prefs: PlusPrefs) = (prefs.missionMaxMutes - prefs.missionMutesUsed).coerceAtLeast(0)

    /** «1 min», «30 s», «1 min 30 s». */
    fun muteLabel(seconds: Int) = when {
        seconds < 60 -> "$seconds s"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "${seconds / 60} min ${seconds % 60} s"
    }

    /** Milliseconds of silence left (0 = ringing). */
    fun quietLeft(now: Long = System.currentTimeMillis()) = (quietUntil - now).coerceAtLeast(0)

    /** After the alarm is dismissed with its code ([alarmId] null = «Probar»). */
    fun start(context: Context, alarmId: Long?, test: Boolean = false) {
        val prefs = PlusPrefs(context)
        prefs.missionSince = System.currentTimeMillis()
        prefs.missionAlarmId = alarmId ?: -1L
        prefs.missionTest = test
        prefs.missionSquatsDone = 0
        prefs.missionLightDone = false
        prefs.missionWaterDone = false
        prefs.missionMutesUsed = 0
        quietUntil = 0L
        volumeFloor = -1
        resume(context)
    }

    /** Rings again and shows the challenges (also after the app or the phone restarted). */
    fun resume(context: Context) {
        appContext = context.applicationContext
        val prefs = PlusPrefs(context)
        if (!isActive(prefs)) return
        if (allDone(prefs)) {
            complete(context)
            return
        }
        if (volumeFloor < 0) {
            val audio = context.getSystemService(AudioManager::class.java)
            if (audio != null) {
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                volumeFloor = maxOf(audio.getStreamVolume(AudioManager.STREAM_ALARM), (max * 0.7f).toInt())
            }
        }
        if (!running) {
            running = true
            handler.post(tick)
        }
        open(context)
        version.value++
    }

    fun open(context: Context) {
        lastBroughtBack = System.currentTimeMillis()
        runCatching {
            context.startActivity(
                Intent(context, WakeMissionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }

    /** «Silenciar»: a few per morning, to walk to the light or the bathroom. */
    fun mute(context: Context): Boolean {
        val prefs = PlusPrefs(context)
        if (mutesLeft(prefs) <= 0) return false
        prefs.missionMutesUsed = prefs.missionMutesUsed + 1
        quiet(prefs.missionMuteSeconds * 1000L)
        return true
    }

    /** About to scan the washbasin code: quiet so the camera is not a fight. */
    fun onScanning() = quiet(QUIET_WHILE_SCANNING_MS)

    fun onSquats(context: Context, total: Int) {
        val prefs = PlusPrefs(context)
        if (total <= prefs.missionSquatsDone) return
        prefs.missionSquatsDone = total
        quiet(QUIET_AFTER_REP_MS)
        check(context)
    }

    /** The phone has no sensor to count them: that challenge is skipped. */
    fun skipSquats(context: Context) {
        val prefs = PlusPrefs(context)
        prefs.missionSquatsDone = squatsNeeded(prefs)
        check(context)
    }

    fun onLight(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.missionLightDone) return
        prefs.missionLightDone = true
        quiet(QUIET_AFTER_DONE_MS)
        check(context)
    }

    fun onWater(context: Context) {
        val prefs = PlusPrefs(context)
        prefs.missionWaterDone = true
        quiet(QUIET_AFTER_DONE_MS)
        check(context)
    }

    private fun quiet(ms: Long) {
        quietUntil = maxOf(quietUntil, System.currentTimeMillis() + ms)
        pauseSound()
        version.value++
    }

    private fun check(context: Context) {
        version.value++
        if (allDone(PlusPrefs(context))) complete(context)
    }

    private fun complete(context: Context) {
        val prefs = PlusPrefs(context)
        val alarmId = prefs.missionAlarmId.takeIf { it >= 0 }
        val test = prefs.missionTest
        stopSound()
        prefs.missionSince = 0L
        version.value++
        if (test) return
        val guard = GuardService.instance
        if (guard != null) guard.afterMission(alarmId) else GoodMorningActivity.launch(context, prefs.routineEnabled, alarmId)
    }

    private val tick = object : Runnable {
        override fun run() {
            val ctx = appContext ?: return stop()
            val prefs = PlusPrefs(ctx)
            val now = System.currentTimeMillis()
            if (prefs.missionSince == 0L) return stop()
            if (!isActive(prefs, now)) {
                complete(ctx) // gave up: never rings forever
                return stop()
            }
            if (allDone(prefs)) { // also when the challenges were eased in the settings
                complete(ctx)
                return stop()
            }
            if (now < quietUntil) {
                pauseSound()
            } else {
                playSound(ctx, prefs)
                keepVolume(ctx)
                // Left the challenges? They come back.
                val guard = GuardService.instance
                if (guard != null && now - lastBroughtBack > BRING_BACK_EVERY_MS &&
                    guard.frontPackage().let { it != null && it != ctx.packageName }
                ) open(ctx)
            }
            version.value++
            handler.postDelayed(this, 1_000L)
        }
    }

    private fun stop() {
        running = false
        handler.removeCallbacks(tick)
        stopSound()
    }

    private fun playSound(ctx: Context, prefs: PlusPrefs) {
        val p = player ?: AlarmChaos.player(ctx, AlarmChaos.Tone.of(prefs.alarmSecondTone))?.also { player = it }
        runCatching { if (p != null && !p.isPlaying) p.start() }
    }

    private fun pauseSound() {
        runCatching { player?.takeIf { it.isPlaying }?.pause() }
    }

    private fun stopSound() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    private fun keepVolume(ctx: Context) {
        if (volumeFloor < 0) return
        val audio = ctx.getSystemService(AudioManager::class.java) ?: return
        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) < volumeFloor) {
            runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, volumeFloor, 0) }
        }
    }
}
