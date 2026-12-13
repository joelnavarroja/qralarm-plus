package com.sweak.qralarm.plus.guard

import android.content.Context
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import kotlin.random.Random

/**
 * «Detener» opens the camera to scan the code: from that moment the alarm sound stops for a few
 * seconds (Despertar's own setting, 0–15 s), while the phone keeps buzzing in random bursts so
 * you do not lie back down. Then the alarm rings again until the code is scanned. The flash
 * blinks whenever the camera leaves it free.
 */
object ScanHush {

    private val handler = Handler(Looper.getMainLooper())
    private var cameras: CameraManager? = null
    private var vibrator: Vibrator? = null
    private var armedAt = 0L
    private var used = false
    private var buzzUntil = 0L

    private val callback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            // Ignore cameras already busy when the alarm started (reported right on registering).
            if (System.currentTimeMillis() - armedAt < 1_500L) return
            onScanOpened()
        }
    }

    private var context: Context? = null
    private var seconds = 0

    fun start(context: Context, prefs: PlusPrefs) {
        stop()
        seconds = prefs.scanMuteSeconds
        if (seconds <= 0) return
        val manager = context.getSystemService(CameraManager::class.java) ?: return
        this.context = context.applicationContext
        cameras = manager
        armedAt = System.currentTimeMillis()
        used = false
        runCatching { manager.registerAvailabilityCallback(callback, handler) }
    }

    fun stop() {
        cameras?.let { runCatching { it.unregisterAvailabilityCallback(callback) } }
        cameras = null
        handler.removeCallbacksAndMessages(null)
        vibrator?.cancel()
        vibrator = null
        buzzUntil = 0
        context = null
    }

    private fun onScanOpened() {
        if (used || RingBar.isMuted()) return
        val ctx = context ?: return
        used = true
        Upstream.muteRingingFor(ctx, seconds)
        AlarmChaos.hush(seconds)
        buzzUntil = System.currentTimeMillis() + seconds * 1000L
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        }
        handler.post(buzz)
    }

    /** Random bursts: never a rhythm the body gets used to. */
    private val buzz = object : Runnable {
        override fun run() {
            val left = buzzUntil - System.currentTimeMillis()
            if (left <= 0) return
            val on = Random.nextLong(120, 600)
            val off = Random.nextLong(150, 900)
            val effect = VibrationEffect.createOneShot(on, Random.nextInt(120, 256))
            val v = vibrator ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
            handler.postDelayed(this, minOf(on + off, left))
        }
    }
}
