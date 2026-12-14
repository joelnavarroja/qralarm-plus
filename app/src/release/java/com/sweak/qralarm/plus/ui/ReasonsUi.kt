package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.stats.DayReason
import com.sweak.qralarm.plus.stats.Reasons

private val Warm = Color(0xFFFFB27A)
private val Good = Color(0xFF7FD8A0)

/** Chips to say why (several allowed) and, for a miss, what you will do next time. Saved as you go. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReasonPicker(prefs: PlusPrefs, day: String, key: String, item: String, missed: Boolean, withNext: Boolean = missed) {
    val saved = remember(day, key) { Reasons.get(prefs, day, key) }
    var picked by remember(day, key) { mutableStateOf(saved?.reason?.split('|')?.filter { it.isNotBlank() }?.toSet().orEmpty()) }
    var next by remember(day, key) { mutableStateOf(saved?.next.orEmpty()) }
    // Read again on save: a decision taken below must not be lost when a chip changes.
    fun store() = Reasons.put(
        prefs, DayReason(day, key, item, missed, picked.joinToString("|"), next.trim(), decision = Reasons.get(prefs, day, key)?.decision.orEmpty())
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (if (missed) Reasons.MISSED else Reasons.HELPED).forEach { r ->
            FilterChip(
                selected = r in picked,
                onClick = { picked = if (r in picked) picked - r else picked + r; store() },
                label = { Text(r) }
            )
        }
    }
    if (withNext) {
        OutlinedTextField(
            value = next,
            onValueChange = { next = it.take(160); store() },
            label = { Text("La próxima vez voy a…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )
    }
}

/**
 * The day looked at honestly: what was not done and why, with what you will do differently;
 * and what helped. Everything goes to the weekly review.
 */
@Composable
internal fun DayLessons(prefs: PlusPrefs, day: String) {
    val misses = remember(day) { Reasons.misses(prefs, day) }
    SettingsGroup(if (misses.isEmpty()) "Hoy lo has cumplido todo" else "Lo que no salió · ${misses.size}") {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (misses.isNotEmpty()) {
                Text(
                    "Sin culpa: es para aprender. Di por qué y qué harás distinto; el domingo lo verás todo junto.",
                    style = MaterialTheme.typography.bodySmall, color = muted()
                )
            }
            misses.forEach { m ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(m.item, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Warm)
                    ReasonPicker(prefs, day, m.key, m.item, missed = true)
                    if (m.key.startsWith("goal:")) GoalDecision(prefs, day, m.key, m.item)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("¿Qué te ayudó hoy?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Good)
                ReasonPicker(prefs, day, "help", "El día", missed = false)
            }
        }
    }
}

/**
 * What to do with a goal left undone: to tomorrow, to another day, reworded (smaller, clearer)
 * or let go. The day it was missed stays as it was; the decision is kept for the weekly review.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalDecision(prefs: PlusPrefs, day: String, key: String, item: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var decision by remember(day, key) { mutableStateOf(Reasons.get(prefs, day, key)?.decision.orEmpty()) }
    var rewording by remember(day, key) { mutableStateOf(false) }
    var later by remember(day, key) { mutableStateOf(false) }
    var text by remember(day, key) { mutableStateOf(item) }
    fun decide(label: String) {
        val saved = Reasons.get(prefs, day, key)
        Reasons.put(prefs, (saved ?: DayReason(day, key, item, true)).copy(decision = label))
        decision = label
        rewording = false
        later = false
    }
    fun move(days: Int, newText: String, label: String) {
        val asGoal = com.sweak.qralarm.plus.plan.DayPlans.moveGoal(context, day, newText, days)
        decide(label + if (asGoal) "" else " (como extra: ese día ya tenía 3)")
    }
    if (decision.isNotBlank()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✓ $decision", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Good, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = { decide("") }) { Text("Cambiar") }
        }
        return
    }
    Text("¿Qué hacemos con ella?", style = MaterialTheme.typography.labelLarge, color = muted(), modifier = Modifier.padding(top = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.material3.AssistChip(onClick = { move(1, item, "Pasada al día siguiente") }, label = { Text("→ Al día siguiente") })
        androidx.compose.material3.AssistChip(onClick = { later = !later; rewording = false }, label = { Text("📅 Otro día") })
        androidx.compose.material3.AssistChip(onClick = { rewording = !rewording; later = false }, label = { Text("✏️ Reformular") })
        androidx.compose.material3.AssistChip(onClick = { decide("La suelto: ya no importa") }, label = { Text("🕊️ Soltarla") })
    }
    if (later) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(2 to "En 2 días", 3 to "En 3 días", 7 to "En una semana").forEach { (n, label) ->
                FilterChip(selected = false, onClick = { move(n, item, "Pasada: ${label.lowercase()}") }, label = { Text(label) })
            }
        }
    }
    if (rewording) {
        Text(
            "Más pequeña o más clara: la primera acción concreta, que se pueda hacer en 25 min.",
            style = MaterialTheme.typography.bodySmall, color = muted()
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(80) },
            label = { Text("Nueva versión") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        androidx.compose.material3.Button(
            onClick = { move(1, text, "Reformulada para el día siguiente: «${text.trim()}»") },
            enabled = text.isNotBlank() && text.trim() != item
        ) { Text("Guardar y pasarla al día siguiente") }
    }
}

/** The week in clear: why things were missed (most first), what you will change, and what helped. */
@Composable
internal fun WeekLessons(prefs: PlusPrefs, monday: String, version: Int) {
    val entries = remember(monday, version) { Reasons.week(prefs, monday) }
    if (entries.isEmpty()) {
        SettingsGroup("Por qué sí y por qué no") {
            Text(
                "Cada tarde, en la bitácora, apunta por qué no salió algo y qué te ayudó: aquí verás tus patrones de la semana.",
                style = MaterialTheme.typography.bodyMedium, color = muted(), modifier = Modifier.padding(16.dp)
            )
        }
        return
    }
    val missed = entries.filter { it.missed }
    val helped = entries.filter { !it.missed }
    SettingsGroup("Por qué sí y por qué no") {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val topMissed = Reasons.top(missed)
            if (topMissed.isNotEmpty()) {
                Text("Lo que más te frenó", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Warm)
                ReasonBars(topMissed.take(5), Warm)
            }
            val topHelped = Reasons.top(helped)
            if (topHelped.isNotEmpty()) {
                Text("Lo que te hizo cumplir", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Good)
                ReasonBars(topHelped.take(5), Good)
            }
            val decisions = missed.filter { it.decision.isNotBlank() }
            if (decisions.isNotEmpty()) {
                Text("Lo que decidiste con lo pendiente", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                decisions.forEach { Text("· ${it.item}: ${it.decision}", style = MaterialTheme.typography.bodyMedium) }
            }
            val nexts = missed.filter { it.next.isNotBlank() }
            if (nexts.isNotEmpty()) {
                Text("Lo que dijiste que harías distinto", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                nexts.distinctBy { it.next.lowercase() }.take(8).forEach {
                    Text("· ${it.item}: ${it.next}", style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (missed.isNotEmpty()) {
                Text("Día a día", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                missed.groupBy { it.day }.forEach { (day, list) ->
                    Text(shortDay(day), style = MaterialTheme.typography.labelMedium, color = muted())
                    list.forEach { e ->
                        Text(
                            "· ${e.item}" + (e.reason.takeIf { it.isNotBlank() }?.let { " — ${it.replace("|", ", ")}" } ?: ""),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReasonBars(list: List<Pair<String, Int>>, color: Color) {
    val max = list.maxOf { it.second }.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.forEach { (reason, count) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(reason, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.5f))
                Box(Modifier.weight(0.4f)) {
                    Box(
                        Modifier.fillMaxWidth(count / max.toFloat()).height(10.dp)
                            .background(color, RoundedCornerShape(5.dp))
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text("×$count", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun shortDay(day: String): String = runCatching {
    val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(day)!!
    java.text.SimpleDateFormat("EEEE d", Spanish).format(date).replaceFirstChar { it.uppercase() }
}.getOrDefault(day)
