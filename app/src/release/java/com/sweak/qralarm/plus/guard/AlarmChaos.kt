package com.sweak.qralarm.plus.guard

import android.content.Context
import android.graphics.PixelFormat
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.view.WindowManager
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import kotlin.random.Random

/**
 * While the alarm rings, everything goes wild so the body cannot get used to it:
 *  - the phone vibrates in random, irregular bursts (never a rhythm);
 *  - the screen flashes random colours over the alarm (touches go through);
 *  - after a while the sound changes: QRAlarm's tone is silenced and a harsher second tone
 *    takes over.
 * When the camera opens (scanning the code) the screen flashes stop, so the scanner is visible.
 */
object AlarmChaos {

    /** The second tones on offer: QRAlarm's own sounds or the phone's alarm. */
    enum class Tone(val key: String, val label: String) {
        AIR_HORN("air_horn", "Bocina"),
        ALARM_CLOCK("alarm_clock", "Despertador de campana"),
        CLASSIC("classic_alarm", "Alarma clásica"),
        ROOSTER("rooster", "Gallo"),
        PHONE("phone", "La alarma del móvil");

        companion object {
            fun of(key: String?) = entries.firstOrNull { it.key == key } ?: AIR_HORN
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var startedAt = 0L
    private var context: Context? = null

    // --- Vibration ----------------------------------------------------------------------------

    private var vibrator: Vibrator? = null

    private val buzz = object : Runnable {
        override fun run() {
            if (!running) return
            val v = vibrator ?: return
            // Sometimes a short stab, sometimes a long one; sometimes a quick double.
            val on = when (Random.nextInt(4)) {
                0 -> Random.nextLong(40, 120)
                1 -> Random.nextLong(150, 400)
                else -> Random.nextLong(400, 1_100)
            }
            val off = Random.nextLong(60, 750)
            val effect = VibrationEffect.createOneShot(on, Random.nextInt(90, 256))
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                }
            }
            handler.postDelayed(this, on + off)
        }
    }

    // --- Screen -------------------------------------------------------------------------------

    private var windows: WindowManager? = null
    private var overlay: View? = null
    private var cameras: CameraManager? = null
    @Volatile private var cameraBusy = false

    private val cameraCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            cameraBusy = true
            overlay?.alpha = 0f
        }

        override fun onCameraAvailable(cameraId: String) {
            cameraBusy = false
        }
    }

    private val colors = intArrayOf(
        0xFFFF1744.toInt(), 0xFFFFEA00.toInt(), 0xFF00E5FF.toInt(), 0xFFFFFFFF.toInt(),
        0xFFD500F9.toInt(), 0xFF76FF03.toInt(), 0xFFFF9100.toInt(), 0xFF2979FF.toInt()
    )

    private val strobe = object : Runnable {
        var lit = false
        override fun run() {
            if (!running) return
            val view = overlay ?: return
            // A soft start: the first 15 s are only the sunrise brightness.
            if (cameraBusy || System.currentTimeMillis() - startedAt < 15_000L) {
                view.alpha = 0f
                lit = false
                handler.postDelayed(this, 300L)
                return
            }
            lit = !lit
            if (lit) {
                view.setBackgroundColor(colors[Random.nextInt(colors.size)])
                view.alpha = Random.nextDouble(0.35, 0.75).toFloat()
                handler.postDelayed(this, Random.nextLong(50, 220))
            } else {
                view.alpha = 0f
                // Bursts and silences: a flurry of flashes, then a breath, at random.
                handler.postDelayed(this, if (Random.nextInt(6) == 0) Random.nextLong(500, 1_400) else Random.nextLong(40, 260))
            }
        }
    }

    private fun addOverlay(ctx: Context) {
        val wm = ctx.getSystemService(WindowManager::class.java) ?: return
        val v = View(ctx).apply { alpha = 0f }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        if (runCatching { wm.addView(v, p) }.isSuccess) {
            windows = wm
            overlay = v
        }
        cameras = ctx.getSystemService(CameraManager::class.java)?.also {
            runCatching { it.registerAvailabilityCallback(cameraCallback, handler) }
        }
        // Cameras already in use are reported right away: start from "free".
        handler.postDelayed({ cameraBusy = false }, 800L)
    }

    // --- Second tone --------------------------------------------------------------------------

    private var player: MediaPlayer? = null
    private var hushedUntil = 0L
    private var switchAfterMs = 0L
    private var tone = Tone.AIR_HORN
    private var firstTone = Tone.AIR_HORN

    private val escalate = object : Runnable {
        override fun run() {
            if (!running) return
            val ctx = context ?: return
            val now = System.currentTimeMillis()
            if (now - startedAt >= switchAfterMs) {
                // QRAlarm's own tone stays silent (renewed before it would come back) …
                Upstream.muteRingingFor(ctx, 20)
                // … and the tones take turns: the chosen one, then the next every same stretch.
                val stage = ((now - startedAt - switchAfterMs) / switchAfterMs).toInt()
                val wanted = Tone.entries[(firstTone.ordinal + stage) % Tone.entries.size]
                if (wanted != tone) {
                    player?.let { runCatching { it.stop() }; it.release() }
                    player = null
                    tone = wanted
                }
                val p = player ?: startPlayer(ctx).also { player = it }
                if (p != null) {
                    if (now < hushedUntil) { if (p.isPlaying) p.pause() } else if (!p.isPlaying) p.start()
                }
                handler.postDelayed(this, 1_000L)
            } else {
                handler.postDelayed(this, (switchAfterMs - (now - startedAt)).coerceIn(200L, 5_000L))
            }
        }
    }

    private fun startPlayer(ctx: Context): MediaPlayer? = player(ctx, tone)

    /** A looping, prepared (not started) alarm player for [tone]. */
    fun player(ctx: Context, tone: Tone): MediaPlayer? {
        val uri = when (tone) {
            Tone.PHONE -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            Tone.AIR_HORN -> raw(ctx, R.raw.air_horn)
            Tone.ALARM_CLOCK -> raw(ctx, R.raw.alarm_clock)
            Tone.CLASSIC -> raw(ctx, R.raw.classic_alarm)
            Tone.ROOSTER -> raw(ctx, R.raw.rooster)
        } ?: return null
        return runCatching {
            MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(ctx, uri)
                isLooping = true
                prepare()
            }
        }.getOrNull()
    }

    private fun raw(ctx: Context, id: Int): Uri = Uri.parse("android.resource://${ctx.packageName}/$id")

    // --- Lifecycle ----------------------------------------------------------------------------

    fun start(ctx: Context, prefs: PlusPrefs) {
        if (running) return
        running = true
        context = ctx.applicationContext
        startedAt = System.currentTimeMillis()
        hushedUntil = 0L
        if (prefs.alarmRandomVibration) {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Vibrator::class.java)
            }
            handler.postDelayed(buzz, 1_500L)
        }
        if (prefs.alarmScreenStrobe) {
            addOverlay(ctx)
            handler.post(strobe)
        }
        if (prefs.alarmSecondToneAfterSeconds > 0) {
            tone = Tone.of(prefs.alarmSecondTone)
            firstTone = tone
            switchAfterMs = prefs.alarmSecondToneAfterSeconds * 1000L
            handler.postDelayed(escalate, 1_000L)
        }
    }

    /** Scanning the code mutes the alarm for a moment: the second tone too. */
    fun hush(seconds: Int) {
        hushedUntil = System.currentTimeMillis() + seconds * 1000L
        player?.let { if (it.isPlaying) it.pause() }
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(buzz)
        handler.removeCallbacks(strobe)
        handler.removeCallbacks(escalate)
        runCatching { vibrator?.cancel() }
        vibrator = null
        overlay?.let { v -> runCatching { windows?.removeView(v) } }
        overlay = null
        windows = null
        cameras?.let { runCatching { it.unregisterAvailabilityCallback(cameraCallback) } }
        cameras = null
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        context = null
    }
}
