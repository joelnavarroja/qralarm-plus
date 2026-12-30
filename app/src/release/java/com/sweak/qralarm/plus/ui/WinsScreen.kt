package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.stats.DayWins
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.stats.Win
import com.sweak.qralarm.plus.stats.WinKind
import com.sweak.qralarm.plus.stats.Wins
import java.util.Calendar

private val Gold = Color(0xFFFFC857)
private val Fire = Color(0xFFFFB74D)

internal fun WinKind.icon(): ImageVector = when (this) {
    WinKind.WAKE -> Icons.Rounded.Alarm
    WinKind.MORNING_ROUTINE -> Icons.Rounded.WbSunny
    WinKind.GOALS -> Icons.Rounded.Flag
    WinKind.FOCUS -> Icons.Rounded.Timer
    WinKind.WORD -> Icons.Rounded.Handshake
    WinKind.NIGHT_ROUTINE -> Icons.Rounded.NightsStay
    WinKind.JOURNAL -> Icons.Rounded.EditNote
}

internal fun WinKind.short(): String = when (this) {
    WinKind.WAKE -> "Arriba"
    WinKind.MORNING_ROUTINE -> "Rutina"
    WinKind.GOALS -> "Plan"
    WinKind.FOCUS -> "Foco"
    WinKind.WORD -> "Palabra"
    WinKind.NIGHT_ROUTINE -> "Noche"
    WinKind.JOURNAL -> "Bitácora"
}

/** "Te falta 1 para ganar el día", "¡Día ganado!"… */
internal fun dayLine(day: DayWins): String {
    if (day.possible == 0) return "Hoy aún no hay nada que contar"
    if (day.achieved == day.possible) return "¡Día redondo! ${day.achieved} de ${day.possible}"
    val almost = if (day.almost > 0) " y ${day.almost} casi" else ""
    if (day.won) return "¡Día ganado! ${day.achieved} de ${day.possible}$almost"
    return "${day.achieved} de ${day.possible}$almost · te ${if (day.needed == 1) "falta 1" else "faltan ${day.needed}"} para ganar el día"
}

/** A win with one single thing missing: «casi» is not a fail, it counts half. */
@Composable
internal fun AlmostLine(scope: ModuleScope, day: String, win: Win, title: Boolean = false, past: Boolean = false, modifier: Modifier = Modifier) {
    if (!win.canBeAlmost) return
    // With large text the button drops under it instead of squeezing it.
    androidx.compose.foundation.layout.FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            if (title) Text(win.kind.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (win.almost) "Casi: cuenta la mitad" else if (past) "Te faltó solo una cosa" else "Te falta solo una cosa",
                style = MaterialTheme.typography.bodySmall,
                color = if (win.almost) Ok else muted()
            )
        }
        TextButton(colors = dialogButtonColors(), onClick = {
            Wins.setAlmost(scope.prefs, day, win.kind, !win.almost)
            scope.refresh()
        }) { Text(if (win.almost) "Quitar" else "Contar como casi") }
    }
}

/** A «casi»: half full, so it is told apart by its shape and not only by its shade. */
private val HalfFull = androidx.compose.ui.graphics.Brush.verticalGradient(
    0f to androidx.compose.ui.graphics.Color.Transparent,
    0.5f to androidx.compose.ui.graphics.Color.Transparent,
    0.5f to Ok,
    1f to Ok
)

/** A win as a round badge: lit when done, outlined when still to do, faint when it does not count today. */
@Composable
private fun WinBadge(win: Win, size: Int = 40) {
    val content = LocalContentColor.current
    Box(
        Modifier
            .size(size.dp)
            .then(
                when {
                    win.applies && win.done -> Modifier.background(Ok, CircleShape)
                    win.almost -> Modifier.background(HalfFull, CircleShape).border(1.5.dp, Ok, CircleShape)
                    win.applies -> Modifier.border(1.5.dp, content.copy(alpha = 0.55f), CircleShape)
                    else -> Modifier.background(content.copy(alpha = 0.05f), CircleShape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            win.kind.icon(),
            contentDescription = win.kind.title + when {
                win.applies && win.done -> ": hecho"
                win.almost -> ": casi"
                win.applies -> ": pendiente"
                else -> ": hoy no cuenta"
            },
            tint = when {
                win.applies && win.done -> Color.White
                win.applies -> content
                else -> content.copy(alpha = 0.25f)
            },
            modifier = Modifier.size((size * 0.5f).dp)
        )
    }
}

/** Home card: today's wins and the streak of days won. */
@Composable
internal fun WinsCard(scope: ModuleScope) {
    val prefs = scope.prefs
    val today = remember(scope.version) { Wins.forDay(prefs, com.sweak.qralarm.plus.plan.DayPlans.dayKey(prefs, 0)) }
    val run = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.status(prefs) }
    val streak = run.won
    SettingsGroup {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable { scope.open("wins") }
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = Gold)
                Spacer(Modifier.width(8.dp))
                Text("Gana el día", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (streak > 0) {
                    Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Fire, modifier = Modifier.size(18.dp))
                    Text("$streak", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                }
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = muted())
            }
            // In one line; in two when large text would make the names run into each other.
            val config = androidx.compose.ui.platform.LocalConfiguration.current
            val perRow = if (config.screenWidthDp / config.fontScale < 310) 4 else today.wins.size.coerceAtLeast(1)
            today.wins.chunked(perRow).forEach { wins -> Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                wins.forEach { win ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        WinBadge(win)
                        Text(
                            win.kind.short(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (win.applies) LocalContentColor.current else muted(),
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                repeat(perRow - wins.size) { Spacer(Modifier.weight(1f)) }
            } }
            Text(
                dayLine(today),
                style = MaterialTheme.typography.bodyMedium,
                color = if (today.won) Ok else muted(),
                modifier = Modifier.padding(top = 12.dp)
            )
            if (run.keyDay) {
                Text(
                    if (run.todayWon) "¡Rescatado! Ayer se escapó y hoy has respondido"
                    else "Día clave: ayer se escapó, hoy toca ganarlo",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (run.todayWon) Ok else Fire,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            PrizeLine(scope)
        }
    }
}

private val LETTERS = mapOf(
    Calendar.MONDAY to "L", Calendar.TUESDAY to "M", Calendar.WEDNESDAY to "X", Calendar.THURSDAY to "J",
    Calendar.FRIDAY to "V", Calendar.SATURDAY to "S", Calendar.SUNDAY to "D"
)

private fun letter(day: String): String = try {
    val (y, m, d) = day.split('-').map { it.toInt() }
    LETTERS[Calendar.getInstance().apply { clear(); set(y, m - 1, d) }.get(Calendar.DAY_OF_WEEK)] ?: ""
} catch (_: Throwable) {
    ""
}

@Composable
internal fun WinsScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val week = remember(scope.version) { Wins.lastDays(prefs, 7) }
    val run = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.status(prefs) }
    val today = week.last()
    val mornings = remember(scope.version) { WakeLog.load(prefs) }

    PlusScreenScaffold("Victorias", scope.back) {
        item { RunCard(run) }

        item {
            SettingsGroup("Hoy") {
                today.wins.forEachIndexed { index, win ->
                    if (index > 0) RowDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (win.canBeAlmost) 0.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        WinBadge(win, size = 36)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                win.kind.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (win.applies) LocalContentColor.current else muted()
                            )
                            Text(
                                if (win.applies) win.detail else "${win.detail} · hoy no cuenta",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (win.applies && win.done) Ok else muted()
                            )
                        }
                        val action = when {
                            win.done -> null
                            win.kind == WinKind.GOALS -> "Plan" to { scope.open("plan") }
                            win.kind == WinKind.FOCUS && win.applies && !Pomodoro.isRunning(prefs) -> "Plantar" to { scope.open("focus") }
                            win.kind == WinKind.WORD && win.applies -> "Marcar" to { scope.open("creed") }
                            win.kind == WinKind.NIGHT_ROUTINE && !win.applies -> "Activar" to { scope.open("night") }
                            win.kind == WinKind.MORNING_ROUTINE && !prefs.routineEnabled -> "Activar" to { scope.open("morning") }
                            else -> null
                        }
                        if (action != null) {
                            TextButton(colors = dialogButtonColors(), onClick = action.second) { Text(action.first) }
                        }
                    }
                    // Its own line, in step with the texts and the buttons above.
                    AlmostLine(scope, today.day, win, modifier = Modifier.padding(start = 66.dp, end = 16.dp, bottom = 4.dp))
                }
                Text(
                    dayLine(today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (today.won) Ok else muted(),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp)
                )
            }
        }

        // Often it is only the morning after that you look back: yesterday can still be a «casi».
        val yesterday = week[week.size - 2]
        val close = yesterday.wins.filter { it.canBeAlmost }
        if (close.isNotEmpty()) item {
            SettingsGroup("Ayer, por poco") {
                close.forEachIndexed { i, win ->
                    if (i > 0) RowDivider()
                    AlmostLine(scope, yesterday.day, win, title = true, past = true, modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp))
                }
            }
        }

        item { MomentsSection(scope) }
        item {
            SettingsGroup("Última semana") {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(96.dp))
                        week.forEach { day ->
                            Text(
                                letter(day.day),
                                style = MaterialTheme.typography.labelSmall,
                                color = muted(),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    WinKind.entries.forEach { kind ->
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.width(96.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(kind.icon(), contentDescription = null, tint = muted(), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(kind.short(), style = MaterialTheme.typography.bodySmall)
                            }
                            week.forEach { day ->
                                val win = day.wins.first { it.kind == kind }
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Dot(win.applies, win.done, 14, win.almost) }
                            }
                        }
                    }
                    Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Día", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(96.dp))
                        week.forEach { day ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                if (day.won) Icon(Icons.Rounded.EmojiEvents, contentDescription = "Ganado", tint = Gold, modifier = Modifier.size(20.dp))
                                else Dot(day.possible > 0, false, 14)
                            }
                        }
                    }
                }
            }
        }

        item { ComplianceSection(scope) }

        item { MorningsSummary(mornings) { scope.open("mornings") } }

        item {
            Note(
                "Una sola puntuación: días ganados. Ganas el día con más de la mitad de lo que toca hoy (sin alarma no " +
                    "cuenta levantarse, sin plan no cuentan los objetivos). Todo suma ahí: levantarte, rutinas, plan, palabra " +
                    "dada y el jardín del pomodoro. Si te falta solo una cosa, márcalo como casi: cuenta la mitad. Tu nivel, tus premios y tu racha se miden en días ganados. " +
                    "Fallar un día no pasa nada; dos seguidos, sí."
            )
        }
    }
}

@Composable
private fun Dot(applies: Boolean, done: Boolean, size: Int, almost: Boolean = false) {
    val content = LocalContentColor.current
    Box(
        Modifier
            .size(size.dp)
            .then(
                when {
                    applies && done -> Modifier.background(Ok, CircleShape)
                    almost -> Modifier.background(HalfFull, CircleShape).border(1.5.dp, Ok, CircleShape)
                    applies -> Modifier.border(1.5.dp, content.copy(alpha = 0.5f), CircleShape)
                    else -> Modifier.background(content.copy(alpha = 0.08f), CircleShape)
                }
            )
    )
}

/** The next prize in one line: small photo, how far, how many days left. Opens the rewards. */
@Composable
private fun PrizeLine(scope: ModuleScope) {
    val prize = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.next(scope.prefs) }
    val bank = remember(scope.version) {
        com.sweak.qralarm.plus.stats.Rewards.piggy(scope.prefs)?.balance ?: com.sweak.qralarm.plus.stats.Rewards.piggyBank(scope.prefs)
    }
    val surprise = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.hiddenSurprise(scope.prefs) }
    val todayWon = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.status(scope.prefs).todayWon }
    val waiting = remember(scope.version) {
        com.sweak.qralarm.plus.stats.Rewards.load(scope.prefs).firstOrNull { it.earned && !it.enjoyed }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp)
            .background(Gold.copy(alpha = 0.10f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            .clickable { scope.open("rewards") }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val r = prize?.reward
        if (r != null && r.photo.isNotBlank()) {
            RewardPhoto(r.photo, prize.fraction, Modifier.size(44.dp), rounded = 10)
        } else {
            Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = Gold, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if ((prize == null || r == null) && waiting != null) {
                Text("¡Conseguido! ${waiting.text}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("Te lo has ganado: dátelo y márcalo", style = MaterialTheme.typography.bodySmall, color = muted())
            } else if (prize == null || r == null) {
                Text("Ponte un premio", fontWeight = FontWeight.SemiBold)
                Text("Se descubre a medida que ganas días", style = MaterialTheme.typography.bodySmall, color = muted())
            } else {
                Text(
                    r.text,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { prize.fraction },
                    color = Gold,
                    trackColor = Gold.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).height(6.dp)
                )
                Text(
                    when (prize.left) {
                        0 -> "¡Lo tienes!"
                        1 -> if (r.goal == com.sweak.qralarm.plus.stats.RewardGoal.DAYS && !todayWon) "¡Te falta 1! Gana hoy y es tuyo" else "¡Te falta 1!"
                        else -> "Te faltan ${prize.left} ${r.unit}"
                    } + if (bank > 0) " · hucha $bank\u00A0€" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted()
                )
            }
            if (surprise != null) {
                Text(
                    if (todayWon) "🎉 Sorpresa de hoy: $surprise" else "🎁 Hoy hay sorpresa: gana el día y la descubres",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Gold,
                    maxLines = 2
                )
            }
        }
    }
}
