package com.sweak.qralarm.plus.guard

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.sweak.qralarm.plus.PlusPrefs
import kotlin.math.abs

/**
 * A trusted clock, so setting the time back by hand does not end the blocking hours early or
 * push the protection window away. It remembers a pair (real time, time since boot); when the
 * clock jumps while automatic time is off, the difference is kept in [PlusPrefs.clockOffset]
 * and every window check adds it back. Automatic (network) time is always trusted.
 */
object ClockGuard {

    /** Below this, a jump is just the clock being corrected. */
    private const val MAX_DRIFT = 2 * 60_000L

    /** Called on every guard tick: catches a change whose broadcast was missed and refreshes the anchor. */
    fun onTick(context: Context, prefs: PlusPrefs) {
        if (isAutoTime(context) || !hasAnchor(prefs)) {
            if (isAutoTime(context) && prefs.clockOffset != 0L) prefs.clockOffset = 0L
            anchor(prefs)
            return
        }
        val expected = prefs.clockAnchorWall + (SystemClock.elapsedRealtime() - prefs.clockAnchorElapsed)
        if (abs(prefs.trustedNow() - expected) < MAX_DRIFT) anchor(prefs) else onTimeChanged(context, prefs)
    }

    /** The clock was changed. Returns true when it was set by hand and the change is being ignored. */
    fun onTimeChanged(context: Context, prefs: PlusPrefs): Boolean {
        if (isAutoTime(context) || !hasAnchor(prefs)) {
            if (isAutoTime(context)) prefs.clockOffset = 0L
            anchor(prefs)
            return false
        }
        val real = prefs.clockAnchorWall + (SystemClock.elapsedRealtime() - prefs.clockAnchorElapsed)
        val offset = real - System.currentTimeMillis()
        prefs.clockOffset = if (abs(offset) < MAX_DRIFT) 0L else offset
        anchor(prefs)
        return prefs.clockOffset != 0L
    }

    /** The anchor is lost on a reboot (time since boot restarts): the offset is kept as it was. */
    private fun hasAnchor(prefs: PlusPrefs): Boolean {
        val anchorElapsed = prefs.clockAnchorElapsed
        return anchorElapsed > 0L && SystemClock.elapsedRealtime() >= anchorElapsed
    }

    private fun anchor(prefs: PlusPrefs) {
        prefs.clockAnchorWall = prefs.trustedNow()
        prefs.clockAnchorElapsed = SystemClock.elapsedRealtime()
    }

    private fun isAutoTime(context: Context): Boolean = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME, 1) == 1
    } catch (_: Throwable) {
        true
    }
}
