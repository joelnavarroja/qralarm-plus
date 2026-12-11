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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sweak.qralarm.plus.mind.Gratitude
import com.sweak.qralarm.plus.mind.Soundscape
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.stats.Review
import com.sweak.qralarm.plus.stats.WeekGoal
import com.sweak.qralarm.plus.stats.WeekSummary
import com.sweak.qralarm.plus.stats.WeeklyReview

private val Gold = Color(0xFFFFC94D)
private const val STEPS = 5

/**
 * The weekly review, step by step: look back (and tick last week's goals), what went well, what
 * held you back, what you change, and the 3 goals of the coming week. 10 minutes on Sunday.
 */
@Composable
internal fun ReviewScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val week = remember { WeekSummary.compute(prefs) }
    val planning = remember { WeeklyReview.planningWeek() }
    val existing = remember { WeeklyReview.planned(prefs) }
    var previous by remember { mutableStateOf(WeeklyReview.previous(prefs)) }
    val gratitude = remember {
        val keys = (-6..0).map { DayPlans.dayKey(prefs, it) }.toSet()
        Gratitude.all(prefs).filterKeys { it in keys }.values.flatten().takeLast(6)
    }
    var step by rememberSaveable { mutableIntStateOf(if (existing != null) STEPS else 0) }
    val well = rememberSaveable { mutableStateOf(existing?.wentWell.orEmpty()) }
    val held = rememberSaveable { mutableStateOf(existing?.heldBack.orEmpty()) }
    val change = rememberSaveable { mutableStateOf(existing?.change.orEmpty()) }
    val goals = remember { List(3) { i -> mutableStateOf(existing?.goals?.getOrNull(i)?.text.orEmpty()) } }

    fun save() {
        WeeklyReview.put(
            prefs,
            Review(
                week = planning,
                wentWell = well.value.trim(),
                heldBack = held.value.trim(),
                change = change.value.trim(),
                goals = goals.map { it.value.trim() }.filter { it.isNotEmpty() }.mapIndexed { i, text ->
                    // Keep the tick of a goal kept from an earlier save.
                    WeekGoal(text, existing?.goals?.getOrNull(i)?.takeIf { it.text == text }?.done ?: false)
                },
                at = System.currentTimeMillis()
            )
        )
        Soundscape.fanfare()
    }

    PlusScreenScaffold("Revisión semanal", scope.back) {
        if (step < STEPS) item {
            Column {
                Text("Paso ${step + 1} de $STEPS · ${WeeklyReview.weekLabel(planning).replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.labelLarge, color = muted())
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { (step + 1) / STEPS.toFloat() }, color = Gold, modifier = Modifier.fillMaxWidth())
            }
        }
        when (step) {
            0 -> {
                item {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.06f)).padding(20.dp)
                    ) {
                        Text("Mira atrás", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("Sin juzgarte: solo mira lo que ha pasado.", style = MaterialTheme.typography.bodyMedium, color = muted())
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${week.daysWon}", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Gold)
                            Text(" de 7 días ganados", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            week.days.forEach { day ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier.size(30.dp).clip(CircleShape)
                                            .background(if (day.wins.won) Gold else Color.White.copy(alpha = 0.12f))
                                    )
                                    Text(day.letter, style = MaterialTheme.typography.labelSmall, color = muted())
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            listOfNotNull(
                                if (week.goals > 0) "${week.goalsDone} de ${week.goals} objetivos del día" else null,
                                if (week.pomodoros > 0) "${week.pomodoros} pomodoros" else null,
                                if (week.pausesClosed > 0) "${week.pausesClosed} distracciones evitadas" else null,
                                if (week.moments.isNotEmpty()) "${week.moments.size} momentos guardados" else null
                            ).joinToString(" · ").ifBlank { "Una semana sin datos: la siguiente empieza ahora." },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                previous?.takeIf { it.goals.isNotEmpty() }?.let { prev ->
                    item {
                        SettingsGroup("Tus objetivos de la ${WeeklyReview.weekLabel(prev.week)}") {
                            prev.goals.forEachIndexed { i, goal ->
                                if (i > 0) RowDivider()
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        WeeklyReview.toggleGoal(prefs, prev.week, i)
                                        previous = WeeklyReview.previous(prefs)
                                    }.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(checked = goal.done, onCheckedChange = null)
                                    Text(goal.text, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
                if (gratitude.isNotEmpty()) item {
                    SettingsGroup("Esta semana diste las gracias por") {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            gratitude.forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
            1 -> item {
                Question(
                    "¿Qué ha salido bien?",
                    "Lo que hiciste tú y te hizo avanzar. Celébralo: es lo que vas a repetir.",
                    well,
                    hint = week.best?.let { "Pista: tu mejor día fue el ${it.letter}, con ${it.wins.achieved} victorias." }
                )
            }
            2 -> item {
                Question(
                    "¿Qué te ha frenado?",
                    "Sin culpa: un obstáculo visto es medio resuelto. ¿Qué pasó, cuándo y por qué?",
                    held,
                    hint = week.pending.firstOrNull()?.let { "Pista: se quedó pendiente «$it»." }
                )
            }
            3 -> item {
                Question(
                    "¿Qué cambias la semana que viene?",
                    "Una sola cosa concreta. «Voy a… cuando…».",
                    change,
                    hint = null
                )
            }
            4 -> {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Tus 3 objetivos de la semana", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Lo que, si lo consigues, hace que la semana haya valido la pena. Los verás cada mañana.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = muted()
                        )
                        goals.forEachIndexed { i, state ->
                            OutlinedTextField(
                                value = state.value,
                                onValueChange = { state.value = it.replace('\n', ' ').take(120) },
                                label = { Text("${i + 1}") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        val ideas = (week.pending + (previous?.goals?.filter { !it.done }?.map { it.text } ?: emptyList()))
                            .distinct().filter { idea -> goals.none { it.value.trim() == idea } }.take(4)
                        if (ideas.isNotEmpty()) {
                            Text("Pendientes que quizá sigan importando:", style = MaterialTheme.typography.labelLarge, color = muted())
                            ideas.forEach { idea ->
                                Text(
                                    "+ $idea",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Gold,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        goals.firstOrNull { it.value.isBlank() }?.value = idea
                                    }.padding(vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                val review = WeeklyReview.planned(prefs)
                item {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Gold.copy(alpha = 0.14f)).padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Semana preparada", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Gold)
                        val streak = WeeklyReview.streak(prefs)
                        Text(
                            if (streak > 1) "$streak semanas seguidas revisando. Así se construye." else "Primera revisión hecha. Así se construye.",
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
                review?.let { r ->
                    if (r.goals.isNotEmpty()) item {
                        SettingsGroup("Tus objetivos de la ${WeeklyReview.weekLabel(r.week)}") {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                r.goals.forEachIndexed { i, g -> Text("${i + 1}. ${g.text}", style = MaterialTheme.typography.bodyLarge) }
                            }
                        }
                    }
                    if (r.change.isNotBlank()) item {
                        SettingsGroup("Lo que cambias") {
                            Text(r.change, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = { step = 0 }, modifier = Modifier.fillMaxWidth()) { Text("Repasarla otra vez") }
                }
                val history = WeeklyReview.all(prefs).filter { it.week != planning }.asReversed().take(6)
                if (history.isNotEmpty()) item {
                    SettingsGroup("Semanas anteriores") {
                        history.forEachIndexed { i, r ->
                            if (i > 0) RowDivider()
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(
                                    WeeklyReview.weekLabel(r.week).replaceFirstChar { it.uppercase() } +
                                        if (r.goals.isNotEmpty()) " · ${r.goals.count { it.done }}/${r.goals.size} objetivos" else "",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (r.change.isNotBlank()) Text("Cambié: ${r.change}", style = MaterialTheme.typography.bodySmall, color = muted())
                            }
                        }
                    }
                }
            }
        }
        if (step < STEPS) item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (step > 0) OutlinedButton(onClick = { step-- }, modifier = Modifier.weight(1f).height(54.dp)) { Text("Atrás") }
                val (accent, onAccent) = plusAccent()
                Button(
                    onClick = {
                        if (step == STEPS - 1) save()
                        step++
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                    modifier = Modifier.weight(1f).height(54.dp)
                ) { Text(if (step == STEPS - 1) "Guardar la semana" else "Siguiente", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun Question(title: String, subtitle: String, state: MutableState<String>, hint: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = muted())
        OutlinedTextField(
            value = state.value,
            onValueChange = { state.value = it.take(600) },
            minLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Gold)
    }
}

/** This week's goals, to tick as they get done (Plan, home). Nothing when no review set them. */
@Composable
internal fun WeekGoalsCard(scope: ModuleScope) {
    val prefs = scope.prefs
    val review = remember(scope.version) { WeeklyReview.current(prefs) } ?: return
    if (review.goals.isEmpty()) return
    SettingsGroup("Objetivos de la semana") {
        review.goals.forEachIndexed { i, goal ->
            if (i > 0) RowDivider()
            Row(
                Modifier.fillMaxWidth().clickable { WeeklyReview.toggleGoal(prefs, review.week, i); scope.refresh() }.padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = goal.done, onCheckedChange = null)
                Spacer(Modifier.width(4.dp))
                Text(goal.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
