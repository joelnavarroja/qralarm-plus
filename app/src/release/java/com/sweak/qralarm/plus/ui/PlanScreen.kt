package com.sweak.qralarm.plus.ui

import com.sweak.qralarm.plus.mind.CelebrateActivity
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.focus.AppBlocker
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
    /** The goal (by its text) whose steps are to be written right away. */
    var split: String? = null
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
    val remind = prefs.planRemind
    val splitting = rememberSplitting(day, goals)
    val latestGoals by rememberUpdatedState(goals)
    val latestDirty by rememberUpdatedState(dirty)

    fun update(index: Int, goal: Goal) {
        goals = goals.toMutableList().also { it[index] = goal }
        dirty = true
        onChange(DayPlans.get(prefs, day).copy(goals = goals))
    }

    /** The same, with its moment when that finishes the goal. */
    fun finish(index: Int, goal: Goal) {
        val finished = goal.done && !goals[index].done
        update(index, goal)
        if (!finished) return
        val all = goals.filter { it.text.isNotBlank() }.all { it.done }
        CelebrateActivity.launch(context, if (all) CelebrateActivity.KIND_ALL_GOALS else CelebrateActivity.KIND_GOAL, goal.text)
    }

    LaunchedEffect(goals) {
        if (!dirty) return@LaunchedEffect
        delay(400)
        DayPlans.save(context, DayPlans.get(prefs, day).copy(goals = goals))
        dirty = false
    }
    DisposableEffect(day) {
        onDispose { if (latestDirty) DayPlans.save(context, DayPlans.get(prefs, day).copy(goals = latestGoals)) }
    }
    // Ticked from a notification or the goal alert while away: show it, so typing does not undo it.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(day, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !latestDirty) {
                goals = padded(DayPlans.get(prefs, day).goals)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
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
                            onCheckedChange = { done -> finish(index, goal.copy(done = done)) }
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
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        AssistChip(
                            onClick = { focusManager.clearFocus(); picking = index },
                            label = { Text(DayPlans.timeLabel(goal) ?: "Poner hora") },
                            leadingIcon = {
                                Icon(
                                    if (goal.hasTime && remind && !goal.done) Icons.Rounded.NotificationsActive else Icons.Rounded.Schedule,
                                    contentDescription = if (goal.hasTime && remind && !goal.done) "Con aviso" else null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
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
                        StepsChip(goal, splitting)
                    }
                    StepsEditor(goal, showDone, splitting) { finish(index, it) }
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

/**
 * The smaller things of [day]: as many as you like (up to [DayPlans.MAX_EXTRAS]), each with a tick
 * and, like the goals, a time with its reminder and a pomodoro. They do not count for winning the
 * day: the three above are what matters.
 */
@Composable
internal fun ExtrasEditor(day: String, showDone: Boolean, onFocus: ((Goal) -> Unit)? = null, onChange: (List<Goal>) -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    val focusManager = LocalFocusManager.current
    var extras by remember(day) { mutableStateOf(DayPlans.get(prefs, day).extrasWritten) }
    var dirty by remember(day) { mutableStateOf(false) }
    var draft by remember(day) { mutableStateOf("") }
    var picking by remember(day) { mutableStateOf<String?>(null) }
    val pomodoros = remember(day) { FocusLog.load(prefs) }
    val splitting = rememberSplitting(day, extras)
    val latestExtras by rememberUpdatedState(extras)
    val latestDirty by rememberUpdatedState(dirty)

    fun save(list: List<Goal>) = DayPlans.save(context, DayPlans.get(prefs, day).copy(extras = list))

    fun store(list: List<Goal>) {
        extras = list
        dirty = false
        save(list)
        onChange(list)
    }

    fun add() {
        val text = draft.trim()
        if (text.isEmpty() || extras.size >= DayPlans.MAX_EXTRAS) return
        store(extras + Goal(text = text.take(90)))
        draft = ""
    }

    // What is typed is saved after a pause, and at the latest when leaving.
    LaunchedEffect(extras) {
        if (!dirty) return@LaunchedEffect
        delay(400)
        save(extras)
        dirty = false
    }
    DisposableEffect(day) {
        onDispose { if (latestDirty) save(latestExtras) }
    }
    // Ticked from a notification or its alert while away: show it, so typing does not undo it.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(day, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !latestDirty) extras = DayPlans.get(prefs, day).extrasWritten
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Column(Modifier.padding(vertical = 8.dp)) {
        extras.forEachIndexed { index, goal ->
            if (index > 0) RowDivider()
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (showDone) {
                    Checkbox(
                        checked = goal.done,
                        onCheckedChange = { done ->
                            store(extras.map { if (it.id == goal.id) it.copy(done = done) else it })
                            if (done) CelebrateActivity.extraDone(context, goal.text)
                        }
                    )
                } else {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Text("·", style = MaterialTheme.typography.titleLarge)
                    }
                }
                Column(Modifier.weight(1f)) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = goal.text,
                        onValueChange = { value ->
                            extras = extras.map { if (it.id == goal.id) it.copy(text = value.replace('\n', ' ').take(90)) else it }
                            dirty = true
                            onChange(extras)
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = if (goal.done) muted() else LocalContentColor.current,
                            textDecoration = if (goal.done) TextDecoration.LineThrough else null
                        ),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(LocalContentColor.current),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp)
                    )
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        val colors = AssistChipDefaults.assistChipColors(
                            labelColor = LocalContentColor.current,
                            leadingIconContentColor = LocalContentColor.current
                        )
                        val alerts = goal.hasTime && prefs.planRemind && !goal.done
                        AssistChip(
                            onClick = { focusManager.clearFocus(); picking = goal.id },
                            label = { Text(DayPlans.timeLabel(goal) ?: "Poner hora") },
                            leadingIcon = {
                                Icon(
                                    if (alerts) Icons.Rounded.NotificationsActive else Icons.Rounded.Schedule,
                                    contentDescription = if (alerts) "Con aviso" else null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            colors = colors
                        )
                        if (onFocus != null && goal.text.isNotBlank() && !goal.done) {
                            val count = FocusLog.countForGoal(pomodoros, goal.id)
                            AssistChip(
                                onClick = { focusManager.clearFocus(); onFocus(goal) },
                                label = { Text(if (count > 0) "Pomodoro · $count" else "Pomodoro") },
                                leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                colors = colors
                            )
                        }
                        StepsChip(goal, splitting)
                    }
                    StepsEditor(goal, showDone, splitting) { changed ->
                        store(extras.map { if (it.id == goal.id) changed else it })
                        if (changed.done && !goal.done) CelebrateActivity.extraDone(context, goal.text)
                    }
                }
                IconButton(onClick = { store(extras.filter { it.id != goal.id }) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Quitar «${goal.text}»", tint = muted(), modifier = Modifier.size(18.dp))
                }
            }
        }
        if (extras.size < DayPlans.MAX_EXTRAS) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.replace('\n', ' ').take(90) },
                    placeholder = { Text(if (extras.isEmpty()) "Llamar a…, comprar…, contestar a…" else "Otra más") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { add() }, enabled = draft.isNotBlank()) {
                    Icon(Icons.Rounded.Add, contentDescription = "Añadir")
                }
            }
        }
        if (showDone && extras.isNotEmpty()) {
            Text(
                "${extras.count { it.done }} de ${extras.size} hechas · no cuentan para ganar el día",
                style = MaterialTheme.typography.bodySmall,
                color = muted(),
                modifier = Modifier.padding(start = 16.dp, top = 6.dp)
            )
        }
    }

    extras.firstOrNull { it.id == picking }?.let { goal ->
        GoalTimeDialog(
            initialMinute = if (goal.hasTime) goal.minute else nextHour(prefs, showDone),
            canClear = goal.hasTime,
            onDismiss = { picking = null },
            onSave = { minute ->
                store(extras.map { if (it.id == goal.id) it.copy(minute = minute) else it })
                picking = null
            }
        )
    }
}

/** What is being split into steps on this screen, by goal: also the one asked for from another ([PlanNav.split]). */
@Composable
private fun rememberSplitting(day: String, goals: List<Goal>): androidx.compose.runtime.snapshots.SnapshotStateList<String> {
    val asked = remember(day) { goals.firstOrNull { it.text.isNotBlank() && it.text.equals(PlanNav.split, ignoreCase = true) }?.id }
    LaunchedEffect(asked) { if (asked != null) PlanNav.split = null }
    return remember(day) { androidx.compose.runtime.mutableStateListOf<String>().apply { asked?.let { add(it) } } }
}

/** Next to the time and the pomodoro: splits the goal into small steps. */
@Composable
private fun StepsChip(goal: Goal, splitting: MutableList<String>) {
    if (goal.text.isBlank() || goal.done || goal.steps.isNotEmpty() || goal.id in splitting) return
    AssistChip(
        onClick = { splitting.add(goal.id) },
        label = { Text("En pasos") },
        leadingIcon = { Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(18.dp)) },
        colors = AssistChipDefaults.assistChipColors(
            labelColor = LocalContentColor.current,
            leadingIconContentColor = LocalContentColor.current
        )
    )
}

/**
 * The small steps of a goal: write them one after another, tick them, take them out. Only there
 * when asked for ([StepsChip]), and suggested when the goal was left undone the day before.
 */
@Composable
private fun StepsEditor(goal: Goal, showDone: Boolean, splitting: MutableList<String>, onChange: (Goal) -> Unit) {
    if (goal.text.isBlank()) return
    val writing = goal.id in splitting
    if (goal.steps.isEmpty() && !writing) {
        if (goal.missed && !goal.done) Text(
            "Ayer no salió. En pasos pequeños cuesta menos empezar.",
            style = MaterialTheme.typography.bodySmall,
            color = muted(),
            modifier = Modifier.padding(bottom = 6.dp)
        )
        return
    }
    val focusManager = LocalFocusManager.current
    var draft by remember(goal.id) { mutableStateOf("") }
    val room = !goal.done && goal.steps.size < DayPlans.MAX_STEPS
    fun add() {
        val text = draft.trim()
        if (text.isEmpty()) { focusManager.clearFocus(); splitting.remove(goal.id); return }
        // A new step is something still to do: the goal is open again.
        onChange(goal.copy(steps = goal.steps + com.sweak.qralarm.plus.plan.SubStep(text = text), done = false))
        draft = ""
    }
    Column(Modifier.padding(bottom = 4.dp)) {
        goal.steps.forEach { step -> androidx.compose.runtime.key(step.id) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (showDone) MiniWin(step.done) { Checkbox(checked = step.done, onCheckedChange = { onChange(goal.withStep(step.id, it)) }) }
                else StepDot()
                Text(
                    step.text,
                    style = MaterialTheme.typography.bodyMedium.copy(textDecoration = if (step.done) TextDecoration.LineThrough else null),
                    color = if (step.done) muted() else LocalContentColor.current,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onChange(goal.copy(steps = goal.steps.filter { it.id != step.id })) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Quitar el paso «${step.text}»", tint = muted(), modifier = Modifier.size(18.dp))
                }
            }
        } }
        if (room && writing) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StepDot()
                androidx.compose.foundation.text.BasicTextField(
                    value = draft,
                    onValueChange = { draft = it.replace('\n', ' ').take(60) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = LocalContentColor.current),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(LocalContentColor.current),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { add() }),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (draft.isEmpty()) Text(
                                if (goal.steps.isEmpty()) "Lo primero, en 5 minutos" else "Siguiente paso",
                                style = MaterialTheme.typography.bodyMedium,
                                color = muted()
                            )
                            field()
                        }
                    },
                    modifier = Modifier.weight(1f).focusRequester(focus).padding(vertical = 14.dp)
                )
                IconButton(onClick = { add() }, enabled = draft.isNotBlank()) {
                    Icon(Icons.Rounded.Add, contentDescription = "Añadir paso")
                }
            }
        } else if (room) TextButton(colors = dialogButtonColors(), onClick = { splitting.add(goal.id) }) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Añadir paso")
        }
    }
}

/** Takes the place of a tick where there is nothing to tick yet. */
@Composable
private fun StepDot() = Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
    Box(Modifier.size(6.dp).background(muted(), CircleShape))
}

/** For something of [today], the next full hour; for tomorrow, 09:00. */
private fun nextHour(prefs: PlusPrefs, today: Boolean): Int {
    if (!today) return 9 * 60
    val hour = Calendar.getInstance().apply { timeInMillis = prefs.trustedNow() }.get(Calendar.HOUR_OF_DAY)
    return (hour + 1).coerceAtMost(23) * 60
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
    val leftover = remember(day, editorKey) { if (tomorrow) emptyList() else com.sweak.qralarm.plus.plan.Leftovers.pending(prefs) }
    var pickingReview by remember { mutableStateOf(false) }
    // A notification asked for tomorrow's tab while this screen was already open:
    LaunchedEffect(scope.version) {
        if (PlanNav.openTomorrow) {
            PlanNav.openTomorrow = false
            tomorrow = true
        }
    }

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
        // The week's goals above the day's: each day's 3 should move one of them forward.
        item { WeekGoalsCard(scope) }

        // The reason to get up, written the night before: shown big while the alarm rings.
        if (tomorrow) item(key = "purpose_$day") {
            var purpose by remember(day) { mutableStateOf(com.sweak.qralarm.plus.wake.WakePurpose.get(prefs, day)) }
            OutlinedTextField(
                value = purpose,
                onValueChange = {
                    purpose = it.replace('\n', ' ').take(120)
                    com.sweak.qralarm.plus.wake.WakePurpose.set(prefs, day, purpose)
                },
                label = { Text("Mañana me levanto para…") },
                placeholder = { Text("Ver amanecer, entrenar, avanzar en mi proyecto…") },
                supportingText = { Text("Lo verás en grande cuando suene la alarma.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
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
                val nextReminder = remember(current, scope.version) { DayPlans.nextReminderLabel(prefs) }
                if (nextReminder != null) {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = muted(), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(nextReminder, style = MaterialTheme.typography.bodySmall, color = muted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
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
                    onChange = { current = it.copy(extras = current.extras) }
                )
            }
        }

        item(key = "extras-$day-$editorKey") {
            SettingsGroup("Y si te da tiempo") {
                ExtrasEditor(
                    day = day,
                    showDone = !tomorrow,
                    onFocus = if (tomorrow) null else { goal ->
                        if (!Pomodoro.isFocus(prefs)) Pomodoro.start(context, goal.text, goal.id)
                        scope.open("focus")
                    },
                    onChange = { current = current.copy(extras = it) }
                )
            }
        }

        if (!tomorrow && leftover.isNotEmpty()) {
            item { LeftoverCard(scope, leftover, inPlan = true) { editorKey++ } }
        }

        if (tomorrow) {
            val pendingToday = DayPlans.carried(DayPlans.today(prefs), current).tasks.filter { new -> current.tasks.none { it.id == new.id } }
            if (pendingToday.isNotEmpty()) item {
                SettingsGroup {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (pendingToday.size == 1) "Hoy queda 1 sin hacer" else "Hoy quedan ${pendingToday.size} sin hacer",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(pendingToday.joinToString(" · ") { it.text }, style = MaterialTheme.typography.bodySmall, color = muted(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(12.dp))
                        FilledTonalButton(onClick = {
                            DayPlans.carryOver(context)
                            editorKey++
                        }) { Text("Pasar a mañana") }
                    }
                }
            }
        }

        item(key = "timeline") {
            SettingsGroup("Tu día") {
                DayTimelineView(scope, if (tomorrow) 1 else 0, current) {
                    editorKey++
                    scope.refresh()
                }
            }
        }

        item {
            val problem = remember(scope.version) { DayPlans.problem(context) }
            SettingsGroup("Avisos") {
                if (problem != null) {
                    ActionSetting(
                        title = "No te llegarán bien",
                        description = problem.first,
                        action = "Arreglar",
                        ok = false
                    ) { runCatching { context.startActivity(problem.second) } }
                    RowDivider()
                }
                SwitchSetting(
                    title = "A la hora de cada objetivo o extra",
                    checked = prefs.planRemind,
                    description = "Con botones para empezar un pomodoro o marcarlo hecho."
                ) { prefs.planRemind = it; DayPlans.reschedule(context); scope.refresh() }
                RowDivider()
                SwitchSetting(
                    title = "Repaso de la noche",
                    checked = prefs.planReview,
                    description = "Cómo ha ido el día, pasar lo pendiente a mañana y planificarlo."
                ) { prefs.planReview = it; DayPlans.reschedule(context); scope.refresh() }
                if (prefs.planReview) {
                    RowDivider()
                    ValueSetting("Hora del repaso", AppBlocker.minuteLabel(prefs.planReviewMinute)) { pickingReview = true }
                }
                MoreOptions("plan_alerts", "Más opciones de los avisos") {
                    SwitchSetting(
                        title = "En pantalla completa",
                        checked = prefs.planFullScreen,
                        enabled = prefs.planRemind,
                        description = "Sale como una alarma, encima de lo que estés usando y sonando hasta que respondas. También el aviso previo."
                    ) { prefs.planFullScreen = it; scope.refresh() }
                    RowDivider()
                    val lead = prefs.planLeadMinutes
                    StepperSetting(
                        title = "Aviso previo",
                        value = if (lead == 0) "No" else "$lead min",
                        enabled = prefs.planRemind,
                        description = if (lead == 0) "Solo a la hora." else "Otro aviso $lead min antes, para llegar preparado.",
                        canDecrease = lead > 0,
                        canIncrease = lead < 60,
                        onDecrease = { prefs.planLeadMinutes = (lead - 5).coerceAtLeast(0); DayPlans.reschedule(context); scope.refresh() },
                        onIncrease = { prefs.planLeadMinutes = (lead + 5).coerceAtMost(60); DayPlans.reschedule(context); scope.refresh() }
                    )
                    RowDivider()
                    ValueSetting("Sonido de los avisos", "Elegir", description = "Tono y vibración, en los ajustes del móvil.") {
                        runCatching { context.startActivity(DayPlans.channelSettingsIntent(context)) }
                    }
                    RowDivider()
                    SwitchSetting(
                        title = "Empezar bajito",
                        checked = prefs.reminderCrescendo,
                        description = "Los avisos empiezan suaves y suben hasta el volumen de alarma en unos 15 segundos."
                    ) { prefs.reminderCrescendo = it; scope.refresh() }
                    RowDivider()
                    val repeats = prefs.reminderRepeats
                    StepperSetting(
                        title = "Si no respondes",
                        value = if (repeats == 0) "No repetir" else "$repeats veces más",
                        description = if (repeats == 0) "Suena 1 minuto y ya está."
                        else "Vuelve a sonar cada ${prefs.reminderRepeatMinutes} min, hasta $repeats veces, mientras no respondas.",
                        canDecrease = repeats > 0,
                        canIncrease = repeats < 5,
                        onDecrease = { prefs.reminderRepeats = repeats - 1; scope.refresh() },
                        onIncrease = { prefs.reminderRepeats = repeats + 1; scope.refresh() }
                    )
                    RowDivider()
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "¿No te llegan? Prueba cómo se ven y suenan.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted(),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(12.dp))
                        OutlinedButton(
                            onClick = { DayPlans.test(context) },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current)
                        ) { Text("Probar aviso") }
                    }
                }
            }
        }

        item {
            val night = remember(scope.version, editorKey) { RoutineStore.load(prefs, RoutineKind.NIGHT) }
            val morning = remember(scope.version, editorKey) { RoutineStore.load(prefs, RoutineKind.MORNING) }
            val inNight = night.any { it.mode == StepMode.PLAN }
            val inMorning = morning.any { it.mode == StepMode.PLAN }
            SettingsGroup("En tus rutinas y en el móvil") {
                SwitchSetting(
                    title = "Planificar mañana en la rutina de noche",
                    checked = inNight,
                    // Adding a step is always fine; taking it out waits until nothing is locked.
                    enabled = !inNight || !scope.alarmLocked,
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
                    enabled = !inMorning || !scope.alarmLocked,
                    description = "Último paso de la mañana: repasas los objetivos de hoy y sus horas."
                ) { on ->
                    val steps = if (on) morning + RoutineStore.planStep(RoutineKind.MORNING) else morning.filter { it.mode != StepMode.PLAN }
                    RoutineStore.save(prefs, steps, RoutineKind.MORNING)
                    editorKey++
                    scope.refresh()
                }
                RowDivider()
                ValueSetting(
                    "Widget en la pantalla de inicio",
                    "Añadir",
                    description = "Tus objetivos de hoy siempre a la vista. Toca uno para marcarlo hecho."
                ) {
                    if (!com.sweak.qralarm.plus.plan.PlanWidget.pin(context)) {
                        android.widget.Toast.makeText(context, "Mantén pulsado el fondo de la pantalla de inicio → Widgets → Despertar", android.widget.Toast.LENGTH_LONG).show()
                    }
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

    if (pickingReview) {
        TimeDialog(
            initialMinute = prefs.planReviewMinute,
            onDismiss = { pickingReview = false },
            onSave = { minute ->
                prefs.planReviewMinute = minute
                prefs.planReviewDay = "" // a time later today still counts today
                DayPlans.reschedule(context)
                pickingReview = false
                scope.refresh()
            }
        )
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
                ExtraLines(scope, plan)
            } else {
                written.forEach { TaskLine(scope, plan, it) }
                ExtraLines(scope, plan)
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
            WordLines(scope)
            if (evening) {
                val wins = remember(scope.version) { com.sweak.qralarm.plus.stats.Wins.forDay(prefs, plan.day) }
                wins.wins.filter { it.kind == com.sweak.qralarm.plus.stats.WinKind.GOALS || it.kind == com.sweak.qralarm.plus.stats.WinKind.WORD }
                    .forEach { AlmostLine(scope, plan.day, it, title = true) }
            }
            NextUpLine(scope)
            RowDivider()
            FocusLine(scope)
        }
    }
    val leftover = remember(scope.version) { com.sweak.qralarm.plus.plan.Leftovers.pending(prefs) }
    if (leftover.isNotEmpty()) {
        Spacer(Modifier.height(12.dp))
        LeftoverCard(scope, leftover) { }
    }
}

/** The extras of the day, under the goals: smaller, but at hand and with their time. */
@Composable
private fun ExtraLines(scope: ModuleScope, plan: DayPlan) {
    val extras = plan.extrasWritten
    if (extras.isEmpty()) return
    Text(
        "Si te da tiempo · ${extras.count { it.done }} de ${extras.size}",
        style = MaterialTheme.typography.labelLarge,
        color = muted(),
        modifier = Modifier.padding(top = 8.dp)
    )
    extras.sortedBy { if (it.hasTime) it.minute else Int.MAX_VALUE }.forEach { TaskLine(scope, plan, it) }
}

/** One goal or extra of today: tick, time and pomodoro. */
@Composable
private fun TaskLine(scope: ModuleScope, plan: DayPlan, goal: Goal) {
    val context = scope.context
    val prefs = scope.prefs
    fun celebrate() =
        if (plan.isExtra(goal.id)) CelebrateActivity.extraDone(context, goal.text) else CelebrateActivity.goalDone(context, plan.day, goal.text)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                DayPlans.setDone(context, plan.day, goal.id, !goal.done)
                if (!goal.done) celebrate()
                scope.refresh()
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = goal.done, onCheckedChange = {
            DayPlans.setDone(context, plan.day, goal.id, it)
            if (it) celebrate()
            scope.refresh()
        })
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
            if (prefs.planRemind && !goal.done) {
                Icon(
                    Icons.Rounded.NotificationsActive,
                    contentDescription = "Con aviso",
                    tint = muted(),
                    modifier = Modifier.padding(start = 8.dp).size(14.dp)
                )
            }
            Text(it, style = MaterialTheme.typography.bodyMedium, color = muted(), modifier = Modifier.padding(start = 4.dp))
        }
        if (!goal.done && !Pomodoro.isRunning(prefs)) {
            IconButton(onClick = { Pomodoro.start(context, goal.text, goal.id); scope.open("focus") }) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Pomodoro con «${goal.text}»")
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
    // Only the step that comes next: one thing at a time (all of them are in the plan).
    // Once ticked it stays a moment, for its small win, before the next one takes its place.
    var ticked by remember(goal.id) { mutableStateOf<com.sweak.qralarm.plus.plan.SubStep?>(null) }
    LaunchedEffect(ticked) { if (ticked != null) { delay(900); ticked = null } }
    if (!goal.done) (ticked ?: goal.nextStep)?.let { step ->
        val justDone = ticked != null
        fun tick() {
            if (justDone) return
            if (DayPlans.setStep(context, plan.day, goal.id, step.id, true)) celebrate() else ticked = step
            scope.refresh()
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 32.dp).clickable { tick() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            MiniWin(justDone) { Checkbox(checked = justDone, onCheckedChange = { tick() }) }
            Text(
                step.text,
                style = MaterialTheme.typography.bodyMedium.copy(textDecoration = if (justDone) TextDecoration.LineThrough else null),
                color = if (justDone) muted() else LocalContentColor.current,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                goal.stepPosition(step.id),
                style = MaterialTheme.typography.bodySmall,
                color = muted(),
                modifier = Modifier.padding(start = 8.dp, end = 12.dp)
            )
        }
    }
}

/** What yesterday left undone, to bring to today one by one, all at once, or to let go. */
@Composable
private fun LeftoverCard(
    scope: ModuleScope,
    items: List<com.sweak.qralarm.plus.plan.Leftovers.Item>,
    inPlan: Boolean = false,
    onChange: () -> Unit
) {
    fun bring(chosen: List<com.sweak.qralarm.plus.plan.Leftovers.Item>) {
        com.sweak.qralarm.plus.plan.Leftovers.bring(scope.context, chosen)
        onChange()
        scope.refresh()
    }
    SettingsGroup("Quedó pendiente ayer") {
        items.forEachIndexed { index, item ->
            if (index > 0) RowDivider()
            // The text gets the whole width; what to do with it, below.
            Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(item.text, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    val detail = listOfNotNull(
                        "Extra".takeIf { item.extra },
                        "${item.stepsDone} de ${item.steps} pasos hechos".takeIf { item.steps > 0 }
                    )
                    if (detail.isNotEmpty()) Text(detail.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted())
                }
                Row(Modifier.padding(horizontal = 4.dp)) {
                    TextButton(colors = dialogButtonColors(), onClick = { bring(listOf(item)) }) { Text("Traer a hoy") }
                    if (item.steps == 0) TextButton(colors = dialogButtonColors(), onClick = {
                        PlanNav.split = item.text
                        bring(listOf(item))
                        if (!inPlan) scope.open("plan")
                    }) { Text("Traer en pasos") }
                }
            }
        }
        RowDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
            TextButton(colors = dialogButtonColors(), onClick = {
                com.sweak.qralarm.plus.plan.Leftovers.close(scope.prefs)
                onChange()
                scope.refresh()
            }) { Text("Dejarlo ir") }
            Spacer(Modifier.weight(1f))
            if (items.size > 1) TextButton(colors = dialogButtonColors(), onClick = { bring(items) }) { Text("Traer todo") }
        }
    }
}

/** The commitments of "Palabra dada" (today's and this week's), to tick right here. */
@Composable
private fun WordLines(scope: ModuleScope) {
    val prefs = scope.prefs
    val all = remember(scope.version) { com.sweak.qralarm.plus.mind.Word.items(prefs) }
    if (all.isEmpty()) return
    listOf(false to "Tu palabra hoy", true to "Tu palabra esta semana").forEach { (weekly, label) ->
        val items = all.filter { it.weekly == weekly }
        if (items.isEmpty()) return@forEach
        val done = remember(scope.version) { items.count { com.sweak.qralarm.plus.mind.Word.isDone(prefs, it) } }
        Text(
            "$label · $done de ${items.size}" + if (done == items.size) " ✓" else " · toca para marcar",
            style = MaterialTheme.typography.labelLarge,
            color = if (done == items.size) Ok else muted(),
            modifier = Modifier.padding(top = 8.dp)
        )
        items.sortedBy { if (it.minute < 0) Int.MAX_VALUE else it.minute }.forEach { item ->
            val checked = remember(scope.version) { com.sweak.qralarm.plus.mind.Word.isDone(prefs, item) }
            Row(
                Modifier.fillMaxWidth().clickable { com.sweak.qralarm.plus.mind.CelebrateActivity.toggleWord(scope.context, item); scope.refresh() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = checked, onCheckedChange = { com.sweak.qralarm.plus.mind.CelebrateActivity.toggleWord(scope.context, item); scope.refresh() })
                Text(
                    item.text,
                    style = MaterialTheme.typography.bodyLarge.copy(textDecoration = if (checked) TextDecoration.LineThrough else null),
                    color = if (checked) muted() else LocalContentColor.current,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (item.minute >= 0 && item.moments.isEmpty()) Text(
                    com.sweak.qralarm.plus.focus.AppBlocker.minuteLabel(item.minute),
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted(),
                    modifier = Modifier.padding(start = 4.dp, end = 12.dp)
                )
            }
            WordMoments(prefs, item, scope.version, Modifier.padding(start = 48.dp, end = 12.dp, bottom = 6.dp)) { index ->
                com.sweak.qralarm.plus.mind.CelebrateActivity.toggleWordMoment(scope.context, item, index)
                scope.refresh()
            }
        }
    }
}
