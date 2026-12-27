package com.sweak.qralarm.plus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.mind.Journal
import com.sweak.qralarm.plus.mind.JournalEntry
import com.sweak.qralarm.plus.plan.DayPlans
import java.text.SimpleDateFormat

/**
 * "Bitácora": three lines, written early in the evening. Last evening's can still be written
 * until noon. Below, the evenings already written.
 */
@Composable
internal fun JournalScreen(scope: ModuleScope) {
    val prefs = scope.prefs
    val day = remember(scope.version) { Journal.targetDay(prefs) }
    val recovering = day != DayPlans.dayKey(prefs, 0)
    val existing = remember(scope.version, day) { Journal.entry(prefs, day) }
    var lines by remember(scope.version, day) {
        mutableStateOf(listOf(existing?.win.orEmpty(), existing?.better.orEmpty(), existing?.tomorrow.orEmpty()))
    }
    val history = remember(scope.version) { Journal.all(prefs).filter { it.day != day }.sortedByDescending { it.day } }
    val done30 = remember(scope.version) { Journal.doneOfLast(prefs, 30) }
    val (accent, onAccent) = plusAccent()

    PlusScreenScaffold("Bitácora", scope.back) {
        item {
            SettingsGroup(
                when {
                    recovering -> "Recupera la de anoche (hasta las ${Journal.RECOVER_UNTIL_HOUR}:00)"
                    existing != null -> "Esta tarde · escrita"
                    else -> "Esta tarde · 3 líneas"
                }
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (prefs.nightRoutineEnabled && !recovering) {
                        Text(
                            "Cuenta sola al terminar tu rutina de noche, que es donde la haces. Aquí puedes escribir las 3 líneas " +
                                "y, sobre todo, lo que no salió y por qué.",
                            style = MaterialTheme.typography.bodyMedium, color = muted()
                        )
                    }
                    if (existing?.routine == true) {
                        Text("Hecha en tu rutina de noche. ¡Cumplida!", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (recovering) {
                        Text(
                            "Anoche se escapó, y no pasa nada: escríbela ahora y cuenta. Lo que importa es no fallar dos seguidas.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else if (existing?.paper == true) {
                        Text("Hecha en papel. ¡Cumplida!", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Journal.PROMPTS.forEachIndexed { i, (label, hint) ->
                        OutlinedTextField(
                            value = lines[i],
                            onValueChange = { v -> lines = lines.toMutableList().also { it[i] = v.take(280) } },
                            label = { Text("${i + 1}. $label") },
                            placeholder = { Text(hint) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Button(
                        onClick = {
                            Journal.save(prefs, JournalEntry(day, lines[0].trim(), lines[1].trim(), lines[2].trim(), paper = existing?.paper == true, routine = existing?.routine == true))
                            scope.refresh()
                        },
                        enabled = lines.any { it.isNotBlank() },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) { Text(if (existing == null) "Guardar mi bitácora" else "Guardar cambios") }
                    if (existing == null) {
                        OutlinedButton(
                            onClick = { Journal.save(prefs, JournalEntry(day, paper = true)); scope.refresh() },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Ya la he hecho en papel") }
                    }
                    if (!recovering) {
                        OutlinedButton(onClick = { scope.open(DayPlans.PLAN_TOMORROW) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Escribir mis 3 objetivos de mañana")
                        }
                    }
                }
            }
        }
        item { RecordLessons(scope, day) }
        item {
            SettingsGroup("Cómo vas") {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text("$done30 de los últimos 30 días", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = accent)
                    Text(
                        "Cuenta como victoria del día. Te la pide el repaso de la tarde, a la hora que elijas abajo: mejor después de cenar que en la cama.",
                        style = MaterialTheme.typography.bodySmall, color = muted()
                    )
                }
            }
        }
        item {
            SettingsGroup("Ajustes") {
                SwitchSetting(
                    "Pedírmela cada tarde",
                    prefs.journalEnabled,
                    description = "Suena como una alarma a la hora del repaso, hasta que la escribas"
                ) {
                    prefs.journalEnabled = it
                    if (it) prefs.planReview = true
                    DayPlans.reschedule(scope.context)
                    scope.refresh()
                }
                RowDivider()
                val minute = prefs.planReviewMinute
                StepperSetting(
                    "A qué hora",
                    com.sweak.qralarm.plus.focus.AppBlocker.minuteLabel(minute),
                    enabled = prefs.journalEnabled,
                    canDecrease = minute > 17 * 60,
                    canIncrease = minute < 23 * 60,
                    onDecrease = { prefs.planReviewMinute = minute - 15; DayPlans.reschedule(scope.context); scope.refresh() },
                    onIncrease = { prefs.planReviewMinute = minute + 15; DayPlans.reschedule(scope.context); scope.refresh() }
                )
            }
        }
        if (history.isNotEmpty()) {
            item { Text("Tus tardes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp, start = 4.dp)) }
            history.take(60).forEach { e ->
                item(key = "j-${e.day}") { JournalCard(e) }
            }
        }
    }
}

@Composable
private fun JournalCard(e: JournalEntry) {
    SettingsGroup(dayTitle(e.day)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val texts = listOf(e.win, e.better, e.tomorrow)
            if (texts.all { it.isBlank() }) {
                Text(if (e.routine) "Hecha en tu rutina de noche" else if (e.paper) "Escrita en papel" else "—", style = MaterialTheme.typography.bodyMedium, color = muted())
            }
            Journal.PROMPTS.forEachIndexed { i, (label, _) ->
                if (texts[i].isNotBlank()) {
                    Row {
                        Text(label, style = MaterialTheme.typography.labelMedium, color = muted(), modifier = Modifier.weight(0.4f))
                        Spacer(Modifier.padding(start = 8.dp))
                        Text(texts[i], style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.6f))
                    }
                }
            }
        }
    }
}

private fun dayTitle(day: String): String = runCatching {
    val date = SimpleDateFormat("yyyy-MM-dd", Spanish).parse(day)!!
    SimpleDateFormat("EEEE d 'de' MMMM", Spanish).format(date).replaceFirstChar { it.uppercase() }
}.getOrDefault(day)
