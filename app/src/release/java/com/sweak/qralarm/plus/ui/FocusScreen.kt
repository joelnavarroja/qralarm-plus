package com.sweak.qralarm.plus.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.focus.BlockSchedule
import com.sweak.qralarm.plus.focus.BlockSchedules
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.scan.CodeScanActivity
import com.sweak.qralarm.plus.stats.FocusLog
import kotlinx.coroutines.delay

private val BreakColor = Color(0xFF5BD08A)

/** Ticks every second while a pomodoro or break runs; ends the phase when its time is up. */
@Composable
private fun rememberPomodoroClock(scope: ModuleScope): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = Pomodoro.isRunning(scope.prefs)
    LaunchedEffect(running, scope.version) {
        while (Pomodoro.isRunning(scope.prefs)) {
            now = System.currentTimeMillis()
            if (Pomodoro.remainingMs(scope.prefs, now) == 0L) {
                Pomodoro.checkDue(scope.context)
                scope.refresh()
            }
            delay(1_000)
        }
        now = System.currentTimeMillis()
    }
    return now
}

private fun clock(ms: Long): String {
    val s = (ms + 999) / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

/** The pomodoro line of the home card: running countdown, or today's count and a start button. */
@Composable
internal fun FocusLine(scope: ModuleScope) {
    val prefs = scope.prefs
    val now = rememberPomodoroClock(scope)
    val today = remember(scope.version) { FocusLog.doneOn(FocusLog.load(prefs), DayPlans.dayKey(prefs)).size }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { scope.open("focus") }
            .padding(top = 10.dp, bottom = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val focus = prefs.focusPhase == Pomodoro.FOCUS
        Icon(
            Icons.Rounded.Timer,
            contentDescription = null,
            tint = if (prefs.focusPhase == Pomodoro.BREAK) BreakColor else LocalContentColor.current
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            if (Pomodoro.isRunning(prefs)) {
                Text(
                    (if (focus) "Pomodoro ${prefs.focusRound} de ${prefs.focusRoundsBeforeLong}" else "Descanso") +
                        " · " + clock(Pomodoro.remainingMs(prefs, now)),
                    style = MaterialTheme.typography.titleMedium
                )
                if (focus && prefs.focusTask.isNotBlank()) {
                    Text(prefs.focusTask, style = MaterialTheme.typography.bodySmall, color = muted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Text("Pomodoro", style = MaterialTheme.typography.titleMedium)
                val goal = prefs.focusDailyGoal
                Text(
                    if (goal > 0) "$today de $goal hoy" else "$today hoy",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted()
                )
            }
        }
        if (!Pomodoro.isRunning(prefs)) {
            FilledTonalButton(onClick = { scope.open("focus") }) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("${prefs.focusMinutes} min")
            }
        } else {
            TextButton(colors = dialogButtonColors(), onClick = { scope.open("focus") }) { Text("Ver") }
        }
    }
}

/** The ring: how much of the phase is left. */
@Composable
private fun FocusDial(progress: Float, color: Color, time: String, label: String) {
    val track = LocalContentColor.current.copy(alpha = 0.12f)
    Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val stroke = 14.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(time, fontSize = 56.sp, fontWeight = FontWeight.Light)
            Text(label, style = MaterialTheme.typography.titleSmall, color = muted())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FocusScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    val now = rememberPomodoroClock(scope)
    val phase = remember(scope.version, now) { prefs.focusPhase }
    val running = phase != Pomodoro.IDLE
    val editable = !running
    val (accent, onAccent) = plusAccent()
    val log = remember(scope.version) { FocusLog.load(prefs) }
    val todayKey = remember(scope.version) { DayPlans.dayKey(prefs) }
    val todayGoals = remember(scope.version) { DayPlans.today(prefs).written.filter { !it.done } }

    var task by remember { mutableStateOf("") }
    var goalId by remember { mutableStateOf("") }
    var confirmAbandon by remember { mutableStateOf(false) }
    var pickingApps by remember { mutableStateOf(false) }
    var addingApps by remember { mutableStateOf(false) }
    val scanToAbandon = rememberLauncherForActivityResult(CodeScanActivity.Contract()) { code ->
        if (code != null) {
            Pomodoro.abandon(context)
            scope.refresh()
        }
    }
    val strictWithCode = prefs.focusStrict && prefs.unlockCode.isNotBlank()

    PlusScreenScaffold(title = "Pomodoro", onBack = scope.back) {
        item {
            SettingsGroup {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val remaining = Pomodoro.remainingMs(prefs, now)
                    when (phase) {
                        Pomodoro.FOCUS -> FocusDial(
                            progress = remaining.toFloat() / Pomodoro.phaseLengthMs(prefs),
                            color = accent,
                            time = clock(remaining),
                            label = "Pomodoro ${prefs.focusRound} de ${prefs.focusRoundsBeforeLong}"
                        )
                        Pomodoro.BREAK -> FocusDial(
                            progress = remaining.toFloat() / Pomodoro.phaseLengthMs(prefs),
                            color = BreakColor,
                            time = clock(remaining),
                            label = if (Pomodoro.isLongBreak(prefs)) "Descanso largo" else "Descanso"
                        )
                        else -> FocusDial(1f, LocalContentColor.current.copy(alpha = 0.3f), "${prefs.focusMinutes}:00", "Listo")
                    }
                    Spacer(Modifier.height(12.dp))
                    when (phase) {
                        Pomodoro.FOCUS -> {
                            Text(
                                prefs.focusTask.ifBlank { "Una sola cosa, sin el móvil." },
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            val blocked = when (prefs.focusBlockMode) {
                                Pomodoro.BLOCK_ALL -> "Todo el móvil bloqueado hasta el descanso."
                                Pomodoro.BLOCK_APPS -> when (val n = prefs.focusPackages.size) {
                                    0 -> null
                                    1 -> "1 app bloqueada hasta el descanso."
                                    else -> "$n apps bloqueadas hasta el descanso."
                                }
                                else -> null
                            }
                            if (blocked != null) {
                                Text(blocked, style = MaterialTheme.typography.bodySmall, color = muted(), textAlign = TextAlign.Center)
                            }
                            if (prefs.focusBlockMode == Pomodoro.BLOCK_APPS) {
                                TextButton(colors = dialogButtonColors(), onClick = { addingApps = true }) {
                                    Text("+ Bloquear otra app")
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(
                                onClick = { confirmAbandon = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Abandonar")
                            }
                        }
                        Pomodoro.BREAK -> {
                            Text(
                                if (Pomodoro.isLongBreak(prefs)) "Ciclo completo. Sal a caminar o estírate."
                                else "Levántate, bebe agua y mira lejos.",
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = { Pomodoro.start(context, prefs.focusTask, prefs.focusGoalId); scope.refresh() },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                                modifier = Modifier.fillMaxWidth().height(52.dp)
                            ) { Text("Empezar el siguiente ya", style = MaterialTheme.typography.titleMedium) }
                            TextButton(colors = dialogButtonColors(), onClick = { Pomodoro.endBreak(context); scope.refresh() }) {
                                Text("Terminar por ahora")
                            }
                        }
                        else -> {
                            OutlinedTextField(
                                value = task,
                                onValueChange = { task = it.replace('\n', ' ').take(90); goalId = "" },
                                label = { Text("¿En qué vas a trabajar?") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (todayGoals.isNotEmpty()) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    todayGoals.forEach { goal ->
                                        FilterChip(
                                            selected = goalId == goal.id,
                                            onClick = {
                                                if (goalId == goal.id) {
                                                    goalId = ""; task = ""
                                                } else {
                                                    goalId = goal.id; task = goal.text
                                                }
                                            },
                                            label = { Text(goal.text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = { Pomodoro.start(context, task, goalId); scope.refresh() },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                                modifier = Modifier.fillMaxWidth().height(56.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Empezar · ${prefs.focusMinutes} min", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }

        item { FocusStats(prefs, log, todayKey) }

        item {
            SettingsGroup("Tiempos") {
                StepperSetting(
                    title = "Pomodoro",
                    value = "${prefs.focusMinutes} min",
                    enabled = editable,
                    canDecrease = prefs.focusMinutes > 5,
                    canIncrease = prefs.focusMinutes < 90,
                    onDecrease = { prefs.focusMinutes -= 5; scope.refresh() },
                    onIncrease = { prefs.focusMinutes += 5; scope.refresh() }
                )
                RowDivider()
                StepperSetting(
                    title = "Descanso corto",
                    value = "${prefs.shortBreakMinutes} min",
                    enabled = editable,
                    canDecrease = prefs.shortBreakMinutes > 0,
                    canIncrease = prefs.shortBreakMinutes < 30,
                    onDecrease = { prefs.shortBreakMinutes -= 1; scope.refresh() },
                    onIncrease = { prefs.shortBreakMinutes += 1; scope.refresh() }
                )
                RowDivider()
                StepperSetting(
                    title = "Descanso largo",
                    value = "${prefs.longBreakMinutes} min",
                    enabled = editable,
                    description = "Tras ${prefs.focusRoundsBeforeLong} pomodoros",
                    canDecrease = prefs.longBreakMinutes > 0,
                    canIncrease = prefs.longBreakMinutes < 60,
                    onDecrease = { prefs.longBreakMinutes = (prefs.longBreakMinutes - 5).coerceAtLeast(0); scope.refresh() },
                    onIncrease = { prefs.longBreakMinutes += 5; scope.refresh() }
                )
                RowDivider()
                StepperSetting(
                    title = "Pomodoros por ciclo",
                    value = "${prefs.focusRoundsBeforeLong}",
                    enabled = editable,
                    canDecrease = prefs.focusRoundsBeforeLong > 2,
                    canIncrease = prefs.focusRoundsBeforeLong < 8,
                    onDecrease = { prefs.focusRoundsBeforeLong -= 1; scope.refresh() },
                    onIncrease = { prefs.focusRoundsBeforeLong += 1; scope.refresh() }
                )
                RowDivider()
                StepperSetting(
                    title = "Meta diaria",
                    value = "${prefs.focusDailyGoal}",
                    enabled = editable,
                    description = "Pomodoros al día",
                    canDecrease = prefs.focusDailyGoal > 1,
                    canIncrease = prefs.focusDailyGoal < 16,
                    onDecrease = { prefs.focusDailyGoal -= 1; scope.refresh() },
                    onIncrease = { prefs.focusDailyGoal += 1; scope.refresh() }
                )
                RowDivider()
                SwitchSetting(
                    title = "Seguir solo tras el descanso",
                    checked = prefs.focusAutoContinue,
                    enabled = editable,
                    description = "Tras un descanso corto empieza el siguiente pomodoro sin tocar nada."
                ) { prefs.focusAutoContinue = it; scope.refresh() }
            }
        }

        item {
            SettingsGroup("Durante el pomodoro") {
                ChoiceSetting(
                    title = "Bloquear",
                    options = listOf(Pomodoro.BLOCK_APPS, Pomodoro.BLOCK_ALL, Pomodoro.BLOCK_NONE),
                    selected = prefs.focusBlockMode,
                    label = {
                        when (it) {
                            Pomodoro.BLOCK_APPS -> "Apps elegidas"
                            Pomodoro.BLOCK_ALL -> "Todo el móvil"
                            else -> "Nada"
                        }
                    },
                    enabled = editable,
                    description = if (prefs.focusBlockMode == Pomodoro.BLOCK_ALL) {
                        "Siguen abiertos el teléfono, Despertar y lo esencial del sistema."
                    } else null
                ) { prefs.focusBlockMode = it; scope.refresh() }
                if (prefs.focusBlockMode == Pomodoro.BLOCK_APPS) {
                    RowDivider()
                    val count = prefs.focusPackages.size
                    ValueSetting(
                        title = "Apps",
                        value = if (count == 0) "Elegir" else "$count",
                        enabled = editable,
                        description = if (count == 0) "Ninguna todavía: elige tus apps de distracción." else null
                    ) { pickingApps = true }
                }
                RowDivider()
                SwitchSetting(
                    title = "Sin rendirse",
                    checked = prefs.focusStrict,
                    enabled = editable,
                    description = if (prefs.unlockCode.isBlank()) {
                        "Para abandonar un pomodoro hará falta el código de desbloqueo. Regístralo en «Bloquear apps»."
                    } else {
                        "Para abandonar un pomodoro tendrás que escanear tu código de desbloqueo."
                    }
                ) { prefs.focusStrict = it; scope.refresh() }
            }
        }

        item {
            Note(
                "Mientras dura un pomodoro, los ajustes de Despertar se bloquean y la hora cambiada a mano no lo acorta. " +
                    "Las apps bloqueadas se pueden abrir un rato escaneando el código, como en los bloqueos por horario."
            )
        }
    }

    if (confirmAbandon) {
        val left = (Pomodoro.remainingMs(prefs) + 59_999) / 60_000
        AlertDialog(
            onDismissRequest = { confirmAbandon = false },
            title = { Text("¿Abandonar el pomodoro?") },
            text = {
                Text(
                    "Quedan $left min. Contará como abandonado y el ciclo vuelve a empezar." +
                        if (strictWithCode) " Para abandonarlo, escanea tu código de desbloqueo." else ""
                )
            },
            confirmButton = {
                TextButton(colors = dialogButtonColors(), onClick = {
                    confirmAbandon = false
                    if (strictWithCode) {
                        scanToAbandon.launch(prefs.unlockCode to "Escanea tu código para abandonar el pomodoro")
                    } else {
                        Pomodoro.abandon(context)
                        scope.refresh()
                    }
                }) { Text(if (strictWithCode) "Escanear código" else "Abandonar") }
            },
            dismissButton = {
                TextButton(colors = dialogButtonColors(), onClick = { confirmAbandon = false }) { Text("Seguir") }
            }
        )
    }

    if (pickingApps || addingApps) {
        val running = Pomodoro.isFocus(prefs)
        val before = prefs.focusPackages
        AppPicker(
            selected = before,
            fixed = if (running) before else emptySet(),
            onDismiss = { pickingApps = false; addingApps = false },
            onSave = {
                pickingApps = false
                addingApps = false
                if (running) {
                    // Also into any schedule block running now; the pomodoro's own list grows too.
                    BlockSchedules.addToActive(prefs, it - before)
                    prefs.focusPackages = before + it
                } else {
                    prefs.focusPackages = it
                }
                GuardService.poke()
                scope.refresh()
            }
        )
    }
}

/** Today against the goal, the streak, and the last seven days. */
@Composable
private fun FocusStats(prefs: PlusPrefs, log: List<com.sweak.qralarm.plus.stats.FocusEntry>, todayKey: String) {
    val today = FocusLog.doneOn(log, todayKey)
    val given = log.count { it.day == todayKey && !it.done }
    val goal = prefs.focusDailyGoal
    val now = prefs.trustedNow()
    val days = FocusLog.lastDays(log, now)
    val streak = FocusLog.goalStreak(log, goal, now)
    SettingsGroup("Tu foco") {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${today.size}", fontSize = 40.sp, fontWeight = FontWeight.Bold)
                Text(
                    " de $goal hoy · ${today.sumOf { it.minutes }} min",
                    style = MaterialTheme.typography.titleMedium,
                    color = muted(),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            LinearProgressIndicator(
                progress = { if (goal > 0) (today.size.toFloat() / goal).coerceAtMost(1f) else 0f },
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            )
            val extra = listOfNotNull(
                if (streak > 0) "Racha: $streak ${if (streak == 1) "día" else "días"} cumpliendo la meta" else null,
                if (given > 0) "$given abandonado${if (given == 1) "" else "s"} hoy" else null
            )
            if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted())
            Spacer(Modifier.height(16.dp))
            val max = maxOf(goal, days.maxOfOrNull { it.second } ?: 0, 1)
            Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                days.forEach { (day, count) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        if (count > 0) Text("$count", style = MaterialTheme.typography.labelSmall, color = muted())
                        val reached = count >= goal
                        Box(
                            Modifier
                                .padding(horizontal = 6.dp)
                                .fillMaxWidth()
                                .height((4 + 56f * count / max).dp)
                                .background(
                                    if (reached) Ok else LocalContentColor.current.copy(alpha = if (count > 0) 0.5f else 0.12f),
                                    RoundedCornerShape(6.dp)
                                )
                        )
                        Text(
                            BlockSchedule.DAY_LETTERS[BlockSchedule.dayIndex(day)],
                            style = MaterialTheme.typography.labelSmall,
                            color = muted(),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
