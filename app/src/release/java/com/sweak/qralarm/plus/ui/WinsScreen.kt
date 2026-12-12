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

private fun WinKind.icon(): ImageVector = when (this) {
    WinKind.WAKE -> Icons.Rounded.Alarm
    WinKind.MORNING_ROUTINE -> Icons.Rounded.WbSunny
    WinKind.GOALS -> Icons.Rounded.Flag
    WinKind.FOCUS -> Icons.Rounded.Timer
    WinKind.WORD -> Icons.Rounded.Handshake
    WinKind.NIGHT_ROUTINE -> Icons.Rounded.NightsStay
}

private fun WinKind.short(): String = when (this) {
    WinKind.WAKE -> "Arriba"
    WinKind.MORNING_ROUTINE -> "Rutina"
    WinKind.GOALS -> "Plan"
    WinKind.FOCUS -> "Foco"
    WinKind.WORD -> "Palabra"
    WinKind.NIGHT_ROUTINE -> "Noche"
}

/** "Te falta 1 para ganar el día", "¡Día ganado!"… */
internal fun dayLine(day: DayWins): String {
    if (day.possible == 0) return "Hoy aún no hay nada que contar"
    if (day.achieved == day.possible) return "¡Día redondo! ${day.achieved} de ${day.possible}"
    if (day.won) return "¡Día ganado! ${day.achieved} de ${day.possible}"
    val needed = day.possible / 2 + 1 - day.achieved
    return "${day.achieved} de ${day.possible} · te ${if (needed == 1) "falta 1" else "faltan $needed"} para ganar el día"
}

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
                    win.applies -> Modifier.border(1.5.dp, content.copy(alpha = 0.55f), CircleShape)
                    else -> Modifier.background(content.copy(alpha = 0.05f), CircleShape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            win.kind.icon(),
            contentDescription = win.kind.title,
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
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                today.wins.forEach { win ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(min = 52.dp)) {
                        WinBadge(win)
                        Text(
                            win.kind.short(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (win.applies) LocalContentColor.current else muted(),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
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
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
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
                }
                Text(
                    dayLine(today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (today.won) Ok else muted(),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                )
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
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Dot(win.applies, win.done, 14) }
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

        item { MorningsSummary(mornings) { scope.open("mornings") } }

        item {
            Note(
                "Una sola puntuación: días ganados. Ganas el día con más de la mitad de lo que toca hoy (sin alarma no " +
                    "cuenta levantarse, sin plan no cuentan los objetivos). Todo suma ahí: levantarte, rutinas, plan, palabra " +
                    "dada y el jardín del pomodoro. Tu nivel, tus premios y tu racha se miden en días ganados. " +
                    "Fallar un día no pasa nada; dos seguidos, sí."
            )
        }
    }
}

@Composable
private fun Dot(applies: Boolean, done: Boolean, size: Int) {
    val content = LocalContentColor.current
    Box(
        Modifier
            .size(size.dp)
            .then(
                when {
                    applies && done -> Modifier.background(Ok, CircleShape)
                    applies -> Modifier.border(1.5.dp, content.copy(alpha = 0.5f), CircleShape)
                    else -> Modifier.background(content.copy(alpha = 0.08f), CircleShape)
                }
            )
    )
}

/**
 * The first thing on the home screen: the prize you are going for, its photo uncovering as you
 * win days, how many are left, your run and your piggy bank. Nothing motivates if it is hidden.
 */
@Composable
internal fun PrizeHero(scope: ModuleScope) {
    val prefs = scope.prefs
    val prize = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.next(prefs) }
    val run = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.status(prefs) }
    val bank = remember(scope.version) { com.sweak.qralarm.plus.stats.Rewards.piggyBank(prefs) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    androidx.compose.material3.Card(
        shape = shape,
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = Color(0xFF2B1D0E),
            contentColor = Color.White
        ),
        modifier = Modifier.fillMaxWidth().clickable { scope.open("rewards") }
    ) {
        if (prize == null) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = Gold, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Ponte un premio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Text(
                    "Algo que te apetezca de verdad, con una foto. Se va descubriendo a medida que ganas días, y cuando llegas, es tuyo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (run.won > 0) HeroStats(run.won, run.best, bank)
            }
            return@Card
        }
        val r = prize.reward
        if (r.photo.isNotBlank()) {
            Box {
                RewardPhoto(
                    r.photo,
                    prize.fraction,
                    Modifier.fillMaxWidth().height(170.dp),
                    rounded = 0
                )
                Text(
                    "${(prize.fraction * 100).toInt()} % descubierto",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.5f), androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = Gold, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("Vas a por", style = MaterialTheme.typography.labelLarge, color = Gold)
            }
            Text(
                r.text,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 2.dp)
            )
            androidx.compose.material3.LinearProgressIndicator(
                progress = { prize.fraction },
                color = Gold,
                trackColor = Color.White.copy(alpha = 0.15f),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(10.dp)
            )
            Text(
                when (prize.left) {
                    0 -> "¡Lo tienes!"
                    1 -> "¡Te falta 1! Gana hoy y es tuyo."
                    else -> "Te faltan ${prize.left} · llevas ${prize.won} de ${r.days} ${r.unit}"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp)
            )
            prize.eta?.let {
                Text(
                    "A tu ritmo, hacia el " + java.text.SimpleDateFormat("d 'de' MMMM", java.util.Locale("es")).format(java.util.Date(it)),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
            if (r.why.isNotBlank()) {
                Text(
                    "Por qué: ${r.why}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            HeroStats(run.won, run.best, bank)
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HeroStats(won: Int, best: Int, bank: Int) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = Fire, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                when (won) {
                    0 -> "Empieza hoy tu racha"
                    1 -> "1 día seguido"
                    else -> "$won días seguidos"
                },
                fontWeight = FontWeight.Bold,
                softWrap = false
            )
        }
        if (best > won) Text("Récord: $best", color = Color.White.copy(alpha = 0.7f), softWrap = false)
        if (bank > 0) Text("Hucha: $bank\u00A0€", color = Gold, fontWeight = FontWeight.Bold, softWrap = false)
    }
}
