package com.sweak.qralarm.plus.guard

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper

/**
 * The camera flash blinks while the alarm rings. It steps aside on its own when the camera is
 * in use (scanning the code turns the flash unit over to the scanner).
 */
object AlarmFlash {

    private val handler = Handler(Looper.getMainLooper())
    private var manager: CameraManager? = null
    private var cameraId: String? = null
    private var on = false
    private var available = true
    private var running = false

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeUnavailable(id: String) {
            if (id == cameraId) available = false
        }

        override fun onTorchModeChanged(id: String, enabled: Boolean) {
            if (id == cameraId) available = true
        }
    }

    /** Strobe: bursts of fast flashes with a short break between them. */
    private const val BURST = 6
    private var step = 0

    /** Failed switches in a row: many phones refuse a torch switched too fast, now and then. */
    private var failures = 0

    private val blink = object : Runnable {
        override fun run() {
            if (!running) return
            if (!available) {
                // The camera is busy (the scanner): try again a bit later.
                on = false
                handler.postDelayed(this, 500L)
                return
            }
            on = !on
            val ok = set(on)
            if (!ok) {
                on = false
                failures++
                // Never give up while it rings: just slow down for a moment.
                handler.postDelayed(this, if (failures < 5) 150L else 600L)
                return
            }
            failures = 0
            if (!on) step++
            // Never regular: flashes of random length, flurries and short breaks at random.
            val delay = when {
                on -> kotlin.random.Random.nextLong(40, 180)
                kotlin.random.Random.nextInt(7) == 0 -> kotlin.random.Random.nextLong(300, 900)
                else -> kotlin.random.Random.nextLong(40, 220)
            }
            handler.postDelayed(this, delay)
        }
    }

    fun start(context: Context) {
        if (running) return
        val cameras = context.getSystemService(CameraManager::class.java) ?: return
        val id = runCatching {
            cameras.cameraIdList.firstOrNull { id ->
                val info = cameras.getCameraCharacteristics(id)
                info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    info.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull() ?: return
        manager = cameras
        cameraId = id
        available = true
        failures = 0
        step = 0
        running = true
        runCatching { cameras.registerTorchCallback(callback, handler) }
        handler.post(blink)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(blink)
        set(false)
        on = false
        manager?.let { runCatching { it.unregisterTorchCallback(callback) } }
        manager = null
    }

    private fun set(enabled: Boolean): Boolean {
        val id = cameraId ?: return false
        val cameras = manager ?: return false
        return runCatching { cameras.setTorchMode(id, enabled) }.isSuccess
    }
}
