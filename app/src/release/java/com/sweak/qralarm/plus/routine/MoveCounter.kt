package com.sweak.qralarm.plus.routine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Counts an exercise with the phone's sensors, silently.
 *
 * Squats: the phone, held against the chest, moves down and up with the body. Along gravity
 * that is a push down (−), a long push up (+: stopping at the bottom and rising) and a stop at
 * the top (−). A rep counts only with that whole shape, each push long and strong enough and the
 * rep taking 1–7 s: shaking the phone or tapping it does not count, and neither does tilting it,
 * since only the movement along gravity is read (gravity comes from the gyroscope fusion when
 * the phone has one).
 *
 * Steps: the phone's own step detector.
 */
class MoveCounter(
    private val context: Context,
    private val exercise: Exercise,
    /** Squats: what the sensor notices right now, to see that it is following you. */
    private val onPhase: (SquatDetector.Phase) -> Unit = {},
    private val onCount: (Int) -> Unit
) : SensorEventListener {

    private val manager = context.getSystemService(SensorManager::class.java)
    var count = 0
        private set

    /** False when the phone has no sensor for it (then the step falls back to «Hecho»). */
    val available: Boolean = when (exercise) {
        Exercise.STEPS -> manager?.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR) != null
        Exercise.SQUATS -> manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        Exercise.HAMSTRINGS -> false // counted by camera
        Exercise.PUSHUPS -> manager?.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null
    }

    fun start() {
        val m = manager ?: return
        when (exercise) {
            Exercise.STEPS -> m.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST) }
            Exercise.HAMSTRINGS -> Unit
            Exercise.PUSHUPS -> m.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let {
                nearBelow = it.maximumRange
                m.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST)
            }
            Exercise.SQUATS -> {
                val linear = m.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
                val gravity = m.getDefaultSensor(Sensor.TYPE_GRAVITY)
                if (linear != null && gravity != null) {
                    fused = true
                    m.registerListener(this, linear, SensorManager.SENSOR_DELAY_GAME)
                    m.registerListener(this, gravity, SensorManager.SENSOR_DELAY_GAME)
                } else {
                    m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { m.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
                }
            }
        }
    }

    fun stop() {
        manager?.unregisterListener(this)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_STEP_DETECTOR -> bump()
            Sensor.TYPE_PROXIMITY -> pushupSample(event.values[0], event.timestamp)
            Sensor.TYPE_GRAVITY -> event.values.copyInto(g)
            Sensor.TYPE_LINEAR_ACCELERATION -> squatSample(event.values[0], event.values[1], event.values[2], event.timestamp)
            Sensor.TYPE_ACCELEROMETER -> {
                // No fusion: gravity is the slow part of the accelerometer.
                if (!gReady) { event.values.copyInto(g); gReady = true }
                for (i in 0..2) g[i] = 0.97f * g[i] + 0.03f * event.values[i]
                squatSample(event.values[0] - g[0], event.values[1] - g[1], event.values[2] - g[2], event.timestamp)
            }
        }
    }

    private fun bump() {
        count++
        onCount(count)
    }

    // --- Push-ups ----------------------------------------------------------------------------

    /** The proximity sensor reads "near" below this (most phones: 0 near, max range far). */
    private var nearBelow = 5f
    private var nearSince = -1L
    private var lastRep = 0L

    /**
     * Face (or chest) comes close to the phone on the floor and goes away again: one push-up.
     * It must stay close a moment (not a hand passing over) and reps are at least 0.7 s apart.
     */
    private fun pushupSample(distance: Float, timestamp: Long) {
        val near = distance < nearBelow
        if (near) {
            if (nearSince < 0) nearSince = timestamp
        } else if (nearSince >= 0) {
            val held = (timestamp - nearSince) / 1_000_000L
            nearSince = -1L
            if (held in 150L..4_000L && (timestamp - lastRep) / 1_000_000L > 700L) {
                lastRep = timestamp
                bump()
            }
        }
    }

    // --- Squats ------------------------------------------------------------------------------

    private var fused = false
    private var gReady = false
    private val g = floatArrayOf(0f, 0f, SensorManager.GRAVITY_EARTH)
    private val detector = SquatDetector { bump() }
    private var phase = SquatDetector.Phase.STILL

    private fun squatSample(x: Float, y: Float, z: Float, timestampNs: Long) {
        val norm = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2])
        if (norm < 3f) return
        // Upwards acceleration (gravity points down in the sensor's reading of "up").
        val up = (x * g[0] + y * g[1] + z * g[2]) / norm
        detector.sample(up, timestampNs / 1_000_000L)
        val now = detector.phase
        if (now != phase) {
            phase = now
            onPhase(now)
        }
    }
}

/**
 * The squat shape, from the acceleration along gravity (m/s², up positive) over time (ms).
 * Kept apart from the sensors so its rules are plain to read.
 */
class SquatDetector(private val onRep: () -> Unit) {

    /** For the screen only: the count does not depend on it. */
    enum class Phase(val label: String) {
        STILL("Listo: baja"), DOWN("Bajando"), UP("Subiendo")
    }

    val phase: Phase get() {
        val first = lobes.firstOrNull()?.takeIf { last - lobes.last().end <= MAX_GAP_MS }
        return when {
            first?.sign == -1 && (lobes.size >= 2 || current?.sign == 1) -> Phase.UP
            first?.sign == -1 || current?.sign == -1 -> Phase.DOWN
            else -> Phase.STILL
        }
    }

    private class Lobe(val sign: Int, val start: Long, var end: Long, var area: Float, var peak: Float)

    private var smooth = 0f
    private var last = -1L
    private var current: Lobe? = null
    private val lobes = ArrayList<Lobe>()
    private var lastRepAt = 0L

    private companion object {
        const val START = 0.5f      // a push starts above this (m/s²)
        const val END = 0.2f        // and ends below this
        const val MIN_LOBE_MS = 150L
        const val MIN_DOWN = 0.18f  // speed gained going down / stopping at the top (m/s)
        const val MIN_UP = 0.45f    // speed change at the bottom and rising (m/s)
        const val MIN_REP_MS = 900L
        const val MAX_REP_MS = 7_000L
        const val MAX_GAP_MS = 2_500L
    }

    fun sample(up: Float, timeMs: Long) {
        val dt = if (last < 0) 0f else ((timeMs - last).coerceIn(0, 200)) / 1000f
        last = timeMs
        smooth = 0.75f * smooth + 0.25f * up
        val v = smooth
        val lobe = current
        if (lobe == null) {
            if (abs(v) > START) current = Lobe(if (v > 0) 1 else -1, timeMs, timeMs, abs(v) * dt, abs(v))
            return
        }
        val sameSide = (v > 0) == (lobe.sign > 0)
        if (sameSide && abs(v) > END) {
            lobe.end = timeMs
            lobe.area += abs(v) * dt
            lobe.peak = maxOf(lobe.peak, abs(v))
            return
        }
        close(lobe)
        current = if (!sameSide && abs(v) > START) Lobe(if (v > 0) 1 else -1, timeMs, timeMs, abs(v) * dt, abs(v)) else null
    }

    private fun close(lobe: Lobe) {
        // Too short to be the body moving: a tap or a shake.
        if (lobe.end - lobe.start < MIN_LOBE_MS) return
        val previous = lobes.lastOrNull()
        if (previous != null && (lobe.start - previous.end > MAX_GAP_MS || previous.sign == lobe.sign)) {
            if (previous.sign == lobe.sign && lobe.start - previous.end <= 300L) {
                // The same push, split by a wobble: join it.
                previous.end = lobe.end
                previous.area += lobe.area
                previous.peak = maxOf(previous.peak, lobe.peak)
                check()
                return
            }
            lobes.clear()
        }
        lobes += lobe
        if (lobes.size > 3) lobes.removeAt(0)
        check()
    }

    private fun check() {
        if (lobes.size < 3) return
        val (down, bottom, top) = lobes
        val shape = down.sign < 0 && bottom.sign > 0 && top.sign < 0
        val strong = down.area >= MIN_DOWN && bottom.area >= MIN_UP && top.area >= MIN_DOWN
        val time = top.end - down.start
        if (shape && strong && time in MIN_REP_MS..MAX_REP_MS && top.end - lastRepAt >= MIN_REP_MS) {
            lastRepAt = top.end
            lobes.clear()
            onRep()
        } else if (!shape) {
            lobes.removeAt(0)
        }
    }
}

/**
 * The sound of a MOVE step: it plays until the sensors count a rep, keeps quiet while reps keep
 * coming, and plays again after [IDLE_MS] without one. The step's own song if it has one from the
 * phone, otherwise the alarm tone.
 */
class MoveNudge(private val context: Context, private val step: RoutineStep) {

    private val local = StepPlayer.isLocal(step.mediaLink)
    private var tone: android.media.MediaPlayer? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val replay = Runnable { play() }
    private var stopped = false

    companion object {
        const val IDLE_MS = 12_000L
    }

    fun play() {
        if (stopped) return
        if (local) {
            StepPlayer.play(context, step.mediaLink, step.volumePercent)
            return
        }
        if (!step.nudge) return
        tone?.let { runCatching { if (!it.isPlaying) it.start() }; return }
        val uri = android.media.RingtoneManager.getActualDefaultRingtoneUri(context, android.media.RingtoneManager.TYPE_ALARM)
            ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
            ?: return
        val mp = android.media.MediaPlayer()
        val ok = runCatching {
            mp.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setDataSource(context.applicationContext, uri)
            mp.isLooping = true
            val v = (step.volumePercent / 100f).coerceIn(0.2f, 1f)
            mp.setVolume(v, v)
            mp.setOnPreparedListener { if (!stopped) it.start() }
            mp.prepareAsync()
        }.isSuccess
        if (ok) tone = mp else mp.release()
    }

    /** A rep was counted: quiet now, and again in [IDLE_MS] if no other one comes. */
    fun onRep() {
        if (local) StepPlayer.pause() else runCatching { tone?.takeIf { it.isPlaying }?.pause() }
        handler.removeCallbacks(replay)
        handler.postDelayed(replay, IDLE_MS)
    }

    fun stop() {
        stopped = true
        handler.removeCallbacks(replay)
        tone?.let { runCatching { it.stop() }; it.release() }
        tone = null
    }
}
