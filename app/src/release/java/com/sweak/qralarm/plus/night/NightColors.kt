package com.sweak.qralarm.plus.night

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardHeal
import java.util.Calendar

/**
 * From a chosen hour, every screen of the app (QRAlarm's own ones too) is drawn without blue:
 * a colour filter over the whole window, so nothing upstream has to change.
 */
object NightColors {

    /** At full strength: no blue at all; red and green kept, so colours still read (white turns amber). */
    private val warm = floatArrayOf(
        0.80f, 0.30f, 0.20f, 0f, 0f,
        0.08f, 0.55f, 0.12f, 0f, 0f,
        0f, 0f, 0f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )
    private val identity = ColorMatrix().array

    /** The filter at [percent] strength: a mix of the real colours and the warm ones. */
    private fun paint(percent: Int): Paint {
        val s = percent.coerceIn(0, 100) / 100f
        val mixed = FloatArray(20) { identity[it] * (1 - s) + warm[it] * s }
        return Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(mixed)) }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var resumed: Activity? = null
    /** The open screen changes colour when the hour comes, not only on the next one. */
    private val recheck = object : Runnable {
        override fun run() {
            resumed?.let { apply(it) }
            handler.postDelayed(this, 60_000L)
        }
    }

    fun isNight(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Boolean {
        if (!prefs.nightColors) return false
        val minute = Calendar.getInstance().apply { timeInMillis = now }
            .let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }
        val from = prefs.nightColorsFrom
        val to = prefs.nightColorsTo
        return when {
            from == to -> false
            from < to -> minute in from until to
            else -> minute >= from || minute < to
        }
    }

    fun apply(activity: Activity) {
        val decor = activity.window?.peekDecorView() ?: return
        val prefs = PlusPrefs(activity)
        // The strength in force (0 = off), so a new strength applies at once too.
        val wanted = if (isNight(prefs)) prefs.nightColorsStrength else 0
        val current = (decor.getTag(TAG) as? Int)?.takeIf { decor.layerType == View.LAYER_TYPE_HARDWARE } ?: 0
        if (wanted == current) return
        if (wanted > 0) decor.setLayerType(View.LAYER_TYPE_HARDWARE, paint(wanted)) else decor.setLayerType(View.LAYER_TYPE_NONE, null)
        decor.setTag(TAG, wanted)
    }

    internal fun register(app: Application) = app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            resumed = activity
            apply(activity)
            handler.removeCallbacks(recheck)
            handler.postDelayed(recheck, 60_000L)
        }

        override fun onActivityPaused(activity: Activity) {
            if (resumed === activity) {
                resumed = null
                handler.removeCallbacks(recheck)
            }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    })

    private val TAG = "plus_night_colors".hashCode()
}

/**
 * Runs whenever the app's process starts (before any screen, alarm or receiver): night colours on
 * every screen, and the guard back on if Android took it out.
 */
class PlusInit : ContentProvider() {
    override fun onCreate(): Boolean {
        val app = context?.applicationContext as? Application ?: return true
        NightColors.register(app)
        GuardHeal.heal(app)
        com.sweak.qralarm.plus.PlusNotify.organize(app)
        // The alarm rings in this process: watch it here too, in case the protection is off.
        com.sweak.qralarm.plus.guard.RingWatch.start(app)
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
