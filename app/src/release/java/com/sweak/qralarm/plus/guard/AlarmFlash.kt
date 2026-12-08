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
    private const val BURST = 8
    private var step = 0

    private val blink = object : Runnable {
        override fun run() {
            if (!running) return
            on = !on
            if (available) set(on) else on = false
            if (!on) step++
            val pause = !on && step % BURST == 0
            handler.postDelayed(this, if (pause) 350L else 70L)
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
        running = true
        runCatching { cameras.registerTorchCallback(callback, handler) }
        handler.post(blink)
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(blink)
        if (on) set(false)
        on = false
        manager?.let { runCatching { it.unregisterTorchCallback(callback) } }
        manager = null
    }

    private fun set(enabled: Boolean) {
        val id = cameraId ?: return
        runCatching { manager?.setTorchMode(id, enabled) }.onFailure { available = false }
    }
}
