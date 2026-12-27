package com.sweak.qralarm.plus.focus

import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Calendar
import java.util.UUID

/**
 * One blocking period, like an alarm: set hours on chosen days, or while a routine runs; each
 * blocks its own apps (or the whole phone).
 */
@Serializable
data class BlockSchedule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Bloqueo",
    val enabled: Boolean = true,
    /** [HOURS], [MODE], or the key of the routine it lasts for. */
    val trigger: String = HOURS,
    /** Days it starts on: Monday = bit 0 … Sunday = bit 6. */
    val days: Int = ALL_DAYS,
    val startMinute: Int = 23 * 60,
    val endMinute: Int = 7 * 60,
    val blockAll: Boolean = false,
    val packages: Set<String> = emptySet(),
    /** The apps not blocked are not free either: a pause before opening them (a soft block). */
    val pauseRest: Boolean = false,
    val launchApps: Set<String> = emptySet(),
    val durationMinutes: Int = 90
) {
    val isRoutine: Boolean get() = trigger == MORNING || trigger == NIGHT
    val isMode: Boolean get() = trigger == MODE
    fun startsWith(pkg: String) = enabled && isMode && pkg in launchApps
    fun exempts(pkg: String) = isMode && pkg in launchApps

    fun hasDay(index: Int) = days and (1 shl index) != 0

    companion object {
        const val MODE = "mode"
        const val HOURS = "hours"
        const val MORNING = "morning"
        const val NIGHT = "night"
        const val ALL_DAYS = 0b1111111
        const val WEEKDAYS = 0b0011111
        const val WEEKEND = 0b1100000
        val DAY_LETTERS = listOf("L", "M", "X", "J", "V", "S", "D")
        private val DAY_NAMES = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

        /** Monday = 0 … Sunday = 6. */
        fun dayIndex(calendar: Calendar) = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7

        fun daysLabel(days: Int): String = when (days) {
            ALL_DAYS -> "Todos los días"
            WEEKDAYS -> "De lunes a viernes"
            WEEKEND -> "Fines de semana"
            0 -> "Ningún día"
            else -> {
                val chosen = (0..6).filter { days and (1 shl it) != 0 }
                if (chosen.size == 1) "Solo los ${DAY_NAMES[chosen[0]]}" else chosen.joinToString(" ") { DAY_LETTERS[it] }
            }
        }
    }
}

/** A block in force: since when, and until when (null: until its routine ends). Trusted millis. */
class BlockPeriod(val schedule: BlockSchedule, val start: Long, val end: Long?)

object BlockSchedules {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Routines that run longer than this no longer block (a routine left running by mistake). */
    private const val ROUTINE_LIMIT_MS = 3 * 3_600_000L

    fun encode(list: List<BlockSchedule>): String = json.encodeToString(list)

    fun decode(raw: String?): List<BlockSchedule>? = try {
        raw?.let { json.decodeFromString<List<BlockSchedule>>(it) }
    } catch (_: Throwable) {
        null
    }

    /** The block [schedule] puts in force at [now] (the phone's clock), or null. */
    fun periodAt(schedule: BlockSchedule, prefs: PlusPrefs, now: Long): BlockPeriod? {
        if (!schedule.enabled) return null
        if (schedule.isMode) {
            val start = prefs.modeStart(schedule.id)
            val end = start + schedule.durationMinutes.coerceIn(1, 480) * 60_000L
            return if (start > 0 && now + prefs.clockOffset in start until end) BlockPeriod(schedule, start, end) else null
        }
        if (schedule.isRoutine) {
            val running = prefs.routineActive && prefs.routineKind == schedule.trigger &&
                now - prefs.routineStartedAt in 0 until ROUTINE_LIMIT_MS
            return if (running) BlockPeriod(schedule, prefs.routineStartedAt + prefs.clockOffset, null) else null
        }
        val start = schedule.startMinute
        val end = schedule.endMinute
        if (start == end || schedule.days == 0) return null
        val today = Calendar.getInstance().apply { timeInMillis = now + prefs.clockOffset }
        val minute = today.get(Calendar.HOUR_OF_DAY) * 60 + today.get(Calendar.MINUTE)
        val day = BlockSchedule.dayIndex(today)
        return when {
            start < end && schedule.hasDay(day) && minute in start until end ->
                BlockPeriod(schedule, at(today, 0, start), at(today, 0, end))
            start > end && schedule.hasDay(day) && minute >= start ->
                BlockPeriod(schedule, at(today, 0, start), at(today, 1, end))
            // Past midnight: the block that started yesterday evening.
            start > end && schedule.hasDay((day + 6) % 7) && minute < end ->
                BlockPeriod(schedule, at(today, -1, start), at(today, 0, end))
            else -> null
        }
    }

    /**
     * When [schedule] next starts, if that is within [windowMs] after [now] (trusted millis), or
     * null. The night routine's start is planned; the morning one starts with the alarm, whose
     * own protection already covers the time before it.
     */
    fun startWithin(schedule: BlockSchedule, prefs: PlusPrefs, now: Long, windowMs: Long): Long? {
        if (!schedule.enabled || schedule.isMode || windowMs <= 0) return null
        if (schedule.isRoutine) {
            if (schedule.trigger != BlockSchedule.NIGHT) return null
            val at = prefs.nightScheduledAt
            return if (at > now && at - now <= windowMs) at + prefs.clockOffset else null
        }
        if (schedule.startMinute == schedule.endMinute || schedule.days == 0) return null
        val trusted = now + prefs.clockOffset
        val today = Calendar.getInstance().apply { timeInMillis = trusted }
        for (shift in 0..1) {
            val day = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, shift) }
            if (!schedule.hasDay(BlockSchedule.dayIndex(day))) continue
            val start = at(today, shift, schedule.startMinute)
            if (start > trusted && start - trusted <= windowMs) return start
        }
        return null
    }

    /** Starts once per session, even if the gym app is reopened between sets. */
    fun startMode(prefs: PlusPrefs, mode: BlockSchedule, now: Long): Boolean {
        if (!prefs.blockEnabled || !mode.enabled || !mode.isMode || periodAt(mode, prefs, now) != null) return false
        if (!mode.blockAll && (mode.packages - mode.launchApps).isEmpty()) return false
        prefs.startMode(mode.id, now + prefs.clockOffset)
        return true
    }

    fun onOpen(prefs: PlusPrefs, pkg: String, now: Long): List<BlockSchedule> =
        if (!prefs.blockEnabled) emptyList()
        else prefs.blockSchedules.filter { it.startsWith(pkg) && startMode(prefs, it, now) }

    /** The apps blocked right now by the blocks in force that block only some apps. */
    fun activeApps(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): Set<String>? {
        val active = prefs.activeBlocks(now).filter { !it.schedule.blockAll }
        return if (active.isEmpty()) null else active.flatMap { it.schedule.packages }.toSet()
    }

    /**
     * Adds [packages] to every block in force now (a pomodoro too): a distraction found in the
     * middle of a block can be shut out at once. Blocks only grow here, they never lose an app.
     */
    fun addToActive(prefs: PlusPrefs, packages: Set<String>, now: Long = System.currentTimeMillis()): Boolean {
        if (packages.isEmpty()) return false
        val active = prefs.activeBlocks(now).filter { !it.schedule.blockAll }
        if (active.isEmpty()) return false
        if (active.any { it.schedule.trigger == Pomodoro.TRIGGER }) prefs.focusPackages = prefs.focusPackages + packages
        val ids = active.map { it.schedule.id }.toSet()
        prefs.blockSchedules = prefs.blockSchedules.map { if (it.id in ids) it.copy(packages = it.packages + (if (it.isMode) packages - it.launchApps else packages)) else it }
        return true
    }

    private fun at(base: Calendar, dayShift: Int, minuteOfDay: Int): Long =
        (base.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, dayShift)
            set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
            set(Calendar.MINUTE, minuteOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun whenLabel(s: BlockSchedule): String = when (s.trigger) {
        BlockSchedule.MODE -> s.name
        BlockSchedule.MORNING -> "Rutina de mañana"
        BlockSchedule.NIGHT -> "Rutina de noche"
        else -> "${AppBlocker.minuteLabel(s.startMinute)} – ${AppBlocker.minuteLabel(s.endMinute)}"
    }

    fun whatLabel(s: BlockSchedule): String = when {
        s.blockAll -> "todo el móvil"
        s.packages.isEmpty() -> "ninguna app elegida"
        s.packages.size == 1 -> "1 app"
        else -> "${s.packages.size} apps"
    }

    /** "Noche · De lunes a viernes · 3 apps", for lists (the name only if it adds something). */
    fun summary(s: BlockSchedule): String =
        listOfNotNull(
            s.name.takeIf { it != whenLabel(s) },
            when {
                s.isMode -> "${s.durationMinutes} min · " + if (s.launchApps.isEmpty()) "manual" else "al abrir una app"
                s.isRoutine -> "mientras la haces"
                else -> BlockSchedule.daysLabel(s.days)
            },
            whatLabel(s)
        ).joinToString(" · ")

    /** Ready-made periods to start from. */
    fun templates(apps: Set<String>): List<Pair<BlockSchedule, String>> = listOf(
        BlockSchedule(name = "Entrenar", trigger = BlockSchedule.MODE) to
            "Al abrir Dreamfit u otra app, o a mano. Elige la duración y qué bloquear.",
        BlockSchedule(name = "Noche", startMinute = 23 * 60, endMinute = 7 * 60, packages = apps) to
            "23:00 – 07:00, todos los días",
        BlockSchedule(
            name = "Trabajo o estudio", days = BlockSchedule.WEEKDAYS,
            startMinute = 9 * 60, endMinute = 14 * 60, packages = apps
        ) to "09:00 – 14:00, de lunes a viernes",
        BlockSchedule(name = "Rutina de mañana", trigger = BlockSchedule.MORNING, packages = apps) to
            "Mientras haces la rutina de mañana",
        BlockSchedule(name = "Rutina de noche", trigger = BlockSchedule.NIGHT, packages = apps) to
            "Mientras haces la rutina de noche",
        BlockSchedule(name = "Otro horario", startMinute = 16 * 60, endMinute = 18 * 60, packages = apps) to
            "Elige tú horas y días"
    )
}
