package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.plan.DayPlan
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.plan.Goal
import com.sweak.qralarm.plus.routine.RoutineKind
import com.sweak.qralarm.plus.routine.RoutineStore
import com.sweak.qralarm.plus.routine.StepMode
import com.sweak.qralarm.plus.stats.FocusLog
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar

/** Which tab the plan screen opens on (the home card's "plan tomorrow" asks for the second). */
internal object PlanNav {
    var openTomorrow = false
}

private val PLACEHOLDERS = listOf("El más importante", "El segundo", "El tercero")

private fun padded(goals: List<Goal>) = (goals + List(DayPlans.MAX_GOALS) { Goal() }).take(DayPlans.MAX_GOALS)

/**
 * The three goals of [day]: what, and at what time (optional). With [showDone] each has a tick,
 * and with [onFocus] a button to start a pomodoro on it. Saves itself as you type.
 */
@Composable
internal fun GoalsEditor(day: String, showDone: Boolean, onFocus: ((Goal) -> Unit)? = null, onChange: (DayPlan) -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val focusManager = LocalFocusManager.current
    var goals by remember(day) { mutableStateOf(padded(DayPlans.get(prefs, day).goals)) }
    var dirty by remember(day) { mutableStateOf(false) }
    var picking by remember { mutableIntStateOf(-1) }
    val pomodoros = remember(day) { FocusLog.load(prefs) }
    val latestGoals by rememberUpdatedState(goals)
    val latestDirty by rememberUpdatedState(dirty)

    fun update(index: Int, goal: Goal) {
        goals = goals.toMutableList().also { it[index] = goal }
        dirty = true
        onChange(DayPlan(day, goals))
    }

    LaunchedEffect(goals) {
        if (!dirty) return@LaunchedEffect
        delay(400)
        DayPlans.save(context, DayPlan(day, goals))
        dirty = false
    }
    DisposableEffect(day) {
        onDispose { if (latestDirty) DayPlans.save(context, DayPlan(day, latestGoals)) }
    }

    Column(Modifier.padding(vertical = 8.dp)) {
        goals.forEachIndexed { index, goal ->
            if (index > 0) RowDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(Modifier.padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    if (showDone) {
                        Checkbox(
                            checked = goal.done,
                            enabled = goal.text.isNotBlank(),
                            onCheckedChange = { update(index, goal.copy(done = it)) }
                        )
                    } else {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.size(30.dp).background(LocalContentColor.current.copy(alpha = 0.16f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${index + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = goal.text,
                        onValueChange = { update(index, goal.copy(text = it.replace('\n', ' ').take(90))) },
                        placeholder = { Text(PLACEHOLDERS[index]) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            textDecoration = if (goal.done) TextDecoration.LineThrough else null
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AssistChip(
                            onClick = { focusManager.clearFocus(); picking = index },
                            label = { Text(DayPlans.timeLabel(goal) ?: "Poner hora") },
                            leadingIcon = { Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            colors = AssistChipDefaults.assistChipColors(
                                labelColor = LocalContentColor.current,
                                leadingIconContentColor = LocalContentColor.current
                            )
                        )
                        val count = FocusLog.countForGoal(pomodoros, goal.id)
                        if (onFocus != null && goal.text.isNotBlank() && !goal.done) {
                            AssistChip(
                                onClick = { focusManager.clearFocus(); onFocus(goal) },
                                label = { Text(if (count > 0) "Pomodoro · $count" else "Pomodoro") },
                                leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                colors = AssistChipDefaults.assistChipColors(
                                    labelColor = LocalContentColor.current,
                                    leadingIconContentColor = LocalContentColor.current
                                )
                            )
                        } else if (count > 0) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = muted(), modifier = Modifier.size(16.dp))
                            Text("$count", style = MaterialTheme.typography.bodySmall, color = muted())
                        }
                    }
                }
            }
        }
    }

    if (picking >= 0) {
        val goal = goals[picking]
        GoalTimeDialog(
            initialMinute = if (goal.hasTime) goal.minute else suggestedMinute(picking, goals),
            canClear = goal.hasTime,
            onDismiss = { picking = -1 },
            onSave = { minute -> update(picking, goal.copy(minute = minute)); picking = -1 }
        )
    }
}

/** A sensible first time: an hour after the goal before, or 09:00. */
private fun suggestedMinute(index: Int, goals: List<Goal>): Int {
    val before = goals.take(index).lastOrNull { it.hasTime }?.minute ?: return 9 * 60
    return ((before + 60) % (24 * 60)) / 15 * 15
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalTimeDialog(initialMinute: Int, canClear: Boolean, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val state = rememberTimePickerState(initialHour = initialMinute / 60, initialMinute = initialMinute % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿A qué hora?") },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(colors = dialogButtonColors(), onClick = { onSave(state.hour * 60 + state.minute) }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (canClear) TextButton(colors = dialogButtonColors(), onClick = { onSave(-1) }) { Text("Sin hora") }
                TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") }
            }
        }
    )
}

/** "lunes 7", for the tabs. */
private fun dayName(prefs: PlusPrefs, offset: Int): String {
    val day = Calendar.getInstance().apply {
        timeInMillis = prefs.trustedNow()
        add(Calendar.DAY_OF_YEAR, offset)
    }
    return SimpleDateFormat("EEE d", Spanish).format(day.time)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    var tomorrow by remember { mutableStateOf(PlanNav.openTomorrow.also { PlanNav.openTomorrow = false }) }
    val day = remember(tomorrow, scope.version) { DayPlans.dayKey(prefs, if (tomorrow) 1 else 0) }
    var editorKey by remember { mutableIntStateOf(0) }
    var current by remember(day, editorKey) { mutableStateOf(DayPlans.get(prefs, day)) }
    val leftover = remember(day, editorKey) { if (tomorrow) emptyList() else DayPlans.leftover(prefs) }

    PlusScreenScaffold(title = "Plan del día", onBack = scope.back) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to "Hoy · ${dayName(prefs, 0)}", true to "Mañana · ${dayName(prefs, 1)}").forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = tomorrow == value,
                        onClick = { tomorrow = value },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = 2),
                        icon = {}
                    ) { Text(label, maxLines = 1) }
                }
            }
        }

        item {
            val written = current.written
            val done = written.count { it.done }
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(
                    if (tomorrow) "¿Qué 3 cosas harían que mañana valiera la pena?" else "¿Qué 3 cosas harían que hoy valiera la pena?",
                    style = MaterialTheme.typography.titleMedium
                )
                if (!tomorrow && written.isNotEmpty()) {
                    Text(
                        if (done == written.size) "¡Todo hecho! Buen día." else "$done de ${written.size} hechos",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (done == written.size) Ok else muted()
                    )
                }
            }
        }

        item(key = "editor-$day-$editorKey") {
            SettingsGroup {
                GoalsEditor(
                    day = day,
                    showDone = !tomorrow,
                    onFocus = if (tomorrow) null else { goal ->
                        if (!Pomodoro.isFocus(prefs)) Pomodoro.start(context, goal.text, goal.id)
                        scope.open("focus")
                    },
                    onChange = { current = it }
                )
            }
        }

        if (!tomorrow && current.written.isEmpty() && leftover.isNotEmpty()) {
            item {
                SettingsGroup {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (leftover.size == 1) "Ayer quedó 1 sin hacer" else "Ayer quedaron ${leftover.size} sin hacer",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(leftover.joinToString(" · ") { it.text }, style = MaterialTheme.typography.bodySmall, color = muted(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(12.dp))
                        FilledTonalButton(onClick = {
                            DayPlans.save(context, DayPlan(day, leftover.map { it.copy(id = it.id, done = false) }))
                            editorKey++
                        }) { Text("Traer a hoy") }
                    }
                }
            }
        }

        item {
            val night = remember(scope.version, editorKey) { RoutineStore.load(prefs, RoutineKind.NIGHT) }
            val morning = remember(scope.version, editorKey) { RoutineStore.load(prefs, RoutineKind.MORNING) }
            val inNight = night.any { it.mode == StepMode.PLAN }
            val inMorning = morning.any { it.mode == StepMode.PLAN }
            SettingsGroup("En tus rutinas") {
                SwitchSetting(
                    title = "Planificar mañana en la rutina de noche",
                    checked = inNight,
                    // Adding a step is always fine; taking it out waits until nothing is locked.
                    enabled = !inNight || !scope.locked,
                    description = "Primer paso de la noche: escribes los objetivos de mañana antes de dejar el móvil." +
                        if (!prefs.nightRoutineEnabled) " (La rutina de noche está desactivada.)" else ""
                ) { on ->
                    val steps = if (on) listOf(RoutineStore.planStep(RoutineKind.NIGHT)) + night else night.filter { it.mode != StepMode.PLAN }
                    RoutineStore.save(prefs, steps, RoutineKind.NIGHT)
                    editorKey++
                    scope.refresh()
                }
                RowDivider()
                SwitchSetting(
                    title = "Repasar el plan en la rutina de mañana",
                    checked = inMorning,
                    enabled = !inMorning || !scope.locked,
                    description = "Último paso de la mañana: repasas los objetivos de hoy y sus horas."
                ) { on ->
                    val steps = if (on) morning + RoutineStore.planStep(RoutineKind.MORNING) else morning.filter { it.mode != StepMode.PLAN }
                    RoutineStore.save(prefs, steps, RoutineKind.MORNING)
                    editorKey++
                    scope.refresh()
                }
            }
        }

        item {
            Note(
                "Tres, no diez: el primero es el que hace que el día haya valido la pena. Si le pones hora, a esa hora " +
                    "te avisa y te ofrece empezar un pomodoro con él."
            )
        }
    }
}

/** Home card: today's goals with their ticks, and the pomodoro. */
@Composable
internal fun TodayCard(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    val plan = remember(scope.version) { DayPlans.today(prefs) }
    val written = plan.written
    val tomorrowEmpty = remember(scope.version) { DayPlans.tomorrow(prefs).written.isEmpty() }
    val evening = remember(scope.version) {
        Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }.get(Calendar.HOUR_OF_DAY) >= 18
    }

    SettingsGroup {
        Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Hoy", style = MaterialTheme.typography.labelLarge, color = muted(), modifier = Modifier.weight(1f))
                if (written.isNotEmpty()) {
                    Text("${written.count { it.done }} de ${written.size}", style = MaterialTheme.typography.labelLarge, color = muted())
                    Spacer(Modifier.width(8.dp))
                }
            }
            if (written.isEmpty()) {
                Text(
                    "¿Qué 3 cosas harían que hoy valiera la pena?",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 6.dp, end = 8.dp)
                )
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(onClick = { scope.open("plan") }) { Text("Escribir el plan de hoy") }
            } else {
                written.forEach { goal ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { DayPlans.setDone(context, plan.day, goal.id, !goal.done); scope.refresh() },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = goal.done, onCheckedChange = { DayPlans.setDone(context, plan.day, goal.id, it); scope.refresh() })
                        Text(
                            goal.text,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                textDecoration = if (goal.done) TextDecoration.LineThrough else null
                            ),
                            color = if (goal.done) muted() else LocalContentColor.current,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        DayPlans.timeLabel(goal)?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = muted(), modifier = Modifier.padding(start = 8.dp))
                        }
                        if (!goal.done && !Pomodoro.isRunning(prefs)) {
                            IconButton(onClick = { Pomodoro.start(context, goal.text, goal.id); scope.open("focus") }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Pomodoro con «${goal.text}»")
                            }
                        } else {
                            Spacer(Modifier.width(12.dp))
                        }
                    }
                }
                Row(Modifier.padding(top = 2.dp)) {
                    TextButton(colors = dialogButtonColors(), onClick = { scope.open("plan") }) { Text("Editar") }
                    if (evening && tomorrowEmpty) {
                        TextButton(colors = dialogButtonColors(), onClick = { PlanNav.openTomorrow = true; scope.open("plan") }) {
                            Text("Planificar mañana")
                        }
                    }
                }
            }
            if (written.isEmpty() && evening && tomorrowEmpty) {
                TextButton(colors = dialogButtonColors(), onClick = { PlanNav.openTomorrow = true; scope.open("plan") }) {
                    Text("O planifica ya mañana")
                }
            }
            RowDivider()
            FocusLine(scope)
        }
    }
}
