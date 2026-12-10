package com.sweak.qralarm.plus.routine

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri

/**
 * Plays a song or audio from the phone for a routine step, in a loop, inside Despertar: no other
 * app to open, and it pauses and resumes exactly with the routine.
 */
object StepPlayer {

    private var player: MediaPlayer? = null
    private var playing: String? = null

    fun isLocal(link: String): Boolean = link.trim().let { it.startsWith("content://") || it.startsWith("file://") }

    fun play(context: Context, link: String, volumePercent: Int) {
        if (playing == link && player != null) {
            resume()
            return
        }
        stop()
        val mp = MediaPlayer()
        val ok = runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(context.applicationContext, Uri.parse(link.trim()))
            mp.isLooping = true
            val v = (volumePercent / 100f).coerceIn(0.05f, 1f)
            mp.setVolume(v, v)
            mp.setOnPreparedListener { it.start() }
            mp.prepareAsync()
        }.isSuccess
        if (ok) {
            player = mp
            playing = link
        } else {
            mp.release()
        }
    }

    fun pause() {
        runCatching { player?.takeIf { it.isPlaying }?.pause() }
    }

    fun resume() {
        runCatching { player?.takeIf { !it.isPlaying }?.start() }
    }

    fun stop() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        playing = null
    }
}
