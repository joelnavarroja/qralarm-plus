package com.sweak.qralarm.plus.focus

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardService
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Apps with a time limit: they are not blocked, but opening one asks how long you want to be in
 * it. When that time is over, the app stays closed for a rest (5, 10, 15… min). Time in front of
 * each app is counted, so you see how much it takes.
 *
 * All times are by the trusted clock, so moving the phone's clock does not end a rest.
 */
object AppLimit {

    private val handler = Handler(Looper.getMainLooper())
    private var lastShown: String? = null
    private var lastShownAt = 0L

    /** The limited app counted now, and since when (phone clock; only differences matter). */
    private var tracking: String? = null
    private var trackingSince = 0L

    enum class State { ASK, FREE, REST }

    data class Session(val freeUntil: Long, val restUntil: Long)

    fun handles(prefs: PlusPrefs, pkg: String): Boolean = prefs.limitEnabled && pkg in prefs.limitPkgs

    fun session(prefs: PlusPrefs, pkg: String): Session? = sessions(prefs)[pkg]

    fun state(prefs: PlusPrefs, pkg: String, now: Long = prefs.trustedNow()): State {
        val s = session(prefs, pkg) ?: return State.ASK
        return when {
            now < s.freeUntil -> State.FREE
            now < s.restUntil -> State.REST
            else -> State.ASK
        }
    }

    /** Apps that cannot be taken off the list now: in their time or resting. */
    fun busy(prefs: PlusPrefs, now: Long = prefs.trustedNow()): Set<String> =
        sessions(prefs).filter { (pkg, s) -> pkg in prefs.limitPkgs && now < s.restUntil }.keys

    /** Called by the guard for the app in front (window changes, and every tick). */
    fun check(context: Context, prefs: PlusPrefs, pkg: String) {
        track(context, prefs, pkg)
        if (!handles(prefs, pkg)) return
        if (AppBlocker.isAlwaysAllowed(context, pkg)) return
        if (AppBlocker.isBlocked(context, prefs, pkg)) return // the block screen takes it
        val now = prefs.trustedNow()
        val state = state(prefs, pkg, now)
        if (state == State.FREE) return
        val wall = System.currentTimeMillis()
        if (pkg == lastShown && wall - lastShownAt < 2_000) return
        lastShown = pkg
        lastShownAt = wall
        // The time ran out while in the app (or just now): "your time is over".
        val timeUp = state == State.REST && now - (session(prefs, pkg)?.freeUntil ?: 0L) < 60_000L
        runCatching {
            context.startActivity(
                Intent(context, LimitActivity::class.java)
                    .putExtra(LimitActivity.EXTRA_PACKAGE, pkg)
                    .putExtra(LimitActivity.EXTRA_TIME_UP, timeUp)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
    }

    /** "Entrar N min": the app is free for [minutes], then it rests. */
    fun start(context: Context, prefs: PlusPrefs, pkg: String, minutes: Int) {
        val now = prefs.trustedNow()
        val free = now + minutes * 60_000L
        val map = sessions(prefs).toMutableMap()
        map[pkg] = Session(free, free + prefs.limitRestMinutes * 60_000L)
        save(prefs, map)
        prefs.limitLastMinutes = minutes
        val inMillis = free - now
        handler.removeCallbacksAndMessages(pkg)
        if (minutes > 1) {
            handler.postAtTime({ warn(context, pkg) }, pkg, android.os.SystemClock.uptimeMillis() + inMillis - 60_000L)
        }
        handler.postAtTime({ recheckFront() }, pkg, android.os.SystemClock.uptimeMillis() + inMillis + 300L)
    }

    /** One minute left and still in it: a heads-up, so it does not cut off mid-sentence. */
    private fun warn(context: Context, pkg: String) {
        if (GuardService.instance?.frontPackage() != pkg) return
        Toast.makeText(context, "Te queda 1 min en ${AppBlocker.cachedLabel(context, pkg)}", Toast.LENGTH_LONG).show()
    }

    private fun recheckFront() {
        val service = GuardService.instance ?: return
        val front = service.frontPackage() ?: return
        check(service, PlusPrefs(service), front)
    }

    // --- Usage --------------------------------------------------------------------------------

    /** Counts the time in front of limited apps; another app in front, or the screen off, stops it. */
    private fun track(context: Context, prefs: PlusPrefs, pkg: String?) {
        // Pop-ups over the app (keyboard, notification shade) do not end it.
        if (pkg != null && (pkg in GuardService.SYSTEM_UI_PACKAGES || pkg.contains("inputmethod"))) return
        val screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive != false
        val counting = pkg?.takeIf { screenOn && handles(prefs, it) && state(prefs, it) == State.FREE }
        val now = System.currentTimeMillis()
        tracking?.let { old ->
            val spent = now - trackingSince
            if (spent in 1..30 * 60_000L) add(prefs, old, spent)
        }
        tracking = counting
        trackingSince = now
    }

    /** Screen off: stop counting. */
    fun onScreenOff(context: Context) = track(context, PlusPrefs(context), null)

    private val dayFormat get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private fun add(prefs: PlusPrefs, pkg: String, millis: Long) {
        val all = runCatching { JSONObject(prefs.limitUsage ?: "{}") }.getOrDefault(JSONObject())
        val today = dayFormat.format(System.currentTimeMillis())
        val day = all.optJSONObject(today) ?: JSONObject()
        day.put(pkg, day.optLong(pkg) + millis)
        all.put(today, day)
        // Keep two weeks.
        val keep = (0 until 14).map { dayKey(-it) }.toSet()
        all.keys().asSequence().toList().filter { it !in keep }.forEach { all.remove(it) }
        prefs.limitUsage = all.toString()
    }

    private fun dayKey(offset: Int): String =
        dayFormat.format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }.time)

    /** Millis in each app on the day [offset] days from today (0 = today). */
    fun usage(prefs: PlusPrefs, offset: Int = 0): Map<String, Long> {
        val day = runCatching { JSONObject(prefs.limitUsage ?: "{}").optJSONObject(dayKey(offset)) }.getOrNull()
            ?: return emptyMap()
        return day.keys().asSequence().associateWith { day.optLong(it) }
    }

    /** Today, including the time running now. */
    fun todayMillis(prefs: PlusPrefs, pkg: String): Long {
        val running = if (tracking == pkg) (System.currentTimeMillis() - trackingSince).coerceIn(0, 30 * 60_000L) else 0L
        return (usage(prefs)[pkg] ?: 0L) + running
    }

    fun todayTotal(prefs: PlusPrefs): Long = prefs.limitPkgs.sumOf { todayMillis(prefs, it) }

    fun weekTotal(prefs: PlusPrefs, pkg: String): Long = (0 until 7).sumOf { usage(prefs, -it)[pkg] ?: 0L }

    fun duration(millis: Long): String {
        val minutes = (millis + 30_000L) / 60_000L
        return when {
            minutes < 1 -> "0 min"
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0L -> "${minutes / 60} h"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }
    }

    // --- Storage ------------------------------------------------------------------------------

    private fun sessions(prefs: PlusPrefs): Map<String, Session> = runCatching {
        val json = JSONObject(prefs.limitSessions ?: "{}")
        json.keys().asSequence().associateWith {
            val pair = json.getJSONArray(it)
            Session(pair.getLong(0), pair.getLong(1))
        }
    }.getOrDefault(emptyMap())

    private fun save(prefs: PlusPrefs, map: Map<String, Session>) {
        val now = prefs.trustedNow()
        val json = JSONObject()
        map.filter { it.value.restUntil > now }.forEach { (pkg, s) -> json.put(pkg, JSONArray().put(s.freeUntil).put(s.restUntil)) }
        prefs.limitSessions = json.toString()
    }
}
