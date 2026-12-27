package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.focus.AppLimit
import com.sweak.qralarm.plus.focus.Pomodoro
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.PlayArrow
import com.sweak.qralarm.plus.routine.RoutineKind
import com.sweak.qralarm.plus.sleep.Bedtime
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/* Pieces of the home screen: what is going on now and the modules as tiles. */

/** Part of the day, for the greeting and the order of the home cards. */
internal enum class DayPart { MORNING, AFTERNOON, NIGHT }

internal fun dayPart(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): DayPart = when (hour) {
    in 6..13 -> DayPart.MORNING
    in 14..20 -> DayPart.AFTERNOON
    else -> DayPart.NIGHT
}

/** "Buenos días · martes 9 de diciembre". */
internal fun greetingLine(): String {
    val hello = when (dayPart()) {
        DayPart.MORNING -> "Buenos días"
        DayPart.AFTERNOON -> "Buenas tardes"
        DayPart.NIGHT -> "Buenas noches"
    }
    val date = SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "ES")).format(Date())
    return "$hello · $date"
}

private class NowItem(val icon: ImageVector, val text: String, val module: String, val action: (() -> Unit)? = null)

/** What is running right now: blocks, pomodoro, routines, apps with time, the alarm's protection. */
private fun nowItems(context: android.content.Context, prefs: PlusPrefs, now: Long = System.currentTimeMillis()): List<NowItem> = buildList {
    if (prefs.travelling) add(NowItem(Icons.Rounded.Schedule, "Modo viaje activo · revisar códigos", "sound"))
    if (prefs.routineActive) {
        val kind = RoutineKind.of(prefs.routineKind)
        add(NowItem(Icons.Rounded.WbSunny, "${kind.label} en marcha", kind.key))
    }
    else earlyRoutine(context, prefs, now)?.let { add(it) }
    com.sweak.qralarm.plus.stats.WakeLog.load(prefs).lastOrNull()
        ?.takeIf { !it.isUp && now - it.ringAt > 6 * 3_600_000L && com.sweak.qralarm.plus.stats.WakeLog.canRecover(prefs, it, now) }
        ?.let { add(NowItem(Icons.Rounded.Bedtime, "Tu mañana no se registró: recupérala si te levantaste", "mornings")) }
    if (com.sweak.qralarm.plus.stats.Sleep.minimumDay(prefs)) {
        add(NowItem(Icons.Rounded.Bedtime, "Día de mínimos: hoy lo mínimo cuenta", "creed"))
    }
    if (com.sweak.qralarm.plus.mind.Journal.canRecover(prefs)) {
        add(NowItem(Icons.Rounded.EditNote, "Bitácora de anoche: aún cuenta hasta las ${com.sweak.qralarm.plus.mind.Journal.RECOVER_UNTIL_HOUR}:00", "journal"))
    }
    if (Pomodoro.isRunning(prefs)) {
        val left = (Pomodoro.remainingMs(prefs, now) + 59_999) / 60_000
        val what = if (Pomodoro.isFocus(prefs, now)) "Pomodoro" else "Descanso"
        add(NowItem(Icons.Rounded.Timer, "$what · quedan $left min", "focus"))
    }
    val blocks = prefs.activeBlocks(now).filter { it.schedule.trigger != Pomodoro.TRIGGER }
    if (blocks.isNotEmpty()) {
        val names = blocks.joinToString(", ") { "«${it.schedule.name}»" }
        val until = AppBlocker.blockEnd(prefs, now)?.asUntil()?.lowercase()?.let { " · $it" }.orEmpty()
        add(NowItem(Icons.Rounded.Block, "Bloqueo $names$until", "block"))
    } else {
        prefs.upcomingBlock(now)?.let { (schedule, at) ->
            add(NowItem(Icons.Rounded.Schedule, "«${schedule.name}» empieza a las ${Bedtime.timeLabel(at - prefs.clockOffset)}", "block"))
        }
    }
    if (prefs.limitEnabled) {
        val trusted = prefs.trustedNow()
        prefs.limitPkgs.forEach { pkg ->
            val session = AppLimit.session(prefs, pkg) ?: return@forEach
            when (AppLimit.state(prefs, pkg, trusted)) {
                AppLimit.State.FREE -> add(NowItem(Icons.Rounded.HourglassBottom,
                    "${AppBlocker.cachedLabel(context, pkg)} · tu rato acaba a las ${Bedtime.timeLabel(session.freeUntil - prefs.clockOffset)}", "limit"))
                AppLimit.State.REST -> add(NowItem(Icons.Rounded.HourglassBottom,
                    "${AppBlocker.cachedLabel(context, pkg)} descansa hasta las ${Bedtime.timeLabel(session.restUntil - prefs.clockOffset)}", "limit"))
                AppLimit.State.ASK -> Unit
            }
        }
    }
    if (prefs.isAlarmLocked(now) && prefs.ringingSince == 0L && !prefs.routineActive) {
        add(NowItem(Icons.Rounded.Shield, "Alarma protegida: solo se puede hacer más fuerte", "sound"))
    }
}

/** Before its time, a routine can be started (and counts): mornings 4–12 h, evenings from 18 h. */
private fun earlyRoutine(context: android.content.Context, prefs: PlusPrefs, now: Long): NowItem? {
    val hour = java.util.Calendar.getInstance().apply { timeInMillis = now + prefs.clockOffset }.get(java.util.Calendar.HOUR_OF_DAY)
    val kind = when {
        hour in 4..11 && prefs.routineEnabled && !com.sweak.qralarm.plus.stats.WakeLog.routineDoneToday(prefs, now) -> RoutineKind.MORNING
        (hour >= 18 || hour < 3) && prefs.nightRoutineEnabled && !com.sweak.qralarm.plus.routine.NightRoutine.doneTonight(prefs) -> RoutineKind.NIGHT
        else -> return null
    }
    if (com.sweak.qralarm.plus.routine.RoutineStore.load(prefs, kind).isEmpty()) return null
    val text = if (kind == RoutineKind.MORNING) "Empezar la rutina de mañana ya" else "Empezar la rutina de noche ya"
    // start() opens the routine screen itself.
    return NowItem(Icons.Rounded.PlayArrow, text, kind.key) { com.sweak.qralarm.plus.routine.RoutineEngine.start(context, kind) }
}

/** "Ahora mismo": one line per thing in force, each opening its module. Nothing in force, no card. */
@Composable
internal fun NowCard(scope: ModuleScope) {
    val items = nowItems(scope.context, scope.prefs)
    if (items.isEmpty()) return
    SettingsGroup("Ahora mismo") {
        items.forEachIndexed { index, item ->
            if (index > 0) RowDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { item.action?.invoke() ?: scope.open(item.module) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(item.icon, contentDescription = null, tint = Ok, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(item.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = muted())
            }
        }
    }
}

/** A group of modules as a two-column grid of tiles: shorter to scroll than a long list. */
@Composable
internal fun ModuleGrid(
    title: String,
    modules: List<PlusModule>,
    states: Map<String, Pair<String, Boolean>>,
    open: (String) -> Unit
) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = muted(),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            modules.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { module ->
                        val (summary, active) = states.getValue(module.key)
                        ModuleTile(module.icon, module.title, summary, active, Modifier.weight(1f)) { open(module.key) }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ModuleTile(icon: ImageVector, title: String, summary: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.heightIn(min = 92.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = plusCardColor(), contentColor = LocalContentColor.current)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 92.dp)
                .clickable(onClick = onClick)
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon, active, size = 30)
                Spacer(Modifier.width(10.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (active) muted() else muted().copy(alpha = 0.55f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
