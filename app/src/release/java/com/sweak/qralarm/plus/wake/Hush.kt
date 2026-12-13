package com.sweak.qralarm.plus.wake

import com.sweak.qralarm.plus.PlusPrefs
import java.time.LocalDate

/**
 * The morning's silences: [PlusPrefs.missionMaxMutes] a day, shared by the ringing alarm (to walk
 * to the code) and the challenges after it. Each lasts [PlusPrefs.missionMuteSeconds].
 */
object Hush {

    private fun today() = LocalDate.now().toEpochDay()

    fun used(prefs: PlusPrefs): Int = if (prefs.hushDay == today()) prefs.hushUsed else 0

    fun left(prefs: PlusPrefs): Int = (prefs.missionMaxMutes - used(prefs)).coerceAtLeast(0)

    /** Takes one silence; false when none is left today. */
    fun take(prefs: PlusPrefs): Boolean {
        if (left(prefs) <= 0) return false
        val used = used(prefs)
        prefs.hushDay = today()
        prefs.hushUsed = used + 1
        return true
    }
}
