package com.sweak.qralarm.plus.focus

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Which apps are opened, how often and for how long: every app with an icon, seen through the
 * protection service (no extra permission). Kept two weeks.
 */
object AppUsage {

    data class Day(val millis: Long, val opens: Int)

    private var front: String? = null
    private var frontSince = 0L
    private var home: String? = null
    /** Whether each app seen has an icon (checked once, quick). */
    private val hasIcon = HashMap<String, Boolean>()
    private var checkedAt = 0L

    /** A window came to the front (or [pkg] null: the screen went off). */
    fun onWindow(context: Context, pkg: String?) {
        // Pop-ups over the app (keyboard, notification shade) do not end it.
        if (pkg != null && (pkg in GuardService.SYSTEM_UI_PACKAGES || pkg.contains("inputmethod"))) return
        val screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive != false
        val counted = pkg?.takeIf { screenOn && counts(context, it) }
        if (counted == front && pkg != null) return
        val prefs = PlusPrefs(context)
        val now = System.currentTimeMillis()
        val all = read(prefs)
        front?.let { old ->
            val spent = now - frontSince
            if (spent in 1..30 * 60_000L) bump(all, old, spent, 0)
        }
        if (counted != null) bump(all, counted, 0, 1)
        if (front != null || counted != null) write(prefs, all)
        front = counted
        frontSince = now
    }

    /** An app the user opens: one with an icon, not this one, not the home screen. */
    private fun counts(context: Context, pkg: String): Boolean {
        if (pkg == context.packageName) return false
        val now = System.currentTimeMillis()
        if (now - checkedAt > 10 * 60_000L) {
            checkedAt = now
            hasIcon.clear()
            home = runCatching {
                context.packageManager.resolveActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
                )?.activityInfo?.packageName
            }.getOrNull()
        }
        if (pkg == home) return false
        return hasIcon.getOrPut(pkg) { context.packageManager.getLaunchIntentForPackage(pkg) != null }
    }

    private val dayFormat get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private fun dayKey(offset: Int): String =
        dayFormat.format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.time)

    private fun read(prefs: PlusPrefs): JSONObject =
        runCatching { JSONObject(prefs.appUsage ?: "{}") }.getOrDefault(JSONObject())

    private fun bump(all: JSONObject, pkg: String, millis: Long, opens: Int) {
        val today = dayKey(0)
        val day = all.optJSONObject(today) ?: JSONObject()
        val old = day.optJSONArray(pkg)
        day.put(pkg, JSONArray().put((old?.optLong(0) ?: 0L) + millis).put((old?.optInt(1) ?: 0) + opens))
        all.put(today, day)
    }

    private fun write(prefs: PlusPrefs, all: JSONObject) {
        val keep = (0 until 14).map { dayKey(-it) }.toSet()
        all.keys().asSequence().toList().filter { it !in keep }.forEach { all.remove(it) }
        prefs.appUsage = all.toString()
    }

    /** Each app's time and opens on the day [offset] days from today (0 = today, with the app in front now). */
    fun day(prefs: PlusPrefs, offset: Int = 0): Map<String, Day> {
        val json = read(prefs).optJSONObject(dayKey(offset)) ?: JSONObject()
        val map = json.keys().asSequence().associateWith {
            val pair = json.optJSONArray(it)
            Day(pair?.optLong(0) ?: 0L, pair?.optInt(1) ?: 0)
        }.toMutableMap()
        if (offset == 0) front?.let { pkg ->
            val running = (System.currentTimeMillis() - frontSince).coerceIn(0, 30 * 60_000L)
            val old = map[pkg] ?: Day(0, 0)
            map[pkg] = old.copy(millis = old.millis + running)
        }
        return map
    }

    /** Whether any day was recorded yet (the protection service was on). */
    fun hasData(prefs: PlusPrefs): Boolean = read(prefs).length() > 0
}
