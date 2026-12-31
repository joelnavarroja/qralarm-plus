package com.sweak.qralarm.plus.backup

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.mind.Moments
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.WeekSummary
import com.sweak.qralarm.plus.ui.PlusActivity
import com.sweak.qralarm.plus.update.UpdateScheduler
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Everything in one file, to change phones or start again: QRAlarm's alarms and settings, every
 * Despertar setting (routines, plan, blocks, "Mi código", victories) and the moments' photos.
 */
object Backup {

    private const val FORMAT = 1
    private const val INFO = "despertar.json"
    private const val MOMENTS = "moments/"
    private const val VISION = "vision/"
    private const val REWARDS = "rewards/"

    /**
     * Settings that belong to this phone or to what is happening right now: never copied (a clock
     * anchor from another phone, a pomodoro or routine half done, an unlock in progress...).
     */
    private val LOCAL = setOf(
        "power_sigs", "calibrate_until",
        "routine_active", "routine_step", "routine_step_ends", "routine_kind", "routine_started",
        "routine_alarm", "routine_locked", "routine_running", "night_scheduled",
        "focus_phase", "focus_started", "focus_ends", "focus_round", "focus_last_end",
        "plan_reminder_at", "plan_review_at",
        "unlocked_until", "unlocks_used", "unlocks_night",
        "clock_offset", "clock_anchor_wall", "clock_anchor_elapsed", "last_user_action",
        "wake_check_alarm", "wake_check_due", "wake_check_deadline",
        "update_exempt_until", "update_status", "next_alarm", "ringing_since", "bedtime_for", "guard_seen_at", "guard_loss_logged", "guard_warned_for",
        "restore_pending", "backup_at", "limit_sessions"
    )

    fun fileName(): String = "despertar-copia-${SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())}.zip"

    /** What a backup file holds, to show before restoring it. */
    data class Info(val at: Long, val moments: Int, val photos: Int, val hasAlarms: Boolean)

    /** Writes the backup to [uri]. */
    fun export(context: Context, uri: Uri): Info {
        val prefs = PlusPrefs(context)
        val photos = File(context.filesDir, "moments").listFiles().orEmpty().filter { it.isFile }
        val upstream = Upstream.storageFiles(context).filter { it.second.isFile }
        val info = JSONObject()
            .put("format", FORMAT)
            .put("at", System.currentTimeMillis())
            .put("moments", Moments.load(prefs).size)
            .put("photos", photos.size)
            .put("alarms", upstream.any { it.first.startsWith("db/") })
            .put("prefs", encodePrefs(prefs.snapshot()))
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("No se puede escribir ahí")
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(INFO))
            zip.write(info.toString().toByteArray())
            zip.closeEntry()
            upstream.forEach { (name, file) -> zip.add(name, file) }
            photos.forEach { zip.add(MOMENTS + it.name, it) }
            com.sweak.qralarm.plus.mind.VisionBoard.photos(context).forEach { zip.add(VISION + it.name, it) }
            com.sweak.qralarm.plus.stats.Rewards.photoDir(context).listFiles().orEmpty().filter { it.isFile }
                .forEach { zip.add(REWARDS + it.name, it) }
        }
        prefs.lastBackupAt = System.currentTimeMillis()
        return info.toInfo()
    }

    /** Reads what the backup at [uri] holds, or null if it is not a Despertar backup. */
    fun inspect(context: Context, uri: Uri): Info? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                generateSequence { zip.nextEntry }.firstOrNull { it.name == INFO }?.let {
                    JSONObject(zip.readBytes().decodeToString()).takeIf { json -> json.optInt("format") in 1..FORMAT }?.toInfo()
                }
            }
        }
    }.getOrNull()

    /**
     * Replaces everything on this phone with the backup at [uri]. The app must then [restart]: the
     * alarms' database was replaced under it.
     */
    fun restore(context: Context, uri: Uri) {
        // First everything into a scratch folder: a broken file must not leave half a restore.
        val scratch = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        var info: JSONObject? = null
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    if (entry.isDirectory || entry.name.contains("..")) return@forEach
                    if (entry.name == INFO) info = JSONObject(zip.readBytes().decodeToString())
                    else File(scratch, entry.name).apply { parentFile?.mkdirs() }.outputStream().use { zip.copyTo(it) }
                }
            }
        } ?: error("No se puede leer el archivo")
        val json = info?.takeIf { it.optInt("format") in 1..FORMAT } ?: error("No es una copia de Despertar")

        val prefs = PlusPrefs(context)
        prefs.replaceAll(decodePrefs(json.getJSONObject("prefs"))) { it in LOCAL }

        // QRAlarm's files: the database goes back whole (a stale journal would corrupt it).
        val restoredDb = File(scratch, "db").listFiles().orEmpty()
        if (restoredDb.isNotEmpty()) {
            Upstream.storageFiles(context).filter { it.first.startsWith("db/") }.forEach { it.second.delete() }
        }
        scratch.walkTopDown().filter { it.isFile }.forEach { file ->
            val entry = file.relativeTo(scratch).invariantSeparatorsPath
            when {
                entry.startsWith(MOMENTS) -> file.copyTo(Moments.photoFile(context, entry.removePrefix(MOMENTS)), overwrite = true)
                entry.startsWith(REWARDS) -> file.copyTo(File(com.sweak.qralarm.plus.stats.Rewards.photoDir(context), entry.removePrefix(REWARDS).substringAfterLast('/')), overwrite = true)
                entry.startsWith(VISION) -> file.copyTo(File(File(context.filesDir, "vision").apply { mkdirs() }, entry.removePrefix(VISION).substringAfterLast('/')), overwrite = true)
                else -> Upstream.storageFile(context, entry)?.let { file.copyTo(it, overwrite = true) }
            }
        }
        scratch.deleteRecursively()
        prefs.restorePending = true
    }

    /** Starts the app again from scratch, so nothing keeps the data from before the restore. */
    fun restart(activity: Activity) {
        activity.startActivity(
            Intent(activity, PlusActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        activity.finishAffinity()
        Runtime.getRuntime().exit(0)
    }

    /** First start after a restore: every alarm is set again in Android. */
    suspend fun afterRestore(context: Context) {
        val prefs = PlusPrefs(context)
        if (!prefs.restorePending) return
        prefs.restorePending = false
        runCatching { Upstream.rescheduleAlarms(context) }
        DayPlans.reschedule(context)
        WeekSummary.schedule(context)
        UpdateScheduler.ensureScheduled(context)
    }

    private fun ZipOutputStream.add(name: String, file: File) {
        putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(this) }
        closeEntry()
    }

    private fun JSONObject.toInfo() = Info(
        at = optLong("at"),
        moments = optInt("moments"),
        photos = optInt("photos"),
        hasAlarms = optBoolean("alarms")
    )

    private fun encodePrefs(values: Map<String, *>): JSONObject {
        val json = JSONObject()
        values.forEach { (key, value) ->
            if (key in LOCAL) return@forEach
            val (type, encoded) = when (value) {
                is Boolean -> "b" to value
                is Int -> "i" to value
                is Long -> "l" to value
                is Float -> "f" to value.toDouble()
                is String -> "s" to value
                is Set<*> -> "ss" to JSONArray(value.map { it.toString() })
                else -> return@forEach
            }
            json.put(key, JSONObject().put("t", type).put("v", encoded))
        }
        return json
    }

    private fun decodePrefs(json: JSONObject): Map<String, Any?> = json.keys().asSequence().associateWith { key ->
        val item = json.getJSONObject(key)
        when (item.getString("t")) {
            "b" -> item.getBoolean("v")
            "i" -> item.getInt("v")
            "l" -> item.getLong("v")
            "f" -> item.getDouble("v").toFloat()
            "s" -> item.getString("v")
            "ss" -> item.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
            else -> null
        }
    }
}
