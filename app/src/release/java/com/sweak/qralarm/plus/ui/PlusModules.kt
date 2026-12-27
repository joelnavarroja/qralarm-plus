package com.sweak.qralarm.plus.ui

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.app.NotificationManagerCompat
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.guard.GuardHeal
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.BlockSchedules
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.FocusLog
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.routine.RoutineKind
import com.sweak.qralarm.plus.routine.RoutineStore
import com.sweak.qralarm.plus.sleep.Bedtime
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.update.Updater

/*
 * The app is a list of modules. Each one is a row on the home screen (icon, name, current state)
 * and its own screen. A new feature = a screen file + one entry in [plusModules].
 */

/** The home's sections, in the order of a day: the routines that frame it, the day itself, the mind, what it adds up to, and the alarm and bed. */
internal enum class ModuleGroup(val title: String) {
    PROGRESS("Tus logros"),
    ROUTINES("Rutinas"),
    DAY("Tu día"),
    MIND("Tu mente"),
    SLEEP("Despertar y dormir"),
    APP("La app")
}

/** What every module screen gets: the settings, whether they are locked, and navigation. */
internal class ModuleScope(
    val context: Context,
    val prefs: PlusPrefs,
    /** True in the hours around the alarm: anything that could help escape it is read-only. */
    val locked: Boolean,
    /** Only the alarm's hours (not a block of apps): for the alarm's and the routines' settings. */
    val alarmLocked: Boolean,
    /** Changes after every edit; use it as a `remember` key for values read from settings. */
    val version: Int,
    val refresh: () -> Unit,
    val back: () -> Unit,
    val open: (String) -> Unit
)

internal class PlusModule(
    val key: String,
    /** Where it is listed on the home screen; null = reached from a home card only. */
    val group: ModuleGroup?,
    val title: String,
    val icon: ImageVector,
    val isActive: (Context, PlusPrefs) -> Boolean,
    val summary: (Context, PlusPrefs) -> String,
    val screen: @Composable (ModuleScope) -> Unit
)

internal val plusModules: List<PlusModule> = listOf(
    PlusModule(
        key = "alarm",
        group = ModuleGroup.SLEEP,
        title = "La alarma",
        icon = Icons.Rounded.Alarm,
        isActive = { _, prefs -> GuardService.isRunning() && guardsOn(prefs) > 0 },
        summary = { _, prefs ->
            listOfNotNull(
                if (prefs.travelling) "Modo viaje" else null,
                prefs.alarmSoundSummary.substringBefore(" · ").ifBlank { null },
                if (GuardService.isRunning()) "${guardsOn(prefs)}/4 bloqueos" else "protección apagada",
                if (prefs.wakeCheckMinutes > 0) "comprueba a los ${prefs.wakeCheckMinutes} min" else null
            ).joinToString(" · ")
        },
        screen = { TabbedScreen("La alarma", ALARM_TABS, 0) { t -> alarmPage(it, t) } }
    ),
    PlusModule(
        key = "ringing",
        group = null,
        title = "Mientras suena",
        icon = Icons.Rounded.Alarm,
        isActive = { _, prefs -> GuardService.isRunning() && guardsOn(prefs) > 0 },
        summary = { _, prefs ->
            if (!GuardService.isRunning()) "Protección apagada: actívala en «Configuración inicial»"
            else "${guardsOn(prefs)} de 4 bloqueos activos"
        },
        screen = { TabbedScreen("La alarma", ALARM_TABS, 1) { t -> alarmPage(it, t) } }
    ),
    PlusModule(
        key = "sound",
        group = null,
        title = "Sonido de la alarma",
        icon = Icons.Rounded.MusicNote,
        isActive = { _, _ -> true },
        summary = { _, prefs -> prefs.alarmSoundSummary.ifBlank { "Tono, volumen, vibración y subida gradual" } },
        screen = { TabbedScreen("La alarma", ALARM_TABS, 0) { t -> alarmPage(it, t) } }
    ),
    PlusModule(
        key = "wake_check",
        group = null,
        title = "¿Sigues despierto?",
        icon = Icons.Rounded.Visibility,
        isActive = { _, prefs -> prefs.wakeCheckMinutes > 0 },
        summary = { _, prefs ->
            if (prefs.wakeCheckMinutes > 0) "Te lo pregunta ${prefs.wakeCheckMinutes} min después de apagarla"
            else "Desactivado"
        },
        screen = { TabbedScreen("La alarma", ALARM_TABS, 3) { t -> alarmPage(it, t) } }
    ),
    PlusModule(
        key = "missions",
        group = null,
        title = "Retos para apagarla",
        icon = Icons.Rounded.Alarm,
        isActive = { _, prefs -> com.sweak.qralarm.plus.wake.WakeMission.isEnabled(prefs) },
        summary = { _, _ -> "Sentadillas, luz, agua fría, gratitud…" },
        screen = { TabbedScreen("La alarma", ALARM_TABS, 2) { t -> alarmPage(it, t) } }
    ),
    PlusModule(
        key = "morning",
        group = ModuleGroup.ROUTINES,
        title = "Rutina de mañana",
        icon = Icons.Rounded.WbSunny,
        isActive = { _, prefs -> prefs.routineEnabled },
        summary = { _, prefs ->
            stepsLabel(prefs, RoutineKind.MORNING) +
                if (prefs.routineEnabled) " · empieza al apagar la alarma" else " · desactivada"
        },
        screen = { RoutineScreen(it, RoutineKind.MORNING) }
    ),
    PlusModule(
        key = "tips",
        group = ModuleGroup.SLEEP,
        title = "Trucos para despertar",
        icon = Icons.Rounded.Lightbulb,
        isActive = { _, _ -> true },
        summary = { _, _ -> "Lo que funciona: moverte, luz, agua fría y un premio" },
        screen = { TipsScreen(it) }
    ),
    PlusModule(
        key = "creed",
        group = ModuleGroup.MIND,
        title = "Mi código",
        icon = Icons.Rounded.Explore,
        isActive = { _, prefs -> !com.sweak.qralarm.plus.mind.Creed.isEmpty(prefs) },
        summary = { _, prefs ->
            val creed = com.sweak.qralarm.plus.mind.Creed
            when {
                creed.isEmpty(prefs) -> "Principios, palabra dada y testamento anual ${creed.testamentYear()}"
                else -> {
                    val (m, n) = creed.readToday(prefs)
                    val streak = creed.streak(prefs)
                    (if (m && n) "Leído mañana y noche" else if (m) "Leído esta mañana" else if (n) "Leído esta noche" else "Sin leer hoy") +
                        if (streak > 1) " · $streak días seguidos" else ""
                }
            }
        },
        screen = { CreedScreen(it) }
    ),
    PlusModule(
        key = "journal",
        group = ModuleGroup.MIND,
        title = "Bitácora",
        icon = Icons.Rounded.EditNote,
        isActive = { _, prefs -> prefs.journalEnabled },
        summary = { _, prefs ->
            val j = com.sweak.qralarm.plus.mind.Journal
            when {
                j.canRecover(prefs) -> "Anoche se escapó: escríbela antes de las 12"
                j.isDone(prefs, DayPlans.dayKey(prefs, 0)) -> "Escrita hoy · ${j.doneOfLast(prefs)} de 30 días"
                prefs.nightRoutineEnabled -> "Cuenta con tu rutina de noche · y lo que no salió"
                else -> "3 líneas, a las ${com.sweak.qralarm.plus.focus.AppBlocker.minuteLabel(prefs.planReviewMinute)}"
            }
        },
        screen = { JournalScreen(it) }
    ),
    PlusModule(
        key = "mind",
        group = ModuleGroup.MIND,
        title = "Entrena tu mente",
        icon = Icons.Rounded.Psychology,
        isActive = { _, _ -> true },
        summary = { _, prefs ->
            val done = com.sweak.qralarm.plus.mind.Guide.entries.filter { practicedToday(prefs, it) }
            if (done.isEmpty()) "Meditación, respiración, visualización, afirmaciones…"
            else "Hoy: " + done.joinToString(", ") { it.title.lowercase() }
        },
        screen = { MindScreen(it) }
    ),
    PlusModule(
        key = "plan",
        group = ModuleGroup.DAY,
        title = "Plan del día",
        icon = Icons.Rounded.Flag,
        isActive = { _, prefs -> DayPlans.today(prefs).written.isNotEmpty() },
        summary = { _, prefs ->
            val goals = DayPlans.today(prefs).written
            val minute = java.util.Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }
                .let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }
            val next = goals.filter { !it.done && it.hasTime && it.minute >= minute }.minByOrNull { it.minute }
            when {
                goals.isEmpty() -> "Sin objetivos para hoy"
                goals.all { it.done } -> "Hoy: ${goals.size} de ${goals.size} hechos"
                next != null -> "Hoy: ${goals.count { it.done }} de ${goals.size} · ${DayPlans.timeLabel(next)} ${next.text}"
                else -> "Hoy: ${goals.count { it.done }} de ${goals.size} hechos"
            }
        },
        screen = { PlanScreen(it) }
    ),
    PlusModule(
        key = "review",
        group = ModuleGroup.DAY,
        title = "Revisión semanal",
        icon = Icons.Rounded.Flag,
        isActive = { _, prefs -> com.sweak.qralarm.plus.stats.WeeklyReview.current(prefs) != null || com.sweak.qralarm.plus.stats.WeeklyReview.planned(prefs) != null },
        summary = { _, prefs ->
            val current = com.sweak.qralarm.plus.stats.WeeklyReview.current(prefs)
            val sunday = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY
            when {
                sunday && com.sweak.qralarm.plus.stats.WeeklyReview.planned(prefs) == null -> "Hoy toca: 10 min para cerrar la semana y preparar la siguiente"
                current != null && current.goals.isNotEmpty() -> "Esta semana: ${current.goals.count { it.done }} de ${current.goals.size} objetivos"
                else -> "El domingo: mira atrás y elige los 3 objetivos de tu semana"
            }
        },
        screen = { ReviewScreen(it) }
    ),
    PlusModule(
        key = "focus",
        group = ModuleGroup.DAY,
        title = "Pomodoro",
        icon = Icons.Rounded.Timer,
        isActive = { _, prefs -> Pomodoro.isRunning(prefs) },
        summary = { _, prefs ->
            val done = FocusLog.doneOn(FocusLog.load(prefs), DayPlans.dayKey(prefs)).size
            val left = (Pomodoro.remainingMs(prefs) + 59_999) / 60_000
            when (prefs.focusPhase) {
                Pomodoro.FOCUS -> "En marcha · quedan $left min"
                Pomodoro.BREAK -> "Descanso · quedan $left min"
                else -> "$done de ${prefs.focusDailyGoal} hoy · ${prefs.focusMinutes}/${prefs.shortBreakMinutes} min"
            }
        },
        screen = { FocusScreen(it) }
    ),
    PlusModule(
        key = "bedtime",
        group = ModuleGroup.SLEEP,
        title = "Hora de dormir",
        icon = Icons.Rounded.Bedtime,
        isActive = { _, prefs -> prefs.bedtimeEnabled },
        summary = { _, prefs ->
            val summary = Bedtime.summary(prefs, prefs.nextAlarmMillis)
            when {
                !prefs.bedtimeEnabled -> "Desactivado"
                summary != null -> summary
                Bedtime.isFixed(prefs) -> "Ninguna noche elegida"
                else -> "Dormir ${Bedtime.sleepLabel(prefs.sleepMinutes)} · sin alarma próxima"
            }
        },
        screen = { TabbedScreen("Hora de dormir", BED_TABS, 0) { t -> bedPage(it, t) } }
    ),
    PlusModule(
        key = "night",
        group = ModuleGroup.ROUTINES,
        title = "Rutina de noche",
        icon = Icons.Rounded.NightsStay,
        isActive = { _, prefs -> prefs.nightRoutineEnabled },
        summary = { _, prefs ->
            if (!prefs.nightRoutineEnabled) "Desactivada"
            else stepsLabel(prefs, RoutineKind.NIGHT) + " · " + nightWhenLabel(prefs)
        },
        screen = { RoutineScreen(it, RoutineKind.NIGHT) }
    ),
    PlusModule(
        key = "night_colors",
        group = null,
        title = "Colores de noche",
        icon = Icons.Rounded.Brightness4,
        isActive = { _, prefs -> prefs.nightColors },
        summary = { _, prefs -> nightColorsSummary(prefs) },
        screen = { TabbedScreen("Hora de dormir", BED_TABS, 1) { t -> bedPage(it, t) } }
    ),
    PlusModule(
        key = "block",
        group = null,
        title = "Bloquear apps",
        icon = Icons.Rounded.Block,
        isActive = { _, prefs -> prefs.blockEnabled },
        summary = { _, prefs ->
            val on = prefs.blockSchedules.filter { it.enabled }
            when {
                prefs.blockEnabled && prefs.isInBlockWindow() ->
                    "En marcha · " + (AppBlocker.blockEnd(prefs)?.asUntil()?.lowercase() ?: "ahora")
                prefs.blockEnabled && on.isEmpty() -> "Ningún bloqueo activo"
                prefs.blockEnabled && on.size == 1 ->
                    BlockSchedules.whenLabel(on[0]) + " · " + BlockSchedules.summary(on[0])
                prefs.blockEnabled -> "${on.size} bloqueos · " + on.joinToString(", ") { it.name }
                prefs.unlockCode.isBlank() -> "Desactivado · falta el código de desbloqueo"
                else -> "Desactivado"
            }
        },
        screen = { TabbedScreen("Control de apps", APPS_TABS, 0) { t -> appsPage(it, t) } }
    ),
    PlusModule(
        key = "bug",
        group = ModuleGroup.APP,
        title = "Reportar un fallo",
        icon = Icons.Rounded.BugReport,
        isActive = { _, _ -> true },
        summary = { _, _ -> "Cuéntalo y se arregla: con versión y registro" },
        screen = { BugReportScreen(it) }
    ),
    PlusModule(
        key = "settings",
        group = ModuleGroup.APP,
        title = "Ajustes de la app",
        icon = Icons.Rounded.Checklist,
        isActive = { context, prefs -> pendingSetup(context, prefs) == 0 },
        summary = { context, prefs ->
            when (val pending = pendingSetup(context, prefs)) {
                0 -> "Todo listo"
                1 -> "Falta 1 paso"
                else -> "Faltan $pending pasos"
            } + " · protección, actualizaciones y copia"
        },
        screen = { TabbedScreen("Ajustes de la app", SETTINGS_TABS, 0) { t -> settingsPage(it, t) } }
    ),
    PlusModule(
        key = "setup",
        group = null,
        title = "Configuración inicial",
        icon = Icons.Rounded.Checklist,
        isActive = { context, prefs -> pendingSetup(context, prefs) == 0 },
        summary = { context, prefs ->
            when (val pending = pendingSetup(context, prefs)) {
                0 -> "Todo listo"
                1 -> "Falta 1 paso"
                else -> "Faltan $pending pasos"
            }
        },
        screen = { TabbedScreen("Ajustes de la app", SETTINGS_TABS, 0) { t -> settingsPage(it, t) } }
    ),
    PlusModule(
        key = "protect",
        group = null,
        title = "Proteger la app",
        icon = Icons.Rounded.Shield,
        isActive = { _, prefs -> prefs.protectApp },
        summary = { _, prefs ->
            when {
                !prefs.protectApp -> "Desactivado"
                prefs.protectHoursBefore < 0 -> "Siempre"
                prefs.protectHoursBefore == 0 -> "Mientras suena la alarma"
                else -> "Desde ${prefs.protectHoursBefore} h antes de la alarma"
            }
        },
        screen = { TabbedScreen("Ajustes de la app", SETTINGS_TABS, 2) { t -> settingsPage(it, t) } }
    ),
    PlusModule(
        key = "updates",
        group = null,
        title = "Actualizaciones",
        icon = Icons.Rounded.SystemUpdate,
        isActive = { _, prefs -> prefs.autoUpdate },
        summary = { context, prefs ->
            "Versión ${Updater.installedVersionName(context)} · " +
                if (prefs.autoUpdate) "automáticas" else "manuales"
        },
        screen = { TabbedScreen("Ajustes de la app", SETTINGS_TABS, 3) { t -> settingsPage(it, t) } }
    ),
    PlusModule(
        key = "backup",
        group = null,
        title = "Copia de seguridad",
        icon = Icons.Rounded.Backup,
        isActive = { _, prefs -> prefs.lastBackupAt > 0 },
        summary = { _, prefs -> backupSummary(prefs.lastBackupAt) },
        screen = { TabbedScreen("Ajustes de la app", SETTINGS_TABS, 4) { t -> settingsPage(it, t) } }
    ),
    PlusModule(
        key = "apps",
        group = ModuleGroup.DAY,
        title = "Control de apps",
        icon = Icons.Rounded.HourglassBottom,
        isActive = { _, prefs ->
            prefs.blockEnabled || (prefs.pauseEnabled && prefs.pausePkgs.isNotEmpty()) || (prefs.limitEnabled && prefs.limitPkgs.isNotEmpty())
        },
        summary = { _, prefs ->
            val parts = listOfNotNull(
                if (prefs.blockEnabled && prefs.isInBlockWindow()) "bloqueo en marcha"
                else prefs.blockSchedules.count { it.enabled }.takeIf { prefs.blockEnabled && it > 0 }?.let { "$it ${if (it == 1) "bloqueo" else "bloqueos"}" },
                prefs.pausePkgs.size.takeIf { prefs.pauseEnabled && it > 0 }?.let { "pausa en $it" },
                prefs.limitPkgs.size.takeIf { prefs.limitEnabled && it > 0 }?.let { "tiempo en $it" }
            )
            if (parts.isEmpty()) "Bloqueos, pausa antes de abrir y tiempo por app"
            else parts.joinToString(" · ").replaceFirstChar { it.uppercase() }
        },
        screen = { TabbedScreen("Control de apps", APPS_TABS, 0) { t -> appsPage(it, t) } }
    ),
    PlusModule(
        key = "pause",
        group = null,
        title = "Pausa antes de abrir",
        icon = Icons.Rounded.SelfImprovement,
        isActive = { _, prefs -> prefs.pauseEnabled && prefs.pausePkgs.isNotEmpty() },
        summary = { _, prefs ->
            when {
                !prefs.pauseEnabled -> "10 segundos para pensarlo antes de abrir una app que te distrae"
                prefs.pausePkgs.isEmpty() -> "Elige las apps"
                else -> "${prefs.pausePkgs.size} ${if (prefs.pausePkgs.size == 1) "app" else "apps"} · " + com.sweak.qralarm.plus.focus.PauseGate.todayLabel(prefs)
            }
        },
        screen = { TabbedScreen("Control de apps", APPS_TABS, 1) { t -> appsPage(it, t) } }
    ),
    PlusModule(
        key = "limit",
        group = null,
        title = "Tiempo por app",
        icon = Icons.Rounded.HourglassBottom,
        isActive = { _, prefs -> prefs.limitEnabled && prefs.limitPkgs.isNotEmpty() },
        summary = { _, prefs ->
            when {
                !prefs.limitEnabled -> "Eliges cuánto rato; al acabar, la app descansa"
                prefs.limitPkgs.isEmpty() -> "Elige las apps"
                else -> "${prefs.limitPkgs.size} ${if (prefs.limitPkgs.size == 1) "app" else "apps"} · hoy " +
                    com.sweak.qralarm.plus.focus.AppLimit.duration(com.sweak.qralarm.plus.focus.AppLimit.todayTotal(prefs))
            }
        },
        screen = { TabbedScreen("Control de apps", APPS_TABS, 2) { t -> appsPage(it, t) } }
    ),
    PlusModule(
        key = "progress",
        group = ModuleGroup.PROGRESS,
        title = "Progreso",
        icon = Icons.Rounded.EmojiEvents,
        isActive = { _, _ -> true },
        summary = { _, prefs ->
            val run = com.sweak.qralarm.plus.stats.Rewards.status(prefs).won
            val total = com.sweak.qralarm.plus.stats.Rewards.dayStats(prefs).won
            "$total ${if (total == 1) "día ganado" else "días ganados"} · racha de $run"
        },
        screen = { TabbedScreen("Progreso", PROGRESS_TABS, 0) { t -> progressPage(it, t) } }
    ),
    PlusModule(
        key = "rewards",
        group = ModuleGroup.PROGRESS,
        title = "Premios",
        icon = Icons.Rounded.CardGiftcard,
        isActive = { _, prefs -> com.sweak.qralarm.plus.stats.Rewards.load(prefs).isNotEmpty() },
        summary = { _, prefs ->
            val next = com.sweak.qralarm.plus.stats.Rewards.next(prefs)
            when {
                next != null && next.reward.earned -> "¡${next.reward.text} es tuyo! Dátelo"
                next != null -> "${next.reward.text} · ${(next.fraction * 100).toInt()} %"
                com.sweak.qralarm.plus.stats.Rewards.load(prefs).isEmpty() -> "Prométete algo por cumplir"
                else -> "Todos conseguidos: ¡canjéalos!"
            }
        },
        screen = { RewardsScreen(it) }
    ),
    PlusModule(
        key = "week",
        group = null,
        title = "Tu semana",
        icon = Icons.Rounded.DateRange,
        isActive = { _, prefs -> prefs.weekSummary },
        summary = { _, prefs -> com.sweak.qralarm.plus.stats.WeekSummary.headline(prefs) },
        screen = { TabbedScreen("Progreso", PROGRESS_TABS, 1) { t -> progressPage(it, t) } }
    ),
    PlusModule(
        key = "wins",
        group = null,
        title = "Victorias",
        icon = Icons.Rounded.Insights,
        isActive = { _, _ -> true },
        summary = { _, prefs -> "Racha: ${com.sweak.qralarm.plus.stats.Rewards.status(prefs).won}" },
        screen = { TabbedScreen("Progreso", PROGRESS_TABS, 0) { t -> progressPage(it, t) } }
    ),
    PlusModule(
        key = "mornings",
        group = null,
        title = "Tus mañanas",
        icon = Icons.Rounded.Insights,
        isActive = { _, _ -> true },
        summary = { _, prefs ->
            val level = com.sweak.qralarm.plus.stats.WakeGame.dayLevel(com.sweak.qralarm.plus.stats.Rewards.dayStats(prefs).won)
            "Nivel ${level.number} · ${level.name}"
        },
        screen = { TabbedScreen("Progreso", PROGRESS_TABS, 2) { t -> progressPage(it, t) } }
    )
)

internal fun guardsOn(prefs: PlusPrefs) =
    listOf(prefs.blockLeaveAlarm, prefs.blockPowerMenu, prefs.blockVolumeDown, prefs.resumeAfterReboot).count { it }

private fun stepsLabel(prefs: PlusPrefs, kind: RoutineKind): String {
    val count = RoutineStore.load(prefs, kind).size
    return if (count == 1) "1 paso" else "$count pasos"
}

internal fun nightWhenLabel(prefs: PlusPrefs) =
    if (prefs.nightStartMinute < 0) "con el aviso de dormir" else "a las ${AppBlocker.minuteLabel(prefs.nightStartMinute)}"

// --- Setup checklist ---------------------------------------------------------------------------

internal class SetupItem(
    val title: String,
    val description: String,
    val action: String,
    /** Counts as pending on the home screen when not done. */
    val required: Boolean,
    val visible: (Context) -> Boolean = { true },
    /** Done, pending, or null when there is nothing to check. */
    val ok: (Context, PlusPrefs) -> Boolean?,
    val onAction: (Context, PlusPrefs) -> Unit
)

private fun appUri(context: Context) = Uri.parse("package:${context.packageName}")

internal val setupItems: List<SetupItem> = listOf(
    SetupItem(
        title = "Tus alarmas",
        description = "Crea la alarma con el código del baño y sin aplazamientos. La primera vez, " +
            "QRAlarm te pedirá sus propios permisos.",
        action = "Abrir",
        required = false,
        ok = { _, _ -> null },
        onAction = { context, _ -> openAlarms(context) }
    ),
    SetupItem(
        title = "Bloqueo de cancelación",
        description = "En cada alarma: usa el código y activa «Bloqueo de cancelación» (opciones avanzadas). " +
            "Así no puedes apagarla ni editarla la noche antes sin escanear.",
        action = "Alarmas",
        required = true,
        ok = { _, prefs -> prefs.alarmsWithoutCancelLock == 0 },
        onAction = { context, _ -> openAlarms(context) }
    ),
    SetupItem(
        title = "Servicio de protección",
        description = "Accesibilidad → Despertar · Protección → activar.",
        action = "Activar",
        required = true,
        ok = { _, _ -> GuardService.isRunning() },
        onAction = { context, _ -> context.startActivity(GuardService.settingsIntent()) }
    ),
    SetupItem(
        title = "Que Android no la apague (opcional)",
        description = "Algunos móviles quitan la protección de Accesibilidad al cerrar la app. Con el móvil " +
            "conectado a un ordenador, ejecuta una vez el comando que se copia y se volverá a activar sola.",
        action = "Copiar",
        required = false,
        ok = { context, _ -> GuardHeal.canHeal(context) },
        onAction = { context, _ ->
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("adb", GuardHeal.command(context)))
            Toast.makeText(context, "Comando copiado", Toast.LENGTH_SHORT).show()
        }
    ),
    SetupItem(
        title = "¿Sale en gris?",
        description = "Info de la app → menú ⋮ → «Permitir ajustes restringidos», y vuelve a activarlo.",
        action = "Info",
        required = false,
        visible = { !GuardService.isRunning() },
        ok = { _, _ -> null },
        onAction = { context, _ ->
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri(context)))
        }
    ),
    SetupItem(
        title = "Batería sin restricciones",
        description = "Para que Android no cierre la alarma ni la protección.",
        action = "Permitir",
        required = true,
        ok = { context, _ ->
            context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        },
        onAction = { context, _ ->
            runCatching {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appUri(context)))
            }
        }
    ),
    SetupItem(
        title = "Notificaciones",
        description = "Para la alarma, la rutina y los avisos de ir a dormir.",
        action = "Permitir",
        required = true,
        ok = { context, _ -> NotificationManagerCompat.from(context).areNotificationsEnabled() },
        onAction = { context, _ ->
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }
    ),
    SetupItem(
        title = "Alarma a pantalla completa",
        description = "Para que la alarma se vea aunque el móvil esté bloqueado.",
        action = "Permitir",
        required = true,
        visible = { Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE },
        ok = { context, _ ->
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        },
        onAction = { context, _ ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, appUri(context)))
                }
            }
        }
    ),
    SetupItem(
        title = "Instalar actualizaciones",
        description = "Para que la app se actualice sola desde GitHub.",
        action = "Permitir",
        required = true,
        ok = { context, _ -> context.packageManager.canRequestPackageInstalls() },
        onAction = { context, _ ->
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, appUri(context)))
        }
    ),
    SetupItem(
        title = "Menú de apagado (opcional)",
        description = "Pulsa «Calibrar» y abre el menú de apagado en los 30 s siguientes: así sabrá cerrarlo mientras suena.",
        action = "Calibrar",
        required = false,
        ok = { _, prefs -> prefs.powerMenuSignatures.isNotEmpty() },
        onAction = { context, prefs ->
            if (!GuardService.isRunning()) {
                Toast.makeText(context, "Activa primero el servicio de protección", Toast.LENGTH_LONG).show()
            } else {
                prefs.calibrateUntil = System.currentTimeMillis() + 30_000
                Toast.makeText(context, "Abre ahora el menú de apagado", Toast.LENGTH_LONG).show()
            }
        }
    )
)

internal fun pendingSetup(context: Context, prefs: PlusPrefs): Int =
    setupItems.count { it.required && it.visible(context) && it.ok(context, prefs) == false }

internal val PROGRESS_TABS = listOf("Victorias", "Semana", "Mañanas")

@Composable
internal fun progressPage(scope: ModuleScope, tab: Int) = when (tab) {
    1 -> WeekScreen(scope)
    2 -> MorningsScreen(scope)
    else -> WinsScreen(scope)
}

internal val APPS_TABS = listOf("Bloqueos", "Pausa", "Con tiempo", "Qué abres")

@Composable
internal fun appsPage(scope: ModuleScope, tab: Int) = when (tab) {
    1 -> PauseScreen(scope)
    2 -> LimitScreen(scope)
    3 -> UsageScreen(scope)
    else -> BlockAppsScreen(scope)
}

internal val ALARM_TABS = listOf("Sonido y códigos", "Mientras suena", "Retos", "¿Sigues despierto?")

@Composable
internal fun alarmPage(scope: ModuleScope, tab: Int) = when (tab) {
    1 -> RingingScreen(scope)
    2 -> MissionScreen(scope)
    3 -> WakeCheckScreen(scope)
    else -> SoundScreen(scope)
}

internal val BED_TABS = listOf("Hora", "Colores de noche")

@Composable
internal fun bedPage(scope: ModuleScope, tab: Int) = when (tab) {
    1 -> NightColorsScreen(scope)
    else -> BedtimeScreen(scope)
}

internal val SETTINGS_TABS = listOf("Configuración", "Colores", "Protección", "Actualizaciones", "Copia")

@Composable
internal fun settingsPage(scope: ModuleScope, tab: Int) = when (tab) {
    1 -> ThemeScreen(scope)
    2 -> ProtectScreen(scope)
    3 -> UpdatesScreen(scope)
    4 -> BackupScreen(scope)
    else -> SetupScreen(scope)
}
