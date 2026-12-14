package com.sweak.qralarm.plus.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.sweak.qralarm.R
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Self-updater: once a day it asks GitHub for the latest release of this fork and installs it.
 * Release tags are "plus-<versionCode>" and carry one APK.
 */
object Updater {

    const val REPO = "joelnavarroja/qralarm-plus"
    private const val CHANNEL_ID = "despertar_updates"
    private const val NOTIFICATION_ID = 7_800

    data class Release(val versionCode: Long, val name: String, val apkUrl: String)

    fun installedVersionCode(context: Context): Long =
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode

    fun installedVersionName(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"

    suspend fun fetchLatest(): Release? = withContext(Dispatchers.IO) {
        val connection = URL("https://api.github.com/repos/$REPO/releases/latest")
            .openConnection() as HttpURLConnection
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "despertar-plus-updater")
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        try {
            if (connection.responseCode != 200) return@withContext null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val release = Json.parseToJsonElement(body).jsonObject
            val tag = release["tag_name"]?.jsonPrimitive?.content ?: return@withContext null
            val versionCode = tag.removePrefix("plus-").toLongOrNull() ?: return@withContext null
            val apkUrl = release["assets"]?.jsonArray
                ?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk") == true }
                ?.get("browser_download_url")?.jsonPrimitive?.content
                ?: return@withContext null
            Release(versionCode, release["name"]?.jsonPrimitive?.content ?: tag, apkUrl)
        } finally {
            connection.disconnect()
        }
    }

    /** Checks and, if there is a newer build, downloads and installs it. Returns a status line. */
    /** Never update while the alarm rings, during a wake-up check or routine scan, or close to the alarm. */
    private suspend fun isBadMomentToUpdate(context: Context, prefs: PlusPrefs): Boolean {
        val now = System.currentTimeMillis()
        val next = prefs.nextAlarmMillis
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        // An update restarts the app and its guard: never in the middle of a morning (a snooze,
        // the challenges, an alarm not yet scanned), and only in the day, far from any alarm.
        val morning = com.sweak.qralarm.plus.stats.WakeLog.current(prefs, now)?.let { !it.isUp } == true
        val snoozed = runCatching { Upstream.allAlarms(context).any { Upstream.isAlarmSnoozed(it) || it.isAlarmRunning } }.getOrDefault(true)
        return hour !in 10..21 || morning || snoozed ||
            com.sweak.qralarm.plus.wake.WakeMission.isActive(prefs, now) ||
            Upstream.isAlarmRinging(context) ||
            prefs.isWakeCheckPending(now) ||
            prefs.isRoutineLockActive(now) ||
            (next > 0 && next - now in 0..2 * 3_600_000L)
    }

    suspend fun checkAndInstall(context: Context, manual: Boolean): String {
        val prefs = PlusPrefs(context)
        val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date())
        val status = try {
            val latest = fetchLatest()
            when {
                latest == null -> "No se pudo consultar GitHub ($time)"
                latest.versionCode <= installedVersionCode(context) -> "Al día ($time)"
                !manual && isBadMomentToUpdate(context, prefs) ->
                    "Hay versión nueva; se instalará más tarde, lejos de la alarma ($time)"
                else -> {
                    com.sweak.qralarm.plus.stats.MorningDiary.log(prefs, "Actualizando a ${latest.name}")
                    val apk = download(context, latest.apkUrl)
                    install(context, apk)
                    "Instalando ${latest.name} ($time)"
                }
            }
        } catch (t: Throwable) {
            "Error al actualizar: ${t.javaClass.simpleName} ($time)"
        }
        prefs.lastUpdateStatus = status
        return status
    }

    private suspend fun download(context: Context, url: String): File = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "update.apk")
        var connection = URL(url).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "despertar-plus-updater")
        // GitHub redirects release downloads to another host:
        var redirects = 0
        while (connection.responseCode in 300..399 && redirects < 5) {
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            connection = URL(location).openConnection() as HttpURLConnection
            redirects++
        }
        connection.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
        connection.disconnect()
        file
    }

    private fun install(context: Context, apk: File) {
        val prefs = PlusPrefs(context)
        // The guard must not send the installer's own screens back while updating:
        prefs.updateExemptUntil = System.currentTimeMillis() + 10 * 60_000L

        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val statusIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(statusIntent.intentSender)
        }
    }

    fun notify(context: Context, title: String, text: String, intent: PendingIntent?) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        if (notificationManager.getNotificationChannel(CHANNEL_ID) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Actualizaciones", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        notificationManager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qralarm)
                .setColor(com.sweak.qralarm.plus.PlusNotify.ACCENT)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .apply { if (intent != null) setContentIntent(intent) }
                .build()
        )
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(confirm) }
                Updater.notify(
                    context,
                    "Actualización lista",
                    "Toca para instalar la nueva versión de Despertar.",
                    PendingIntent.getActivity(context, 0, confirm, PendingIntent.FLAG_IMMUTABLE)
                )
            }
            PackageInstaller.STATUS_SUCCESS -> {
                PlusPrefs(context).lastUpdateStatus = "Actualizado a ${Updater.installedVersionName(context)}"
            }
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "desconocido"
                PlusPrefs(context).lastUpdateStatus = "La instalación falló: $message"
            }
        }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (PlusPrefs(applicationContext).autoUpdate) {
            Updater.checkAndInstall(applicationContext, manual = false)
        }
        return Result.success()
    }
}

object UpdateScheduler {
    fun ensureScheduled(context: Context) {
        try {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "despertar-plus-update",
                // Every 6 h: an update put off (night, a morning in progress) gets another chance the same day.
                ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                    .setInitialDelay(1, TimeUnit.HOURS)
                    .build()
            )
        } catch (_: Throwable) {
            /* no-op */
        }
    }
}
