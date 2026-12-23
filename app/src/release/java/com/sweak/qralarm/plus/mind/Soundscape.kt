package com.sweak.qralarm.plus.mind

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * The practices' sound, made on the phone (no recordings, no robot voice): a singing bowl to start
 * and end, a soft background (rain, sea or a warm drone) and gentle vibrations that lead the
 * breath with the eyes closed.
 */
object Soundscape {

    private const val RATE = 44_100

    /**
     * Background sounds. Most are real recordings (CC0 or public domain, see [Track]), downloaded
     * the first time and kept; until then, or offline, the old generated sound plays instead.
     * Saved by ordinal: new ones only ever go at the end.
     */
    enum class Ambient(val label: String, val track: Track? = null) {
        NONE("Silencio"),
        RAIN("Lluvia", Track("rain", "https://cdn.freesound.org/previews/399/399072_3710957-hq.mp3")),
        SEA("Mar", Track("sea", "https://cdn.freesound.org/previews/578/578524_5487341-hq.mp3")),
        DRONE("Ambiente", Track("ambient", "https://cdn.freesound.org/previews/455/455855_7038073-hq.mp3")),
        FLUTE("Coro suave", Track("choir", "https://cdn.freesound.org/previews/808/808032_11532701-hq.mp3")),
        PIANO("Piano · Satie", Track("satie", "https://upload.wikimedia.org/wikipedia/commons/transcoded/9/90/Erik_Satie_-_gymnopedies_-_la_1_ere._lent_et_douloureux.ogg/Erik_Satie_-_gymnopedies_-_la_1_ere._lent_et_douloureux.ogg.mp3")),
        BOWLS("Cuencos tibetanos", Track("bowls", "https://cdn.freesound.org/previews/697/697041_847303-hq.mp3")),
        SONG("Tu música"),
        FOREST("Bosque al amanecer", Track("forest", "https://cdn.freesound.org/previews/554/554513_7241289-hq.mp3")),
        LOFI("Lo-fi para concentrarte", Track("lofi", "https://cdn.freesound.org/previews/678/678119_13511351-hq.mp3")),
        PIANO2("Piano · Clair de lune", Track("debussy", "https://upload.wikimedia.org/wikipedia/commons/transcoded/b/be/Clair_de_lune_%28Claude_Debussy%29_Suite_bergamasque.ogg/Clair_de_lune_%28Claude_Debussy%29_Suite_bergamasque.ogg.mp3")),
        LOFI2("Lo-fi piano", Track("lofi_piano", "https://cdn.freesound.org/previews/688/688675_10859468-hq.mp3")),
        MORNING("Grieg · La mañana", Track("grieg", "https://upload.wikimedia.org/wikipedia/commons/1/1a/Musopen_-_Morning.ogg"));

        /** Without a generated fallback: silent until downloaded (needs the internet once). */
        val recordedOnly: Boolean get() = ordinal > SONG.ordinal
    }

    /**
     * A recording kept in the app's files. Sources (all CC0 / public domain): Freesound users
     * Snoopy20111, SamsterBirdies, Andrewkn, deadrobotmusic, Headphaze, BurghRecords, noel.wav, ZHRØ;
     * Musopen / Wikimedia Commons (Satie by Robin Alciatore, Debussy by Laurens Goedhart, Grieg).
     */
    class Track(val key: String, val url: String) {
        fun file(context: Context) = java.io.File(java.io.File(context.filesDir, "sounds").apply { mkdirs() }, "$key.audio")
        fun ready(context: Context) = file(context).let { it.exists() && it.length() > 50_000 }
    }

    private val downloading = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Downloads [track] in the background (once at a time); [then] runs on success. */
    fun download(context: Context, track: Track, then: (() -> Unit)? = null) {
        val app = context.applicationContext
        if (track.ready(app) || !downloading.add(track.key)) return
        Thread {
            try {
                val part = java.io.File(track.file(app).path + ".part")
                val connection = java.net.URL(track.url).openConnection() as java.net.HttpURLConnection
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("User-Agent", "Despertar/1.0 (Android)")
                connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
                if (connection.responseCode == 200 && part.length() > 50_000 && part.renameTo(track.file(app))) then?.invoke()
                else part.delete()
            } catch (_: Throwable) {
            } finally {
                downloading.remove(track.key)
            }
        }.start()
    }

    /** On an unmetered network, fetch every recording so they also play offline later. */
    fun prefetch(context: Context) {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return
        // Only a nice-to-have: whatever the system answers, it must never stop a wake-up challenge.
        if (runCatching { cm.isActiveNetworkMetered }.getOrDefault(true)) return
        Ambient.entries.mapNotNull { it.track }.forEach { download(context, it) }
    }

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    // --- Singing bowl --------------------------------------------------------------------------

    @Volatile private var bowlPcm: ShortArray? = null

    /** A struck bowl: a few inharmonic partials, slightly detuned so they beat, fading for ~7 s. */
    private fun renderBowl(): ShortArray {
        val seconds = 7.0
        val n = (RATE * seconds).toInt()
        val base = 220.0
        // (ratio, level, decay seconds)
        val partials = listOf(Triple(1.0, 1.0, 3.2), Triple(2.71, 0.45, 2.2), Triple(5.15, 0.18, 1.2), Triple(8.4, 0.07, 0.7))
        val out = ShortArray(n)
        for (i in 0 until n) {
            val t = i / RATE.toDouble()
            var v = 0.0
            for ((ratio, level, decay) in partials) {
                val f = base * ratio
                v += level * exp(-t / decay) * (sin(2 * PI * f * t) + 0.6 * sin(2 * PI * (f + 1.3) * t))
            }
            val attack = (t / 0.008).coerceAtMost(1.0)
            out[i] = (v * attack * 0.22 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    /** Warms the bowl up (it takes a moment to make). */
    fun prepare() {
        if (bowlPcm == null) Thread { bowlPcm = renderBowl() }.start()
    }

    fun bowl(volume: Float = 0.8f) {
        Thread {
            val pcm = bowlPcm ?: renderBowl().also { bowlPcm = it }
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.setVolume(volume)
                track.play()
                Thread.sleep(7_500)
                track.release()
            }
        }.start()
    }

    /** A short, bright fanfare for a reward: a rising arpeggio and a held chord, bell-like. */
    fun fanfare() {
        Thread {
            val notes = listOf(0.0 to 293.66, 0.16 to 369.99, 0.32 to 440.0, 0.48 to 587.33, 0.75 to 739.99)
            val chordAt = 1.05
            val chord = listOf(293.66, 369.99, 440.0, 587.33, 880.0)
            val seconds = 4.5
            val n = (RATE * seconds).toInt()
            val pcm = ShortArray(n)
            for (i in 0 until n) {
                val t = i / RATE.toDouble()
                var v = 0.0
                for ((at, f) in notes) {
                    val age = t - at
                    if (age < 0) continue
                    val env = (age / 0.005).coerceAtMost(1.0) * exp(-age / 0.45)
                    v += env * (sin(2 * PI * f * age) * 0.5 + sin(2 * PI * f * 2 * age) * 0.18 * exp(-age / 0.2) + sin(2 * PI * f * 3.01 * age) * 0.08 * exp(-age / 0.12))
                }
                val age = t - chordAt
                if (age >= 0) {
                    val env = (age / 0.02).coerceAtMost(1.0) * exp(-age / 1.3)
                    for (f in chord) v += env * (sin(2 * PI * f * age) * 0.22 + sin(2 * PI * (f + 0.7) * age) * 0.12)
                }
                pcm[i] = (v * 0.28 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
            }
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep((seconds * 1000).toLong() + 300)
                track.release()
            }
        }.start()
    }

    // --- Background ----------------------------------------------------------------------------

    @Volatile private var running: Thread? = null
    @Volatile private var stopRequested = false
    private var player: android.media.MediaPlayer? = null

    /** Starts the background sound (fading in), replacing the one playing. [song]: the user's own, for [Ambient.SONG]. */
    fun startAmbient(context: Context, ambient: Ambient, song: String? = null) {
        stopAmbient()
        when (ambient) {
            Ambient.NONE -> return
            Ambient.SONG -> {
                val uri = song?.let { android.net.Uri.parse(it) } ?: return
                startPlayer(context, uri)
                return
            }
            else -> Unit
        }
        val track = ambient.track
        if (track != null) {
            if (track.ready(context)) {
                startPlayer(context, android.net.Uri.fromFile(track.file(context)))
                prefetch(context)
                return
            }
            // First time: fetch it and switch to the recording as soon as it is here.
            val wanted = ++generation
            download(context, track) {
                handler.post { if (generation == wanted && player == null) startAmbient(context, ambient, song) }
            }
            if (ambient.recordedOnly) return
        }
        stopRequested = false
        val thread = Thread { playAmbient(ambient) }.apply { priority = Thread.MAX_PRIORITY }
        running = thread
        thread.start()
    }

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    /** Bumped by every start and stop: a download finishing late only switches the sound still wanted. */
    @Volatile private var generation = 0

    /** A looping recording, fading in over ~3 s. */
    private fun startPlayer(context: Context, uri: android.net.Uri) {
        player = runCatching {
            android.media.MediaPlayer().apply {
                setAudioAttributes(attributes)
                setDataSource(context.applicationContext, uri)
                isLooping = true
                setVolume(0f, 0f)
                prepare()
                start()
            }
        }.getOrNull()
        val p = player ?: return
        for (step in 1..15) handler.postDelayed({ if (player === p) runCatching { (0.7f * step / 15).let { p.setVolume(it, it) } } }, step * 200L)
    }

    fun stopAmbient() {
        generation++
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        stopRequested = true
        running?.join(1_500)
        running = null
    }

    /** One note of the generated music: a flute, a soft piano or a bowl. */
    private class Voice(val freq: Double, val start: Long, val length: Long, val kind: Ambient) {
        var p1 = 0.0
        var p2 = 0.0
        var p3 = 0.0
    }

    /** D minor pentatonic over two octaves: it never sounds wrong, whatever note comes next. */
    private val SCALE = doubleArrayOf(146.83, 174.61, 196.0, 220.0, 261.63, 293.66, 349.23, 392.0, 440.0, 523.25, 587.33)

    private fun playAmbient(ambient: Ambient) {
        val chunk = RATE / 10
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(chunk * 2 * 4)
                .build()
        }.getOrNull() ?: return
        track.play()
        val buffer = ShortArray(chunk)
        val random = Random(System.nanoTime())
        var brown = 0.0
        var smooth = 0.0
        var sample = 0L
        var gain = 0.0 // fades in over ~4 s, out over ~1 s
        val voices = ArrayList<Voice>()
        var nextNoteAt = RATE * 2L
        var lastIndex = 5
        var padPhase1 = 0.0
        var padPhase2 = 0.0
        val twoPi = 2 * PI
        // Music and the drone are made quieter than rain or sea: bring them to the same level.
        val loudness = if (ambient == Ambient.RAIN || ambient == Ambient.SEA) 1.0 else 2.4
        while (true) {
            val target = if (stopRequested) 0.0 else 1.0
            // New notes: a slow, wandering melody (small steps, sometimes a rest).
            if (ambient == Ambient.FLUTE || ambient == Ambient.PIANO || ambient == Ambient.BOWLS) {
                while (sample >= nextNoteAt) {
                    val step = listOf(-2, -1, -1, 0, 1, 1, 2).random(random)
                    lastIndex = (lastIndex + step).coerceIn(2, SCALE.lastIndex)
                    val (length, gap) = when (ambient) {
                        Ambient.FLUTE -> (RATE * (1.6 + random.nextDouble() * 2.6)).toLong() to (RATE * (0.4 + random.nextDouble() * (if (random.nextInt(5) == 0) 3.0 else 0.8))).toLong()
                        Ambient.PIANO -> (RATE * 5.0).toLong() to (RATE * (0.9 + random.nextDouble() * 1.8)).toLong()
                        else -> (RATE * 9.0).toLong() to (RATE * (6.0 + random.nextDouble() * 6.0)).toLong()
                    }
                    val freq = if (ambient == Ambient.BOWLS) SCALE[random.nextInt(0, 6)] else SCALE[lastIndex]
                    voices += Voice(freq, nextNoteAt, length, ambient)
                    // A piano now and then plays a fifth below too.
                    if (ambient == Ambient.PIANO && random.nextInt(3) == 0) voices += Voice(freq / 1.5, nextNoteAt, length, ambient)
                    nextNoteAt += (if (ambient == Ambient.FLUTE) length else 0L) + gap
                }
                voices.removeAll { sample > it.start + it.length + RATE }
            }
            for (i in 0 until chunk) {
                gain += (target - gain) * (if (stopRequested) 0.00012 else 0.000006)
                val t = sample / RATE.toDouble()
                var v = when (ambient) {
                    Ambient.RAIN -> {
                        brown = (brown + (random.nextDouble() * 2 - 1) * 0.02) * 0.998
                        val white = (random.nextDouble() * 2 - 1)
                        smooth += (white - smooth) * 0.35
                        brown * 2.2 + smooth * 0.05
                    }
                    Ambient.SEA -> {
                        brown = (brown + (random.nextDouble() * 2 - 1) * 0.02) * 0.998
                        val swell = 0.35 + 0.65 * (0.5 + 0.5 * sin(twoPi * t / 9.0 - PI / 2))
                        brown * 3.0 * swell
                    }
                    Ambient.DRONE -> {
                        val wobble = 0.85 + 0.15 * sin(twoPi * t / 7.0)
                        (sin(twoPi * 110.0 * t) * 0.5 + sin(twoPi * 110.7 * t) * 0.4 + sin(twoPi * 165.0 * t) * 0.18 +
                            sin(twoPi * 220.4 * t) * 0.08) * 0.35 * wobble
                    }
                    else -> 0.0
                }
                if (voices.isNotEmpty()) {
                    // A quiet pad of the root and fifth under the melody.
                    padPhase1 += twoPi * 73.42 / RATE
                    padPhase2 += twoPi * 110.0 / RATE
                    if (ambient != Ambient.BOWLS) v += (sin(padPhase1) * 0.06 + sin(padPhase2) * 0.04) * (0.8 + 0.2 * sin(twoPi * t / 11.0))
                    for (voice in voices) {
                        val age = (sample - voice.start).toDouble() / RATE
                        if (age < 0) continue
                        val len = voice.length.toDouble() / RATE
                        when (voice.kind) {
                            Ambient.FLUTE -> {
                                if (age > len + 0.5) continue
                                val env = (age / 0.18).coerceAtMost(1.0) * (if (age > len) 1 - (age - len) / 0.5 else 1.0)
                                val vib = 1 + 0.006 * sin(twoPi * 5.2 * age) * (age / 0.6).coerceAtMost(1.0)
                                voice.p1 += twoPi * voice.freq * vib / RATE
                                voice.p2 += twoPi * voice.freq * 2 * vib / RATE
                                voice.p3 += twoPi * voice.freq * 3 * vib / RATE
                                val breath = (random.nextDouble() * 2 - 1) * 0.04
                                v += env * (sin(voice.p1) * 0.22 + sin(voice.p2) * 0.06 + sin(voice.p3) * 0.02 + breath * 0.5)
                            }
                            Ambient.PIANO -> {
                                val env = (age / 0.004).coerceAtMost(1.0) * exp(-age / 1.4)
                                voice.p1 += twoPi * voice.freq / RATE
                                voice.p2 += twoPi * voice.freq * 2.001 / RATE
                                voice.p3 += twoPi * voice.freq * 3.003 / RATE
                                v += env * (sin(voice.p1) * 0.2 + sin(voice.p2) * 0.07 * exp(-age / 0.6) + sin(voice.p3) * 0.03 * exp(-age / 0.3))
                            }
                            else -> {
                                val env = (age / 0.01).coerceAtMost(1.0) * exp(-age / 3.5)
                                voice.p1 += twoPi * voice.freq / RATE
                                voice.p2 += twoPi * (voice.freq * 2.71 + 0.8) / RATE
                                v += env * (sin(voice.p1) * 0.22 + sin(voice.p1 * 1.004) * 0.12 + sin(voice.p2) * 0.07 * exp(-age / 1.8))
                            }
                        }
                    }
                }
                buffer[i] = (v * loudness * gain * 0.32 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
                sample++
            }
            if (runCatching { track.write(buffer, 0, chunk) }.getOrDefault(-1) < 0) break
            if (stopRequested && gain < 0.002) break
        }
        runCatching { track.stop() }
        track.release()
    }

    // --- Vibration -----------------------------------------------------------------------------

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)

    private fun play(context: Context, timings: LongArray, amplitudes: IntArray) {
        val v = vibrator(context) ?: return
        val effect = if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(timings, amplitudes, -1)
        else VibrationEffect.createWaveform(timings, -1)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
            } else v.vibrate(effect)
        }
    }

    /** Breathe in: a soft swell. */
    fun inhale(context: Context) = play(context, longArrayOf(0, 120, 120, 120, 120), intArrayOf(0, 30, 60, 90, 120))

    /** Breathe out: one long, fading touch. */
    fun exhale(context: Context) = play(context, longArrayOf(0, 160, 160, 160), intArrayOf(0, 110, 60, 25))

    /** Hold: a single light tap. */
    fun hold(context: Context) = play(context, longArrayOf(0, 40), intArrayOf(0, 70))
}
