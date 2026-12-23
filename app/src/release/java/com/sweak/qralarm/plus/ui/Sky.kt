package com.sweak.qralarm.plus.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.night.NightColors
import kotlinx.coroutines.delay
import java.util.Calendar

/**
 * The background follows the sky: warm dawn, the usual purple by day, red and orange at sunset,
 * and at night a warm dark with no blue at all. Night is the "Colores de noche" hours, so the
 * background and the no-blue filter change together; dawn starts when night ends, and sunset
 * leads up to it.
 */
internal object Sky {

    data class Colors(val top: Color, val bottom: Color)

    private val Dawn = Colors(Color(0xFF2B2338), Color(0xFF7A4A44)) // plum to a soft ember
    private val Sunset = Colors(Color(0xFF2C1F33), Color(0xFF7D4537)) // wine to terracotta
    private val Dusk = Colors(Color(0xFF241820), Color(0xFF3C221A)) // the last light
    private val Night = Colors(Color(0xFF1F120E), Color(0xFF0C0706)) // warm dark, no blue

    /** [day]: the theme's own gradient, kept by day. */
    fun at(prefs: PlusPrefs, day: Colors, now: Long = System.currentTimeMillis()): Colors {
        if (NightColors.isNight(prefs, now)) return Night
        val nightFrom = if (prefs.nightColors) prefs.nightColorsFrom else 21 * 60 + 30
        val nightTo = if (prefs.nightColors) prefs.nightColorsTo else 7 * 60
        val minute = Calendar.getInstance().apply { timeInMillis = now }
            .let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        // Minutes since night ended, and until it starts again.
        val sinceDawn = (minute - nightTo).mod(24 * 60)
        val toNight = (nightFrom - minute).mod(24 * 60)
        return when {
            sinceDawn < 45 -> Dawn
            sinceDawn < 120 -> mix(Dawn, day, (sinceDawn - 45) / 75f)
            toNight <= 30 -> mix(Dusk, Night, 1f - toNight / 30f)
            toNight <= 75 -> mix(Sunset, Dusk, 1f - (toNight - 30) / 45f)
            toNight <= 150 -> mix(day, Sunset, 1f - (toNight - 75) / 75f)
            else -> day
        }
    }

    private fun mix(a: Colors, b: Colors, t: Float) =
        Colors(lerp(a.top, b.top, t.coerceIn(0f, 1f)), lerp(a.bottom, b.bottom, t.coerceIn(0f, 1f)))
}

/** The sky now, looked at again every minute. */
@Composable
internal fun rememberSky(day: Sky.Colors): Sky.Colors {
    val context = LocalContext.current
    val prefs = PlusPrefs(context)
    val sky by produceState(Sky.at(prefs, day), day) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = Sky.at(prefs, day)
        }
    }
    return sky
}

/** The top of the background, for top bars drawn over it. */
internal val LocalSkyTop = staticCompositionLocalOf<Color?> { null }
