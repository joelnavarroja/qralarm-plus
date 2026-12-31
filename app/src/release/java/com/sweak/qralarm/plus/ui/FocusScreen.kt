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
                    val step = remember(scope.version) { Pomodoro.task(prefs)?.nextStepLine }
                    Text(prefs.focusTask, style = MaterialTheme.typography.bodySmall, color = muted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (step != null) Text(step.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall, color = muted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Text("Pomodoro", style = MaterialTheme.typography.titleMedium)
                val goal = prefs.focusDailyGoal
                Text(
                    if (goal > 0) "Jardín: $today de $goal flores" else "$today flores hoy",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted()
                )
            }
        }
        if (!Pomodoro.isRunning(prefs)) {
            FilledTonalButton(onClick = { Pomodoro.start(scope.context, "", ""); scope.refresh(); scope.open("focus") }) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("${prefs.focusMinutes} min")
            }
        } else {
            TextButton(colors = dialogButtonColors(), onClick = { scope.open("focus") }) { Text("Ver") }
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
    // What the focus can be for: today's goals, the "if there is time" extras and the week's goals.
    val focusOptions = remember(scope.version) {
        val plan = DayPlans.today(prefs)
        val week = com.sweak.qralarm.plus.stats.WeeklyReview.current(prefs)
        listOf(
            "Lo importante de hoy" to plan.written.filter { !it.done }.map { Triple(it.id, it.text, it.nextStepLine) },
            "Si te da tiempo" to plan.extrasWritten.filter { !it.done }.map { Triple(it.id, it.text, it.nextStepLine) },
            "Objetivos de la semana" to (week?.goals?.mapIndexedNotNull { i, g -> if (g.done) null else Triple("week:${week.week}:$i", g.text, null) } ?: emptyList())
        ).filter { it.second.isNotEmpty() }
    }
    val canFinishLast = remember(scope.version) {
        Pomodoro.isTaskOpen(prefs) && prefs.trustedNow() - prefs.focusLastEndAt < 3 * 3_600_000L
    }
    val grownToday = remember(scope.version) { FocusLog.doneOn(log, todayKey).size }
    // What the pomodoro is for, when it is split into steps: they are ticked here too.
    val stepped = remember(scope.version, phase) { Pomodoro.task(prefs)?.takeIf { it.steps.isNotEmpty() && !it.done } }
    @Composable fun Steps() {
        if (stepped != null) StepList(stepped, Modifier.padding(vertical = 8.dp), accent = BreakColor) { step, done ->
            Pomodoro.tickStep(context, step.id, done)
            scope.refresh()
        }
    }

    var task by remember { mutableStateOf("") }
    var goalId by remember { mutableStateOf("") }
    var confirmAbandon by remember { mutableStateOf(false) }
    var pickingApps by remember { mutableStateOf(false) }
    var addingApps by remember { mutableStateOf(false) }
    var showSettings by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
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
                    val grown = 1f - remaining.toFloat() / Pomodoro.phaseLengthMs(prefs)
                    when (phase) {
                        Pomodoro.FOCUS -> {
                            FocusPlant(grown, Modifier.size(230.dp), variant = grownToday, alive = true)
                            Text(clock(remaining), fontSize = 56.sp, fontWeight = FontWeight.Light)
                            Text(
                                "Tu planta crece · ${(grown * 100).toInt()} % · pomodoro ${prefs.focusRound} de ${prefs.focusRoundsBeforeLong}",
                                style = MaterialTheme.typography.titleSmall,
                                color = muted(),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                prefs.focusTask.ifBlank { "Una sola cosa, sin el móvil." },
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Steps()
                            val blocked = when (prefs.focusBlockMode) {
                                Pomodoro.BLOCK_ALL -> "Todo el móvil bloqueado hasta que florezca."
                                Pomodoro.BLOCK_APPS -> when (val n = prefs.focusPackages.size) {
                                    0 -> null
                                    1 -> "1 app bloqueada hasta que florezca."
                                    else -> "$n apps bloqueadas hasta que florezca."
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
                            FocusSoundPicker(scope, live = true)
                            Button(
                                onClick = { com.sweak.qralarm.plus.focus.FocusActivity.launch(context) },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                                modifier = Modifier.fillMaxWidth().height(52.dp)
                            ) { Text("Pantalla de concentración", style = MaterialTheme.typography.titleMedium) }
                            TextButton(onClick = { confirmAbandon = true }) {
                                Text("Necesito parar", style = MaterialTheme.typography.bodySmall, color = muted())
                            }
                        }
                        Pomodoro.BREAK -> {
                            FocusPlant(1f, Modifier.size(200.dp), variant = (grownToday - 1).coerceAtLeast(0), alive = true)
                            Text("¡Ha florecido!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(
                                (if (Pomodoro.isLongBreak(prefs)) "Descanso largo" else "Descanso") + " · " + clock(remaining),
                                style = MaterialTheme.typography.titleMedium,
                                color = BreakColor
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (Pomodoro.isLongBreak(prefs)) "Ciclo completo. Sal a caminar o estírate."
                                else "Levántate, bebe agua y mira lejos.",
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            if (Pomodoro.isTaskOpen(prefs)) {
                                Steps()
                                Button(
                                    onClick = { Pomodoro.markTaskDone(context); scope.refresh() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5BD08A), contentColor = Color(0xFF0E2A18)),
                                    modifier = Modifier.fillMaxWidth().height(52.dp)
                                ) { Text("¡He terminado «${prefs.focusTask}»!", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                Spacer(Modifier.height(8.dp))
                            }
                            Button(
                                onClick = { Pomodoro.start(context, prefs.focusTask, prefs.focusGoalId); scope.refresh() },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                                modifier = Modifier.fillMaxWidth().height(52.dp)
                            ) { Text("Plantar la siguiente ya", style = MaterialTheme.typography.titleMedium) }
                            TextButton(colors = dialogButtonColors(), onClick = { Pomodoro.endBreak(context); scope.refresh() }) {
                                Text("Terminar por ahora")
                            }
                        }
                        else -> {
                            if (canFinishLast) {
                                Column(
                                    Modifier.fillMaxWidth().padding(bottom = 14.dp)
                                        .background(Color(0xFF5BD08A).copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                                        .padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("¿Terminaste «${prefs.focusTask}»?", style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                                    Steps()
                                    TextButton(onClick = { Pomodoro.markTaskDone(context); scope.refresh() }) {
                                        Text("¡Sí, hecho!", color = Color(0xFF5BD08A), fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            FocusPlant(0f, Modifier.size(170.dp), variant = grownToday)
                            Text(
                                if (grownToday == 0) "Planta tu primera semilla de hoy" else "Planta la semilla nº ${grownToday + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "Crece mientras te concentras ${prefs.focusMinutes} min y florece al acabar.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = muted(),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            OutlinedTextField(
                                value = task,
                                onValueChange = { task = it.replace('\n', ' ').take(90); goalId = "" },
                                label = { Text("¿En qué vas a trabajar?") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            focusOptions.forEach { (header, options) ->
                                Text(
                                    header,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = muted(),
                                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                                )
                                options.forEach { (id, text, step) ->
                                    val picked = goalId == id
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp)
                                            .background(
                                                if (picked) accent.copy(alpha = 0.22f) else LocalContentColor.current.copy(alpha = 0.06f),
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                if (picked) { goalId = ""; task = "" } else { goalId = id; task = text }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(if (picked) "✓" else "•", color = if (picked) accent else muted(), modifier = Modifier.width(20.dp))
                                        Column {
                                            Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (step != null) Text(
                                                step.replaceFirstChar { it.uppercase() },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = muted(),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            val minutes = prefs.focusMinutes
                            StepperSetting(
                                "Duración",
                                "$minutes min",
                                canDecrease = minutes > 5,
                                canIncrease = minutes < 90,
                                onDecrease = { prefs.focusMinutes = (minutes - 5).coerceAtLeast(5); scope.refresh() },
                                onIncrease = { prefs.focusMinutes = (minutes + 5).coerceAtMost(90); scope.refresh() }
                            )
                            FocusSoundPicker(scope)
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = { Pomodoro.start(context, task, goalId); scope.refresh() },
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                                modifier = Modifier.fillMaxWidth().height(56.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Plantar · ${prefs.focusMinutes} min", style = MaterialTheme.typography.titleMedium)
                            }
                            ManualFocus(task) { scope.refresh() }
                        }
                    }
                }
            }
        }

        item { FocusGarden(prefs, log, todayKey) }


        item {
            SettingsGroup {
                Row(
                    Modifier.fillMaxWidth().clickable { showSettings = !showSettings }.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Ajustes del pomodoro", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${prefs.focusMinutes} min · descanso ${prefs.shortBreakMinutes}/${prefs.longBreakMinutes} · meta ${prefs.focusDailyGoal} al día",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted()
                        )
                    }
                    Text(if (showSettings) "▴" else "▾", style = MaterialTheme.typography.titleLarge, color = muted())
                }
            }
        }
        if (showSettings) item {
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
                    title = "Meta diaria",
                    value = "${prefs.focusDailyGoal}",
                    enabled = editable,
                    description = "Pomodoros al día",
                    canDecrease = prefs.focusDailyGoal > 1,
                    canIncrease = prefs.focusDailyGoal < 16,
                    onDecrease = { prefs.focusDailyGoal -= 1; scope.refresh() },
                    onIncrease = { prefs.focusDailyGoal += 1; scope.refresh() }
                )
                MoreOptions("focus_times", "Descansos y ciclos") {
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
                    SwitchSetting(
                        title = "Seguir solo tras el descanso",
                        checked = prefs.focusAutoContinue,
                        enabled = editable,
                        description = "Tras un descanso corto empieza el siguiente pomodoro sin tocar nada."
                    ) { prefs.focusAutoContinue = it; scope.refresh() }
                }
            }
        }

        if (showSettings) item {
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
                    title = "Que no se pueda parar fácil",
                    checked = prefs.focusStrict,
                    enabled = editable,
                    description = if (prefs.unlockCode.isBlank()) {
                        "Para parar un pomodoro hará falta el código de desbloqueo. Regístralo en «Bloquear apps»."
                    } else {
                        "Para parar un pomodoro tendrás que escanear tu código de desbloqueo."
                    }
                ) { prefs.focusStrict = it; scope.refresh() }
            }
        }

        if (showSettings) item {
            Note(
                "Mientras dura un pomodoro, los ajustes de Despertar se bloquean y la hora cambiada a mano no lo acorta. " +
                    "Las apps bloqueadas se pueden abrir un rato escaneando el código, como en los bloqueos por horario."
            )
        }
    }

    if (confirmAbandon) {
        val left = (Pomodoro.remainingMs(prefs) + 59_999) / 60_000
        val grown = 1f - Pomodoro.remainingMs(prefs).toFloat() / Pomodoro.phaseLengthMs(prefs)
        AlertDialog(
            onDismissRequest = { confirmAbandon = false },
            icon = { FocusPlant(grown, Modifier.size(96.dp), variant = grownToday, alive = true) },
            title = { Text("Tu planta va por el ${(grown * 100).toInt()} %", textAlign = TextAlign.Center) },
            text = {
                Text(
                    "Solo quedan $left min para que florezca. Si paras ahora se quedará seca en tu jardín y el ciclo empieza de nuevo." +
                        if (strictWithCode) " Para parar, escanea tu código de desbloqueo." else ""
                )
            },
            confirmButton = {
                Button(
                    onClick = { confirmAbandon = false },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                ) { Text("Seguir creciendo") }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmAbandon = false
                    if (strictWithCode) {
                        scanToAbandon.launch(prefs.unlockCode to "Escanea tu código para parar el pomodoro")
                    } else {
                        Pomodoro.abandon(context)
                        scope.refresh()
                    }
                }) { Text(if (strictWithCode) "Escanear y parar" else "Parar igualmente", color = muted()) }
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

/** Today's garden: a flower for each pomodoro, a dry one for each stopped, empty pots up to the goal. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusGarden(prefs: PlusPrefs, log: List<com.sweak.qralarm.plus.stats.FocusEntry>, todayKey: String) {
    val todays = log.filter { it.day == todayKey }.sortedBy { it.at }
    val grown = todays.count { it.done }
    val goal = prefs.focusDailyGoal
    val now = prefs.trustedNow()
    val days = FocusLog.lastDays(log, now)
    val streak = FocusLog.goalStreak(log, goal, now)
    val total = prefs.focusPlants.takeIf { it >= 0 } ?: log.count { it.done }
    SettingsGroup("Tu jardín de hoy") {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$grown", fontSize = 40.sp, fontWeight = FontWeight.Bold)
                Text(
                    " de $goal flores · ${todays.filter { it.done }.sumOf { it.minutes }} min de foco",
                    style = MaterialTheme.typography.titleMedium,
                    color = muted(),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text(
                when {
                    grown >= goal -> "¡Jardín completo! Victoria del día conseguida."
                    goal - grown == 1 -> "Te falta 1 flor para completar el jardín."
                    else -> "Te faltan ${goal - grown} flores para completar el jardín y sumar una victoria al día."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (grown >= goal) Ok else LocalContentColor.current
            )
            Spacer(Modifier.height(12.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                var flower = 0
                todays.forEach { entry ->
                    if (entry.done) {
                        FocusPlant(1f, Modifier.size(54.dp), variant = flower++)
                    } else {
                        FocusPlant((entry.minutes / prefs.focusMinutes.toFloat()).coerceIn(0.3f, 0.85f), Modifier.size(54.dp), dry = true)
                    }
                }
                repeat((goal - grown).coerceAtLeast(0)) { FocusPlant(0f, Modifier.size(54.dp), empty = true) }
            }
            val extra = listOfNotNull(
                if (streak > 0) "Racha: $streak ${if (streak == 1) "día" else "días"} con el jardín completo" else null,
                if (total > 0) "$total ${if (total == 1) "flor" else "flores"} en total" else null
            )
            if (extra.isNotEmpty()) {
                Text(extra.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted(), modifier = Modifier.padding(top = 12.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("Últimos 7 días", style = MaterialTheme.typography.labelLarge, color = muted())
            Spacer(Modifier.height(6.dp))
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

/** The background sound of the pomodoro: chosen before planting, or changed while it grows. */
@Composable
private fun FocusSoundPicker(scope: ModuleScope, live: Boolean = false) {
    val prefs = scope.prefs
    var open by remember { mutableStateOf(false) }
    val options = com.sweak.qralarm.plus.mind.Soundscape.Ambient.entries.filter {
        it != com.sweak.qralarm.plus.mind.Soundscape.Ambient.SONG || prefs.practiceSong != null
    }
    val current = com.sweak.qralarm.plus.mind.Soundscape.Ambient.entries.getOrElse(prefs.focusAmbient) { com.sweak.qralarm.plus.mind.Soundscape.Ambient.NONE }
    Box {
        TextButton(colors = dialogButtonColors(), onClick = { open = true }) {
            Text("♪ Sonido: ${current.label}")
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(option.label, fontWeight = if (option == current) FontWeight.Bold else FontWeight.Normal) },
                    onClick = {
                        open = false
                        prefs.focusAmbient = option.ordinal
                        if (live) com.sweak.qralarm.plus.mind.Soundscape.startAmbient(scope.context, option, prefs.practiceSong)
                        scope.refresh()
                    }
                )
            }
        }
    }
}


/**
 * Focused without the timer (or forgot to start it): count it anyway, with a warning, so honest
 * work is never lost. The flower is marked as counted by hand.
 */
@Composable
private fun ManualFocus(task: String, onDone: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("Ya me he concentrado sin temporizador") }
    if (open) {
        var minutes by remember { mutableStateOf(prefs.focusMinutes) }
        var what by remember { mutableStateOf(task) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Contar un rato de foco") },
            text = {
                Column {
                    Text(
                        "Solo si de verdad has estado concentrado, sin móvil, en una sola cosa. Cuenta como flor y queda marcada como «a mano».",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    StepperSetting(
                        "Cuánto rato", "$minutes min",
                        canDecrease = minutes > 5, canIncrease = minutes < 180,
                        onDecrease = { minutes = (minutes - 5).coerceAtLeast(5) },
                        onIncrease = { minutes = (minutes + 5).coerceAtMost(180) }
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = what, onValueChange = { what = it.take(60) },
                        label = { Text("En qué") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { Pomodoro.logManual(context, minutes, what); open = false; onDone() }) { Text("Contarlo") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } }
        )
    }
}
