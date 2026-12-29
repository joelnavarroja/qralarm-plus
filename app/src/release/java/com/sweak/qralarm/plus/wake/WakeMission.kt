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
import com.sweak.qralarm.plus.mind.Creed
import com.sweak.qralarm.plus.mind.Guide
import com.sweak.qralarm.plus.mind.PracticeActivity
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The code is only the first half of switching the alarm off. After it, Despertar keeps ringing
 * until the wake-up challenges are done: squats counted by the phone, the light on (the light
 * sensor must see it) and cold water on the face (proved with a code stuck by the washbasin).
 *
 * While you do them it goes quiet by itself (after every squat, while scanning), each finished
 * challenge adds [BONUS_SECONDS] to the silence, and there are a few one-minute silences for walking to the light or the bathroom.
 * Leave the screen and it comes back. After [GIVE_UP_MS] it gives up, so it never rings forever.
 */
object WakeMission {

    const val LIGHT_LUX = 40f
    private const val QUIET_AFTER_REP_MS = 12_000L
    /** Extra silence for each finished challenge, on top of what is left. */
    const val BONUS_SECONDS = 30
    private const val SHOW_BONUS_MS = 4_000L
    private const val QUIET_WHILE_SCANNING_MS = 25_000L
    private const val GIVE_UP_MS = 30 * 60_000L
    private const val BRING_BACK_EVERY_MS = 10_000L

    /** Bumped on every change, for the screen. */
    val version = MutableStateFlow(0)

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var player: MediaPlayer? = null
    private val quietTime = QuietTime()
    private var rewardedAt = 0L
    private var lastBroughtBack = 0L
    private var volumeFloor = -1
    private var running = false

    fun squatsNeeded(prefs: PlusPrefs) = prefs.missionSquats.coerceAtLeast(0)
    fun pushupsNeeded(prefs: PlusPrefs) = prefs.missionPushups.coerceAtLeast(0)
    fun hamstringsNeeded(prefs: PlusPrefs) = prefs.missionHamstrings.coerceAtLeast(0)
    /** Cold water on the face: with the washbasin code, scanned there; without one, confirmed after 30 s. */
    fun waterNeeded(prefs: PlusPrefs) = prefs.missionWater
    fun waterHasCode(prefs: PlusPrefs) = !prefs.missionWaterCode.isNullOrBlank()

    fun isEnabled(prefs: PlusPrefs) =
        prefs.missionEnabled &&
            (squatsNeeded(prefs) > 0 || pushupsNeeded(prefs) > 0 || hamstringsNeeded(prefs) > 0 || prefs.missionLight || waterNeeded(prefs) || extrasNeeded(prefs).isNotEmpty())

    fun isActive(prefs: PlusPrefs, now: Long = System.currentTimeMillis()) =
        prefs.missionSince > 0 && now - prefs.missionSince < GIVE_UP_MS

    /** Calm challenges for the mind, done after (or between) the physical ones; quiet while you do them. */
    enum class Extra(val key: String, val title: String, val how: String, val guide: Guide?, val minutes: Int) {
        GRATITUDE("gratitude", "Gratitud", "Escribe tres cosas buenas de ayer o de hoy, por pequeñas que sean.", Guide.GRATITUDE, 4),
        BREATH("breath", "Respirar 1 min", "Un minuto de respiración, con el ritmo en pantalla.", Guide.BREATH, 1),
        MEDITATION("meditation", "Meditar 3 min", "Una meditación corta, con música.", Guide.MEDITATION, 3),
        AFFIRMATIONS("affirmations", "Afirmaciones", "Las tuyas, en grande. Léelas en voz alta.", Guide.AFFIRMATIONS, 3),
        CREED("creed", "Leer mi código", "Tus principios y tu palabra dada, antes de empezar el día.", null, 2),
        GLASS("glass", "Vaso de agua fría", "Llena un vaso de agua fría y bébetelo entero: te hidrata tras la noche y despierta el cuerpo.", null, 1);

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key }
        }
    }

    fun extrasNeeded(prefs: PlusPrefs): List<Extra> = Extra.entries.filter { e ->
        e.key in prefs.missionExtras && (e != Extra.CREED || !Creed.isEmpty(prefs))
    }

    fun allDone(prefs: PlusPrefs) =
        prefs.missionSquatsDone >= squatsNeeded(prefs) &&
            (prefs.missionPushupsSkipped || prefs.missionPushupsDone >= pushupsNeeded(prefs)) &&
            (prefs.missionHamstringsSkipped || prefs.missionHamstringsDone >= hamstringsNeeded(prefs)) &&
            (!prefs.missionLight || prefs.missionLightDone) &&
            (!waterNeeded(prefs) || prefs.missionWaterDone) &&
            extrasNeeded(prefs).all { it.key in prefs.missionExtrasDone }

    fun mutesLeft(prefs: PlusPrefs) = Hush.left(prefs)

    /** «1 min», «30 s», «1 min 30 s». */
    fun muteLabel(seconds: Int) = when {
        seconds < 60 -> "$seconds s"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "${seconds / 60} min ${seconds % 60} s"
    }

    /** Milliseconds of silence left (0 = ringing). */
    fun quietLeft(now: Long = System.currentTimeMillis()) = quietTime.left(now)

    /** A challenge was finished just now: its extra seconds are worth showing. */
    fun justRewarded(now: Long = System.currentTimeMillis()) = now - rewardedAt < SHOW_BONUS_MS

    /** After the alarm is dismissed with its code ([alarmId] null = «Probar»). */
    fun start(context: Context, alarmId: Long?, test: Boolean = false) {
        val prefs = PlusPrefs(context)
        prefs.missionSince = System.currentTimeMillis()
        if (!test) com.sweak.qralarm.plus.stats.MorningDiary.log(prefs, "Empiezan los retos")
        prefs.missionAlarmId = alarmId ?: -1L
        prefs.missionTest = test
        prefs.missionSquatsDone = 0
        prefs.missionPushupsDone = 0
        prefs.missionHamstringsDone = 0
        prefs.missionPushupsSkipped = false
        prefs.missionHamstringsSkipped = false
        prefs.missionLightDone = false
        prefs.missionWaterDone = false
        prefs.missionExtrasDone = emptySet()
        quietTime.clear()
        rewardedAt = 0L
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
            holdWake(context.applicationContext)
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
        if (!Hush.take(prefs)) return false
        quietTime.earn(prefs.missionMuteSeconds * 1000L, System.currentTimeMillis())
        hushNow()
        return true
    }

    /** About to scan the washbasin code: quiet so the camera is not a fight. */
    fun onScanning() = quiet(QUIET_WHILE_SCANNING_MS)

    /** The exercise camera opens: quiet while you place the phone and get into position. */
    fun onCamera() = quiet(QUIET_WHILE_SCANNING_MS)

    /** Off to the washbasin (no code): quiet while you go and come back. */
    fun onWaterStart() = quiet(45_000L)

    fun onSquats(context: Context, total: Int) {
        val prefs = PlusPrefs(context)
        val before = prefs.missionSquatsDone
        if (total <= before) return
        prefs.missionSquatsDone = total
        quiet(QUIET_AFTER_REP_MS)
        if (squatsNeeded(prefs) in (before + 1)..total) reward()
        check(context)
    }

    fun onPushups(context: Context, total: Int) {
        val prefs = PlusPrefs(context)
        val before = prefs.missionPushupsDone
        if (total <= before) return
        prefs.missionPushupsDone = total
        quiet(QUIET_AFTER_REP_MS)
        if (pushupsNeeded(prefs) in (before + 1)..total) reward()
        check(context)
    }

    fun skipPushups(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.missionSince <= 0 || prefs.missionPushupsSkipped) return
        prefs.missionPushupsSkipped = true
        check(context)
    }

    fun onHamstrings(context: Context, total: Int) {
        val prefs = PlusPrefs(context)
        val before = prefs.missionHamstringsDone
        if (total <= before) return
        prefs.missionHamstringsDone = total
        quiet(QUIET_AFTER_REP_MS)
        if (hamstringsNeeded(prefs) in (before + 1)..total) reward()
        check(context)
    }

    fun skipHamstrings(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.missionSince <= 0 || prefs.missionHamstringsSkipped) return
        prefs.missionHamstringsSkipped = true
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
        reward()
        check(context)
    }

    fun onWater(context: Context) {
        val prefs = PlusPrefs(context)
        if (prefs.missionWaterDone) return
        prefs.missionWaterDone = true
        reward()
        check(context)
    }

    /** «Empezar» on a calm challenge: quiet while you do it; the practice screen opens. */
    fun startExtra(context: Context, extra: Extra) {
        quiet((extra.minutes + 1) * 60_000L)
        extra.guide?.let { PracticeActivity.launch(context, it, minutes = extra.minutes.takeIf { _ -> it != Guide.GRATITUDE }) }
    }

    /** A practice finished (from its own screen): the matching challenge is done. */
    fun onPractice(context: Context, guide: Guide) {
        val prefs = PlusPrefs(context)
        if (!isActive(prefs)) return
        val extra = Extra.entries.firstOrNull { it.guide == guide } ?: return
        onExtra(context, extra)
    }

    fun onExtra(context: Context, extra: Extra) {
        val prefs = PlusPrefs(context)
        if (extra.key in prefs.missionExtrasDone) return
        prefs.missionExtrasDone = prefs.missionExtrasDone + extra.key
        if (extra == Extra.CREED) Creed.markRead(prefs)
        quietTime.endLoan()
        reward()
        check(context)
    }

    private fun quiet(ms: Long) {
        quietTime.lend(ms, System.currentTimeMillis())
        hushNow()
    }

    private fun reward() {
        val now = System.currentTimeMillis()
        quietTime.earn(BONUS_SECONDS * 1000L, now)
        rewardedAt = now
        hushNow()
    }

    private fun hushNow() {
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
        if (!test) com.sweak.qralarm.plus.stats.MorningDiary.log(prefs, if (allDone(prefs)) "Retos completados" else "Retos: se acabó el tiempo (30 min)")
        prefs.missionSince = 0L
        version.value++
        if (test) return
        val guard = GuardService.instance
        if (guard != null) guard.afterMission(alarmId) else {
            if (alarmId != null && WakeTrial.active(prefs)) WakeCheck.schedule(context, alarmId)
            GoodMorningActivity.launch(context, prefs.routineEnabled, alarmId)
        }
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
            if (now < quietTime.until || inCall(ctx)) {
                // A call (an emergency one too) always wins: no sound and no coming back over it.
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
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    /** Keeps the 1 s tick alive with the screen off (during a silence), for at most the 30 min. */
    private var wakeLock: android.os.PowerManager.WakeLock? = null

    private fun holdWake(ctx: Context) {
        if (wakeLock?.isHeld == true) return
        wakeLock = runCatching {
            ctx.getSystemService(android.os.PowerManager::class.java)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "despertar:mission")
                .apply { acquire(31 * 60_000L) }
        }.getOrNull()
    }

    private fun inCall(ctx: Context): Boolean {
        val audio = ctx.getSystemService(android.media.AudioManager::class.java)
        val mode = audio?.mode ?: android.media.AudioManager.MODE_NORMAL
        if (mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION ||
            mode == android.media.AudioManager.MODE_RINGTONE
        ) return true
        val front = GuardService.instance?.frontPackage() ?: return false
        return GuardService.instance?.isCallApp(front) == true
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
