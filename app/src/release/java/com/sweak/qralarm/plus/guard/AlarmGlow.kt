package com.sweak.qralarm.plus.guard

import android.content.Context
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import com.sweak.qralarm.plus.PlusPrefs
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * While the alarm rings: the screen brightness rises from dim to full and then pulses, like a
 * sunrise that will not let you be; the alarm volume swells and ebbs in waves. The brightness
 * comes from a tiny invisible overlay of the guard (an accessibility overlay may set it).
 */
object AlarmGlow {

    private val handler = Handler(Looper.getMainLooper())
    private var windows: WindowManager? = null
    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var audio: AudioManager? = null
    private var startedAt = 0L
    private var originalVolume = -1
    private var lastVolume = -1
    private var running = false

    /** True while the volume waves run: the guard's "no lowering" floor steps aside for them. */
    @Volatile var wavesActive = false
        private set

    private const val RISE_MS = 45_000L
    private const val PULSE_MS = 2_400.0
    private const val WAVE_MS = 8_000.0

    private val loop = object : Runnable {
        override fun run() {
            if (!running) return
            val t = System.currentTimeMillis() - startedAt
            params?.let { p ->
                p.screenBrightness = brightnessAt(t)
                runCatching { windows?.updateViewLayout(view, p) }
            }
            if (wavesActive) audio?.let { a ->
                val max = a.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                // Between 70 % and full: a swell every 8 s, never quiet enough to fall back asleep.
                val level = (max * (0.85 + 0.15 * sin(2 * PI * t / WAVE_MS))).roundToInt().coerceIn(1, max)
                if (level != lastVolume) {
                    runCatching { a.setStreamVolume(AudioManager.STREAM_ALARM, level, 0) }
                    lastVolume = level
                }
            }
            handler.postDelayed(this, 120L)
        }
    }

    /** Dim to full over 45 s (eased), then a slow pulse between 40 % and full. */
    private fun brightnessAt(t: Long): Float {
        if (t < RISE_MS) {
            val x = t.toFloat() / RISE_MS
            return (0.05f + 0.95f * x * x).coerceIn(0.05f, 1f)
        }
        val phase = ((t - RISE_MS) / PULSE_MS) * 2 * PI
        return (0.7f + 0.3f * sin(phase).toFloat()).coerceIn(0.4f, 1f)
    }

    fun start(context: Context, prefs: PlusPrefs) {
        if (running) return
        running = true
        startedAt = System.currentTimeMillis()
        if (prefs.alarmBrightness) addOverlay(context)
        if (prefs.alarmVolumeWaves) {
            audio = context.getSystemService(AudioManager::class.java)
            originalVolume = audio?.getStreamVolume(AudioManager.STREAM_ALARM) ?: -1
            lastVolume = -1
            wavesActive = audio != null
        }
        handler.post(loop)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(loop)
        view?.let { v -> runCatching { windows?.removeView(v) } }
        view = null
        params = null
        windows = null
        if (wavesActive && originalVolume >= 0) {
            runCatching { audio?.setStreamVolume(AudioManager.STREAM_ALARM, originalVolume, 0) }
        }
        wavesActive = false
        audio = null
        originalVolume = -1
    }

    private fun addOverlay(context: Context) {
        val wm = context.getSystemService(WindowManager::class.java) ?: return
        val v = View(context)
        val p = WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply { screenBrightness = 0.05f }
        if (runCatching { wm.addView(v, p) }.isSuccess) {
            windows = wm
            view = v
            params = p
        }
    }
}
