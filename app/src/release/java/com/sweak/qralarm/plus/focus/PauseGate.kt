package com.sweak.qralarm.plus.focus

import android.content.Context
import android.content.Intent
import com.sweak.qralarm.plus.PlusPrefs
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * A pause before the apps that steal your time (outside the blocks): a few seconds to ask
 * yourself what for. Going through opens the app freely for a while; when that is over and you
 * are still in it, the pause asks again.
 */
object PauseGate {

    /** Package to the time it opens freely until (in memory: a restart only means one more pause). */
    private val passedUntil = mutableMapOf<String, Long>()
    private var lastShown: String? = null
    private var lastShownAt = 0L

    /** Called by the guard for the app in front. */
    fun check(context: Context, prefs: PlusPrefs, pkg: String) {
        if (pkg in prefs.pauseExcluded) return
        val now = System.currentTimeMillis()
        val listed = prefs.pauseEnabled && pkg in prefs.pausePkgs
        val soft = !listed && softBlockOn(prefs, now, pkg) && pkg != context.packageName &&
            context.packageManager.getLaunchIntentForPackage(pkg) != null
        if (!listed && !soft) return
        if (AppLimit.handles(prefs, pkg)) return // its own question: how long
        if (AppBlocker.isAlwaysAllowed(context, pkg)) return // phone, keyboard, home: never a pause
        if (AppBlocker.isBlocked(context, prefs, pkg, now)) return // the block screen takes it
        val until = passedUntil[pkg] ?: 0L
        if (until > now) return
        if (pkg == lastShown && now - lastShownAt < 2_000) return
        lastShown = pkg
        lastShownAt = now
        // Still in it when the free time ran out (or just after): "do you go on?"
        val again = until > 0 && now - until < 5 * 60_000L
        runCatching {
            context.startActivity(
                Intent(context, PauseActivity::class.java)
                    .putExtra(PauseActivity.EXTRA_PACKAGE, pkg)
                    .putExtra(PauseActivity.EXTRA_AGAIN, again)
                    .putExtra(PauseActivity.EXTRA_SOFT_BLOCK, soft)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
    }

    /** A block whose other apps get a pause is on (and not unlocked with the code). */
    fun softBlockOn(prefs: PlusPrefs, now: Long = System.currentTimeMillis(), pkg: String? = null): Boolean =
        now + prefs.clockOffset >= prefs.unlockedUntil && prefs.activeBlocks(now).any { it.schedule.pauseRest && !it.schedule.blockAll && (pkg == null || !it.schedule.exempts(pkg)) }

    /** Went through: the app opens freely for the grace minutes. */
    fun pass(prefs: PlusPrefs, pkg: String) {
        passedUntil[pkg] = System.currentTimeMillis() + prefs.pauseGraceMinutes * 60_000L
        log(prefs, pkg, opened = true)
    }

    /** Thought better of it. */
    fun keptClosed(prefs: PlusPrefs, pkg: String) {
        passedUntil.remove(pkg)
        log(prefs, pkg, opened = false)
    }

    private fun log(prefs: PlusPrefs, pkg: String, opened: Boolean) {
        val entries = entries(prefs).takeLast(499) + Entry(System.currentTimeMillis(), pkg, opened)
        prefs.pauseLog = JSONArray(entries.map { JSONObject().put("at", it.at).put("pkg", it.pkg).put("opened", it.opened) }).toString()
    }

    data class Entry(val at: Long, val pkg: String, val opened: Boolean)

    fun entries(prefs: PlusPrefs): List<Entry> = runCatching {
        val array = JSONArray(prefs.pauseLog ?: "[]")
        (0 until array.length()).map { array.getJSONObject(it) }.map { Entry(it.getLong("at"), it.getString("pkg"), it.getBoolean("opened")) }
    }.getOrDefault(emptyList())

    /** Pauses since [from]: how many times the app stayed closed, and how many it was opened. */
    fun count(prefs: PlusPrefs, from: Long, to: Long = Long.MAX_VALUE): Pair<Int, Int> {
        val list = entries(prefs).filter { it.at in from until to }
        return list.count { !it.opened } to list.count { it.opened }
    }

    fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun todayLabel(prefs: PlusPrefs): String {
        val (closed, opened) = count(prefs, startOfToday())
        return when {
            closed + opened == 0 -> "hoy sin pausas"
            closed == 0 -> "hoy: abiertas $opened ${if (opened == 1) "vez" else "veces"}"
            else -> "hoy: $closed ${if (closed == 1) "vez" else "veces"} no la abriste"
        }
    }
}
