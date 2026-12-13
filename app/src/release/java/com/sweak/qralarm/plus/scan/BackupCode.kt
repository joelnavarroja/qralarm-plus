package com.sweak.qralarm.plus.scan

import com.sweak.qralarm.plus.PlusPrefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The spare code: one more QR, kept somewhere else (a drawer, the wallet). Wherever Despertar asks
 * for a code it is accepted instead, in case the real one is lost or damaged. It is for
 * emergencies: if it starts being the usual way out ([MAX_USES] in [WINDOW_DAYS] days) it stops
 * working until the oldest use is that old.
 */
object BackupCode {

    /** As the expected code of a scan: only the spare code is accepted. */
    const val ONLY = "\u0000despertar-backup-only"

    const val MAX_USES = 2
    const val WINDOW_DAYS = 30
    private const val WINDOW_MS = WINDOW_DAYS * 24L * 3_600_000L

    fun isSet(prefs: PlusPrefs) = !prefs.backupCode.isNullOrBlank()

    fun matches(prefs: PlusPrefs, code: String) = isSet(prefs) && code == prefs.backupCode

    /** Uses within the window, oldest first. */
    fun uses(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): List<Long> =
        prefs.backupUses.mapNotNull { it.toLongOrNull() }.filter { now - it < WINDOW_MS }.sorted()

    fun usesLeft(prefs: PlusPrefs) = (MAX_USES - uses(prefs).size).coerceAtLeast(0)

    fun usable(prefs: PlusPrefs) = isSet(prefs) && usesLeft(prefs) > 0

    /** When it works again, if it is spent. */
    fun availableAgain(prefs: PlusPrefs): Long? =
        if (usesLeft(prefs) > 0) null else uses(prefs).firstOrNull()?.plus(WINDOW_MS)

    fun record(prefs: PlusPrefs) {
        val now = System.currentTimeMillis()
        prefs.backupUses = (uses(prefs, now) + now).map { it.toString() }.toSet()
    }

    /** «el 12 de enero». */
    fun dateLabel(at: Long): String = SimpleDateFormat("d 'de' MMMM", Locale.forLanguageTag("es-ES")).format(Date(at))

    /** What to tell when it is spent. */
    fun spentMessage(prefs: PlusPrefs): String {
        val again = availableAgain(prefs)
        return "El código de reserva es para emergencias y ya lo has usado $MAX_USES veces este mes" +
            (again?.let { ": vuelve a funcionar ${dateLabel(it)}" } ?: "")
    }
}
